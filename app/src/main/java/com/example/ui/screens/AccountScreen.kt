package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CourierFormatters
import com.example.data.network.ApiUrlNormalizer
import com.example.ui.AuthState
import com.example.ui.ConnectionUiStatus
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.ServerConfigDialog
import com.example.ui.components.StatusTag
import com.example.ui.theme.LocalTapLinkColors

@Composable
fun AccountScreen(
  auth: AuthState.Authenticated,
  connectionStatus: ConnectionUiStatus,
  isTogglingConnection: Boolean,
  fcmBusy: Boolean,
  apiBaseUrl: String,
  onToggleConnection: (Boolean) -> Unit,
  onRefreshFcm: () -> Unit,
  onRemoveFcm: () -> Unit,
  onOpenDiagnostics: () -> Unit,
  onSaveServer: (String, (Boolean, String?) -> Unit) -> Unit,
  onLogout: () -> Unit,
) {
  val ext = LocalTapLinkColors.current
  var showServerDialog by rememberSaveable { mutableStateOf(false) }
  var showLogoutDialog by rememberSaveable { mutableStateOf(false) }

  val initials = auth.repartidor.name
    .trim()
    .split(" ")
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercaseChar().toString() }
    .ifEmpty { "TL" }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
    ) {
      Text(
        text = stringResource(R.string.nav_account),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.weight(1f),
      )
      ConnectionStatusPill(status = connectionStatus, onClick = onOpenDiagnostics)
    }

    LazyColumn(
      verticalArrangement = Arrangement.spacedBy(12.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      // Perfil del repartidor
      item {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(18.dp),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            ) {
              Text(
                text = initials,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
              )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = auth.repartidor.name,
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = "ID #${auth.repartidor.id} · Sesión vence ${CourierFormatters.formatIsoDateOnly(auth.expiraEn)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      // Disponibilidad confirmada
      item {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Disponibilidad en el turno",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = when (connectionStatus) {
                  ConnectionUiStatus.ONLINE -> "Confirmada con el servidor: En línea"
                  ConnectionUiStatus.DISCONNECT_PENDING -> "Desconexión pendiente de confirmar"
                  ConnectionUiStatus.OFFLINE -> "Desconectado (conserva tu sesión y FCM)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = connectionStatus == ConnectionUiStatus.ONLINE,
              enabled = !isTogglingConnection,
              onCheckedChange = onToggleConnection,
              modifier = Modifier.testTag("account_connection_switch"),
            )
          }
        }
      }

      // Estado FCM
      item {
        Surface(
          shape = RoundedCornerShape(20.dp),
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
              Icon(
                Icons.Outlined.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = "Registro FCM",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
              )
              StatusTag(
                text = if (auth.fcmRegistrado) "Registrado" else "No registrado",
                containerColor = if (auth.fcmRegistrado) ext.successContainer else ext.warnContainer,
                contentColor = if (auth.fcmRegistrado) ext.successAccent else ext.warnAccent,
              )
            }
            Text(
              text = "Confirma si el servidor tiene guardado tu token push. La entrega real depende también de permisos y batería.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = onRefreshFcm,
                enabled = !fcmBusy,
                modifier = Modifier.weight(1f).height(48.dp).testTag("fcm_refresh_button"),
              ) {
                if (fcmBusy) {
                  CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                  Text("Actualizar FCM")
                }
              }
              if (auth.fcmRegistrado) {
                TextButton(
                  onClick = onRemoveFcm,
                  enabled = !fcmBusy,
                  modifier = Modifier.height(48.dp).testTag("fcm_remove_button"),
                ) {
                  Text("Retirar")
                }
              }
            }
          }
        }
      }

      // Acceso a Permisos y diagnóstico
      item {
        Surface(
          onClick = onOpenDiagnostics,
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth().testTag("open_diagnostics_row"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
          ) {
            Icon(
              Icons.Outlined.Shield,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.account_diagnostics_title),
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = "Alertas, GPS, acceso flotante y batería",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
          }
        }
      }

      // Servidor API HTTPS
      item {
        Surface(
          onClick = { showServerDialog = true },
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth().testTag("account_server_row"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
          ) {
            Icon(
              Icons.Outlined.Dns,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(text = "Servidor API", style = MaterialTheme.typography.titleMedium)
              Text(
                text = ApiUrlNormalizer.displayDomain(apiBaseUrl),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
          }
        }
      }

      // Cerrar sesión
      item {
        Spacer(Modifier.height(4.dp))
        OutlinedButton(
          onClick = { showLogoutDialog = true },
          colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.error,
          ),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("logout_button"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.account_logout))
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showServerDialog) {
    ServerConfigDialog(
      currentBaseUrl = apiBaseUrl,
      onDismiss = { showServerDialog = false },
      onSave = onSaveServer,
    )
  }

  if (showLogoutDialog) {
    AlertDialog(
      onDismissRequest = { showLogoutDialog = false },
      title = { Text("¿Cerrar sesión?") },
      text = {
        Text("Se desconectará tu cuenta, se detendrá el GPS y se revocará el acceso y el registro FCM de este teléfono.")
      },
      confirmButton = {
        Button(
          onClick = {
            showLogoutDialog = false
            onLogout()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.height(48.dp).testTag("confirm_logout_button"),
        ) {
          Text(stringResource(R.string.account_logout))
        }
      },
      dismissButton = {
        TextButton(onClick = { showLogoutDialog = false }, modifier = Modifier.height(48.dp)) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}
