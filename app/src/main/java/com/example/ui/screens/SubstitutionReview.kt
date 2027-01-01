package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.data.model.CourierFormatters.formatPen
import com.example.data.model.CourierFormatters.formatQuantity
import com.example.ui.*
import com.example.ui.theme.LocalTapLinkColors
import com.example.util.ExternalIntents
import kotlin.math.abs

@Composable
private fun ContactActions(
  phone: String?,
  whatsapp: String?,
  message: () -> String,
  label: String,
  enabled: Boolean = true,
) {
  val context = LocalContext.current
  if (phone.isNullOrBlank() && whatsapp.isNullOrBlank()) {
    Text("Sin datos de contacto. Comunícate con Operaciones.", color = LocalTapLinkColors.current.warnAccent)
    return
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically) {
    if (!whatsapp.isNullOrBlank()) {
      FilledTonalButton(
        onClick = {
          val url = Uri.parse(whatsapp).buildUpon().appendQueryParameter("text", message()).build().toString()
          if (!ExternalIntents.openWhatsApp(context, url)) {
            Toast.makeText(context, "No se pudo abrir WhatsApp.", Toast.LENGTH_LONG).show()
          }
        },
        enabled = enabled,
        shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        contentPadding = PaddingValues(10.dp, 8.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
          containerColor = LocalTapLinkColors.current.successContainer,
          contentColor = LocalTapLinkColors.current.successAccent,
        ),
      ) {
        Icon(Icons.AutoMirrored.Outlined.Chat, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
      }
    }
    if (!phone.isNullOrBlank()) {
      OutlinedButton(
        onClick = {
          if (!ExternalIntents.openDialer(context, phone)) {
            Toast.makeText(context, "No se pudo abrir el teléfono.", Toast.LENGTH_LONG).show()
          }
        },
        enabled = enabled, shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(12.dp, 8.dp),
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Icon(Icons.Outlined.Phone, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Llamar")
      }
    }
  }
}

@Composable
internal fun ColumnScope.ClientChoices(
  state: SubstitutionUiState,
  options: SustitucionOpcionesDto,
  onEdit: (SubstitutionDraft) -> Unit,
  onQuote: () -> Unit,
) {
  val draft = state.draft
  val hasContact = !options.whatsappUrl.isNullOrBlank() || !options.telefono.isNullOrBlank()
  LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    item {
      TitleBlock("Consulta con ${options.nombre}", "Comparte las opciones disponibles y marca lo que el cliente elija.")
      Spacer(Modifier.height(14.dp))
      ContactActions(options.telefono, options.whatsappUrl, state::inquiryMessage, "WhatsApp", !state.saving)
    }
    items(draft.issues, key = { it.line.clave }) { issue ->
      Panel {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Caption("${issue.line.codigo} · ${issue.reason.label}")
          Text("${issue.quantity}× ${issue.line.nombreProducto}", style = MaterialTheme.typography.titleMedium)
          Caption("${formatPen(issue.line.precioCentimos)} c/u" + if (issue.quantity < issue.line.cantidad) " · ${issue.keptLabel}" else "")
          LineDetails(issue.line.notas, issue.line.componentes)
        }
        Column(Modifier.selectableGroup()) {
          val choices: List<Replacement?> = issue.alternatives.filter { it in issue.verified } + listOf(null)
          choices.forEach { option ->
            val checked = if (option == null) issue.withdraw else issue.choice == option
            HorizontalDivider(color = LocalTapLinkColors.current.subtleBorder)
            Surface(color = if (checked) LocalTapLinkColors.current.successContainer else MaterialTheme.colorScheme.surface) {
              Row(Modifier.fillMaxWidth().selectable(checked, enabled = !state.saving, role = Role.RadioButton) {
                if (!checked) onEdit(draft.update(issue.copy(choice = option, withdraw = option == null, notes = "")))
              }.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RadioButton(checked, onClick = null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(option?.title ?: "Retirar ${issue.quantity} sin reemplazo", style = MaterialTheme.typography.titleSmall)
                  if (option != null) {
                    Caption("${option.store} · ${formatPen(option.unitPrice)} c/u")
                    if (issue.quantity > 1) {
                      Caption("${issue.quantity} unidades · ${formatPen(option.unitPrice * issue.quantity)}", color = LocalTapLinkColors.current.successAccent)
                    }
                  }
                }
              }
            }
          }
        }
        if (issue.choice != null) {
          OutlinedTextField(
            value = issue.notes,
            onValueChange = { if (it.length <= 255) onEdit(draft.update(issue.copy(notes = it))) },
            modifier = Modifier.fillMaxWidth().padding(14.dp), enabled = !state.saving,
            label = { Text("Indicaciones del cliente") }, placeholder = { Text("Ej. Sin cebolla") },
            shape = RoundedCornerShape(12.dp), maxLines = 4,
            supportingText = { Text("Opcional · ${issue.notes.length}/255") },
          )
        }
      }
    }
  }
  val pending = draft.issues.count { !it.decided }
  ActionBar(if (state.saving) "Calculando…" else "Revisar importes", enabled = draft.canQuote && hasContact,
    busy = state.saving, error = state.error,
    hint = if (pending == 0) "El pedido aún no cambiará." else "Elige una respuesta por cada producto.", onClick = onQuote)
}

private fun signedPrice(amount: Int) = when {
  amount > 0 -> "+ ${formatPen(amount)}"
  amount < 0 -> "− ${formatPen(-amount)}"
  else -> formatPen(0)
}

@Composable
private fun BalanceCard(adjustment: AjusteSustitucionDto, applied: Boolean) {
  val colors = LocalTapLinkColors.current
  val net = adjustment.diferenciaCentimos
  val balance = adjustment.balance
  val dueNow = balance == SubstitutionBalance.DUE_NOW
  val accent = if (dueNow) colors.warnAccent else colors.successAccent
  Panel(color = if (dueNow) colors.warnContainer else colors.successContainer, border = androidx.compose.ui.graphics.Color.Transparent) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Caption(adjustment.codigos.joinToString(" · "), color = accent)
      Text(balance.label, style = MaterialTheme.typography.titleMedium)
      Text(formatPen(abs(net)), style = MaterialTheme.typography.headlineMedium, color = accent, fontWeight = FontWeight.Bold)
      if (adjustment.saldoAnteriorCentimos != 0) {
        HorizontalDivider(color = accent.copy(alpha = .25f))
        Row {
          Caption("Saldo anterior", Modifier.weight(1f))
          Caption(signedPrice(adjustment.saldoAnteriorCentimos))
        }
        Row {
          Caption("Este cambio", Modifier.weight(1f))
          Caption(signedPrice(adjustment.cambioCentimos))
        }
      }
      when (balance) {
        SubstitutionBalance.DEFERRED -> Caption(
          if (applied) "Se sumará automáticamente a la próxima compra del cliente. No lo cobres al entregar."
          else "Si el cliente acepta, se cobrará en su próxima compra. No afecta esta entrega."
        )
        SubstitutionBalance.DUE_NOW -> Caption(
          if (applied && adjustment.pagoUrl.isNullOrBlank()) "Enlace no disponible. Actualiza el viaje y consulta a Operaciones si persiste."
          else "El cliente debe pagar antes de la entrega."
        )
        SubstitutionBalance.CREDIT -> Caption("Se descontará de próximos cambios de esta compra. El reembolso restante se gestionará en un máximo de 12 horas.")
        SubstitutionBalance.SETTLED -> Unit
      }
    }
  }
}

@Composable
private fun StoreTotal(total: TotalSustitucionDto) {
  var expanded by rememberSaveable { mutableStateOf(false) }
  Panel {
    Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(total.local, style = MaterialTheme.typography.titleSmall)
        Caption(total.codigo)
      }
      Column(horizontalAlignment = Alignment.End) {
        Text(formatPen(total.despuesCentimos), style = MaterialTheme.typography.titleMedium)
        Caption("Antes ${formatPen(total.antesCentimos)}")
      }
      Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, "Ver productos")
    }
    if (expanded) {
      HorizontalDivider(color = LocalTapLinkColors.current.subtleBorder)
      Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (total.productos.isEmpty()) Caption("Sin productos")
        total.productos.forEach { line ->
          Column {
            Row {
              Text("${formatQuantity(line.cantidad)}× ${line.nombreProducto}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
              line.subtotalCentimos?.let { Caption(formatPen(it)) }
            }
            LineDetails(line.notas, line.componentes)
          }
        }
      }
    }
  }
}

@Composable
internal fun ColumnScope.SubstitutionSummary(
  state: SubstitutionUiState,
  options: SustitucionOpcionesDto,
  onConfirm: (String) -> Unit,
  onClose: () -> Unit,
) {
  val applied = state.result != null
  val totals = state.result ?: state.quote ?: return
  var authorizing by rememberSaveable(applied) { mutableStateOf(false) }
  val list = androidx.compose.foundation.lazy.rememberLazyListState()
  LaunchedEffect(applied) { if (applied) list.scrollToItem(0) }
  LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    item {
      if (applied) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          TintIcon(Icons.Outlined.CheckCircle, true)
          Text("Cambios confirmados", style = MaterialTheme.typography.titleLarge)
        }
      } else {
        TitleBlock("Revisa los cambios", "Confirma los importes con ${options.nombre} antes de aplicar el cambio.")
      }
    }
    items(totals.ajustes) { BalanceCard(it, applied) }
    item {
      val label = when {
        !applied -> "Enviar resumen"
        totals.ajustes.any { it.balance == SubstitutionBalance.DUE_NOW && !it.pagoUrl.isNullOrBlank() } -> "Enviar enlace de pago"
        else -> "Avisar al cliente"
      }
      ContactActions(options.telefono, options.whatsappUrl, state::summaryMessage, label, !state.saving)
    }
    item {
      Text("Cambios por producto", style = MaterialTheme.typography.titleMedium)
      Spacer(Modifier.height(8.dp))
      Panel {
        state.draft.issues.forEachIndexed { index, issue ->
          if (index != 0) HorizontalDivider(color = LocalTapLinkColors.current.subtleBorder)
          Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Caption("${issue.line.codigo} · ${issue.quantity}× ${issue.line.nombreProducto}")
            Text(issue.decision, style = MaterialTheme.typography.titleSmall)
            if (issue.notes.isNotBlank()) Caption(issue.notes)
            if (issue.quantity < issue.line.cantidad) Caption("${issue.keptLabel} del original")
          }
        }
      }
    }
    if (totals.totales.isNotEmpty()) item { Text("Detalle por local", style = MaterialTheme.typography.titleMedium) }
    items(totals.totales) { StoreTotal(it) }
  }
  if (applied) {
    ActionBar("Volver al viaje", onClick = onClose)
  } else {
    ActionBar("Registrar autorización", enabled = !totals.firma.isNullOrBlank(),
      error = if (totals.firma.isNullOrBlank()) "Vuelve a calcular los importes." else null) {
      authorizing = true
    }
    if (authorizing || state.saving) {
      ApprovalSheet(options, totals, state.saving, { authorizing = false }, onConfirm)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApprovalSheet(
  options: SustitucionOpcionesDto,
  totals: CotizacionSustitucionDto,
  saving: Boolean,
  close: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var channel by rememberSaveable { mutableStateOf<String?>(null) }
  var approved by remember { mutableStateOf(false) }
  ModalBottomSheet(
    onDismissRequest = { if (!saving) close() },
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !saving || it != SheetValue.Hidden }),
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Text("Autorización de ${options.nombre}", style = MaterialTheme.typography.titleLarge)
      totals.ajustes.forEach { adjustment ->
        val net = adjustment.diferenciaCentimos
        val balance = adjustment.balance
        Surface(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
          color = if (balance == SubstitutionBalance.DUE_NOW) LocalTapLinkColors.current.warnContainer else LocalTapLinkColors.current.successContainer) {
          Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Caption(adjustment.codigos.joinToString(" · "))
            Text(if (net == 0) balance.label else "${balance.label} · ${formatPen(abs(net))}",
              style = MaterialTheme.typography.titleMedium)
          }
        }
      }
      Text("¿Cómo lo autorizó el cliente?", style = MaterialTheme.typography.titleMedium)
      Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("whatsapp" to options.whatsappUrl, "llamada" to options.telefono).forEach { (key, contact) ->
          if (!contact.isNullOrBlank()) {
            val checked = channel == key
            Surface(
              modifier = Modifier.weight(1f),
              color = if (checked) LocalTapLinkColors.current.successContainer else MaterialTheme.colorScheme.surface,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(Modifier.selectable(checked, enabled = !saving, role = Role.RadioButton) {
                if (!checked) {
                  channel = key
                  approved = false
                }
              }.heightIn(min = 52.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                RadioButton(checked, onClick = null)
                Text(if (key == "llamada") "Llamada" else "WhatsApp", style = MaterialTheme.typography.titleSmall)
              }
            }
          }
        }
      }
      Row(Modifier.fillMaxWidth().toggleable(approved, channel != null && !saving, Role.Checkbox) {
        approved = it
      }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(approved, onCheckedChange = null, enabled = channel != null && !saving)
        Text(
          if (totals.ajustes.any { it.balance == SubstitutionBalance.DEFERRED })
            "El cliente aprobó los productos, las cantidades y cada importe, incluido el cobro en su próxima compra."
          else "El cliente aprobó los productos, las cantidades y el importe final.",
          style = MaterialTheme.typography.bodyMedium,
        )
      }
      Button(
        onClick = { channel?.let(onConfirm) }, enabled = approved && channel != null && !saving,
        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
      ) {
        Text(if (saving) "Confirmando…" else "Confirmar cambios", style = MaterialTheme.typography.titleMedium)
      }
    }
  }
}

@Composable
internal fun DeliveryPayments(step: PasoDto, onRefresh: () -> Unit) {
  if (step.saldoCentimos > 0) PaymentReminder(step, onRefresh)
  if (step.diferidoCentimos > 0) {
    val colors = LocalTapLinkColors.current
    Panel(color = colors.successContainer, border = androidx.compose.ui.graphics.Color.Transparent) {
      Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.Schedule, null, tint = colors.successAccent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Próxima compra · ${formatPen(step.diferidoCentimos)}", style = MaterialTheme.typography.titleMedium)
          Caption("No cobres este importe al entregar.", color = colors.successAccent)
        }
      }
    }
  }
}

@Composable
private fun PaymentReminder(step: PasoDto, onRefresh: () -> Unit) {
  Panel(color = LocalTapLinkColors.current.warnContainer) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text("Pago pendiente · ${formatPen(step.saldoCentimos)}", style = MaterialTheme.typography.titleMedium)
      if (step.pagosSustitucion.isNotEmpty()) {
        Caption("Verifica el pago en la app antes de entregar.")
        ContactActions(step.telefono, step.whatsappUrl, {
          "Para recibir tu pedido, completa el pago en línea de ${formatPen(step.saldoCentimos)} en total:\n" +
            step.pagosSustitucion.joinToString("\n")
        }, "Reenviar pago")
      } else Caption("Si al actualizar sigue faltando el enlace, contacta a Operaciones.")
      TextButton(onClick = onRefresh) { Text("Verificar pago") }
    }
  }
}
