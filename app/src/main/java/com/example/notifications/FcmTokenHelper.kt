package com.example.notifications

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Consulta de forma segura el token de registro FCM nativo únicamente cuando
 * Firebase está configurado en el proyecto (google-services.json presente).
 */
object FcmTokenHelper {
  fun isFirebaseConfigured(context: Context): Boolean {
    return try {
      FirebaseApp.getApps(context).isNotEmpty()
    } catch (_: Exception) {
      false
    }
  }

  suspend fun fetchCurrentTokenOrNull(context: Context): String? {
    if (!isFirebaseConfigured(context)) return null
    return suspendCancellableCoroutine { cont ->
      try {
        FirebaseMessaging.getInstance().token
          .addOnSuccessListener { token ->
            if (cont.isActive) cont.resume(token?.takeIf { it.isNotBlank() })
          }
          .addOnFailureListener {
            if (cont.isActive) cont.resume(null)
          }
      } catch (_: Exception) {
        if (cont.isActive) cont.resume(null)
      }
    }
  }
}
