package com.example.ui

import com.example.data.model.*
import com.example.data.model.CourierFormatters.formatPen
import com.example.data.model.CourierFormatters.formatQuantity
import java.text.Normalizer
import kotlin.math.abs

data class SubstitutionUiState(
  val viajeId: Int,
  val paradaId: Int,
  val store: String,
  val focusCodes: List<String>,
  val additionalCodes: Set<String>,
  val loading: Boolean = true,
  val saving: Boolean = false,
  val options: SustitucionOpcionesDto? = null,
  val draft: SubstitutionDraft = SubstitutionDraft(),
  val quote: CotizacionSustitucionDto? = null,
  val result: CotizacionSustitucionDto? = null,
  val error: String? = null,
  val invalid: Boolean = false,
) {
  fun invalidate(message: String) = copy(
    options = null, draft = SubstitutionDraft(), quote = null, result = null,
    loading = false, saving = false, invalid = true, error = message,
  )
}

enum class ShortageReason(val value: String, val label: String) {
  SOLD_OUT("agotado", "Se agotó"),
  DELAY("demora", "Demora"),
}

data class Replacement(
  val step: Int,
  val store: String,
  val code: String,
  val product: ProductoSustitucionDto,
  val variant: VarianteSustitucionDto? = null,
  val selections: Map<Int, List<Int>> = emptyMap(),
) {
  val name = listOfNotNull(product.titulo, variant?.nombre).joinToString(" · ")
  val category = product.categoria?.takeIf { it.isNotBlank() }
    ?: product.categoriaSlug.replace('-', ' ').replaceFirstChar { it.uppercase() }
  val basePrice = variant?.precioCentimos ?: product.precioCentimos
  val selected = product.gruposOpciones.flatMap { group ->
    group.opciones.filter { it.productoId in selections[group.id].orEmpty() }
  }
  val unitPrice = basePrice + selected.sumOf { it.adicionalCentimos }
  val contents = (product.componentes + selected).joinToString(", ") {
    if (it.cantidad == 1.0) it.nombre else "${formatQuantity(it.cantidad)}× ${it.nombre}"
  }
  val title = if (contents.isBlank()) name else "$name ($contents)"
  val searchKey = listOfNotNull(product.titulo, variant?.nombre, category).joinToString(" ").searchable()
  val id = "$step:${product.id}:${variant?.id}"

  fun sameProduct(line: LineaSustituibleDto) =
    product.id == line.productoId && variant?.id == line.varianteProductoId

  fun recommended(line: LineaSustituibleDto) = !line.categoriaSlug.isNullOrBlank() &&
    line.categoriaSlug == product.categoriaSlug &&
    abs(basePrice.toLong() - line.precioCentimos) * 100 <= line.precioCentimos * 40L

  fun configuredFor(line: LineaSustituibleDto) =
    (!sameProduct(line) || selections.isNotEmpty()) && selections.size <= 30 &&
      product.gruposOpciones.all { group ->
        val ids = selections[group.id].orEmpty()
        ids.size in group.minimoSelecciones..minOf(30, group.maximoSelecciones) &&
          ids.distinct().size == ids.size &&
          ids.all { id -> group.opciones.any { it.productoId == id && it.disponible } }
      }

  fun payload(notes: String): Map<String, Any> = buildMap {
    put("parada", step)
    put("producto_id", product.id)
    put("disponible", true)
    variant?.let { put("variante_producto_id", it.id) }
    if (selections.isNotEmpty()) put("opciones", selections.mapKeys { it.key.toString() })
    if (notes.isNotBlank()) put("notas", notes.trim())
  }
}

private val marks = Regex("\\p{M}+")
fun String.searchable() = Normalizer.normalize(lowercase().trim(), Normalizer.Form.NFD).replace(marks, "")

fun SustitucionOpcionesDto.catalog(line: LineaSustituibleDto): List<Replacement> =
  cartas.filter { it.parada in line.destinos }.flatMap { menu ->
    menu.productos.filter { it.disponible }.flatMap { product ->
      val variants = if (product.tieneVariantes) product.variantes.filter { it.disponible } else listOf(null)
      variants.map { Replacement(menu.parada, menu.nombre, menu.codigo, product, it) }
    }
  }.filter { !it.sameProduct(line) || it.product.esCombo && it.product.gruposOpciones.isNotEmpty() }

data class Shortage(
  val line: LineaSustituibleDto,
  val reason: ShortageReason,
  val quantity: Int,
  val alternatives: List<Replacement> = emptyList(),
  val verified: Set<Replacement> = emptySet(),
  val withdrawalOnly: Boolean = false,
  val choice: Replacement? = null,
  val withdraw: Boolean = false,
  val notes: String = "",
) {
  val remaining get() = formatQuantity(line.cantidad - quantity)
  val keptLabel get() = when (line.cantidad - quantity) {
    0.0 -> "Faltan todas las unidades"
    1.0 -> "Se mantiene 1"
    else -> "Se mantienen $remaining"
  }
  val ready get() = quantity in 1..line.cantidad.toInt() &&
    (withdrawalOnly || alternatives.any { it in verified })
  val decided get() = ready && (withdraw || choice != null && choice in verified &&
    choice in alternatives && choice.step in line.destinos && choice.configuredFor(line))
  val summary get() = "$quantity de ${formatQuantity(line.cantidad)} · ${reason.label}"
  val decision get() = choice?.let { "$quantity× ${it.title} · ${it.store}" } ?: "Retirar $quantity sin reemplazo"

  fun edit(reason: ShortageReason, quantity: Int, removal: Boolean) = copy(
    reason = reason, quantity = quantity, withdrawalOnly = removal,
    alternatives = if (removal) emptyList() else alternatives,
    verified = if (removal || this.quantity != quantity) emptySet() else verified,
    choice = null, withdraw = false, notes = "",
  )

  fun toggle(option: Replacement): Shortage {
    val updated = if (option in alternatives) alternatives - option else alternatives + option
    return copy(alternatives = updated, verified = verified - option, withdrawalOnly = false,
      choice = null, withdraw = false, notes = "")
  }

  fun verify(option: Replacement) = copy(
    verified = if (option in verified) verified - option else verified + option,
    choice = null, withdraw = false, notes = "",
  )

  fun change(): Map<String, Any?> {
    require(decided)
    return mapOf(
      "clave" to line.clave,
      "motivo" to reason.value,
      "cantidad" to quantity,
      "reemplazo" to if (withdraw) null else requireNotNull(choice).payload(notes),
    )
  }
}

data class SubstitutionDraft(
  val issues: List<Shortage> = emptyList(),
  val consulting: Boolean = false,
) {
  val ready get() = issues.size in 1..100 && issues.all { it.ready }
  val canQuote get() = consulting && ready && issues.all { it.decided }
  fun find(key: String) = issues.find { it.line.clave == key }
  fun without(key: String) = copy(issues = issues.filterNot { it.line.clave == key })
  fun update(issue: Shortage) = copy(issues = if (find(issue.line.clave) == null) issues + issue
    else issues.map { if (it.line.clave == issue.line.clave) issue else it })
}

fun SubstitutionUiState.inquiryMessage() = buildString {
  append("Hola ${options?.nombre}, soy tu repartidor de PideTeYa. En $store tenemos estos faltantes:")
  draft.issues.forEach { issue ->
    append("\n\n${issue.line.codigo} · ${issue.line.nombreProducto}\n${issue.summary}.")
    if (issue.quantity < issue.line.cantidad) append(" ${issue.keptLabel}.")
    issue.alternatives.filter { it in issue.verified }.forEach {
      append("\n• ${it.title} en ${it.store} a ${formatPen(it.unitPrice)} por unidad.")
    }
    append("\n• Retirar ${issue.quantity} sin reemplazo.")
  }
  append("\n\n¿Qué prefieres? Te confirmaré el importe antes de hacer los cambios.")
}

internal enum class SubstitutionBalance(val label: String) {
  DUE_NOW("Por pagar en línea"),
  DEFERRED("Próxima compra"),
  CREDIT("Saldo a favor"),
  SETTLED("Sin saldo pendiente"),
}

internal val AjusteSustitucionDto.balance: SubstitutionBalance
  get() = when {
    diferenciaCentimos < 0 -> SubstitutionBalance.CREDIT
    diferenciaCentimos == 0 -> SubstitutionBalance.SETTLED
    diferido -> SubstitutionBalance.DEFERRED
    else -> SubstitutionBalance.DUE_NOW
  }

fun SubstitutionUiState.summaryMessage(): String = buildString {
  val applied = result != null
  append(if (applied) "¡Listo! Se confirmaron los cambios en tu pedido." else "¿Me confirmas estos cambios y el importe final?")
  draft.issues.forEach {
    append("\n\n${it.line.codigo} · ${it.quantity}× ${it.line.nombreProducto} → ${it.decision}")
    if (it.notes.isNotBlank()) append("\n${it.notes.trim()}")
  }
  (result ?: quote)?.ajustes?.forEach {
    val amount = it.diferenciaCentimos
    append("\n\n${it.codigos.joinToString()} · ")
    when (it.balance) {
      SubstitutionBalance.DEFERRED -> {
        if (!applied) append("Si confirmas, la diferencia") else append("La diferencia")
        append(" de ${formatPen(amount)} se sumará automáticamente a tu próxima compra. No pagas este importe al recibir el pedido.")
      }
      SubstitutionBalance.DUE_NOW -> {
        append("Saldo por pagar en línea antes de la entrega: ${formatPen(amount)}.")
        if (applied) append(if (it.pagoUrl.isNullOrBlank()) " Revisa Mis pedidos." else "\n${it.pagoUrl}")
      }
      SubstitutionBalance.CREDIT -> append("${formatPen(-amount)} a favor. Gestionaremos el reembolso del saldo restante en un máximo de 12 horas. El abono depende de tu banco.")
      SubstitutionBalance.SETTLED -> append("Sin saldo pendiente.")
    }
  }
}
