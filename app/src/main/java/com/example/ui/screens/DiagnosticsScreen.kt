package com.example.ui.screens

import android.Manifest
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.diagnostics.DeviceDiagnosticsInspector
import com.example.diagnostics.DeviceDiagnosticsSnapshot
import com.example.diagnostics.DiagnosticStatus
import com.example.location.LocationTelemetry
import com.example.notifications.OfferAlertManager
import com.example.ui.components.StatusTag
import com.example.ui.theme.LocalTapLinkColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
  diagnostics: DeviceDiagnosticsSnapshot?,
  telemetry: LocationTelemetry,
  overlayEnabled: Boolean,
  alertSoundEnabled: Boolean,
  alertVibrationEnabled: Boolean,
  onBack: () -> Unit,
  onRefreshDiagnostics: () -> Unit,
  onLocationPermissionGranted: () -> Unit,
  onOverlayToggle: (Boolean) -> Unit,
  onAlertSoundToggle: (Boolean) -> Unit,
  onAlertVibrationToggle: (Boolean) -> Unit,
  onTestLocalAlert: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current
  val ext = LocalTapLinkColors.current
  var showOverlayExplain by remember { mutableStateOf(false) }

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
    onResult = { onRefreshDiagnostics() },
  )

  val locationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
    onResult = { result ->
      val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
        result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
      if (granted) onLocationPermissionGranted() else onRefreshDiagnostics()
    },
  )

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("diagnostics_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.account_diagnostics_title),
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = "Estado real del dispositivo y permisos",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    LazyColumn(
      verticalArrangement = Arrangement.spacedBy(12.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      // Alertas y prueba local
      item {
        val permStatus = diagnostics?.notificationsPermission ?: DiagnosticStatus.DISABLED
        DiagnosticRowCard(
          icon = Icons.Outlined.NotificationsActive,
          title = "Alertas y canal de ofertas",
          status = diagnostics?.offersChannelStatus ?: permStatus,
          description = diagnostics?.offersChannelDetail
            ?: "Permiso requerido en Android 13+ para mostrar nuevas ofertas.",
          actionLabel = if (permStatus != DiagnosticStatus.ACTIVE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            "Permitir"
          } else {
            "Canal"
          },
          onAction = {
            if (permStatus != DiagnosticStatus.ACTIVE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
              DeviceDiagnosticsInspector.openOffersChannelSettings(context)
            }
          },
        )
      }

      // Preferencias y prueba local distinguida de FCM real
      item {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Spacer(Modifier.width(10.dp))
              Text("Alertas de viaje", style = MaterialTheme.typography.titleMedium)
            }
            Text(
              text = "El aviso usa el volumen de alarmas, incluso en silencio o vibración. Dura hasta ${OfferAlertManager.ALERT_SECONDS} segundos. La prueba local permite bloquear la pantalla y no requiere FCM.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
              Text("Sonido de alarma", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
              Switch(checked = alertSoundEnabled, onCheckedChange = onAlertSoundToggle)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
              Text("Vibración", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
              Switch(checked = alertVibrationEnabled, onCheckedChange = onAlertVibrationToggle)
            }
            Button(
              onClick = onTestLocalAlert,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_local_alert_button"),
            ) {
              Text("Probar alerta local")
            }
          }
        }
      }

      // Ubicación y GPS
      item {
        val lastSent = if (telemetry.lastSentAtMs > 0L) {
          SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(telemetry.lastSentAtMs))
        } else {
          "sin envíos recientes"
        }
        val accuracy = telemetry.lastAccuracyMeters?.let { "±${it.toInt()} m" } ?: "—"
        val locStatus = diagnostics?.locationPermission ?: DiagnosticStatus.DISABLED
        DiagnosticRowCard(
          icon = Icons.Outlined.LocationOn,
          title = "Ubicación y GPS",
          status = locStatus,
          description = "GPS ${if (diagnostics?.gpsEnabled == true) "encendido" else "apagado"} · Precisión: $accuracy · Último envío: $lastSent",
          actionLabel = when {
            locStatus == DiagnosticStatus.DISABLED -> "Permitir"
            diagnostics?.gpsEnabled != true -> "Activar GPS"
            else -> "Ajustes"
          },
          onAction = {
            when {
              locStatus == DiagnosticStatus.DISABLED -> locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
              )
              diagnostics?.gpsEnabled != true -> DeviceDiagnosticsInspector.openLocationSettings(context)
              else -> DeviceDiagnosticsInspector.openAppDetailsSettings(context)
            }
          },
        )
      }

      // Servicio de turno en primer plano
      item {
        DiagnosticRowCard(
          icon = Icons.Outlined.MyLocation,
          title = "Turno en segundo plano",
          status = diagnostics?.foregroundServiceStatus ?: DiagnosticStatus.DISABLED,
          description = if (telemetry.isRunning) {
            "Servicio activo con notificación persistente y botón Detener turno."
          } else {
            "Se activa automáticamente al conectarte desde la pantalla principal."
          },
          actionLabel = "App",
          onAction = { DeviceDiagnosticsInspector.openAppDetailsSettings(context) },
        )
      }

      // Acceso flotante sobre otras apps (opcional, desactivado por defecto)
      item {
        val overlayStatus = diagnostics?.overlayStatus ?: DiagnosticStatus.DISABLED
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.Outlined.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Spacer(Modifier.width(10.dp))
              Text(
                text = "Sobre otras apps",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
              )
              DiagnosticStatusBadge(overlayStatus)
            }
            Text(
              text = "Opcional. Permite una burbuja pequeña, movible y descartable para volver rápido a Viajes durante el turno.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
              Text(
                text = stringResource(R.string.overlay_toggle_title),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
              )
              Switch(
                checked = overlayEnabled && overlayStatus == DiagnosticStatus.ACTIVE,
                onCheckedChange = { want ->
                  if (want && !Settings.canDrawOverlays(context)) {
                    showOverlayExplain = true
                  } else {
                    onOverlayToggle(want)
                  }
                },
                modifier = Modifier.testTag("overlay_toggle_switch"),
              )
            }
            if (overlayStatus != DiagnosticStatus.ACTIVE) {
              OutlinedButton(
                onClick = { showOverlayExplain = true },
                modifier = Modifier.height(48.dp),
              ) {
                Text("Configurar permiso")
              }
            }
          }
        }
      }

      // Ahorro de batería
      item {
        DiagnosticRowCard(
          icon = Icons.Outlined.BatterySaver,
          title = "Ahorro de batería",
          status = diagnostics?.batteryOptimizationStatus ?: DiagnosticStatus.LIMITED,
          description = "Las restricciones de batería pueden pausar GPS y alertas con pantalla bloqueada.",
          actionLabel = stringResource(R.string.action_open_settings),
          onAction = { DeviceDiagnosticsInspector.openBatterySettings(context) },
        )
      }

      // Firebase / FCM
      item {
        val fbOk = diagnostics?.firebaseConfigured == true
        DiagnosticRowCard(
          icon = Icons.Outlined.CloudQueue,
          title = "Configuración Firebase (FCM)",
          status = if (fbOk) DiagnosticStatus.ACTIVE else DiagnosticStatus.NOT_APPLICABLE,
          description = if (fbOk) {
            "google-services.json detectado. Los avisos push se envían al proyecto configurado."
          } else {
            "Sin google-services.json aún. Puedes seguir operando manualmente desde la pantalla Viajes."
          },
          actionLabel = "Notif.",
          onAction = { DeviceDiagnosticsInspector.openAppNotificationSettings(context) },
        )
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showOverlayExplain) {
    AlertDialog(
      onDismissRequest = { showOverlayExplain = false },
      title = { Text("Acceso flotante opcional") },
      text = {
        Text(
          "Al autorizar 'Mostrar sobre otras apps', TapLink puede mostrar una pequeña burbuja movible únicamente mientras estés conectado. Nunca cubre controles del sistema y se retira al desconectar o salir.",
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showOverlayExplain = false
            DeviceDiagnosticsInspector.openOverlaySettings(context)
          },
          modifier = Modifier.height(48.dp),
        ) { Text("Ir a Ajustes") }
      },
      dismissButton = {
        TextButton(onClick = { showOverlayExplain = false }, modifier = Modifier.height(48.dp)) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
private fun DiagnosticRowCard(
  icon: ImageVector,
  title: String,
  status: DiagnosticStatus,
  description: String,
  actionLabel: String,
  onAction: () -> Unit,
) {
  val ext = LocalTapLinkColors.current
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.subtleBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(16.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.weight(1f),
        )
        DiagnosticStatusBadge(status)
      }
      Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(
        onClick = onAction,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.height(48.dp),
      ) {
        Text(actionLabel)
      }
    }
  }
}

@Composable
private fun DiagnosticStatusBadge(status: DiagnosticStatus) {
  val ext = LocalTapLinkColors.current
  val (bg, fg) = when (status) {
    DiagnosticStatus.ACTIVE -> ext.successContainer to ext.successAccent
    DiagnosticStatus.LIMITED -> ext.warnContainer to ext.warnAccent
    DiagnosticStatus.DISABLED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    DiagnosticStatus.NOT_APPLICABLE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
  }
  StatusTag(text = status.label, containerColor = bg, contentColor = fg)
}
