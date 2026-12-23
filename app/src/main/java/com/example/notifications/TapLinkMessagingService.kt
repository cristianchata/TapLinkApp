package com.example.notifications

import com.example.R
import com.example.TapLinkApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TapLinkMessagingService : FirebaseMessagingService() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    val app = applicationContext as? TapLinkApplication ?: return
    val repo = app.container.repository
    serviceScope.launch {
      repo.prefsStore.setPendingFcmToken(token)
      if (repo.hasStoredToken()) {
        repo.updateFcmToken(token)
      }
    }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    super.onMessageReceived(message)
    val app = applicationContext as? TapLinkApplication ?: return
    val data = message.data
    val type = data["type"]
    val viajeId = data["viaje_id"]
    val eventoId = data["evento_id"]
    val title = message.notification?.title ?: getString(R.string.notif_offer_default_title)
    val body = message.notification?.body ?: getString(R.string.notif_offer_default_body)

    serviceScope.launch {
      val prefs = app.container.repository.prefsStore.current()
      OfferAlertManager.handleIncomingOfferMessage(
        context = applicationContext,
        title = title,
        body = body,
        type = type,
        viajeIdRaw = viajeId,
        eventoIdRaw = eventoId,
        soundEnabled = prefs.alertSoundEnabled,
        vibrationEnabled = prefs.alertVibrationEnabled,
      )
    }
  }
}
