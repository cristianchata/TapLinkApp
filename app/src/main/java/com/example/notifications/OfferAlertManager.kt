package com.example.notifications

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ForegroundOfferAlert(
  val viajeId: Int,
  val eventoId: Long,
  val title: String,
  val body: String,
)

object OfferAlertManager {
  private const val TAG = "OfferAlertManager"
  const val CHANNEL_OFFERS_ID = "taplink_offers_call"
  private val LEGACY_CHANNEL_IDS = listOf("taplink_offers", "taplink_offers_alarm")
  const val CHANNEL_SHIFT_ID = "taplink_shift"
  const val EXTRA_OFFER_ID = "taplink_extra_offer_id"
  const val EXTRA_EVENT_ID = "taplink_extra_event_id"
  const val EXTRA_OPEN_TRIPS = "taplink_extra_open_trips"
  private const val NOTIFICATION_OFFER_BASE_ID = 4100
  private const val NOTIFICATION_TEST_ID = 4999
  private const val LOCAL_TEST_EVENT_ID = -1L
  // Dos pulsos y una pausa hasta que se atienda la alerta o venza el temporizador.
  internal val OFFER_VIBRATION_PATTERN = longArrayOf(0, 700, 500, 700, 1000)

  private val _activeAlert = MutableStateFlow<ForegroundOfferAlert?>(null)
  val activeAlert: StateFlow<ForegroundOfferAlert?> = _activeAlert.asStateFlow()

  @Volatile
  var isAppInForeground: Boolean = false

  const val ALERT_SECONDS = 30
  private const val OFFER_SLOTS = 50
  private val main = Handler(Looper.getMainLooper())
  private val recentEvents = linkedSetOf<Long>()
  private var current: AlertSession? = null
  private var nextSessionId = 0L

  // FCM, el servicio, la pantalla y los botones serializan sus cambios en el hilo principal.
  internal class AlertSession(
    val alert: ForegroundOfferAlert,
    val sound: Boolean,
    val vibration: Boolean,
    val notificationId: Int,
    val id: Long,
  ) {
    val player = OfferAlarmPlayer()
    var service: OfferAlarmService? = null
    var silenced = false
      private set

    fun stop(keepNotification: Boolean) {
      silenced = true
      player.stop()
      service?.finishAlert(keepNotification && alert.viajeId > 0)
      service = null
    }
  }

  fun createChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return

    // Eliminar canales anteriores para evitar duplicados y aplicar el nuevo canal
    // con USAGE_ALARM y patrón de vibración tipo llamada en instalaciones previas.
    for (legacyId in LEGACY_CHANNEL_IDS) {
      if (manager.getNotificationChannel(legacyId) != null) {
        manager.deleteNotificationChannel(legacyId)
      }
    }

    val soundUri = Uri.parse("android.resource://${context.packageName}/${R.raw.oferta_reparto}")
    val audioAttrs = OfferAlarmPlayer.attributes

    val offersChannel = NotificationChannel(
      CHANNEL_OFFERS_ID,
      context.getString(R.string.channel_offers_name),
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = context.getString(R.string.channel_offers_desc)
      enableVibration(true)
      vibrationPattern = OFFER_VIBRATION_PATTERN
      setSound(soundUri, audioAttrs)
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

  fun handleIncomingOfferMessage(
    context: Context,
    title: String,
    body: String,
    type: String?,
    viajeIdRaw: String?,
    eventoIdRaw: String?,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
    highPriority: Boolean,
  ) {
    val alert = when (type) {
      "oferta_viaje" -> {
        val viajeId = viajeIdRaw?.toIntOrNull()?.takeIf { it > 0 } ?: return
        val eventoId = eventoIdRaw?.toLongOrNull()?.takeIf { it > 0L } ?: return
        if (!recentEvents.add(eventoId)) return
        if (recentEvents.size > 64) recentEvents.remove(recentEvents.first())
        ForegroundOfferAlert(viajeId, eventoId, title, body)
      }
      "prueba_alerta" -> {
        // El diagnóstico puede incluir los IDs de un viaje real. No consumirlos ni interrumpir su alarma.
        if ((current?.alert?.viajeId ?: 0) > 0) return
        ForegroundOfferAlert(0, LOCAL_TEST_EVENT_ID, title, body)
      }
      else -> return
    }
    val visible = isAppInForeground &&
      context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
      context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true
    present(context, alert, soundEnabled, vibrationEnabled, highPriority, visible)
  }

  fun triggerLocalTestAlert(context: Context, soundEnabled: Boolean, vibrationEnabled: Boolean) {
    val test = ForegroundOfferAlert(
      0, LOCAL_TEST_EVENT_ID, context.getString(R.string.notif_test_title),
      context.getString(R.string.notif_test_body),
    )
    present(context, test, soundEnabled, vibrationEnabled, highPriority = true, visible = true)
  }

  private fun present(
    context: Context,
    alert: ForegroundOfferAlert,
    sound: Boolean,
    vibration: Boolean,
    highPriority: Boolean,
    visible: Boolean,
  ) {
    val canNotify = hasNotificationPermission(context)
    if (!canNotify && !visible) return
    val channel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL_OFFERS_ID)
    } else null
    if (channel?.importance == NotificationManager.IMPORTANCE_NONE && !visible) return

    val test = alert.viajeId == 0
    val audible = channel == null || channel.importance >= NotificationManager.IMPORTANCE_DEFAULT
    val session = AlertSession(
      alert,
      sound && (visible || (audible && (channel == null || channel.sound != null))),
      vibration && (visible || (audible && channel?.shouldVibrate() != false)),
      if (test) NOTIFICATION_TEST_ID else NOTIFICATION_OFFER_BASE_ID + alert.viajeId % OFFER_SLOTS,
      ++nextSessionId,
    )
    finish(keepNotification = true)
    current = session
    _activeAlert.value = if (visible) alert else null
    main.postDelayed(timeout, ALERT_SECONDS * 1000L)

    if (visible && (!test || !canNotify || channel?.importance == NotificationManager.IMPORTANCE_NONE)) {
      session.player.start(context, session.sound, session.vibration)
      return
    }

    // Android 12+ solo concede la excepción de inicio si FCM entregó prioridad alta.
    if ((session.sound || session.vibration) &&
      (visible || highPriority || Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
    ) {
      try {
        ContextCompat.startForegroundService(
          context, Intent(context, OfferAlarmService::class.java).putExtra(EXTRA_SESSION, session.id),
        )
        return
      } catch (e: RuntimeException) {
        Log.w(TAG, "Android rechazó el servicio de alerta", e)
      }
    } else if (!highPriority) {
      Log.w(TAG, "FCM llegó sin prioridad alta. Se usará el aviso del sistema.")
    }
    postFallback(context, session)
  }

  internal const val EXTRA_SESSION = "taplink_alert_session"
  internal fun pendingSession(id: Long) = current?.takeIf { it.id == id && !it.silenced }

  internal fun postFallback(context: Context, session: AlertSession) {
    if (!hasNotificationPermission(context)) return
    // El canal del sistema combina sonido y vibración. Evitar activar una opción desmarcada.
    val silent = !session.sound || !session.vibration
    NotificationManagerCompat.from(context).notify(session.notificationId, notification(context, session, silent))
  }

  internal fun notification(context: Context, session: AlertSession, silent: Boolean): Notification {
    val alert = session.alert
    val notificationId = session.notificationId
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val intent = Intent(context, MainActivity::class.java).apply {
      this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_OPEN_TRIPS, true)
      putExtra(EXTRA_OFFER_ID, alert.viajeId)
      putExtra(EXTRA_EVENT_ID, alert.eventoId)
    }
    fun action(name: String): PendingIntent {
      val command = Intent(context, OfferAlertActionReceiver::class.java).apply {
        action = name
        putExtra(OfferAlertActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        putExtra(EXTRA_EVENT_ID, alert.eventoId)
      }
      return PendingIntent.getBroadcast(context, notificationId, command, flags)
    }
    return NotificationCompat.Builder(context, CHANNEL_OFFERS_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(alert.title)
      .setContentText(alert.body)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .setSilent(silent)
      .setAutoCancel(true)
      .setContentIntent(PendingIntent.getActivity(context, notificationId, intent, flags))
      .setDeleteIntent(action(OfferAlertActionReceiver.ACTION_DISMISS))
      .addAction(0, context.getString(R.string.action_silence), action(OfferAlertActionReceiver.ACTION_SILENCE))
      .build()
  }

  private val timeout = Runnable { finish(keepNotification = true) }

  fun dismissActiveAlert(eventoId: Long? = null) {
    if (eventoId == null || current?.alert?.eventoId == eventoId) finish(keepNotification = false)
  }

  fun silenceActiveAlert() {
    current?.stop(keepNotification = false)
  }

  private fun finish(keepNotification: Boolean) {
    main.removeCallbacks(timeout)
    _activeAlert.value = null
    val session = current ?: return
    current = null
    session.stop(keepNotification)
  }

  internal fun onServiceDestroyed(service: OfferAlarmService) {
    val session = current ?: return
    if (session.service !== service) return
    session.service = null
    dismissActiveAlert()
  }

  fun clearAllOfferNotifications(context: Context) {
    if (Looper.myLooper() != Looper.getMainLooper()) {
      main.post { clearAllOfferNotifications(context.applicationContext) }
      return
    }
    dismissActiveAlert()
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    for (notice in nm.activeNotifications) {
      if (notice.id == NOTIFICATION_TEST_ID ||
        notice.id in NOTIFICATION_OFFER_BASE_ID until NOTIFICATION_OFFER_BASE_ID + OFFER_SLOTS
      ) nm.cancel(notice.id)
    }
  }

  fun hasNotificationPermission(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled() &&
      (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED)
}
