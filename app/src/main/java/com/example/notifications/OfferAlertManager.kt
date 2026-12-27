package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ForegroundOfferAlert(
  val viajeId: Int,
  val eventoId: Long,
  val title: String,
  val body: String,
)

object OfferAlertManager {
  const val CHANNEL_OFFERS_ID = "taplink_offers_alarm"
  private const val LEGACY_CHANNEL_OFFERS_ID = "taplink_offers"
  const val CHANNEL_SHIFT_ID = "taplink_shift"
  const val EXTRA_OFFER_ID = "taplink_extra_offer_id"
  const val EXTRA_EVENT_ID = "taplink_extra_event_id"
  const val EXTRA_OPEN_TRIPS = "taplink_extra_open_trips"
  private const val NOTIFICATION_OFFER_BASE_ID = 4100
  private const val NOTIFICATION_TEST_ID = 4999
  private const val ALERT_TIMEOUT_MS = 18_000L
  internal val OFFER_VIBRATION_PATTERN = longArrayOf(0, 400, 180, 400, 180, 400)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _activeAlert = MutableStateFlow<ForegroundOfferAlert?>(null)
  val activeAlert: StateFlow<ForegroundOfferAlert?> = _activeAlert.asStateFlow()

  @Volatile
  var isAppInForeground: Boolean = false

  @Volatile
  private var lastHandledEventId: Long = 0L

  private var mediaPlayer: MediaPlayer? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var audioManagerRef: AudioManager? = null
  private var activeVibrator: Vibrator? = null
  private var timeoutJob: Job? = null

  fun createChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return

    // Eliminar el canal anterior (USAGE_NOTIFICATION) para que el dispositivo adopte
    // el nuevo canal con USAGE_ALARM sin duplicar entradas en Ajustes.
    if (manager.getNotificationChannel(LEGACY_CHANNEL_OFFERS_ID) != null) {
      manager.deleteNotificationChannel(LEGACY_CHANNEL_OFFERS_ID)
    }

    val soundUri = offerSoundUri(context)
    val audioAttrs = alarmAudioAttributes()

    val offersChannel = NotificationChannel(
      CHANNEL_OFFERS_ID,
      context.getString(R.string.channel_offers_name),
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = context.getString(R.string.channel_offers_desc)
      enableVibration(true)
      vibrationPattern = OFFER_VIBRATION_PATTERN
      setSound(soundUri, audioAttrs)
      setBypassDnd(true)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    val shiftChannel = NotificationChannel(
      CHANNEL_SHIFT_ID,
      context.getString(R.string.channel_shift_name),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = context.getString(R.string.channel_shift_desc)
      setShowBadge(false)
    }

    manager.createNotificationChannel(offersChannel)
    manager.createNotificationChannel(shiftChannel)
  }

  /**
   * Procesa un aviso FCM entrante. Valida tipo e identificadores decimales positivos
   * y evita duplicar el mismo evento_id.
   */
  fun handleIncomingOfferMessage(
    context: Context,
    title: String,
    body: String,
    type: String?,
    viajeIdRaw: String?,
    eventoIdRaw: String?,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
  ) {
    if (type != "oferta_viaje") return
    val viajeId = viajeIdRaw?.toIntOrNull()?.takeIf { it > 0 } ?: return
    val eventoId = eventoIdRaw?.toLongOrNull()?.takeIf { it > 0L } ?: return

    synchronized(this) {
      if (eventoId == lastHandledEventId) return
      lastHandledEventId = eventoId
    }

    if (isAppInForeground) {
      showForegroundAlert(
        context = context,
        alert = ForegroundOfferAlert(
          viajeId = viajeId,
          eventoId = eventoId,
          title = title,
          body = body,
        ),
        soundEnabled = soundEnabled,
        vibrationEnabled = vibrationEnabled,
      )
    } else {
      postSystemOfferNotification(
        context = context,
        viajeId = viajeId,
        eventoId = eventoId,
        title = title,
        body = body,
      )
    }
  }

  fun showForegroundAlert(
    context: Context,
    alert: ForegroundOfferAlert,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
  ) {
    stopSoundAndTimer()
    _activeAlert.value = alert
    if (soundEnabled) playOfferToneIfAllowed(context)
    if (vibrationEnabled) vibrateIfAllowed(context)
    timeoutJob = scope.launch {
      delay(ALERT_TIMEOUT_MS)
      if (_activeAlert.value?.eventoId == alert.eventoId) {
        dismissActiveAlert()
      }
    }
  }

  fun dismissActiveAlert() {
    stopSoundAndTimer()
    _activeAlert.value = null
  }

  fun silenceActiveAlert() {
    stopSoundAndTimer()
  }

  fun clearAllOfferNotifications(context: Context) {
    dismissActiveAlert()
    val nm = NotificationManagerCompat.from(context)
    nm.cancel(NOTIFICATION_OFFER_BASE_ID)
    nm.cancel(NOTIFICATION_TEST_ID)
  }

  fun postSystemOfferNotification(
    context: Context,
    viajeId: Int,
    eventoId: Long,
    title: String,
    body: String,
  ) {
    if (!hasNotificationPermission(context)) return
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_OPEN_TRIPS, true)
      putExtra(EXTRA_OFFER_ID, viajeId)
      putExtra(EXTRA_EVENT_ID, eventoId)
    }
    val pending = PendingIntent.getActivity(
      context,
      viajeId,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_OFFERS_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(body)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setSound(offerSoundUri(context), AudioManager.STREAM_ALARM)
      .setVibrate(OFFER_VIBRATION_PATTERN)
      .setAutoCancel(true)
      .setContentIntent(pending)
      .build()

    // Una nueva oferta del mismo viaje reemplaza la notificación previa
    NotificationManagerCompat.from(context).notify(NOTIFICATION_OFFER_BASE_ID + (viajeId % 50), notification)
  }

  /**
   * Dispara una prueba local distinguida explícitamente de un aviso FCM real.
   */
  fun triggerLocalTestAlert(
    context: Context,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
  ) {
    if (soundEnabled) playOfferToneIfAllowed(context)
    if (vibrationEnabled) vibrateIfAllowed(context)
    if (hasNotificationPermission(context)) {
      val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_OPEN_TRIPS, true)
      }
      val pending = PendingIntent.getActivity(
        context,
        NOTIFICATION_TEST_ID,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      val notification = NotificationCompat.Builder(context, CHANNEL_OFFERS_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(context.getString(R.string.notif_test_title))
        .setContentText(context.getString(R.string.notif_test_body))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setSilent(true)
        .setAutoCancel(true)
        .setContentIntent(pending)
        .build()
      NotificationManagerCompat.from(context).notify(NOTIFICATION_TEST_ID, notification)
    }
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
  }

  private fun stopSoundAndTimer() {
    timeoutJob?.cancel()
    timeoutJob = null
    try {
      mediaPlayer?.stop()
    } catch (_: Exception) {
    }
    try {
      mediaPlayer?.release()
    } catch (_: Exception) {
    }
    mediaPlayer = null
    abandonAudioFocus()
    try {
      activeVibrator?.cancel()
    } catch (_: Exception) {
    }
    activeVibrator = null
  }

  private fun offerSoundUri(context: Context): Uri =
    Uri.parse("android.resource://${context.packageName}/${R.raw.oferta_reparto}")

  private fun alarmAudioAttributes(): AudioAttributes =
    AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_ALARM)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()

  private fun requestAlarmAudioFocus(audioManager: AudioManager, attrs: AudioAttributes) {
    audioManagerRef = audioManager
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
          .setAudioAttributes(attrs)
          .build()
        audioFocusRequest = request
        audioManager.requestAudioFocus(request)
      } else {
        @Suppress("DEPRECATION")
        audioManager.requestAudioFocus(
          null,
          AudioManager.STREAM_ALARM,
          AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
        )
      }
    } catch (_: Exception) {
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManagerRef ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
      } else {
        @Suppress("DEPRECATION")
        am.abandonAudioFocus(null)
      }
    } catch (_: Exception) {
    }
    audioFocusRequest = null
    audioManagerRef = null
  }

  private fun playOfferToneIfAllowed(context: Context) {
    try {
      val audioManager = context.getSystemService(AudioManager::class.java) ?: return
      stopSoundAndTimer()
      val soundUri = offerSoundUri(context)
      val attrs = alarmAudioAttributes()
      // Usar el flujo de alarma (USAGE_ALARM) para que suene incluso en modo silencio o vibrador.
      requestAlarmAudioFocus(audioManager, attrs)
      mediaPlayer = MediaPlayer().apply {
        setAudioAttributes(attrs)
        setDataSource(context, soundUri)
        setOnCompletionListener {
          it.release()
          if (mediaPlayer === it) {
            mediaPlayer = null
            abandonAudioFocus()
          }
        }
        setOnErrorListener { mp, _, _ ->
          mp.release()
          if (mediaPlayer === mp) {
            mediaPlayer = null
            abandonAudioFocus()
          }
          true
        }
        prepare()
        start()
      }
    } catch (_: Exception) {
      abandonAudioFocus()
    }
  }

  private fun vibrateIfAllowed(context: Context) {
    try {
      val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      } ?: return
      if (!vibrator.hasVibrator()) return
      activeVibrator = vibrator
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val effect = VibrationEffect.createWaveform(OFFER_VIBRATION_PATTERN, -1)
        val vibAttrs = VibrationAttributes.Builder()
          .setUsage(VibrationAttributes.USAGE_ALARM)
          .build()
        vibrator.vibrate(effect, vibAttrs)
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect = VibrationEffect.createWaveform(OFFER_VIBRATION_PATTERN, -1)
        @Suppress("DEPRECATION")
        vibrator.vibrate(effect, alarmAudioAttributes())
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(OFFER_VIBRATION_PATTERN, -1, alarmAudioAttributes())
      }
    } catch (_: Exception) {
    }
  }
}
