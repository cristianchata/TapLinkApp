package com.example.notifications

import android.util.Log
import com.example.R
import com.example.TapLinkApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    if (type != "oferta_viaje" && type != "prueba_alerta") return
    val title = data["title"] ?: message.notification?.title ?: getString(R.string.notif_offer_default_title)
    val body = data["body"] ?: message.notification?.body ?: getString(R.string.notif_offer_default_body)

    // Firebase llama en un hilo de trabajo. Entregar al servicio antes de salir del callback.
    runBlocking {
      val prefs = try {
        withTimeoutOrNull(1500L) { app.container.prefsStore.current() }
      } catch (e: java.io.IOException) {
        Log.w("TapLinkFCM", "No se pudieron leer las preferencias de alerta", e)
        null
      }
      withContext(Dispatchers.Main.immediate) {
        OfferAlertManager.handleIncomingOfferMessage(
          context = applicationContext,
          title = title,
          body = body,
          type = type,
          viajeIdRaw = data["viaje_id"],
          eventoIdRaw = data["evento_id"],
          soundEnabled = prefs?.alertSoundEnabled ?: false,
          vibrationEnabled = prefs?.alertVibrationEnabled ?: false,
          highPriority = message.priority == RemoteMessage.PRIORITY_HIGH,
        )
      }
    }
  }
}
