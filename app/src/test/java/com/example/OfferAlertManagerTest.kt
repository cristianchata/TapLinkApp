package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Looper
import android.os.Vibrator
import androidx.test.core.app.ApplicationProvider
import com.example.notifications.OfferAlarmService
import com.example.notifications.OfferAlertManager
import com.example.notifications.TapLinkMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowMediaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class OfferAlertManagerTest {

  @Test
  @Config(sdk = [28])
  fun createChannels_android9_configuresCallStyleAlarmAndRemovesLegacy() {
    verifyAlarmChannelAndMigration()
  }

  @Test
  @Config(sdk = [33])
  fun createChannels_android13_configuresCallStyleAlarmAndRemovesLegacy() {
    verifyAlarmChannelAndMigration()
  }

  @Test
  @Config(sdk = [36])
  fun createChannels_android16_configuresCallStyleAlarmAndRemovesLegacy() {
    verifyAlarmChannelAndMigration()
  }

  private lateinit var app: Application

  @Before
  fun setup() {
    app = ApplicationProvider.getApplicationContext()
    if (Build.VERSION.SDK_INT >= 33) shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    OfferAlertManager.createChannels(app)
    OfferAlertManager.isAppInForeground = false
  }

  @After
  fun cleanup() {
    OfferAlertManager.dismissActiveAlert()
  }

  private fun receive(event: Long, high: Boolean = true, sound: Boolean = true, vibration: Boolean = true) {
    OfferAlertManager.handleIncomingOfferMessage(
      app, "Viaje disponible", "Toca para revisar", "oferta_viaje", "42", event.toString(),
      sound, vibration, high,
    )
  }

  private fun startAlarm(): OfferAlarmService {
    val intent = requireNotNull(shadowOf(app).nextStartedService)
    assertEquals(OfferAlarmService::class.java.name, intent.component?.className)
    val service = Robolectric.buildService(OfferAlarmService::class.java).create().get()
    service.onStartCommand(intent, 0, 1)
    return service
  }

  @Test
  @Config(sdk = [28, 36])
  fun backgroundInVibrateMode_loopsUntilTimeoutAndReleasesPlayer() {
    val audio = app.getSystemService(AudioManager::class.java)!!
    audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
    audio.setStreamVolume(AudioManager.STREAM_ALARM, 4, 0)
    val players = mutableListOf<MediaPlayer>()
    // El simulador no avanza el reloj al reiniciar una pista corta. Verificar el bucle por isLooping.
    ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(60_000, 1) }
    ShadowMediaPlayer.setCreateListener { player, _ -> players.add(player) }

    receive(187)
    val service = startAlarm()
    val notification = shadowOf(service).lastForegroundNotification
    assertEquals(Notification.CATEGORY_ALARM, notification.category)
    assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    assertTrue(notification.actions.isNotEmpty())
    assertNotNull(notification.deleteIntent)
    assertEquals(0, notification.flags and Notification.FLAG_INSISTENT)
    val looper = shadowOf(Looper.getMainLooper())
    looper.idleFor(5, TimeUnit.SECONDS)
    val player = players.single { shadowOf(it).state == ShadowMediaPlayer.State.STARTED }
    assertTrue(player.isLooping)
    assertTrue(player.isPlaying)
    assertEquals(AudioAttributes.USAGE_ALARM, shadowOf(player).audioAttributes.usage)
    val vibrator = shadowOf(app.getSystemService(Vibrator::class.java)!!)
    assertTrue(vibrator.isVibrating)
    assertEquals(0, vibrator.repeat)
    assertEquals(AudioManager.RINGER_MODE_VIBRATE, audio.ringerMode)

    looper.idleFor(25, TimeUnit.SECONDS)
    assertTrue(shadowOf(service).isForegroundStopped)
    assertFalse(vibrator.isVibrating)
    assertEquals(ShadowMediaPlayer.State.END, shadowOf(player).state)
    assertEquals(4, audio.getStreamVolume(AudioManager.STREAM_ALARM))
  }

  @Test
  @Config(sdk = [28, 36])
  fun silenceAction_stopsVibrationAndDoesNotReplayDuplicate() {
    receive(188, sound = false)
    val service = startAlarm()
    val notification = shadowOf(service).lastForegroundNotification
    notification.actions.first().actionIntent.send()
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue(shadowOf(service).isForegroundStopped)
    assertFalse(shadowOf(app.getSystemService(Vibrator::class.java)!!).isVibrating)
    receive(188)
    assertNull(shadowOf(app).nextStartedService)
  }

  @Test
  @Config(sdk = [36])
  fun downgradedFcm_showsSystemNotificationWithoutStartingService() {
    receive(189, high = false)
    assertNull(shadowOf(app).nextStartedService)
    val manager = app.getSystemService(NotificationManager::class.java)!!
    assertEquals(1, shadowOf(manager).allNotifications.size)
  }

  @Test
  @Config(sdk = [36])
  fun blockedNotifications_doNotStartAnInvisibleAlarm() {
    shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    receive(190)
    assertNull(shadowOf(app).nextStartedService)
    assertNull(OfferAlertManager.activeAlert.value)
  }

  @Test
  @Config(sdk = [28, 36])
  fun oldAction_doesNotStopNewOffer() {
    receive(191, sound = false)
    val first = startAlarm()
    receive(192, sound = false)
    val second = startAlarm()
    assertTrue(shadowOf(first).isForegroundStopped)
    OfferAlertManager.dismissActiveAlert(191)
    assertFalse(shadowOf(second).isForegroundStopped)
    OfferAlertManager.dismissActiveAlert(192)
    assertTrue(shadowOf(second).isForegroundStopped)
  }

  @Test
  @Config(sdk = [28])
  fun triggerLocalTestAlert_showsBannerUntilDismissed() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    OfferAlertManager.triggerLocalTestAlert(
      context = context,
      soundEnabled = false,
      vibrationEnabled = false,
    )
    assertNotNull("Debe mostrar el banner de alerta para poder silenciar", OfferAlertManager.activeAlert.value)
    OfferAlertManager.dismissActiveAlert()
    assertNull("Al descartar debe limpiarse la alerta activa", OfferAlertManager.activeAlert.value)
  }

  @Test
  @Config(sdk = [28, 36])
  fun fcmDataWithScreenOff_startsAlarmAndPreservesNotificationText() {
    // La pantalla puede apagarse antes de que MainActivity reciba onStop.
    OfferAlertManager.isAppInForeground = true
    shadowOf(app.getSystemService(PowerManager::class.java)!!).setIsInteractive(false)
    val message = RemoteMessage(Bundle().apply {
      putString("google.delivered_priority", "high")
      putString("type", "oferta_viaje")
      putString("viaje_id", "42")
      putString("evento_id", "195")
      putString("title", "Viaje de prueba")
      putString("body", "Nueva oferta de reparto")
    })
    val fcm = Robolectric.buildService(TapLinkMessagingService::class.java).create().get()
    fcm.onMessageReceived(message)
    val service = startAlarm()
    val notification = shadowOf(service).lastForegroundNotification
    assertEquals("Viaje de prueba", notification.extras.getString(Notification.EXTRA_TITLE))
    assertEquals("Nueva oferta de reparto", notification.extras.getString(Notification.EXTRA_TEXT))
    assertNull(OfferAlertManager.activeAlert.value)
    OfferAlertManager.clearAllOfferNotifications(app)
    assertTrue(shadowOf(service).isForegroundStopped)
  }

  @Test
  @Config(sdk = [28, 36])
  fun fcmDiagnosticWithEvent_doesNotConsumeOrInterruptTheRealOffer() {
    val fcm = Robolectric.buildService(TapLinkMessagingService::class.java).create().get()
    fun deliver(type: String, title: String) {
      fcm.onMessageReceived(RemoteMessage(Bundle().apply {
        putString("google.delivered_priority", "high")
        putString("type", type)
        putString("viaje_id", "42")
        putString("evento_id", "197")
        putString("title", title)
        putString("body", "Toca para revisar el recorrido y la ganancia.")
      }))
    }

    deliver("prueba_alerta", "Prueba de oferta")
    val test = startAlarm()
    val testIntent = shadowOf(shadowOf(test).lastForegroundNotification.contentIntent).savedIntent
    assertEquals(0, testIntent.getIntExtra(OfferAlertManager.EXTRA_OFFER_ID, -1))

    deliver("oferta_viaje", "Viaje disponible")
    val real = startAlarm()
    assertTrue(shadowOf(test).isForegroundStopped)
    val realIntent = shadowOf(shadowOf(real).lastForegroundNotification.contentIntent).savedIntent
    assertEquals(42, realIntent.getIntExtra(OfferAlertManager.EXTRA_OFFER_ID, -1))
    assertEquals(197L, realIntent.getLongExtra(OfferAlertManager.EXTRA_EVENT_ID, -1))

    deliver("prueba_alerta", "Prueba de oferta")
    deliver("oferta_viaje", "Viaje disponible")
    assertNull(shadowOf(app).nextStartedService)
    assertFalse(shadowOf(real).isForegroundStopped)
  }

  @Test
  @Config(sdk = [28, 36])
  fun silentMode_doesNotRaiseZeroAlarmVolumeOrSuppressVibration() {
    val audio = app.getSystemService(AudioManager::class.java)!!
    audio.ringerMode = AudioManager.RINGER_MODE_SILENT
    audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
    val players = mutableListOf<MediaPlayer>()
    ShadowMediaPlayer.setCreateListener { player, _ -> players.add(player) }

    receive(196)
    startAlarm()
    assertTrue(players.isEmpty())
    assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    assertTrue(shadowOf(app.getSystemService(Vibrator::class.java)!!).isVibrating)
  }

  private fun verifyAlarmChannelAndMigration() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val nm = context.getSystemService(NotificationManager::class.java)!!

    // Simular canales heredados de instalaciones previas
    nm.createNotificationChannel(
      NotificationChannel("taplink_offers", "Ofertas legacy", NotificationManager.IMPORTANCE_HIGH),
    )
    nm.createNotificationChannel(
      NotificationChannel("taplink_offers_alarm", "Ofertas alarm legacy", NotificationManager.IMPORTANCE_HIGH),
    )

    OfferAlertManager.createChannels(context)

    assertNull("Debe eliminar taplink_offers", nm.getNotificationChannel("taplink_offers"))
    assertNull("Debe eliminar taplink_offers_alarm", nm.getNotificationChannel("taplink_offers_alarm"))

    val channel = nm.getNotificationChannel(OfferAlertManager.CHANNEL_OFFERS_ID)
    assertNotNull("El canal de ofertas tipo llamada debe existir", channel)
    assertEquals(NotificationManager.IMPORTANCE_HIGH, channel!!.importance)
    assertTrue("Debe tener vibración habilitada", channel.shouldVibrate())
    assertNotNull("Debe tener patrón de vibración", channel.vibrationPattern)
    assertNotNull("Debe tener sonido configurado", channel.sound)
    assertEquals(
      "android.resource://${context.packageName}/${R.raw.oferta_reparto}",
      channel.sound.toString(),
    )
    assertEquals(
      "El canal debe usar USAGE_ALARM para sonar en silencio o vibrador",
      AudioAttributes.USAGE_ALARM,
      channel.audioAttributes?.usage,
    )
    assertEquals(Notification.VISIBILITY_PUBLIC, channel.lockscreenVisibility)
  }
}
