package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDecoration
import com.example.data.model.PasoDto
import com.example.data.model.ViajeActivoDto
import com.example.data.model.orderChecklist
import com.example.ui.TripsUiState
import com.example.ui.screens.ActiveTripContent
import com.example.ui.theme.TapLinkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class ActiveTripScreenTest {
  @get:Rule val compose = createComposeRule()

  private fun showTrip(trip: ViajeActivoDto): List<List<PasoDto>> {
    val confirmed = mutableListOf<List<PasoDto>>()
    compose.setContent {
      var checklist by remember { mutableStateOf(trip.orderChecklist()!!) }
      TapLinkTheme {
        ActiveTripContent(
          trips = TripsUiState(viajeActivo = trip, checklist = checklist),
          isOnline = true, onRefresh = {}, onToggleOrder = { checklist = checklist.toggle(it) },
          onConfirmStep = { _, steps -> confirmed.add(steps) }, onRetryPending = {},
          onToggleShareLocation = { _, _, _ -> }, onDismissNotice = {},
        )
      }
    }

    return confirmed
  }

  @Test fun pickupRequiresAllOrdersAndStrikesOnlyCheckedItems() {
    val confirmed = showTrip(pickupTrip)
    val button = compose.onNodeWithTag("confirm_step_button")
    val main = compose.onNodeWithTag("pickup_order_101_0")
    val extra = compose.onNodeWithTag("pickup_order_101_1")
    val second = compose.onNodeWithTag("pickup_order_102_0")
    compose.onNodeWithText("Junto a M-A", useUnmergedTree = true).assertExists()
    button.assertIsNotEnabled()
    main.assertIsOff().performScrollTo().performClick().assertIsOn()
    extra.assertIsOff()
    for (label in listOf("Combo", "Nota: Sin ají", "• 2x Extra: Papas", "   (Sin sal)")) {
      val layouts = mutableListOf<TextLayoutResult>()
      compose.onNodeWithText(label, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
      assertEquals(TextDecoration.LineThrough, layouts.single().layoutInput.style.textDecoration)
    }
    second.performScrollTo().performClick()
    button.assertIsNotEnabled()
    extra.performScrollTo().performClick()
    button.assertIsEnabled()
    extra.performClick()
    button.assertIsNotEnabled()
    extra.performClick()
    button.performScrollTo().performClick()
    assertEquals(listOf(listOf(restaurant, secondOrder)), confirmed)
  }

  @Test fun groupedDeliveryUnlocksAfterImmediatePaymentAndKeepsTheDeferredNotice() {
    val deferred = multiDelivery.copy(diferidoCentimos = 90, whatsappUrl = "https://wa.me/51900000001")
    val mixed = deferred.copy(saldoCentimos = 200, pagosSustitucion = listOf("https://example.org/pago"), puedeConfirmar = false)
    fun trip(step: PasoDto) = deliveryTrip.copy(paradas = deliveryTrip.paradas.dropLast(1) + step)
    var trips by mutableStateOf(TripsUiState(viajeActivo = trip(mixed)))
    val confirmed = mutableListOf<PasoDto>()
    compose.setContent {
      TapLinkTheme {
        ActiveTripContent(
          trips = trips, isOnline = true, onRefresh = { trips = trips.withTrip(trip(deferred)) },
          onToggleOrder = { trips = trips.copy(checklist = trips.checklist!!.toggle(it)) },
          onConfirmStep = { _, steps -> confirmed.addAll(steps) }, onRetryPending = {},
          onToggleShareLocation = { _, _, _ -> }, onDismissNotice = {},
        )
      }
    }
    compose.onNodeWithText("Pago pendiente · S/ 2.00").assertExists()
    compose.onNodeWithText("Próxima compra · S/ 0.90").assertExists()
    compose.onNodeWithText("Reenviar pago").assertExists()
    for (index in 0..2) {
      compose.onNodeWithTag("delivery_order_201_$index").performScrollTo().performClick()
    }
    val button = compose.onNodeWithTag("confirm_step_button")
    button.assertIsNotEnabled()
    compose.onNodeWithText("Verificar pago").performScrollTo().performClick()
    compose.onNodeWithText("Próxima compra · S/ 0.90").assertExists()
    compose.onNodeWithText("Pago pendiente", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Reenviar pago").assertDoesNotExist()
    compose.onNodeWithText("Verificar pago").assertDoesNotExist()
    button.assertIsEnabled().performScrollTo().performClick()
    assertEquals(listOf(deferred), confirmed)
  }

  @Test fun deliveryRequiresAllRestaurantsAndTheExtraBeforeOneConfirmation() {
    val confirmed = showTrip(deliveryTrip)
    val button = compose.onNodeWithTag("confirm_step_button")
    compose.onNodeWithText("Pedidos entregados · 0 de 3").assertExists()
    compose.onNodeWithText("Pizzería").assertExists()
    compose.onNodeWithText("La Estación").assertExists()
    compose.onNodeWithTag("step_call_button").assertExists()
    compose.onNodeWithTag("share_delivery_location_switch").assertExists()
    button.assertIsNotEnabled()
    val pizza = compose.onNodeWithTag("delivery_order_201_0")
    val combo = compose.onNodeWithTag("delivery_order_201_1")
    val water = compose.onNodeWithTag("delivery_order_201_2")
    pizza.assertIsOff().performScrollTo().performClick().assertIsOn()
    combo.performScrollTo().performClick()
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText("Combo", useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    assertEquals(TextDecoration.LineThrough, layouts.single().layoutInput.style.textDecoration)
    button.assertIsNotEnabled()
    water.assertIsOff().performScrollTo().performClick()
    button.assertIsEnabled()
    water.performClick()
    button.assertIsNotEnabled()
    water.performClick()
    button.performScrollTo().performClick()
    assertEquals(listOf(listOf(multiDelivery)), confirmed)
  }
}
