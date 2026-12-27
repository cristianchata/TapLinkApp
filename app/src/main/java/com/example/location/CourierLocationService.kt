package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.TapLinkApplication
import com.example.data.model.PosicionDto
import com.example.data.network.ApiResult
import com.example.notifications.OfferAlertManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LocationTelemetry(
  val isRunning: Boolean = false,
  val lastLat: Double? = null,
  val lastLng: Double? = null,
  val lastAccuracyMeters: Float? = null,
  val lastMeasuredAtMs: Long = 0L,
  val lastSentAtMs: Long = 0L,
  val lastServerError: String? = null,
  val disconnectedByServer: Boolean = false,
)

object LocationTelemetryHolder {
  private val _state = MutableStateFlow(LocationTelemetry())
  val state: StateFlow<LocationTelemetry> = _state.asStateFlow()

  internal fun update(transform: (LocationTelemetry) -> LocationTelemetry) {
    _state.update(transform)
  }

  fun clearDisconnectedFlag() {
    _state.update { it.copy(disconnectedByServer = false, lastServerError = null) }
  }
}

/**
 * Servicio en primer plano de tipo location para el turno activo.
 * Frecuencia: 1 punto al conectar, luego espera ≥5s entre envíos y transmite si
 * avanzó ≥10m o pasaron ≥25s desde el último envío exitoso.
 * Mantiene una sola petición en curso y descarta muestras antiguas (>90s).
 */
class CourierLocationService : Service() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var fusedClient: FusedLocationProviderClient
  private val requestInFlight = AtomicBoolean(false)

  private var lastSentLocation: Location? = null
  private var lastSentSuccessTimeMs: Long = 0L
  private var lastAttemptTimeMs: Long = 0L

  private val callback = object : LocationCallback() {
    override fun onLocationResult(result: LocationResult) {
      val newest = result.lastLocation ?: return
      handleLocationSample(newest)
    }
  }

  override fun onCreate() {
    super.onCreate()
    fusedClient = LocationServices.getFusedLocationProviderClient(this)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopShiftTracking()
        return START_NOT_STICKY
      }
      ACTION_STOP_FROM_NOTIF -> {
        val app = applicationContext as? TapLinkApplication
        if (app != null) {
          scope.launch {
            app.container.repository.setConnected(false)
          }
        }
        OfferAlertManager.clearAllOfferNotifications(applicationContext)
        stopShiftTracking()
        return START_NOT_STICKY
      }
      else -> startShiftTracking()
    }
    return START_STICKY
  }

  private fun startShiftTracking() {
    if (!hasLocationPermission(this)) {
      LocationTelemetryHolder.update {
        it.copy(isRunning = false, lastServerError = "Permiso de ubicación no otorgado.")
      }
      stopSelf()
      return
    }

    val notification = buildShiftNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    LocationTelemetryHolder.update {
      it.copy(isRunning = true, lastServerError = null, disconnectedByServer = false)
    }
    requestUpdates()
  }

  @SuppressLint("MissingPermission")
  private fun requestUpdates() {
    if (!hasLocationPermission(this)) return
    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
      .setMinUpdateIntervalMillis(4_000L)
      .setMinUpdateDistanceMeters(0f)
      .build()
    try {
      fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
      fusedClient.lastLocation.addOnSuccessListener { loc ->
        if (loc != null) handleLocationSample(loc)
      }
    } catch (_: SecurityException) {
      stopShiftTracking()
    }
  }

  private fun handleLocationSample(location: Location) {
    val sampleTimeMs = if (location.time > 0L) location.time else System.currentTimeMillis()
    val nowMs = System.currentTimeMillis()
    // Descartar lecturas antiguas (> 85s) o adelantadas (> 9s)
    val ageMs = nowMs - sampleTimeMs
    if (ageMs > 85_000L || ageMs < -9_000L) return

    LocationTelemetryHolder.update {
      it.copy(
        lastLat = location.latitude,
        lastLng = location.longitude,
        lastAccuracyMeters = location.accuracy,
        lastMeasuredAtMs = sampleTimeMs,
      )
    }

    // Reglas de frecuencia: ≥5s entre intentos, ≥10m o ≥25s desde último envío exitoso
    val sinceAttempt = nowMs - lastAttemptTimeMs
    if (lastAttemptTimeMs > 0L && sinceAttempt < 5_000L) return

    val prevSent = lastSentLocation
    val elapsedSinceSuccess = nowMs - lastSentSuccessTimeMs
    val movedEnough = prevSent == null || location.distanceTo(prevSent) >= 10f
    val timerElapsed = lastSentSuccessTimeMs == 0L || elapsedSinceSuccess >= 25_000L
    if (!movedEnough && !timerElapsed) return

    if (!requestInFlight.compareAndSet(false, true)) return
    lastAttemptTimeMs = nowMs

    val app = applicationContext as? TapLinkApplication ?: run {
      requestInFlight.set(false)
      return
    }
    scope.launch {
      try {
        val dto = PosicionDto(
          latitud = location.latitude,
          longitud = location.longitude,
          instante = sampleTimeMs,
        )
        when (val res = app.container.repository.sendPrivateLocation(dto)) {
          is ApiResult.Success -> {
            lastSentLocation = location
            lastSentSuccessTimeMs = System.currentTimeMillis()
            LocationTelemetryHolder.update {
              it.copy(lastSentAtMs = lastSentSuccessTimeMs, lastServerError = null)
            }
          }
          is ApiResult.Error -> {
            if (res.isConflict || res.isUnauthorized) {
              OfferAlertManager.clearAllOfferNotifications(applicationContext)
              LocationTelemetryHolder.update {
                it.copy(
                  isRunning = false,
                  disconnectedByServer = res.isConflict,
                  lastServerError = if (res.isConflict) {
                    "La cuenta fue desconectada desde el servidor."
                  } else {
                    "Sesión vencida."
                  },
                )
              }
              stopShiftTracking()
            } else {
              LocationTelemetryHolder.update {
                it.copy(lastServerError = res.message)
              }
            }
          }
        }
      } finally {
        requestInFlight.set(false)
      }
    }
  }

  private fun stopShiftTracking() {
    try {
      fusedClient.removeLocationUpdates(callback)
    } catch (_: Exception) {
    }
    LocationTelemetryHolder.update { it.copy(isRunning = false) }
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun buildShiftNotification() = NotificationCompat.Builder(this, OfferAlertManager.CHANNEL_SHIFT_ID)
    .setSmallIcon(R.mipmap.ic_launcher)
    .setContentTitle(getString(R.string.notif_shift_title))
    .setContentText(getString(R.string.notif_shift_text))
    .setOngoing(true)
    .setPriority(NotificationCompat.PRIORITY_LOW)
    .setContentIntent(
      PendingIntent.getActivity(
        this,
        10,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
          putExtra(OfferAlertManager.EXTRA_OPEN_TRIPS, true)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      ),
    )
    .addAction(
      0,
      getString(R.string.notif_shift_stop),
      PendingIntent.getService(
        this,
        11,
        Intent(this, CourierLocationService::class.java).apply {
          action = ACTION_STOP_FROM_NOTIF
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      ),
    )
    .build()

  override fun onDestroy() {
    try {
      fusedClient.removeLocationUpdates(callback)
    } catch (_: Exception) {
    }
    LocationTelemetryHolder.update { it.copy(isRunning = false) }
    scope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val NOTIFICATION_ID = 3201
    private const val ACTION_START = "com.aistudio.taplink.courier.START_SHIFT"
    private const val ACTION_STOP = "com.aistudio.taplink.courier.STOP_SHIFT"
    private const val ACTION_STOP_FROM_NOTIF = "com.aistudio.taplink.courier.STOP_SHIFT_NOTIF"

    fun hasLocationPermission(context: Context): Boolean {
      val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
      val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
      return fine || coarse
    }

    fun start(context: Context) {
      if (!hasLocationPermission(context)) return
      val intent = Intent(context, CourierLocationService::class.java).apply {
        action = ACTION_START
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, CourierLocationService::class.java))
      LocationTelemetryHolder.update { it.copy(isRunning = false) }
    }
  }
}
