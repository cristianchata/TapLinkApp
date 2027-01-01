package com.example

import com.example.data.model.*
import com.example.ui.*
import org.junit.Assert.*
import org.junit.Test

class SubstitutionDraftTest {
  private val line = LineaSustituibleDto("101-0", "M-A", 4, categoriaSlug = "cafe", precioCentimos = 1000,
    destinos = listOf(101), nombreProducto = "Café", cantidad = 3.0)
  private val drink = ProductoSustitucionDto(8, "Café frío", categoriaSlug = "cafe", precioCentimos = 1200,
    disponible = true, tieneVariantes = false, esCombo = false)
  private val menu = CartaSustitucionDto(101, "Cafetería", "M-A", listOf(drink))
  private val options = SustitucionOpcionesDto("version", "Ana", lineas = listOf(line), cartas = listOf(menu))
  private val session = SubstitutionUiState(42, 101, menu.nombre, listOf(line.codigo), setOf("M-X"),
    loading = false, options = options)

  @Test fun recommendationsRespectVariantPriceAvailabilityAndEligibleStores() {
    val variants = listOf(599, 600, 1400, 1401, 1000).mapIndexed { index, price ->
      VarianteSustitucionDto(index, "Porción", index != 4, price)
    }
    val menuWithVariants = menu.copy(productos = listOf(
      drink.copy(id = line.productoId), drink.copy(id = 7, disponible = false),
      drink.copy(tieneVariantes = true, variantes = variants),
    ))
    val catalog = options.copy(cartas = listOf(menu.copy(parada = 102), menuWithVariants)).catalog(line)
    assertEquals(listOf(599, 600, 1400, 1401), catalog.map { it.unitPrice })
    assertEquals(listOf(600, 1400), catalog.filter { it.recommended(line) }.map { it.unitPrice })
    assertTrue(catalog.first().searchKey.contains("cafe frio porcion"))
    assertEquals(1, catalog[1].payload("")["variante_producto_id"])
  }

  @Test fun comboRequiresValidOptionsAndIncludesTheSurchargePerUnit() {
    val extra = OpcionSustitucionDto(12, null, "Leche", true, 120)
    val group = GrupoOpcionesSustitucionDto(9, "Adicional", 1, 1, listOf(extra))
    val combo = Replacement(101, menu.nombre, menu.codigo, drink.copy(esCombo = true, gruposOpciones = listOf(group)))
    assertFalse(combo.configuredFor(line))
    assertFalse(combo.copy(selections = mapOf(9 to listOf(12, 12))).configuredFor(line))
    val configured = combo.copy(selections = mapOf(9 to listOf(12)))
    assertTrue(configured.configuredFor(line))
    assertEquals(1320, configured.unitPrice)
    assertEquals(mapOf("9" to listOf(12)), configured.payload("")["opciones"])
  }

  @Test fun onlyVerifiedOptionsAreOfferedAndChangingQuantityRequiresVerificationAgain() {
    val first = options.catalog(line).single()
    val second = first.copy(product = drink.copy(id = 11, titulo = "Té"))
    val issue = Shortage(line, ShortageReason.DELAY, 1).toggle(first).toggle(second).verify(first)
    val draft = SubstitutionDraft(listOf(issue))
    val message = session.copy(draft = draft).inquiryMessage()
    assertTrue(message.contains("Café frío"))
    assertFalse(message.contains("Té"))
    assertTrue(message.contains("Se mantienen 2"))
    assertFalse(issue.copy(choice = second).decided)
    assertTrue(issue.copy(choice = first).decided)
    val edited = issue.copy(choice = first).edit(ShortageReason.DELAY, 2, false)
    assertFalse(edited.ready)
    assertNull(edited.choice)
    assertFalse(edited.copy(quantity = 4).verify(first).ready)
  }

  @Test fun partialWithdrawalRequiresAnExplicitDecisionAndKeepsJsonNull() {
    val issue = Shortage(line, ShortageReason.SOLD_OUT, 1, withdrawalOnly = true)
    assertFalse(issue.decided)
    assertEquals(mapOf("clave" to "101-0", "motivo" to "agotado", "cantidad" to 1, "reemplazo" to null),
      issue.copy(withdraw = true).change())
  }

  @Test fun separateOrdersKeepTheirOwnBalancesAndOnlyConfirmedPaymentLinksAreShared() {
    val link = "https://example.org/pago"
    val result = CotizacionSustitucionDto(ajustes = listOf(
      AjusteSustitucionDto(listOf("M-A"), -200, 290, 90, link),
      AjusteSustitucionDto(listOf("M-X"), 200, -450, -250),
      AjusteSustitucionDto(listOf("M-B"), 100, -100, 0),
    ))
    assertFalse(session.copy(quote = result).summaryMessage().contains(link))
    val message = session.copy(result = result).summaryMessage()
    assertTrue(message.contains(CourierFormatters.formatPen(90)))
    assertTrue(message.contains(link))
    assertTrue(message.contains(CourierFormatters.formatPen(250)))
    assertTrue(message.contains("12 horas"))
    assertTrue(message.contains("Sin saldo pendiente"))
  }

  @Test fun deferredMessageUsesTheServerDecisionAndSharesOnlyImmediateLinks() {
    val deferred = AjusteSustitucionDto(listOf("M-A"), -200, 290, 90, diferido = true)
    val quote = CotizacionSustitucionDto(ajustes = listOf(deferred))
    val preview = session.copy(quote = quote).summaryMessage()
    assertTrue(preview.contains("Si confirmas"))
    assertTrue(preview.contains("S/ 0.90"))
    assertTrue(preview.contains("próxima compra"))
    assertFalse(preview.contains("antes de la entrega"))

    val result = quote.copy(ajustes = listOf(
      deferred.copy(pagoUrl = "https://example.org/anterior"),
      AjusteSustitucionDto(listOf("M-X"), 0, 200, 200, "https://example.org/vigente"),
    ))
    val message = session.copy(result = result).summaryMessage()
    assertTrue(message.contains("M-A · La diferencia de S/ 0.90 se sumará automáticamente a tu próxima compra"))
    assertTrue(message.contains("M-X · Saldo por pagar en línea antes de la entrega: S/ 2.00"))
    assertFalse(message.contains("Si confirmas"))
    assertFalse(message.contains("https://example.org/anterior"))
    assertTrue(message.contains("https://example.org/vigente"))
    assertFalse(message.contains("Mis pedidos"))
  }

  @Test fun anyPickupAtTheCurrentStoreCanBeEditedWithoutReceivingEarlierOrders() {
    val trips = TripsUiState(viajeActivo = pickupTrip)
    val checklist = requireNotNull(trips.checklist)
    val (main, additional, later) = checklist.orders
    val request = requireNotNull(trips.substitutionFor(later))
    assertEquals(102, request.paradaId)
    assertEquals(listOf("M-B"), request.focusCodes)
    assertTrue(request.additionalCodes.isEmpty())
    assertEquals(101, trips.substitutionFor(additional)?.paradaId)
    assertEquals(0, checklist.checkedCount)
    assertEquals(request, trips.copy(checklist = checklist.toggle(main).toggle(additional)).substitutionFor(later))
    val editing = trips.copy(substitution = request)
    assertEquals(request, editing.withTrip(pickupTrip).substitution)
    val changed = pickupTrip.copy(paradas = listOf(restaurant, secondOrder.copy(lineas = emptyList()), home, office))
    assertTrue(requireNotNull(editing.withTrip(changed).substitution).invalid)
    val anotherStore = pickupTrip.copy(paradas = listOf(restaurant, secondOrder.copy(nombre = "Otro local"), home, office))
    assertNull(trips.withTrip(anotherStore).substitutionFor(later))
    assertTrue(requireNotNull(editing.withTrip(anotherStore).substitution).invalid)
  }

  @Test fun stalePickupDiscardsTheDraftButAFinishedTripKeepsTheReceipt() {
    val trips = TripsUiState(viajeActivo = pickupTrip, substitution = session)
    assertEquals(session, trips.withTrip(pickupTrip).substitution)
    val expired = requireNotNull(trips.afterConfirmation(restaurant).substitution)
    assertTrue(expired.invalid)
    assertNull(expired.options)
    val done = session.copy(result = CotizacionSustitucionDto())
    assertEquals(done, trips.copy(substitution = done).withTrip(null).substitution)
  }
}
