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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class OfferAlertManagerTest {

  @Test
  @Config(sdk = [28])
  fun createChannels_android9_configuresAlarmAudioVibrationAndRemovesLegacy() {
    verifyAlarmChannelAndMigration()
  }

  @Test
  @Config(sdk = [33])
  fun createChannels_android13_configuresAlarmAudioVibrationAndRemovesLegacy() {
    verifyAlarmChannelAndMigration()
  }

  @Test
  @Config(sdk = [36])
  fun createChannels_android16_configuresAlarmAudioVibrationAndRemovesLegacy() {
    verifyAlarmChannelAndMigration()
  }

  private fun verifyAlarmChannelAndMigration() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val nm = context.getSystemService(NotificationManager::class.java)!!

    // Simular canal heredado con USAGE_NOTIFICATION de una instalación previa
    val legacy = NotificationChannel(
      "taplink_offers",
      "Ofertas legacy",
      NotificationManager.IMPORTANCE_HIGH,
    )
    nm.createNotificationChannel(legacy)
    assertNotNull(nm.getNotificationChannel("taplink_offers"))

    OfferAlertManager.createChannels(context)

    assertNull(
      "El canal heredado taplink_offers debe eliminarse para evitar duplicados",
      nm.getNotificationChannel("taplink_offers"),
    )

    val channel = nm.getNotificationChannel(OfferAlertManager.CHANNEL_OFFERS_ID)
    assertNotNull("El canal de ofertas con alarma debe existir", channel)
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
