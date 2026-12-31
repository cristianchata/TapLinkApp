package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.data.model.CourierFormatters.formatQuantity
import com.example.ui.*
import com.example.ui.theme.LocalTapLinkColors

@Composable
fun SubstitutionScreen(
  state: SubstitutionUiState,
  onEdit: (SubstitutionDraft) -> Unit,
  onQuote: () -> Unit,
  onConfirm: (String) -> Unit,
  onRetry: () -> Unit,
  onClose: () -> Unit,
) {
  val draft = state.draft
  val options = state.options
  var editing by rememberSaveable { mutableStateOf<String?>(null) }
  var browsing by rememberSaveable { mutableStateOf<String?>(null) }
  var exit by rememberSaveable { mutableStateOf(false) }
  val active = browsing?.let(draft::find)
  val orderScroll = rememberLazyListState()
  val done = state.result != null
  val step = when {
    state.invalid || options == null || done -> 0
    state.quote != null -> 3
    draft.consulting -> 2
    else -> 1
  }
  val back: () -> Unit = {
    when {
      state.saving -> Unit
      step == 0 -> onClose()
      active != null -> browsing = null
      step == 3 -> onEdit(draft)
      step == 2 -> onEdit(draft.copy(consulting = false))
      draft.issues.isEmpty() -> onClose()
      else -> exit = true
    }
  }
  BackHandler(onBack = back)
  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
      Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        ScreenHeader(if (active != null) "Alternativas" else "Sustituciones", step, state.saving, back)
        when {
          state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
          options == null || state.invalid || options.lineas.isEmpty() -> {
            Column(
              Modifier.weight(1f).fillMaxWidth().padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
              Icon(Icons.Outlined.Inventory2, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
              Text(state.error ?: "Este pedido no tiene productos que puedas cambiar.", style = MaterialTheme.typography.titleMedium)
            }
            if (options == null && !state.invalid) ActionBar("Reintentar", onClick = onRetry)
            else ActionBar("Volver al viaje", onClick = onClose)
          }
          active != null -> ReplacementCatalog(options, active, { onEdit(draft.update(it)) }, {
            browsing = null
          }, {
            onEdit(draft.update(active.edit(active.reason, active.quantity, true)))
            browsing = null
          })
          step == 1 -> {
            ShortageList(
              state, options, orderScroll, onEdit,
              editLine = { editing = it.clave },
              openCatalog = { browsing = it.line.clave },
            )
            options.lineas.find { it.clave == editing }?.let { line ->
              val prior = draft.find(line.clave)
              ShortageSheet(line, prior, onDismiss = { editing = null }, onRemove = {
                onEdit(draft.without(line.clave))
                editing = null
              }) { issue, search ->
                onEdit(draft.update(issue))
                editing = null
                if (search) browsing = line.clave
              }
            }
          }
          step == 2 -> ClientChoices(state, options, onEdit, onQuote)
          else -> SubstitutionSummary(state, options, onConfirm, onClose)
        }
      }
    }
  }
  if (exit) {
    AlertDialog(
      onDismissRequest = { exit = false },
      title = { Text("¿Descartar los cambios?") },
      text = { Text("Perderás las opciones guardadas. El pedido seguirá igual.") },
      confirmButton = { TextButton(onClick = onClose) { Text("Descartar") } },
      dismissButton = { TextButton(onClick = { exit = false }) { Text("Seguir editando") } },
    )
  }
}

@Composable
private fun ScreenHeader(title: String, step: Int, saving: Boolean, back: () -> Unit) {
  Surface(color = MaterialTheme.colorScheme.surface) {
    Column {
      Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp).heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back, enabled = !saving) {
          Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Volver")
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (step > 0) Text("$step de 3", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
      }
      if (step > 0) {
        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Faltantes", "Cliente", "Resumen").forEachIndexed { index, label ->
            val active = index + 1 <= step
            val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(label, style = MaterialTheme.typography.labelMedium, color = color,
                fontWeight = if (index + 1 == step) FontWeight.Bold else FontWeight.Normal)
              Surface(Modifier.fillMaxWidth().height(4.dp), shape = RoundedCornerShape(4.dp),
                color = if (active) color else MaterialTheme.colorScheme.surfaceVariant) {}
            }
          }
        }
      }
      HorizontalDivider(color = LocalTapLinkColors.current.subtleBorder)
    }
  }
}

@Composable
internal fun ActionBar(
  label: String,
  enabled: Boolean = true,
  busy: Boolean = false,
  hint: String? = null,
  error: String? = null,
  onClick: () -> Unit,
) {
  Surface(shadowElevation = 4.dp) {
    Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      if (error != null) Text(error, color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
      else if (hint != null) Caption(hint)
      Button(
        onClick = onClick, enabled = enabled && !busy, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("substitution_action"),
      ) {
        if (busy) {
          CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
          Spacer(Modifier.width(8.dp))
        }
        Text(label, style = MaterialTheme.typography.titleMedium)
      }
    }
  }
}

@Composable
internal fun Panel(
  modifier: Modifier = Modifier,
  border: Color = LocalTapLinkColors.current.subtleBorder,
  color: Color = MaterialTheme.colorScheme.surface,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = color, border = BorderStroke(1.dp, border)) {
    Column(content = content)
  }
}

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
  Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
internal fun TitleBlock(title: String, subtitle: String) {
  Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
internal fun TintIcon(icon: ImageVector, selected: Boolean = false) {
  val colors = LocalTapLinkColors.current
  Surface(shape = RoundedCornerShape(12.dp),
    color = if (selected) colors.successContainer else colors.pickupContainer,
    contentColor = if (selected) colors.successAccent else colors.pickupAccent) {
    Icon(icon, null, Modifier.padding(8.dp).size(20.dp))
  }
}

@Composable
internal fun LineDetails(notes: String?, components: List<ComponenteDto>) {
  components.forEach {
    Caption("${formatQuantity(it.cantidad)}× ${it.nombreProducto}" + (it.notas?.let { note -> " · $note" } ?: ""))
  }
  if (!notes.isNullOrBlank()) Caption(notes, color = LocalTapLinkColors.current.warnAccent)
}
