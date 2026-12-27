package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import androidx.test.core.app.ApplicationProvider
import com.example.notifications.OfferAlertManager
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

  @Test
  @Config(sdk = [28])
  fun postSystemOfferNotification_setsInsistentFlagAndSilenceAction() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    OfferAlertManager.createChannels(context)
    OfferAlertManager.postSystemOfferNotification(
      context = context,
      viajeId = 42,
      eventoId = 187L,
      title = "Viaje disponible",
      body = "Toca para revisar",
    )

    val nm = context.getSystemService(NotificationManager::class.java)!!
    val posted = shadowOf(nm).allNotifications
    assertTrue("Debe publicarse la notificación de oferta", posted.isNotEmpty())
    val notification = posted.last()
    assertTrue(
      "La notificación debe tener FLAG_INSISTENT para sonar como llamada",
      (notification.flags and Notification.FLAG_INSISTENT) != 0,
    )
    assertEquals(Notification.CATEGORY_ALARM, notification.category)
    assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    assertNotNull("Debe incluir botón Silenciar", notification.actions)
    assertTrue(notification.actions.isNotEmpty())
    assertNotNull("Debe detenerse al descartar la notificación", notification.deleteIntent)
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
