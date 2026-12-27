package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * Recibe las acciones "Silenciar" y descarte de la notificación para detener
 * de inmediato el tono y la vibración continua.
 */
class OfferAlertActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    when (intent?.action) {
      ACTION_SILENCE, ACTION_DISMISS -> {
        OfferAlertManager.dismissActiveAlert(intent.getLongExtra(OfferAlertManager.EXTRA_EVENT_ID, 0L))
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (notificationId >= 0) {
          NotificationManagerCompat.from(context).cancel(notificationId)
        }
      }
    }
  }

  companion object {
    const val ACTION_SILENCE = "com.example.notifications.ACTION_SILENCE_OFFER_ALERT"
    const val ACTION_DISMISS = "com.example.notifications.ACTION_DISMISS_OFFER_ALERT"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
  }
}
