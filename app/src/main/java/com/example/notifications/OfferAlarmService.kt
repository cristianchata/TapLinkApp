package com.example.notifications

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log

/** Mantiene viva la reproducción con la pantalla bloqueada, sin depender del servicio GPS. */
class OfferAlarmService : Service() {
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val id = intent?.getLongExtra(OfferAlertManager.EXTRA_SESSION, 0L) ?: 0L
    val session = OfferAlertManager.pendingSession(id)
    if (session == null) {
      stopSelfResult(startId)
      return START_NOT_STICKY
    }

    // El reproductor se encarga del sonido. Evitar que el canal reproduzca el WAV una segunda vez.
    val notification = OfferAlertManager.notification(this, session, silent = true)
    try {
      startForeground(session.notificationId, notification)
    } catch (e: RuntimeException) {
      Log.w("OfferAlarmService", "No se pudo iniciar la alerta en primer plano", e)
      stopSelfResult(startId)
      OfferAlertManager.postFallback(this, session)
      return START_NOT_STICKY
    }
    session.service = this
    session.player.start(applicationContext, session.sound, session.vibration)
    return START_NOT_STICKY
  }

  fun finishAlert(keepNotification: Boolean) {
    stopForeground(if (keepNotification) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    OfferAlertManager.onServiceDestroyed(this)
    super.onDestroy()
  }
}
