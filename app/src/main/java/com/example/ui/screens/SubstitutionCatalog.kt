package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.data.model.CourierFormatters.formatPen
import com.example.data.model.CourierFormatters.formatQuantity
import com.example.ui.*
import com.example.ui.theme.LocalTapLinkColors
import kotlin.math.abs

@Composable
internal fun ColumnScope.ReplacementCatalog(
  options: SustitucionOpcionesDto,
  issue: Shortage,
  update: (Shortage) -> Unit,
  done: () -> Unit,
  withdraw: () -> Unit,
) {
  val line = issue.line
  val all = remember(options, line) { options.catalog(line) }
  var query by rememberSaveable { mutableStateOf("") }
  var store by rememberSaveable { mutableStateOf<Int?>(null) }
  var category by rememberSaveable { mutableStateOf<String?>(null) }
  var configuring by rememberSaveable { mutableStateOf<String?>(null) }
  val focus = LocalFocusManager.current
  val menus = remember(all) { all.distinctBy { it.step } }
  val local = remember(all, store) { all.filter { store == null || it.step == store } }
  val categories = remember(local) { local.map { it.category }.filter { it.isNotBlank() }.distinct().sorted() }
  val (suggestions, others) = remember(local, query, category) {
    val terms = query.searchable().split(' ')
    val (near, rest) = local.filter {
      (category == null || it.category == category) && terms.all(it.searchKey::contains)
    }.partition { it.recommended(line) }
    near.sortedBy { abs(it.basePrice - line.precioCentimos) } to rest
  }
  val listState = rememberLazyListState()
  LaunchedEffect(query, store, category) { listState.scrollToItem(0) }
  val count = issue.alternatives.size
  Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text("${issue.quantity}× ${line.nombreProducto} · ${formatPen(line.precioCentimos)} c/u",
      style = MaterialTheme.typography.titleSmall)
    OutlinedTextField(
      query, { query = it }, singleLine = true, placeholder = { Text("Buscar producto o variante") },
      modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
      leadingIcon = { Icon(Icons.Outlined.Search, null) },
      trailingIcon = if (query.isNotEmpty()) {
        { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Borrar búsqueda") } }
      } else null,
    )
  }
  LazyColumn(Modifier.weight(1f), state = listState,
    contentPadding = PaddingValues(16.dp, 6.dp, 16.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (menus.size > 1) item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { FilterChip(selected = store == null, onClick = { store = null }, label = { Text("Todos los locales") }) }
        items(menus) { menu ->
          val repeated = menus.count { it.store == menu.store } > 1
          FilterChip(selected = store == menu.step,
            onClick = {
              store = menu.step.takeUnless { it == store }
              category = null
            },
            leadingIcon = { Icon(Icons.Outlined.Storefront, null, Modifier.size(16.dp)) },
            label = { Text(if (repeated) "${menu.store} · ${menu.code}" else menu.store) })
        }
      }
    }
    if (categories.size > 1) item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { FilterChip(selected = category == null, onClick = { category = null }, label = { Text("Toda la carta") }) }
        items(categories) { name ->
          FilterChip(selected = category == name, onClick = { category = name.takeUnless { it == category } },
            label = { Text(name) })
        }
      }
    }
    if (suggestions.isEmpty() && others.isEmpty()) item {
      Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (all.isEmpty()) "Sin alternativas disponibles" else "No encontramos coincidencias",
          style = MaterialTheme.typography.titleMedium)
        if (all.isNotEmpty()) TextButton(onClick = { query = ""; store = null; category = null }) { Text("Ver toda la carta") }
      }
    }
    listOf(suggestions, others).forEachIndexed { index, group ->
      if (group.isNotEmpty()) {
        item {
          Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (index == 0) "Recomendados" else if (suggestions.isEmpty()) "Carta disponible" else "Más opciones",
              style = MaterialTheme.typography.titleMedium)
            if (index == 0) Caption("Misma categoría y precio similar (±40 %).")
          }
        }
        items(group, key = { it.id }) { option ->
          val saved = issue.alternatives.filter { it.id == option.id }
          val configurable = option.product.gruposOpciones.isNotEmpty()
          val selected = saved.isNotEmpty()
          val colors = LocalTapLinkColors.current
          Panel(
            border = if (selected) colors.successAccent else colors.subtleBorder,
            color = if (selected) colors.successContainer else MaterialTheme.colorScheme.surface,
          ) {
            Row(
              Modifier.fillMaxWidth().clickable {
                focus.clearFocus()
                if (configurable) configuring = option.id else update(issue.toggle(option))
              }.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(option.name, style = MaterialTheme.typography.titleSmall)
                Caption("${option.store} · ${option.code}")
                if (option.contents.isNotBlank()) Caption(option.contents)
                else if (!option.product.descripcion.isNullOrBlank()) Caption(option.product.descripcion)
                if (configurable) Caption(if (selected) "Guardados · ${saved.size} · Configurar otro" else "Elegir opciones",
                  color = colors.pickupAccent)
              }
              Text(formatPen(option.basePrice), style = MaterialTheme.typography.titleSmall)
              Icon(when {
                configurable -> Icons.Outlined.ChevronRight
                selected -> Icons.Outlined.CheckCircle
                else -> Icons.Outlined.AddCircleOutline
              }, if (selected) "Guardado" else "Agregar", tint = if (selected) colors.successAccent else colors.pickupAccent)
            }
          }
        }
      }
    }
    item {
      TextButton(onClick = withdraw, modifier = Modifier.fillMaxWidth()) { Text("Proponer retiro sin reemplazo") }
    }
  }
  if (all.isNotEmpty()) {
    ActionBar(if (count == 0) "Guardar opciones" else "Revisar opciones ($count)", enabled = count > 0,
      hint = "Guarda las alternativas que consultarás con el local.", onClick = done)
  }
  all.find { it.id == configuring }?.let { option ->
    ComboOptions(option, issue, onDismiss = { configuring = null }) {
      update(issue.toggle(it))
      configuring = null
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComboOptions(
  base: Replacement,
  issue: Shortage,
  onDismiss: () -> Unit,
  onSave: (Replacement) -> Unit,
) {
  var selections by remember { mutableStateOf<Map<Int, List<Int>>>(emptyMap()) }
  val configured = base.copy(selections = selections)
  val saved = configured in issue.alternatives
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxHeight(.88f)) {
      LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(18.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
          TitleBlock(base.name, "${base.store} · ${formatPen(base.basePrice)} por unidad")
          if (base.contents.isNotEmpty()) Caption(base.contents)
        }
        base.product.gruposOpciones.forEach { group ->
          val chosen = selections[group.id].orEmpty()
          val limit = minOf(group.maximoSelecciones, 30)
          item {
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            Text(group.nombre, style = MaterialTheme.typography.titleMedium)
            Caption(if (group.minimoSelecciones == limit) "Elige $limit" else "Elige de ${group.minimoSelecciones} a $limit")
          }
          items(group.opciones.filter { it.disponible && it.productoId != null }.distinctBy { it.productoId }) { item ->
            val id = requireNotNull(item.productoId)
            val checked = id in chosen
            val enabled = checked || chosen.size < limit || limit == 1
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled, Role.Checkbox) {
              val next = when {
                checked -> chosen - id
                limit == 1 -> listOf(id)
                else -> chosen + id
              }
              selections = if (next.isEmpty()) selections - group.id else selections + (group.id to next)
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
              Text("${formatQuantity(item.cantidad)}× ${item.nombre}", Modifier.weight(1f))
              if (item.adicionalCentimos > 0) Caption("+ ${formatPen(item.adicionalCentimos)}")
            }
          }
        }
      }
      ActionBar(if (saved) "Quitar opción" else "Guardar opción", enabled = configured.configuredFor(issue.line),
        hint = "${issue.quantity}× ${formatPen(configured.unitPrice)} · Estimado ${formatPen(configured.unitPrice * issue.quantity)}") {
        onSave(configured)
      }
    }
  }
}
