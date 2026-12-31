package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.data.model.CourierFormatters.formatPen
import com.example.data.model.CourierFormatters.formatQuantity
import com.example.ui.*
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalTapLinkColors

@Composable
internal fun ColumnScope.ShortageList(
  state: SubstitutionUiState,
  options: SustitucionOpcionesDto,
  scrollState: LazyListState,
  onEdit: (SubstitutionDraft) -> Unit,
  editLine: (LineaSustituibleDto) -> Unit,
  openCatalog: (Shortage) -> Unit,
) {
  val draft = state.draft
  val groups = remember(options, state.focusCodes) {
    options.lineas.groupBy { it.codigo }.entries.sortedByDescending { it.key in state.focusCodes }
  }
  LazyColumn(Modifier.weight(1f), state = scrollState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    item {
      TitleBlock("¿Qué producto falta?", "Elige uno o varios productos de ${state.store}.")
    }
    groups.forEach { (code, lines) ->
      item(key = code) {
        val additional = code in state.additionalCodes
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(if (additional) "Pedido adicional" else "Pedido principal", Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = if (additional) LocalTapLinkColors.current.warnAccent else MaterialTheme.colorScheme.onSurface)
          Text(code, fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      items(lines, key = { "line:${it.clave}" }) { line ->
        val issue = draft.find(line.clave)
        val colors = LocalTapLinkColors.current
        val border = when {
          issue == null -> colors.subtleBorder
          issue.ready -> colors.successAccent
          else -> colors.warnAccent
        }
        Panel(border = border) {
          Row(
            Modifier.fillMaxWidth().testTag("shortage_${line.clave}")
              .clickable(enabled = line.cantidad >= 1 && (issue != null || draft.issues.size < 100)) { editLine(line) }
              .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
              Text("${formatQuantity(line.cantidad)}×", Modifier.padding(9.dp, 8.dp), style = MaterialTheme.typography.titleSmall)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(line.nombreProducto, style = MaterialTheme.typography.titleMedium)
              Caption("${formatPen(line.precioCentimos)} c/u")
              LineDetails(line.notas, line.componentes)
              if (issue != null) Text(issue.summary, style = MaterialTheme.typography.labelLarge, color = border)
            }
            TintIcon(if (issue == null) Icons.Outlined.Add else Icons.Outlined.Edit, issue?.ready == true)
          }
          if (issue != null) {
            HorizontalDivider(color = colors.subtleBorder)
            if (issue.withdrawalOnly) {
              Text("Proponer retiro sin reemplazo", Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
            } else if (issue.alternatives.isNotEmpty()) {
              Text("Marca lo que el local tiene disponible", Modifier.padding(14.dp, 10.dp),
                style = MaterialTheme.typography.labelLarge)
              issue.alternatives.forEach { option ->
                val checked = option in issue.verified
                Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                  onValueChange = { onEdit(draft.update(issue.verify(option))) }).padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
                  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  Checkbox(checked = checked, onCheckedChange = null)
                  Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${issue.quantity}× ${option.title}", style = MaterialTheme.typography.titleSmall)
                    Caption("${option.store} · ${formatPen(option.unitPrice)} c/u")
                    Caption(if (checked) "Disponible" else "Por consultar",
                      color = if (checked) colors.successAccent else colors.warnAccent)
                  }
                  IconButton(onClick = { onEdit(draft.update(issue.toggle(option))) }) {
                    Icon(Icons.Outlined.Close, "Quitar ${option.name}", Modifier.size(18.dp))
                  }
                }
              }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
              TextButton(onClick = { openCatalog(issue) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (issue.alternatives.isEmpty()) "Buscar alternativas" else "Más alternativas")
              }
              IconButton(onClick = { onEdit(draft.without(line.clave)) }) {
                Icon(Icons.AutoMirrored.Outlined.Undo, "Deshacer faltante de ${line.nombreProducto}", Modifier.size(20.dp))
              }
            }
          }
        }
      }
    }
  }
  if (draft.issues.isNotEmpty()) {
    val pending = draft.issues.firstOrNull { !it.ready }
    ActionBar("Consultar al cliente", enabled = draft.ready,
      hint = when {
        pending == null -> "${draft.issues.size} de ${options.lineas.size} productos con cambios"
        pending.alternatives.isEmpty() -> "Busca opciones para ${pending.line.nombreProducto} o elige retirarlo."
        else -> "Confirma con el local al menos una opción para ${pending.line.nombreProducto}."
      }) { onEdit(draft.copy(consulting = true)) }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShortageSheet(
  line: LineaSustituibleDto,
  prior: Shortage?,
  onDismiss: () -> Unit,
  onRemove: () -> Unit,
  onSave: (Shortage, Boolean) -> Unit,
) {
  var reason by rememberSaveable { mutableStateOf(prior?.reason) }
  var quantity by rememberSaveable { mutableIntStateOf(prior?.quantity ?: 1) }
  val total = line.cantidad.toInt()
  fun save(remove: Boolean) {
    val selected = reason ?: return
    val updated = (prior ?: Shortage(line, selected, quantity)).edit(selected, quantity, remove)
    onSave(updated, !remove && updated.alternatives.isEmpty())
  }
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surface) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)) {
      TitleBlock(line.nombreProducto, "${line.codigo} · ${formatPen(line.precioCentimos)} por unidad")
      Text("¿Qué pasó?", style = MaterialTheme.typography.titleMedium)
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ShortageReason.entries.forEach { value ->
          val selected = value == reason
          val colors = MaterialTheme.colorScheme
          Surface(
            onClick = { reason = value }, modifier = Modifier.weight(1f).testTag(value.value),
            color = if (selected) colors.primaryContainer else colors.surface,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
            border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
            shape = RoundedCornerShape(14.dp),
          ) {
            Row(Modifier.heightIn(min = 56.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
              Icon(when {
                selected -> Icons.Outlined.CheckCircle
                value == ShortageReason.DELAY -> Icons.Outlined.Schedule
                else -> Icons.Outlined.RemoveShoppingCart
              }, null, Modifier.size(20.dp))
              Text(value.label, style = MaterialTheme.typography.titleSmall)
            }
          }
        }
      }
      if (total > 1) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("¿Cuántos faltan?", style = MaterialTheme.typography.titleMedium)
            Caption(when (total - quantity) {
              0 -> "Faltan las $total unidades"
              1 -> "$quantity de $total · Se mantiene 1"
              else -> "$quantity de $total · Se mantienen ${total - quantity}"
            })
          }
          Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(onClick = { quantity-- }, enabled = quantity > 1) { Icon(Icons.Outlined.Remove, "Una unidad menos") }
              Text("$quantity", style = MaterialTheme.typography.titleMedium)
              IconButton(onClick = { quantity++ }, enabled = quantity < total) { Icon(Icons.Outlined.Add, "Una unidad más") }
            }
          }
        }
      }
      if (prior?.verified?.isNotEmpty() == true && quantity != prior.quantity) {
        Caption("Verifica de nuevo la disponibilidad para esta cantidad.", color = LocalTapLinkColors.current.warnAccent)
      }
      Column {
        Button(onClick = { save(false) }, enabled = reason != null, shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
          Text(if (prior?.alternatives.isNullOrEmpty()) "Buscar alternativas" else "Guardar cambios")
        }
        TextButton(onClick = { save(true) }, enabled = reason != null, modifier = Modifier.fillMaxWidth()) {
          Text("Proponer retiro sin reemplazo")
        }
        if (prior != null) TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) { Text("Deshacer faltante") }
      }
    }
  }
}
