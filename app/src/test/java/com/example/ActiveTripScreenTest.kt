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
import com.example.data.model.pickupChecklist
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

  @Test fun pickupRequiresAllOrdersAndStrikesOnlyCheckedItems() {
    val confirmed = mutableListOf<List<PasoDto>>()
    compose.setContent {
      var pickup by remember { mutableStateOf(pickupTrip.pickupChecklist()!!) }
      TapLinkTheme {
        ActiveTripContent(
          trips = TripsUiState(viajeActivo = pickupTrip, pickup = pickup),
          isOnline = true, onRefresh = {}, onTogglePickup = { pickup = pickup.toggle(it) },
          onConfirmStep = { _, steps -> confirmed.add(steps) }, onRetryPending = {},
          onToggleShareLocation = { _, _, _ -> }, onDismissNotice = {},
        )
      }
    }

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
}
