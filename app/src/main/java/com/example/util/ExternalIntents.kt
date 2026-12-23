package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Abre intents externos únicamente cuando el usuario toca la acción correspondiente.
 * Valida esquemas estrictamente para evitar apertura de URLs peligrosas.
 */
object ExternalIntents {

  fun openNavigation(context: Context, lat: Double, lng: Double, label: String): Boolean {
    val encodedLabel = Uri.encode(label)
    val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($encodedLabel)")
    val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
      context.startActivity(geoIntent)
      true
    } catch (_: Exception) {
      val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
      try {
        context.startActivity(Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
      } catch (_: Exception) {
        false
      }
    }
  }

  fun openWhatsApp(context: Context, whatsappUrl: String): Boolean {
    val uri = try {
      Uri.parse(whatsappUrl.trim())
    } catch (_: Exception) {
      return false
    }
    // Solo permitir enlaces HTTPS de WhatsApp provistos por el servidor
    val host = uri.host?.lowercase() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val allowedHost = host == "wa.me" || host.endsWith(".whatsapp.com") || host == "whatsapp.com"
    if (!allowedHost) return false

    return try {
      context.startActivity(
        Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
      )
      true
    } catch (_: Exception) {
      false
    }
  }

  fun openDialer(context: Context, phone: String): Boolean {
    val cleaned = phone.trim().filter { it.isDigit() || it == '+' }
    if (cleaned.isEmpty()) return false
    return try {
      context.startActivity(
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
      )
      true
    } catch (_: Exception) {
      false
    }
  }
}
