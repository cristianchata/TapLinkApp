package com.example

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.example.data.model.*
import com.example.ui.*
import com.example.ui.screens.ActiveTripContent
import com.example.ui.screens.SubstitutionScreen
import com.example.ui.theme.TapLinkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class SubstitutionScreenTest {
  @get:Rule val compose = createComposeRule()

  @Test fun additionalAndLaterOrderActionsDoNotMarkPickupReceived() {
    var selected: ChecklistOrder? = null
    compose.setContent {
      TapLinkTheme {
        ActiveTripContent(
          trips = TripsUiState(viajeActivo = pickupTrip),
          isOnline = true, onRefresh = {}, onToggleOrder = { error("Unexpected pickup") },
          onSubstitute = { selected = it }, onConfirmStep = { _, _ -> error("Unexpected confirmation") },
          onRetryPending = {}, onToggleShareLocation = { _, _, _ -> }, onDismissNotice = {},
        )
      }
    }
    compose.onNodeWithTag("substitute_order_101_1").performScrollTo().performClick()
    assertEquals(extraOrder, selected?.order)
    compose.onNodeWithTag("substitute_order_102_0").performScrollTo().assertIsEnabled().performClick()
    assertEquals(102, selected?.stepId)
    assertEquals(listOf("M-B"), selected?.order?.codigos)
    compose.onNodeWithTag("pickup_order_101_0").assertIsOff()
    compose.onNodeWithTag("pickup_order_101_1").assertIsOff()
  }

  @Test fun deferredChargeIsDisclosedBeforeApprovalAndNeverOffersAnImmediatePayment() {
    val line = LineaSustituibleDto("101-0", "M-A", 3, precioCentimos = 2000,
      nombreProducto = "Lomo saltado", cantidad = 3.0)
    val options = SustitucionOpcionesDto("v1", "Ana", "900000001", "https://wa.me/51900000001", lineas = listOf(line))
    val quote = CotizacionSustitucionDto("signed",
      ajustes = listOf(AjusteSustitucionDto(listOf("M-A"), -200, 290, 90, diferido = true)))
    var state by mutableStateOf(SubstitutionUiState(42, 101, "Centro", listOf(line.codigo), emptySet(),
      loading = false, options = options, quote = quote))
    compose.setContent {
      TapLinkTheme {
        SubstitutionScreen(state, onEdit = {}, onQuote = {},
          onConfirm = { state = state.copy(result = quote.copy(firma = null)) }, onRetry = {}, onClose = {})
      }
    }
    compose.onNodeWithText("Próxima compra").assertExists()
    compose.onNodeWithText("S/ 0.90").assertExists()
    compose.onNodeWithText("Enviar resumen").assertExists()
    compose.onNodeWithText("Registrar autorización").performClick()
    compose.onNodeWithText("Próxima compra · S/ 0.90").assertExists()
    compose.onNodeWithText("WhatsApp").performScrollTo().performClick()
    compose.onNodeWithText("el cobro en su próxima compra", substring = true).performScrollTo().performClick()
    compose.onNodeWithText("Confirmar cambios").performScrollTo().performClick()
    compose.onNodeWithText("Cambios confirmados").assertExists()
    compose.onNodeWithText("Avisar al cliente").assertExists()
    compose.onNodeWithText("Enviar enlace de pago").assertDoesNotExist()
    compose.onNodeWithText("Enlace no disponible", substring = true).assertDoesNotExist()
  }

  @Test fun partialReplacementRequiresAvailabilityAndApprovalOfTheQuotedAmount() {
    val line = LineaSustituibleDto("x", "M-52D6LP", 3, categoriaSlug = "platos", precioCentimos = 2000,
      destinos = listOf(101, 102), nombreProducto = "Lomo saltado", cantidad = 3.0, notas = "Sin cebolla")
    val product = ProductoSustitucionDto(6, "Arroz chaufa especial", categoriaSlug = "platos", precioCentimos = 2290,
      disponible = true, tieneVariantes = false, esCombo = false, categoria = "Platos de fondo")
    val options = SustitucionOpcionesDto("v1", "Ana", "900000001", "https://wa.me/51900000001",
      lineas = listOf(line.copy(clave = "p", codigo = "M-6JF5D3", nombreProducto = "Causa limeña", notas = null, cantidad = 1.0),
        line, line.copy(clave = "z", nombreProducto = "Chicha morada", cantidad = 1.0, notas = null, precioCentimos = 600)),
      cartas = listOf(
        CartaSustitucionDto(101, "El Rico Warique", "M-52D6LP", listOf(
          product.copy(id = 7, titulo = "Ají de gallina", precioCentimos = 1900),
          product.copy(id = 8, titulo = "Filete a la plancha", precioCentimos = 2500),
          product.copy(id = 9, titulo = "Papas fritas", precioCentimos = 800, categoria = "Extras", categoriaSlug = "extras"))),
        CartaSustitucionDto(102, "La Estación", "M-KP27NZ", listOf(product)),
      ))
    val quote = CotizacionSustitucionDto("signed",
      totales = listOf(TotalSustitucionDto("M-52D6LP", "El Rico Warique", 6600, 4600),
        TotalSustitucionDto("M-KP27NZ", "La Estación", 2000, 4290)),
      ajustes = listOf(AjusteSustitucionDto(listOf("M-52D6LP", "M-KP27NZ"), -200, 290, 90)))
    var state by mutableStateOf(SubstitutionUiState(42, 101, "El Rico Warique", listOf(line.codigo),
      setOf(line.codigo), loading = false, options = options))
    var approved: String? = null
    compose.setContent {
      TapLinkTheme {
        SubstitutionScreen(state,
          onEdit = { state = state.copy(draft = it, quote = null) },
          onQuote = { state = state.copy(quote = quote) },
          onConfirm = {
            approved = it
            val paid = quote.ajustes.single().copy(pagoUrl = "https://example.org/pago")
            state = state.copy(result = quote.copy(ajustes = listOf(paid)))
          },
          onRetry = {}, onClose = {})
      }
    }
    val action = compose.onNodeWithTag("substitution_action")
    compose.onNodeWithTag("shortage_x").performClick()
    compose.onNodeWithText("1 de 3 · Se mantienen 2").assertExists()
    compose.onNodeWithTag("agotado").performClick()
    compose.onNodeWithText("Buscar alternativas").performScrollTo().performClick()
    compose.onNodeWithText(product.titulo).performScrollTo().performClick()
    action.performClick()
    action.assertIsNotEnabled()
    compose.onNodeWithText("Por consultar").performScrollTo().performClick()
    action.performClick()
    action.assertIsNotEnabled()
    compose.onNodeWithText(product.titulo).performClick()
    action.performClick()
    compose.onNodeWithText(CourierFormatters.formatPen(90)).assertExists()
    action.performClick()
    val confirm = compose.onNodeWithText("Confirmar cambios")
    confirm.assertIsNotEnabled()
    compose.onNodeWithText("Llamada").performScrollTo().performClick()
    confirm.assertIsNotEnabled()
    compose.onNodeWithText("El cliente aprobó", substring = true).performScrollTo().performClick()
    confirm.assertIsEnabled().performClick()
    assertEquals("llamada", approved)
    assertEquals(1, state.draft.issues.single().change()["cantidad"])
    compose.onNodeWithText("Cambios confirmados").assertExists()
    compose.onNodeWithText("Enviar enlace de pago").assertExists()
  }
}
