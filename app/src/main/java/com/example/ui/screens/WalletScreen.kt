package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PendingWithdrawalEntity
import com.example.data.model.AbonoDto
import com.example.data.model.CourierFormatters
import com.example.data.model.RetiroDto
import com.example.ui.WalletUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusTag
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalTapLinkColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
  walletState: WalletUiState,
  onLoadWallet: (desde: String?, hasta: String?) -> Unit,
  onRequestWithdrawal: (montoCentimos: Int, destino: String, existingKey: String?) -> Unit,
  onDiscardPending: (String) -> Unit,
  onClearFeedback: () -> Unit,
) {
  val ext = LocalTapLinkColors.current
  var showWithdrawDialog by rememberSaveable { mutableStateOf(false) }
  var pickingStart by remember { mutableStateOf(false) }
  var pickingEnd by remember { mutableStateOf(false) }

  val ganancias = walletState.data?.ganancias
  val retiros = walletState.data?.retiros ?: emptyList()
  val abonos = ganancias?.viajes ?: emptyList()

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.nav_wallet),
          style = MaterialTheme.typography.headlineMedium,
        )
        Text(
          text = "Zona horaria America/Lima · PEN (S/)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(
        onClick = { onLoadWallet(walletState.desde, walletState.hasta) },
        modifier = Modifier.testTag("wallet_refresh_button"),
      ) {
        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
      }
    }

    LazyColumn(
      verticalArrangement = Arrangement.spacedBy(12.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      if (!walletState.withdrawalMessage.isNullOrBlank()) {
        item {
          NoticeBanner(
            message = walletState.withdrawalMessage,
            isWarning = false,
            onDismiss = onClearFeedback,
          )
        }
      }
      if (!walletState.withdrawalError.isNullOrBlank()) {
        item {
          NoticeBanner(
            message = walletState.withdrawalError,
            isWarning = true,
            onDismiss = onClearFeedback,
          )
        }
      }

      // Si hay un retiro pendiente por red, ofrecer reintento con la misma clave UUID
      walletState.pendingWithdrawal?.let { pending ->
        item {
          PendingWithdrawalCard(
            pending = pending,
            isBusy = walletState.isSubmittingWithdrawal,
            onRetry = {
              onRequestWithdrawal(pending.montoCentimos, pending.destino, pending.claveUuid)
            },
            onDiscard = { onDiscardPending(pending.claveUuid) },
          )
        }
      }

      // Tarjeta hero de saldo
      item {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(20.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                Icons.Outlined.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.wallet_available),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
            Text(
              text = if (ganancias != null) CourierFormatters.formatPen(ganancias.saldo) else "S/ —",
              style = MaterialTheme.typography.displaySmall,
              fontFamily = JetBrainsMono,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Row(
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              MiniBalanceBox(
                label = stringResource(R.string.wallet_today),
                value = if (ganancias != null) CourierFormatters.formatPen(ganancias.hoy) else "—",
                modifier = Modifier.weight(1f),
              )
              MiniBalanceBox(
                label = stringResource(R.string.wallet_period),
                value = if (ganancias != null) CourierFormatters.formatPen(ganancias.periodo) else "—",
                modifier = Modifier.weight(1f),
              )
            }

            Button(
              onClick = { showWithdrawDialog = true },
              enabled = (ganancias?.saldo ?: 0) > 0 && !walletState.isSubmittingWithdrawal,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("request_withdrawal_button"),
            ) {
              Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(stringResource(R.string.wallet_request_withdraw))
            }
          }
        }
      }

      // Filtro de fechas inclusive (YYYY-MM-DD)
      item {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          FilterChip(
            selected = walletState.desde != null,
            onClick = { pickingStart = true },
            leadingIcon = { Icon(Icons.Outlined.DateRange, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(walletState.desde?.let { "Desde: $it" } ?: "Desde") },
            modifier = Modifier.testTag("wallet_filter_from"),
          )
          FilterChip(
            selected = walletState.hasta != null,
            onClick = { pickingEnd = true },
            leadingIcon = { Icon(Icons.Outlined.DateRange, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(walletState.hasta?.let { "Hasta: $it" } ?: "Hasta") },
            modifier = Modifier.testTag("wallet_filter_to"),
          )
          if (walletState.desde != null || walletState.hasta != null) {
            TextButton(
              onClick = { onLoadWallet(null, null) },
              modifier = Modifier.height(48.dp),
            ) {
              Text("Limpiar")
            }
          }
        }
      }

      if (walletState.isLoading && walletState.data == null) {
        item {
          Row(
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
          ) {
            CircularProgressIndicator()
          }
        }
      } else if (!walletState.errorMessage.isNullOrBlank()) {
        item {
          ErrorRetryCard(
            message = walletState.errorMessage,
            onRetry = { onLoadWallet(walletState.desde, walletState.hasta) },
          )
        }
      } else {
        item {
          Text(
            text = stringResource(R.string.wallet_credits_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp),
          )
        }

        if (abonos.isEmpty()) {
          item {
            EmptyStateCard(
              icon = Icons.Outlined.ReceiptLong,
              title = "Sin abonos en este período",
              message = "Cuando completes viajes aparecerán aquí con bruto, comisión y neto.",
            )
          }
        } else {
          items(abonos, key = { "${it.viajeId}_${it.createdAt}" }) { abono ->
            AbonoRow(abono = abono)
          }
        }

        item {
          Text(
            text = stringResource(R.string.wallet_withdrawals_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp),
          )
        }

        if (retiros.isEmpty()) {
          item {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, ext.subtleBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "Aún no tienes retiros registrados.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
              )
            }
          }
        } else {
          items(retiros, key = { "${it.createdAt}_${it.montoCentimos}" }) { retiro ->
            RetiroRow(retiro = retiro)
          }
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (pickingStart) {
    val state = rememberDatePickerState()
    DatePickerDialog(
      onDismissRequest = { pickingStart = false },
      confirmButton = {
        TextButton(
          onClick = {
            state.selectedDateMillis?.let { millis ->
              onLoadWallet(formatPickerDate(millis), walletState.hasta)
            }
            pickingStart = false
          },
        ) { Text("Aplicar") }
      },
      dismissButton = {
        TextButton(onClick = { pickingStart = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    ) { DatePicker(state = state) }
  }

  if (pickingEnd) {
    val state = rememberDatePickerState()
    DatePickerDialog(
      onDismissRequest = { pickingEnd = false },
      confirmButton = {
        TextButton(
          onClick = {
            state.selectedDateMillis?.let { millis ->
              onLoadWallet(walletState.desde, formatPickerDate(millis))
            }
            pickingEnd = false
          },
        ) { Text("Aplicar") }
      },
      dismissButton = {
        TextButton(onClick = { pickingEnd = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    ) { DatePicker(state = state) }
  }

  if (showWithdrawDialog) {
    WithdrawalDialog(
      availableCentimos = ganancias?.saldo ?: 0,
      onDismiss = { showWithdrawDialog = false },
      onConfirm = { montoCentimos, destino ->
        showWithdrawDialog = false
        onRequestWithdrawal(montoCentimos, destino, null)
      },
    )
  }
}

@Composable
private fun MiniBalanceBox(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontFamily = JetBrainsMono,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun AbonoRow(abono: AbonoDto) {
  val ext = LocalTapLinkColors.current
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.subtleBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.padding(14.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column {
          Text(
            text = "Viaje #${CourierFormatters.tripCode(abono.viajeId)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = CourierFormatters.formatShortDateTime(abono.createdAt),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = "+ ${CourierFormatters.formatPen(abono.centimos)}",
          style = MaterialTheme.typography.titleMedium,
          fontFamily = JetBrainsMono,
          color = ext.successAccent,
        )
      }
      HorizontalDivider(color = ext.subtleBorder)
      Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Bruto: ${CourierFormatters.formatPen(abono.brutoCentimos)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Comisión ${CourierFormatters.formatCommissionPct(abono.comisionDeliveryBp)}: -${CourierFormatters.formatPen(abono.comisionDeliveryCentimos)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun RetiroRow(retiro: RetiroDto) {
  val ext = LocalTapLinkColors.current
  val (bg, fg, label) = when (retiro.estado.lowercase()) {
    "pagado" -> Triple(ext.successContainer, ext.successAccent, "Pagado")
    "rechazado" -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, "Rechazado")
    else -> Triple(ext.warnContainer, ext.warnAccent, "Solicitado")
  }
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.subtleBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(14.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = CourierFormatters.formatPen(retiro.montoCentimos),
          style = MaterialTheme.typography.titleMedium,
          fontFamily = JetBrainsMono,
        )
        Text(
          text = CourierFormatters.formatShortDateTime(retiro.createdAt),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!retiro.referencia.isNullOrBlank()) {
          Text(
            text = "Ref: ${retiro.referencia}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      StatusTag(text = label, containerColor = bg, contentColor = fg)
    }
  }
}

@Composable
private fun PendingWithdrawalCard(
  pending: PendingWithdrawalEntity,
  isBusy: Boolean,
  onRetry: () -> Unit,
  onDiscard: () -> Unit,
) {
  val ext = LocalTapLinkColors.current
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = ext.warnContainer,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(14.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Sync, contentDescription = null, tint = ext.warnAccent)
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Retiro pendiente de confirmar",
          style = MaterialTheme.typography.titleSmall,
          color = ext.warnAccent,
        )
      }
      Text(
        text = "${CourierFormatters.formatPen(pending.montoCentimos)} → ${pending.destino}",
        style = MaterialTheme.typography.bodySmall,
        color = ext.warnAccent,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = onRetry,
          enabled = !isBusy,
          modifier = Modifier.height(48.dp),
        ) { Text("Reintentar seguro") }
        OutlinedButton(
          onClick = onDiscard,
          enabled = !isBusy,
          modifier = Modifier.height(48.dp),
        ) { Text("Descartar") }
      }
    }
  }
}

@Composable
private fun WithdrawalDialog(
  availableCentimos: Int,
  onDismiss: () -> Unit,
  onConfirm: (Int, String) -> Unit,
) {
  var amountText by rememberSaveable { mutableStateOf("") }
  var destino by rememberSaveable { mutableStateOf("") }
  var reviewing by rememberSaveable { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }

  val parsedCentimos = remember(amountText) {
    val clean = amountText.replace(',', '.').trim()
    val value = clean.toDoubleOrNull() ?: return@remember null
    kotlin.math.round(value * 100.0).toInt()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(if (reviewing) "Confirmar retiro" else "Solicitar retiro")
    },
    text = {
      if (!reviewing) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Disponible: ${CourierFormatters.formatPen(availableCentimos)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = amountText,
            onValueChange = {
              amountText = it
              error = null
            },
            label = { Text("Monto en S/ (PEN)") },
            placeholder = { Text("12.00") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().testTag("withdraw_amount_input"),
          )
          OutlinedTextField(
            value = destino,
            onValueChange = {
              destino = it
              error = null
            },
            label = { Text("Destino (ej. Yape 999123456)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("withdraw_destination_input"),
          )
          if (error != null) {
            Text(
              text = error!!,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Revisa los datos antes de reservar el saldo:",
            style = MaterialTheme.typography.bodyMedium,
          )
          Text(
            text = "Importe: ${CourierFormatters.formatPen(parsedCentimos ?: 0)}",
            style = MaterialTheme.typography.titleMedium,
            fontFamily = JetBrainsMono,
          )
          Text(
            text = "Destino: ${destino.trim()}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "Se generará una clave UUID única para evitar duplicados si se pierde la señal.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    confirmButton = {
      if (!reviewing) {
        Button(
          onClick = {
            val c = parsedCentimos
            when {
              c == null || c <= 0 -> error = "Ingresa un monto válido mayor a 0."
              c > availableCentimos -> error = "El monto supera tu saldo disponible."
              destino.trim().isEmpty() -> error = "Ingresa el destino del retiro."
              destino.trim().length > 170 -> error = "El destino es demasiado largo."
              else -> reviewing = true
            }
          },
          modifier = Modifier.height(48.dp).testTag("withdraw_review_button"),
        ) { Text("Revisar") }
      } else {
        Button(
          onClick = { onConfirm(parsedCentimos ?: 0, destino.trim()) },
          modifier = Modifier.height(48.dp).testTag("withdraw_confirm_button"),
        ) { Text("Confirmar retiro") }
      }
    },
    dismissButton = {
      TextButton(
        onClick = { if (reviewing) reviewing = false else onDismiss() },
        modifier = Modifier.height(48.dp),
      ) { Text(if (reviewing) "Editar" else stringResource(R.string.action_cancel)) }
    },
  )
}

private fun formatPickerDate(millis: Long): String {
  val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
  fmt.timeZone = TimeZone.getTimeZone("UTC")
  return fmt.format(Date(millis))
}
