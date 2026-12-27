package com.example.diagnostics

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.example.location.CourierLocationService
import com.example.notifications.FcmTokenHelper
import com.example.notifications.OfferAlertManager

enum class DiagnosticStatus(val label: String) {
  ACTIVE("Activo"),
  DISABLED("Desactivado"),
  LIMITED("Limitado"),
  NOT_APPLICABLE("No aplicable"),
}

data class DeviceDiagnosticsSnapshot(
  val notificationsPermission: DiagnosticStatus,
  val offersChannelStatus: DiagnosticStatus,
  val offersChannelDetail: String,
  val gpsEnabled: Boolean,
  val locationPermission: DiagnosticStatus,
  val foregroundServiceStatus: DiagnosticStatus,
  val overlayStatus: DiagnosticStatus,
  val batteryOptimizationStatus: DiagnosticStatus,
  val firebaseConfigured: Boolean,
)

object DeviceDiagnosticsInspector {

  fun inspect(context: Context, isLocationServiceRunning: Boolean): DeviceDiagnosticsSnapshot {
    val notifAllowed = OfferAlertManager.hasNotificationPermission(context)
    val notificationsStatus = if (notifAllowed) DiagnosticStatus.ACTIVE else DiagnosticStatus.DISABLED

    val (channelStatus, channelDetail) = inspectOffersChannel(context)

    val locationManager = context.getSystemService(LocationManager::class.java)
    val gpsEnabled = try {
      locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
        locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
    } catch (_: Exception) {
      false
    }

    val locPermGranted = CourierLocationService.hasLocationPermission(context)
    val locStatus = when {
      locPermGranted && gpsEnabled -> DiagnosticStatus.ACTIVE
      locPermGranted && !gpsEnabled -> DiagnosticStatus.LIMITED
      else -> DiagnosticStatus.DISABLED
    }

    val fgsStatus = if (isLocationServiceRunning) DiagnosticStatus.ACTIVE else DiagnosticStatus.DISABLED

    val overlayStatus = if (Settings.canDrawOverlays(context)) {
      DiagnosticStatus.ACTIVE
    } else {
      DiagnosticStatus.DISABLED
    }

    val powerManager = context.getSystemService(PowerManager::class.java)
    val ignoringBattery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && powerManager != null) {
      powerManager.isIgnoringBatteryOptimizations(context.packageName)
    } else {
      true
    }
    val batteryStatus = if (ignoringBattery) {
      DiagnosticStatus.ACTIVE
    } else {
      DiagnosticStatus.LIMITED
    }

    return DeviceDiagnosticsSnapshot(
      notificationsPermission = notificationsStatus,
      offersChannelStatus = channelStatus,
      offersChannelDetail = channelDetail,
      gpsEnabled = gpsEnabled,
      locationPermission = locStatus,
      foregroundServiceStatus = fgsStatus,
      overlayStatus = overlayStatus,
      batteryOptimizationStatus = batteryStatus,
      firebaseConfigured = FcmTokenHelper.isFirebaseConfigured(context),
    )
  }

  private fun inspectOffersChannel(context: Context): Pair<DiagnosticStatus, String> {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
      return DiagnosticStatus.DISABLED to "Las notificaciones del sistema están bloqueadas."
    }
    val nm = context.getSystemService(NotificationManager::class.java)
      ?: return DiagnosticStatus.LIMITED to "No se pudo consultar el canal."
    val audio = context.getSystemService(AudioManager::class.java)
    val volume = audio?.getStreamVolume(AudioManager.STREAM_ALARM)
    val maxVolume = audio?.getStreamMaxVolume(AudioManager.STREAM_ALARM)
    if (volume == 0) {
      return DiagnosticStatus.LIMITED to "El volumen de alarmas está en cero. Súbelo en los ajustes de sonido."
    }
    if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE ||
      nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY
    ) {
      return DiagnosticStatus.LIMITED to "No molestar está activo. Comprueba que permita alarmas."
    }
    val detail = if (volume != null && maxVolume != null) {
      "Volumen de alarmas $volume de $maxVolume."
    } else "Volumen de alarmas desconocido."
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return DiagnosticStatus.ACTIVE to detail
    val ch = nm.getNotificationChannel(OfferAlertManager.CHANNEL_OFFERS_ID)
      ?: return DiagnosticStatus.DISABLED to "El canal de ofertas aún no fue creado."
    return when {
      ch.importance == NotificationManager.IMPORTANCE_NONE ->
        DiagnosticStatus.DISABLED to "El canal está silenciado o bloqueado."
      ch.importance < NotificationManager.IMPORTANCE_HIGH ->
        DiagnosticStatus.LIMITED to "Importancia reducida. Revisa los ajustes del canal."
      ch.sound == null ->
        DiagnosticStatus.LIMITED to "Sonido desactivado en el canal."
      !ch.shouldVibrate() ->
        DiagnosticStatus.LIMITED to "Vibración desactivada en el canal."
      else -> DiagnosticStatus.ACTIVE to "Canal habilitado. $detail"
    }
  }

  fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      }
    } else {
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
      }
    }
    launchSafe(context, intent)
  }

  fun openOffersChannelSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        putExtra(Settings.EXTRA_CHANNEL_ID, OfferAlertManager.CHANNEL_OFFERS_ID)
      }
      launchSafe(context, intent)
    } else {
      openAppNotificationSettings(context)
    }
  }

  fun openLocationSettings(context: Context) {
    launchSafe(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
  }

  fun openOverlaySettings(context: Context) {
    val intent = Intent(
      Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
      Uri.parse("package:${context.packageName}"),
    )
    launchSafe(context, intent)
  }

  fun openBatterySettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    } else {
      Intent(Settings.ACTION_SETTINGS)
    }
    launchSafe(context, intent)
  }

  fun openAppDetailsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.parse("package:${context.packageName}")
    }
    launchSafe(context, intent)
  }

  private fun launchSafe(context: Context, intent: Intent) {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
      context.startActivity(intent)
    } catch (_: Exception) {
    }
  }
}
