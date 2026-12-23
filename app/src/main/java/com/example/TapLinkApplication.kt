package com.example

import android.app.Application
import com.example.data.local.TapLinkDatabase
import com.example.data.network.ApiClientFactory
import com.example.data.repository.CourierRepository
import com.example.data.storage.AppPreferencesStore
import com.example.data.storage.SecureSessionStore
import com.example.notifications.OfferAlertManager

class AppContainer(application: Application) {
  val sessionStore = SecureSessionStore(application)
  val prefsStore = AppPreferencesStore(application)
  val database = TapLinkDatabase.getInstance(application)
  val apiFactory = ApiClientFactory(tokenProvider = { sessionStore.getToken() })
  val repository = CourierRepository(
    apiFactory = apiFactory,
    sessionStore = sessionStore,
    prefsStore = prefsStore,
    queueDao = database.operationalQueueDao(),
  )
}

class TapLinkApplication : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    // Crear canales Android antes de registrar tokens FCM
    OfferAlertManager.createChannels(this)
  }
}
