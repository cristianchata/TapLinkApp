package com.example

import com.example.data.model.CourierFormatters
import com.example.data.model.OfertaDto
import com.example.data.model.PuntoOfertaDto
import com.example.data.model.RestaurantPickup
import com.example.data.model.ZonaDto
import com.example.data.model.restaurantPickups
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OfferSummaryTest {
  private val pickup = PuntoOfertaDto("recojo", "La Estación", "Av. Lima 1")
  private val offer = OfertaDto(
    id = 72, brutoCentimos = 1500, comisionDeliveryBp = 1000,
    comisionDeliveryCentimos = 150, gananciaCentimos = 1350,
    calculandoRuta = false, origen = "La Estación", direccion = "Av. Lima 1",
    latitud = "", longitud = "", estadoRecojo = "listo",
    paradasCount = 8, pasosCount = 6, recojos = 3,
    puntos = listOf(pickup, pickup.copy(direccion = "Av. Lima 2"),
      pickup.copy(nombre = " LA ESTACIÓN ", conAdicional = true),
      PuntoOfertaDto("entrega", conAdicional = true), PuntoOfertaDto("entrega"), PuntoOfertaDto("entrega")),
  )

  @Test fun separatesBranchesAndCountsOnlyPickupExtras() {
    assertEquals(listOf(RestaurantPickup("La Estación", 2, 1), RestaurantPickup("La Estación", 1, 0)),
      offer.restaurantPickups())
    assertEquals(3, offer.destinosCount)
  }

  @Test fun usesServerDestinationCountWithoutChangingAcceptanceOrRestaurantTotals() {
    val adapter = Moshi.Builder().build().adapter(OfertaDto::class.java)
    val json = adapter.toJson(offer).dropLast(1) + ""","destinos_count":1}"""
    val parsed = requireNotNull(adapter.fromJson(json))
    assertEquals(1, parsed.destinosCount)
    assertEquals(8, parsed.paradasCount)
    assertEquals(6, parsed.pasosCount)
    assertEquals(2, parsed.restaurantPickups().size)
  }

  @Test fun legacyOffersCountOnlyDeliveriesAndNeverDeduplicateApproximateZones() {
    val delivery = PuntoOfertaDto("entrega", zona = ZonaDto(-12.09, -76.77))
    val legacy = offer.copy(puntos = listOf(pickup, pickup, delivery, delivery))
    assertEquals(2, legacy.destinosCount)
    assertEquals(2, legacy.copy(destinosUnicos = 2).destinosCount)
    assertEquals(1, legacy.copy(destinosUnicos = 1).destinosCount)
    assertEquals(0, legacy.copy(puntos = listOf(pickup, pickup)).destinosCount)
    assertEquals(3, offer.copy(puntos = emptyList()).destinosCount)
  }

  @Test fun multipleExtrasStaySeparate() {
    val extra = pickup.copy(conAdicional = true)
    assertEquals(RestaurantPickup("La Estación", 2, 2),
      offer.copy(puntos = listOf(extra, extra)).restaurantPickups().single())
  }

  @Test fun missingPointsUseOrigin() {
    assertEquals("La Estación", offer.copy(puntos = emptyList()).restaurantPickups().single().name)
  }

  @Test fun referenceIsStableAcrossPriceChanges() {
    val code = CourierFormatters.tripCode(offer.id)
    assertEquals(code, CourierFormatters.tripCode(offer.copy(gananciaCentimos = 1300).id))
    assertNotEquals(offer.id.toString(), code)
    assertNotEquals(CourierFormatters.tripCode(offer.id + 1), code)
  }
}
