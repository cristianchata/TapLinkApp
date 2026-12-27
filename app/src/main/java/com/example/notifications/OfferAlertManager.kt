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
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
  // Patrón tipo llamada entrante que se repite hasta que el repartidor interactúe.
  internal val OFFER_VIBRATION_PATTERN = longArrayOf(0, 700, 500, 700, 1000)

  private val _activeAlert = MutableStateFlow<ForegroundOfferAlert?>(null)
  val activeAlert: StateFlow<ForegroundOfferAlert?> = _activeAlert.asStateFlow()

  @Volatile
  var isAppInForeground: Boolean = false

  @Volatile
  private var lastHandledEventId: Long = 0L

  private var mediaPlayer: MediaPlayer? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var audioManagerRef: AudioManager? = null
  private var previousAlarmVolume: Int? = null
  private var activeVibrator: Vibrator? = null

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
    val notificationId = NOTIFICATION_OFFER_BASE_ID + (viajeId % 50)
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
    val silencePending = buildActionPendingIntent(
      context = context,
      action = OfferAlertActionReceiver.ACTION_SILENCE,
      notificationId = notificationId,
      requestCode = notificationId + 1000,
    )
    val dismissPending = buildActionPendingIntent(
      context = context,
      action = OfferAlertActionReceiver.ACTION_DISMISS,
      notificationId = notificationId,
      requestCode = notificationId + 2000,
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
      .setDeleteIntent(dismissPending)
      .addAction(0, context.getString(R.string.action_silence), silencePending)
      .build()
      .apply {
        // Suena y vibra de forma continua tipo llamada hasta que el repartidor interactúe.
        flags = flags or Notification.FLAG_INSISTENT
      }

    // Una nueva oferta del mismo viaje reemplaza la notificación previa
    NotificationManagerCompat.from(context).notify(notificationId, notification)
  }

  /**
   * Dispara una prueba local distinguida explícitamente de un aviso FCM real.
   */
  fun triggerLocalTestAlert(
    context: Context,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
  ) {
    stopSoundAndTimer()
    _activeAlert.value = ForegroundOfferAlert(
      viajeId = 0,
      eventoId = LOCAL_TEST_EVENT_ID,
      title = context.getString(R.string.notif_test_title),
      body = context.getString(R.string.notif_test_body),
    )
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
      val silencePending = buildActionPendingIntent(
        context = context,
        action = OfferAlertActionReceiver.ACTION_SILENCE,
        notificationId = NOTIFICATION_TEST_ID,
        requestCode = NOTIFICATION_TEST_ID + 1000,
      )
      val dismissPending = buildActionPendingIntent(
        context = context,
        action = OfferAlertActionReceiver.ACTION_DISMISS,
        notificationId = NOTIFICATION_TEST_ID,
        requestCode = NOTIFICATION_TEST_ID + 2000,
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
        .setDeleteIntent(dismissPending)
        .addAction(0, context.getString(R.string.action_silence), silencePending)
        .build()
      NotificationManagerCompat.from(context).notify(NOTIFICATION_TEST_ID, notification)
    }
  }

  private fun buildActionPendingIntent(
    context: Context,
    action: String,
    notificationId: Int,
    requestCode: Int,
  ): PendingIntent {
    val intent = Intent(context, OfferAlertActionReceiver::class.java).apply {
      this.action = action
      putExtra(OfferAlertActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
    }
    return PendingIntent.getBroadcast(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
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
    try {
      mediaPlayer?.stop()
    } catch (_: Exception) {
    }
    try {
      mediaPlayer?.release()
    } catch (_: Exception) {
    }
    mediaPlayer = null
    restoreAlarmVolumeIfAdjusted()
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

  private fun ensureAlarmVolumeAudible(audioManager: AudioManager) {
    try {
      if (audioManager.isVolumeFixed) return
      val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
      if (currentVol <= 0) {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val targetVol = (maxVol * 0.7f).toInt().coerceAtLeast(1)
        previousAlarmVolume = currentVol
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
      }
    } catch (e: Exception) {
      Log.w(TAG, "No se pudo ajustar el volumen de alarma temporalmente", e)
      previousAlarmVolume = null
    }
  }

  private fun restoreAlarmVolumeIfAdjusted() {
    val prev = previousAlarmVolume ?: return
    val am = audioManagerRef
    previousAlarmVolume = null
    if (am == null) return
    try {
      if (!am.isVolumeFixed) {
        am.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
      }
    } catch (_: Exception) {
    }
  }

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
    val audioManager = context.getSystemService(AudioManager::class.java) ?: return
    val attrs = alarmAudioAttributes()
    // Usar el flujo de alarma (USAGE_ALARM) y repetir en bucle tipo llamada.
    requestAlarmAudioFocus(audioManager, attrs)
    ensureAlarmVolumeAudible(audioManager)

    if (startLoopingRawTone(context, attrs)) return

    // Respaldo: tono de alarma o llamada del sistema si el archivo raw falla en este equipo.
    val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
    if (fallbackUri == null || !startLoopingUriTone(context, fallbackUri, attrs)) {
      restoreAlarmVolumeIfAdjusted()
      abandonAudioFocus()
    }
  }

  private fun startLoopingRawTone(context: Context, attrs: AudioAttributes): Boolean {
    return try {
      val afd = context.resources.openRawResourceFd(R.raw.oferta_reparto) ?: return false
      val player = MediaPlayer().apply {
        setAudioAttributes(attrs)
        afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        isLooping = true
        setVolume(1.0f, 1.0f)
        setOnErrorListener { mp, what, extra ->
          Log.w(TAG, "Error en MediaPlayer raw ($what, $extra)")
          mp.release()
          if (mediaPlayer === mp) {
            mediaPlayer = null
            restoreAlarmVolumeIfAdjusted()
            abandonAudioFocus()
          }
          true
        }
        prepare()
        start()
      }
      mediaPlayer = player
      true
    } catch (e: Exception) {
      Log.w(TAG, "No se pudo reproducir oferta_reparto en bucle", e)
      false
    }
  }

  private fun startLoopingUriTone(context: Context, uri: Uri, attrs: AudioAttributes): Boolean {
    return try {
      val player = MediaPlayer().apply {
        setAudioAttributes(attrs)
        setDataSource(context, uri)
        isLooping = true
        setVolume(1.0f, 1.0f)
        setOnErrorListener { mp, what, extra ->
          Log.w(TAG, "Error en MediaPlayer de respaldo ($what, $extra)")
          mp.release()
          if (mediaPlayer === mp) {
            mediaPlayer = null
            restoreAlarmVolumeIfAdjusted()
            abandonAudioFocus()
          }
          true
        }
        prepare()
        start()
      }
      mediaPlayer = player
      true
    } catch (e: Exception) {
      Log.w(TAG, "No se pudo reproducir el tono de respaldo", e)
      false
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
        val effect = VibrationEffect.createWaveform(OFFER_VIBRATION_PATTERN, 0)
        val vibAttrs = VibrationAttributes.Builder()
          .setUsage(VibrationAttributes.USAGE_ALARM)
          .build()
        vibrator.vibrate(effect, vibAttrs)
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect = VibrationEffect.createWaveform(OFFER_VIBRATION_PATTERN, 0)
        @Suppress("DEPRECATION")
        vibrator.vibrate(effect, alarmAudioAttributes())
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(OFFER_VIBRATION_PATTERN, 0, alarmAudioAttributes())
      }
    } catch (e: Exception) {
      Log.w(TAG, "No se pudo iniciar la vibración continua", e)
    }
  }
}
