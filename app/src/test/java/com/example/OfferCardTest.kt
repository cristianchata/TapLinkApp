package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.data.model.OfertaDto
import com.example.data.model.PuntoOfertaDto
import com.example.data.model.ZonaDto
import com.example.ui.screens.OfferCard
import com.example.ui.theme.TapLinkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class OfferCardTest {
  @get:Rule val compose = createComposeRule()

  @Test fun footerDistinguishesUniqueDestinationsFromLegacyDeliverySteps() {
    val pickup = PuntoOfertaDto("recojo", "Centro", "Av. Lima 2")
    val delivery = PuntoOfertaDto("entrega", zona = ZonaDto(-12.09, -76.77))
    val offer = OfertaDto(
      id = 77, brutoCentimos = 1500, comisionDeliveryBp = 1000,
      comisionDeliveryCentimos = 150, gananciaCentimos = 1350,
      calculandoRuta = false, origen = "Centro", direccion = "Av. Lima 2",
      latitud = "", longitud = "", estadoRecojo = "listo",
      paradasCount = 4, pasosCount = 4, recojos = 2,
      puntos = listOf(pickup, pickup.copy(nombre = "Norte"), delivery, delivery),
    )
    compose.setContent {
      TapLinkTheme {
        Column {
          OfferCard(offer.copy(destinosUnicos = 1), null) {}
          OfferCard(offer.copy(id = 78), null) {}
        }
      }
    }
    compose.onNodeWithText("1 destino").assertExists()
    compose.onNodeWithText("2 entregas").assertExists()
    compose.onNodeWithText("2 destinos").assertDoesNotExist()
  }
}
