package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.SubstitutionUiState
import com.example.util.ExternalIntents
import java.text.NumberFormat
import java.util.Locale

@Composable
fun SubstitutionDialog(state: SubstitutionUiState, onQuote: (List<Map<String, Any?>>) -> Unit, onConfirm: (String) -> Unit, onClose: () -> Unit) {
  val context = LocalContext.current
  val options = state.options
  var line by remember(state.paradaId) { mutableStateOf<LineaSustituibleDto?>(null) }
  var chosen by remember(state.paradaId) { mutableStateOf<Pair<CartaSustitucionDto, ProductoSustitucionDto>?>(null) }
  var quantity by remember { mutableIntStateOf(1) }
  var reason by remember { mutableStateOf("agotado") }
  var available by remember { mutableStateOf(false) }
  var retirar by remember { mutableStateOf(false) }
  var variantId by remember { mutableStateOf<Int?>(null) }
  var selectedOptions by remember { mutableStateOf<Map<String, List<Int>>>(emptyMap()) }
  val pendingChanges = remember(state.paradaId) { mutableStateMapOf<String, Map<String, Any?>>() }
  val pendingSummaries = remember(state.paradaId) { mutableStateMapOf<String, String>() }
  var notes by remember { mutableStateOf("") }
  var query by remember { mutableStateOf("") }
  var category by remember { mutableStateOf<String?>(null) }
  var channel by remember { mutableStateOf<String?>(null) }
  var consent by remember { mutableStateOf(false) }
  val money = remember { NumberFormat.getCurrencyInstance(Locale("es", "PE")) }
  AlertDialog(onDismissRequest = onClose, title = { Text("Sustituir productos") }, text = {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 560.dp)) {
      when {
        state.loading -> CircularProgressIndicator()
        state.success != null -> {
          Text(state.success)
          state.quote?.ajustes.orEmpty().filter { it.pagoUrl != null }.forEach { adjustment ->
            Button(
              onClick = {
                val amount = money.format(adjustment.diferenciaCentimos / 100.0)
                val base = options?.whatsappUrl
                if (base != null) {
                  val message = "Hola " + (options?.nombre ?: ""); ExternalIntents.openWhatsApp(
                    context,
                    Uri.parse(base).buildUpon().appendQueryParameter("text", message + ", confirma el pago de " + amount + " en este enlace: " + adjustment.pagoUrl).build().toString(),
                  )
                }
              },
              enabled = options?.whatsappUrl != null,
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Compartir pago de " + money.format(adjustment.diferenciaCentimos / 100.0)) }
          }
          state.quote?.ajustes.orEmpty().filter { it.diferenciaCentimos < 0 }.forEach {
            Text("Reembolso de " + money.format(-it.diferenciaCentimos / 100.0) + " en un máximo de 12 horas.")
          }
        }
        options == null -> Text(state.error ?: "No se pudieron cargar las sustituciones.")
        state.quote != null -> {
          Text("Revisa la cotización con el cliente.")
          state.quote.totales.forEach { Text(it.local + " · " + it.codigo + "\n" + money.format(it.antesCentimos / 100.0) + " → " + money.format(it.despuesCentimos / 100.0)) }
          state.quote.ajustes.forEach {
            val value = it.diferenciaCentimos
            Text(it.codigos.joinToString() + " · " + when { value > 0 -> "Debe pagar " + money.format(value / 100.0) + " en línea"; value < 0 -> "Reembolso en máximo 12 horas: " + money.format(-value / 100.0); else -> "Sin diferencia pendiente" })
          }
          Row {
            if (!options.whatsappUrl.isNullOrBlank()) FilterChip(channel == "whatsapp", { channel = "whatsapp" }, label = { Text("WhatsApp") })
            if (!options.telefono.isNullOrBlank()) FilterChip(channel == "llamada", { channel = "llamada" }, label = { Text("Llamada") })
          }
          Button(onClick = {
            if (channel == "llamada") options.telefono?.let { ExternalIntents.openDialer(context, it) }
            else options.whatsappUrl?.let { base ->
              val message = "Hola " + options.nombre + ", soy tu repartidor de PideTeYa. Revisamos estos productos: " +
                pendingSummaries.values.joinToString("; ") + ". Diferencias por pedido: " +
                state.quote!!.ajustes.joinToString { a -> a.codigos.joinToString() + " " + money.format(a.diferenciaCentimos / 100.0) } +
                ". ¿Me confirmas si estás de acuerdo?"
              ExternalIntents.openWhatsApp(context, Uri.parse(base).buildUpon().appendQueryParameter("text", message).build().toString())
            }
          }, enabled = (channel == "llamada" && !options.telefono.isNullOrBlank()) ||
            (channel == "whatsapp" && !options.whatsappUrl.isNullOrBlank()), modifier = Modifier.fillMaxWidth()) {
            Text(if (channel == "llamada") "Llamar al cliente" else "Enviar consulta por WhatsApp")
          }
          Row { Checkbox(consent, { consent = it }); Text("El cliente aprobó el cambio y los importes") }
        }
        line == null -> {
          Text("Selecciona los faltantes y prepara todos los cambios antes de consultar al cliente.")
          pendingSummaries.values.forEach { Text("✓  " + it, color = MaterialTheme.colorScheme.primary) }
          LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(options.lineas) { item ->
              OutlinedButton(onClick = {
                line = item; chosen = null; quantity = 1; available = false; retirar = false
                pendingChanges[item.clave]?.let { existing ->
                  quantity = existing["cantidad"] as? Int ?: 1
                  reason = existing["motivo"] as? String ?: "agotado"
                }
              }, modifier = Modifier.fillMaxWidth()) {
                Text(item.codigo + " · " + item.nombreProducto + " · " + item.cantidad + " unidades" +
                  if (pendingChanges.containsKey(item.clave)) " · Cambio listo" else "")
              }
            }
          }
        }
        else -> {
          Text(line!!.codigo + " · " + line!!.nombreProducto + " · " + line!!.cantidad + " unidades")
          Row { FilterChip(reason == "agotado", { reason = "agotado" }, label = { Text("Se agotó") }); FilterChip(reason == "demora", { reason = "demora" }, label = { Text("Demora") }) }
          Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TextButton(onClick = { if (quantity > 1) quantity-- }) { Text("−") }; Text(quantity.toString()); TextButton(onClick = { if (quantity < line!!.cantidad.toInt()) quantity++ }) { Text("+") }
            TextButton(onClick = { chosen = null; available = true; retirar = true }) { Text("Retirar unidades sin reemplazo") }
          }
          OutlinedTextField(query, { query = it }, label = { Text("Buscar en la carta") }, modifier = Modifier.fillMaxWidth())
          val categories = options.cartas.flatMap { it.productos }.map { it.categoriaSlug }.distinct()
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { FilterChip(category == null, { category = null }, label = { Text("Todas") }) }
            items(categories) { item -> FilterChip(category == item, { category = item }, label = { Text(item) }) }
          }
          val candidates = options.cartas.flatMap { carta ->
            carta.productos.filter { product ->
              line!!.destinos.contains(carta.parada) && product.disponible &&
                (query.isBlank() || product.titulo.contains(query, true)) &&
                (category == null || product.categoriaSlug == category)
            }.map { product -> carta to product }
          }.sortedByDescending { (_, product) ->
            val price = product.variantes.firstOrNull { it.disponible }?.precioCentimos ?: product.precioCentimos
            product.categoriaSlug == line!!.categoriaSlug && line!!.precioCentimos > 0 &&
              kotlin.math.abs(price - line!!.precioCentimos) * 100 <= line!!.precioCentimos * 40
          }.take(30)
          LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(candidates) { entry ->
              val carta = entry.first
              val product = entry.second
              val price = product.variantes.firstOrNull { it.disponible }?.precioCentimos ?: product.precioCentimos
              val recommended = product.categoriaSlug == line!!.categoriaSlug && line!!.precioCentimos > 0 && kotlin.math.abs(price - line!!.precioCentimos) * 100 <= line!!.precioCentimos * 40
              OutlinedButton(onClick = { chosen = carta to product; available = false; retirar = false; variantId = null; selectedOptions = emptyMap() }, modifier = Modifier.fillMaxWidth()) { Text(carta.nombre + " · " + product.titulo + " · " + money.format(price / 100.0) + if (recommended) " · Recomendado" else "") }
            }
          }
          chosen?.let { (carta, product) ->
            if (product.tieneVariantes) {
              Text("Variante")
              product.variantes.filter { it.disponible }.forEach { variant ->
                FilterChip(variantId == variant.id, { variantId = variant.id }, label = { Text(variant.nombre + " · " + money.format(variant.precioCentimos / 100.0)) })
              }
            }
            product.gruposOpciones.forEach { group ->
              Text(group.nombre + " · mínimo " + group.minimoSelecciones + ", máximo " + group.maximoSelecciones)
              group.opciones.filter { it.disponible && it.productoId != null }.forEach { option ->
                val key = group.id.toString()
                val picked = option.productoId in selectedOptions[key].orEmpty()
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                  Checkbox(picked, {
                    val values = selectedOptions[key].orEmpty()
                    val updated = if (picked) values - option.productoId!! else if (values.size < group.maximoSelecciones) values + option.productoId!! else values
                    selectedOptions = selectedOptions + (key to updated)
                  })
                  Text(option.nombre)
                }
              }
            }
            Text("Confirma verbalmente en el local que hay existencias para la cantidad completa.")
            FilterChip(available, { available = !available }, label = { Text(if (available) "Disponibilidad confirmada" else "Marcar disponible") })
            OutlinedTextField(notes, { notes = it.take(255) }, label = { Text("Indicaciones al local") }, modifier = Modifier.fillMaxWidth())
          }
        }
      }
      state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
  }, confirmButton = {
    when {
      state.quote != null -> Button(onClick = { onConfirm(channel ?: "llamada") }, enabled = consent && channel != null && !state.saving) { Text("Confirmar sustitución") }
      state.success != null -> TextButton(onClick = onClose) { Text("Cerrar") }
      options != null && line != null -> Button(onClick = {
        val selection = chosen
        val replacement: Map<String, Any?>? = selection?.takeUnless { retirar }?.let { (carta, product) ->
          mapOf(
            "parada" to carta.parada, "producto_id" to product.id,
            "variante_producto_id" to if (product.tieneVariantes) variantId else null,
            "disponible" to available, "notas" to notes.takeIf { it.isNotBlank() },
            "opciones" to selectedOptions.filterValues { it.isNotEmpty() },
          )
        }
        val currentLine = line!!
        pendingChanges[currentLine.clave] = mapOf("clave" to currentLine.clave, "cantidad" to quantity, "motivo" to reason, "reemplazo" to replacement)
        pendingSummaries[currentLine.clave] = quantity.toString() + " de " + currentLine.nombreProducto + " → " +
          (selection?.second?.titulo ?: "retirar") + " (" + reason + ")"
        line = null
        chosen = null
        available = false
        retirar = false
      }, enabled = !state.saving && (retirar || (chosen != null && available && (!chosen!!.second.tieneVariantes || variantId != null) && chosen!!.second.gruposOpciones.all { group ->
        selectedOptions[group.id.toString()].orEmpty().size >= group.minimoSelecciones &&
          selectedOptions[group.id.toString()].orEmpty().size <= group.maximoSelecciones
      }))) { Text("Agregar a la cotización") }
      options != null && line == null && pendingChanges.isNotEmpty() -> Button(
        onClick = { onQuote(pendingChanges.values.toList()) },
        enabled = !state.saving,
        modifier = Modifier.fillMaxWidth(),
      ) { Text(if (state.saving) "Cotizando…" else "Cotizar " + pendingChanges.size + " cambio(s)") }
    }
  }, dismissButton = {
    TextButton(onClick = { if (state.quote == null && line != null) { line = null; chosen = null } else onClose() }) {
      Text(if (line != null && state.quote == null) "Volver a pedidos" else "Cerrar")
    }
  })
}
