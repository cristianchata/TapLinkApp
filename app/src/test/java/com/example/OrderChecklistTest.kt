package com.example

import com.example.data.local.PendingConfirmationEntity
import com.example.data.model.ComponenteDto
import com.example.data.model.LineaDto
import com.example.data.model.PasoDto
import com.example.data.model.PedidoDelPasoDto
import com.example.data.model.ViajeActivoDto
import com.example.data.model.confirmationIds
import com.example.data.model.orderChecklist
import com.example.ui.TripsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal val mainOrder = PedidoDelPasoDto(
  false, false, listOf("M-A"),
  listOf(LineaDto("Combo", 1.0, "Sin ají", listOf(ComponenteDto("Papas", 2.0, "Extra", "Sin sal")))),
)
internal val extraOrder = PedidoDelPasoDto(true, false, listOf("M-X"), listOf(LineaDto("Agua", 1.0)))
internal val restaurant = PasoDto(
  id = 101, tipo = "recojo", orden = 1, estado = "pendiente", nombre = "La Estación",
  direccion = "Av. Lima 1", latitud = "-12.0", longitud = "-76.7",
  incluidas = listOf(101, 104), listo = false, puedeConfirmar = true,
  codigos = listOf("M-A", "M-X"), lineas = mainOrder.lineas + extraOrder.lineas,
  pedidos = listOf(mainOrder, extraOrder),
)
internal val secondOrder = restaurant.copy(
  id = 102, orden = 2, incluidas = listOf(102), codigos = listOf("M-B"),
  pedidos = emptyList(), lineas = listOf(LineaDto("Pizza", 2.0)),
)
internal val home = PasoDto(
  id = 201, tipo = "entrega", orden = 3, estado = "pendiente", nombre = "Ana",
  telefono = "900000001", direccion = "Casa 1", latitud = "-12.1", longitud = "-76.8",
  incluidas = listOf(201, 204), listo = true, puedeConfirmar = true, codigos = listOf("M-A", "M-X"),
)
internal val office = home.copy(id = 202, orden = 4, direccion = "Oficina 2", codigos = listOf("M-B"))
internal val pickupTrip = ViajeActivoDto(
  42, 700, 1000, 70, 630, calculandoRuta = false, estado = "en_curso",
  paradas = listOf(restaurant, secondOrder, home, office),
)

class OrderChecklistTest {
  @Test fun keepsOriginalAndExtraTogetherWithoutDuplicatingFlatLines() {
    val checklist = pickupTrip.orderChecklist()!!
    assertEquals(listOf("Casa 1", "Oficina 2"), checklist.byLocation.keys.map { it.address })
    assertEquals(listOf(mainOrder, extraOrder), checklist.byLocation.values.first().map { it.order })
    assertEquals(listOf("Combo", "Agua", "Pizza"), checklist.orders.flatMap { it.order.lineas }.map { it.nombreProducto })
    assertEquals(0, checklist.checkedCount)
  }

  @Test fun groupsByContactAndExactDestinationWithoutChangingApiSequence() {
    val third = secondOrder.copy(id = 103, codigos = listOf("M-C"))
    val another = home.copy(id = 203, codigos = third.codigos)
    val steps = listOf(restaurant.copy(pedidos = listOf(extraOrder, mainOrder)), secondOrder, third)
    val trip = pickupTrip.copy(paradas = steps + listOf(home, office.copy(direccion = home.direccion, telefono = "900000002"), another))
    val checklist = trip.orderChecklist()!!
    assertEquals(2, checklist.byLocation.size)
    assertEquals(listOf("M-A", "M-X", "M-C"), checklist.byLocation.values.first().flatMap { it.order.codigos })
    assertEquals(steps, checklist.steps)
  }

  @Test fun stopsAtAnotherBranchOrDeliveryAndNeverMergesUnknownDestinations() {
    for (other in listOf(secondOrder.copy(direccion = "Otro local"), secondOrder.copy(latitud = "-12.2"), home)) {
      val trip = pickupTrip.copy(paradas = listOf(restaurant, other, secondOrder))
      assertEquals(listOf(restaurant), trip.orderChecklist()!!.steps)
    }
    val ambiguous = pickupTrip.copy(paradas = listOf(restaurant, secondOrder, home, office.copy(codigos = home.codigos)))
    assertEquals(listOf(101, 102), ambiguous.orderChecklist()!!.byLocation.keys.map { it.unmatchedStepId })
  }

  @Test fun allOrdersRequiredEvenIfReadyAndServerCanBlockAnyStep() {
    var state = TripsUiState(viajeActivo = pickupTrip)
    val checklist = state.checklist!!
    checklist.orders.forEach {
      assertTrue(state.confirmableSteps().isEmpty())
      state = state.copy(checklist = state.checklist!!.toggle(it))
    }
    assertEquals(listOf(listOf(101, 104), listOf(102)), state.confirmableSteps().map { it.confirmationIds })
    assertFalse(state.checklist.toggle(checklist.orders[1]).canConfirm)
    val blocked = pickupTrip.copy(paradas = listOf(restaurant, secondOrder.copy(puedeConfirmar = false), home, office))
    assertTrue(state.withTrip(blocked).confirmableSteps().isEmpty())
    assertTrue(state.copy(confirmingParadaId = 101).confirmableSteps().isEmpty())
    val pending = PendingConfirmationEntity("1:42:101", 1, 42, 101, "101,104", 0)
    assertTrue(state.copy(pendingConfirmations = listOf(pending)).confirmableSteps().isEmpty())
  }

  @Test fun completedOrderIsLockedAndOnlyPendingIdsAreConfirmed() {
    val partial = restaurant.copy(id = 104, incluidas = listOf(104), pedidos = listOf(mainOrder.copy(completado = true), extraOrder))
    val checklist = pickupTrip.copy(paradas = listOf(partial, home)).orderChecklist()!!
    assertEquals(1, checklist.checkedCount)
    assertEquals(checklist, checklist.toggle(checklist.orders.first()))
    val done = checklist.toggle(checklist.orders.last())
    assertTrue(done.canConfirm)
    assertEquals(listOf(104), done.steps.single().confirmationIds)
  }

  @Test fun refreshPreservesOnlyUnchangedOrdersInThisTrip() {
    val checklist = pickupTrip.orderChecklist()!!
    val state = TripsUiState(viajeActivo = pickupTrip, checklist = checklist.copy(checked = checklist.orders.toSet()))
    assertEquals(3, state.withTrip(pickupTrip.copy(gananciaCentimos = 900)).checklist!!.checkedCount)
    assertEquals(0, state.withTrip(pickupTrip.copy(id = 43)).checklist!!.checkedCount)
    val changed = pickupTrip.copy(paradas = listOf(restaurant, secondOrder.copy(lineas = emptyList()), home, office))
    assertEquals(2, state.withTrip(changed).checklist!!.checkedCount)
    val partial = state.afterConfirmation(restaurant)
    assertEquals(listOf(secondOrder), partial.confirmableSteps())
    val delivery = state.withTrip(pickupTrip.copy(paradas = listOf(home, office)))
    assertEquals(0, delivery.checklist!!.checkedCount)
    assertTrue(delivery.confirmableSteps().isEmpty())
  }

  @Test fun arrivingExtraRequiresAnotherCheckWithoutLosingTheMainOrder() {
    val original = restaurant.copy(
      incluidas = listOf(101), codigos = mainOrder.codigos, lineas = mainOrder.lineas, pedidos = emptyList(),
    )
    val trip = pickupTrip.copy(paradas = listOf(original, home.copy(codigos = original.codigos)))
    val checklist = trip.orderChecklist()!!
    val checked = TripsUiState(viajeActivo = trip, checklist = checklist.toggle(checklist.orders.single()))
    assertEquals(listOf(original), checked.confirmableSteps())
    val updated = checked.withTrip(trip.copy(paradas = listOf(restaurant, home)))
    assertEquals(1, updated.checklist!!.checkedCount)
    assertTrue(updated.confirmableSteps().isEmpty())
  }

  @Test fun interruptedPickupDoesNotResendAcceptedSteps() {
    val checklist = pickupTrip.orderChecklist()!!
    val checked = TripsUiState(viajeActivo = pickupTrip, checklist = checklist.copy(checked = checklist.orders.toSet()))
    val pending = PendingConfirmationEntity("1:42:102", 1, 42, 102, "102", 0)
    val interrupted = checked.afterConfirmation(restaurant).copy(pendingConfirmations = listOf(pending))
    assertEquals(secondOrder, interrupted.viajeActivo!!.nextPendingStep)
    assertTrue(interrupted.confirmableSteps().isEmpty())
    assertEquals(listOf(102), pending.incluidasList())
    val delivery = interrupted.afterConfirmation(secondOrder)
    assertEquals(listOf(home), delivery.checklist!!.steps)
    assertTrue(delivery.confirmableSteps().isEmpty())
  }
}
