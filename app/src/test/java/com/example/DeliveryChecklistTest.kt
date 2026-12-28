package com.example

import com.example.data.model.PedidoDelPasoDto
import com.example.data.model.confirmationIds
import com.example.data.model.orderChecklist
import com.example.ui.TripsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val pickedUp = restaurant.copy(
  estado = "completada", incluidas = emptyList(), pedidos = restaurant.pedidos.map { it.copy(completado = true) },
)
private val otherRestaurant = secondOrder.copy(
  nombre = "Pizzería", direccion = "Calle 2", estado = "completada", incluidas = emptyList(),
)
internal val multiDelivery = home.copy(
  codigos = listOf("M-B", "M-A", "M-X"),
  pedidos = listOf(
    PedidoDelPasoDto(false, false, listOf("M-B", "M-A")),
    PedidoDelPasoDto(true, false, listOf("M-X")),
  ),
)
internal val deliveryTrip = pickupTrip.copy(paradas = listOf(pickedUp, otherRestaurant, multiDelivery))

class DeliveryChecklistTest {
  @Test fun deliveryUsesEachRestaurantsProductsAndOwnCompletionStatus() {
    val list = deliveryTrip.orderChecklist()!!
    assertFalse(list.isPickup)
    assertEquals(0, list.checkedCount)
    assertEquals(listOf("Pizzería", "La Estación"), list.byLocation.keys.map { it.name })
    assertEquals(listOf("Pizza", "Combo", "Agua"), list.orders.flatMap { it.order.lineas }.map { it.nombreProducto })
    assertEquals("M-A", list.orders.last().parentCode)
    val checked = list.orders.fold(list) { current, order ->
      assertFalse(current.canConfirm)
      current.toggle(order)
    }
    val state = TripsUiState(viajeActivo = deliveryTrip, checklist = checked)
    assertEquals(listOf(listOf(201, 204)), state.confirmableSteps().map { it.confirmationIds })
    assertFalse(checked.toggle(list.orders.last()).canConfirm)
  }

  @Test fun onlyConsecutiveDeliveriesToExactSameContactAndDestinationShareConfirmation() {
    val other = office.copy(direccion = home.direccion, incluidas = listOf(office.id))
    val stops = listOf(pickedUp, otherRestaurant, home, other)
    val trip = deliveryTrip.copy(paradas = stops)
    val list = trip.orderChecklist()!!
    assertEquals(listOf(home, other), list.steps)
    assertEquals(3, list.orders.size)
    val done = TripsUiState(viajeActivo = trip, checklist = list.copy(checked = list.orders.toSet()))
    assertEquals(listOf(home, other), done.confirmableSteps())
    assertEquals(listOf(other), done.afterConfirmation(home).confirmableSteps())
    for (separate in listOf(office, other.copy(nombre = "Luis"), other.copy(telefono = "900000002"),
      other.copy(latitud = "-12.11"), secondOrder)) {
      val split = trip.copy(paradas = stops.dropLast(1) + separate + other)
      assertEquals(listOf(home), split.orderChecklist()!!.steps)
    }
  }

  @Test fun checkedStateSurvivesRefreshButNotAddressChangesOrAnotherCustomer() {
    val list = deliveryTrip.orderChecklist()!!
    val state = TripsUiState(viajeActivo = deliveryTrip, checklist = list.toggle(list.orders.first()))
    assertEquals(1, state.withTrip(deliveryTrip).checklist!!.checkedCount)
    for (changed in listOf(multiDelivery.copy(direccion = "Casa 2"), multiDelivery.copy(telefono = "900000003"))) {
      val trip = deliveryTrip.copy(paradas = listOf(pickedUp, otherRestaurant, changed))
      assertEquals(0, state.withTrip(trip).checklist!!.checkedCount)
    }
  }

  @Test fun partiallyDeliveredPurchaseLocksMainOrdersAndRespectsServerPermission() {
    val partial = multiDelivery.copy(
      id = 204, incluidas = listOf(204),
      pedidos = listOf(multiDelivery.pedidos.first().copy(completado = true), multiDelivery.pedidos.last()),
    )
    val trip = deliveryTrip.copy(paradas = listOf(pickedUp, otherRestaurant, partial))
    val list = trip.orderChecklist()!!
    assertEquals(2, list.checkedCount)
    assertEquals(list, list.toggle(list.orders.first()))
    val state = TripsUiState(viajeActivo = trip, checklist = list.toggle(list.orders.last()))
    assertEquals(listOf(204), state.confirmableSteps().single().confirmationIds)
    val blocked = trip.copy(paradas = listOf(pickedUp, otherRestaurant, partial.copy(puedeConfirmar = false)))
    assertTrue(state.withTrip(blocked).confirmableSteps().isEmpty())
  }

  @Test fun ambiguousPickupCannotSupplyOtherRestaurantsProducts() {
    val duplicate = otherRestaurant.copy(codigos = listOf("M-A"))
    val trip = deliveryTrip.copy(paradas = listOf(pickedUp, duplicate, home))
    val list = trip.orderChecklist()!!
    assertTrue(list.orders.first().order.lineas.isEmpty())
    assertEquals(listOf("M-A"), list.orders.first().order.codigos)
    assertEquals(extraOrder.lineas, list.orders.last().order.lineas)
  }

  @Test fun sharedCodeAcrossCustomersDoesNotRevealProductsAtTheWrongStop() {
    val trip = deliveryTrip.copy(paradas = listOf(pickedUp, home, office.copy(codigos = listOf("M-A"))))
    val list = trip.orderChecklist()!!
    assertTrue(list.orders.first().order.lineas.isEmpty())
    assertEquals(extraOrder.lineas, list.orders.last().order.lineas)
  }

  @Test fun flatDeliveryWithSeveralCodesKeepsTheAdditionalNextToItsOrder() {
    val flat = multiDelivery.copy(pedidos = emptyList(), codigos = listOf("M-X", "M-B", "M-A"))
    val list = deliveryTrip.copy(paradas = listOf(pickedUp, otherRestaurant, flat)).orderChecklist()!!
    assertEquals(listOf("M-A", "M-X", "M-B"), list.orders.flatMap { it.order.codigos })
    assertTrue(list.orders[1].order.adicional)
    assertEquals("M-A", list.orders[1].parentCode)
  }
}
