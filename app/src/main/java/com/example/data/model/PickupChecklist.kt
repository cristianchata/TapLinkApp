package com.example.data.model

data class PickupDestination(
  val name: String,
  val address: String,
  val phone: String?,
  val latitude: String,
  val longitude: String,
  // Sin un vínculo inequívoco, mantener el pedido y su adicional en un bloque propio.
  val unmatchedStepId: Int? = null,
)

data class PickupOrder(
  val stepId: Int,
  val index: Int,
  val destination: PickupDestination,
  val order: PedidoDelPasoDto,
)

data class PickupChecklist(
  val steps: List<PasoDto>,
  val orders: List<PickupOrder>,
  val received: Set<PickupOrder> = emptySet(),
) {
  val byDestination = orders.groupBy { it.destination }
  fun isReceived(item: PickupOrder) = item.order.completado || item in received
  val receivedCount = orders.count(::isReceived)
  val canConfirm = orders.isNotEmpty() && receivedCount == orders.size && steps.all { it.puedeConfirmar }

  fun toggle(item: PickupOrder): PickupChecklist {
    if (item !in orders || item.order.completado) return this
    return copy(received = if (item in received) received - item else received + item)
  }
}

private fun PasoDto.sameRestaurant(other: PasoDto) =
  nombre == other.nombre && direccion == other.direccion &&
    latitud == other.latitud && longitud == other.longitud

private fun PasoDto.orderCodes() = (codigos + pedidos.flatMap { it.codigos }).filter { it.isNotBlank() }

// El servidor solo permite avanzar en el orden del recorrido. La agrupación visual
// por cliente nunca cambia la secuencia de pasos ni sus listas de IDs.
fun ViajeActivoDto.pickupChecklist(received: Set<PickupOrder> = emptySet()): PickupChecklist? {
  val first = nextPendingStep?.takeIf { it.isRecojo } ?: return null
  val steps = paradas.filter { it.isPendiente }.takeWhile { it.isRecojo && it.sameRestaurant(first) }
  val deliveries = paradas.filter { it.isEntrega }.flatMap { delivery ->
    delivery.orderCodes().distinct().map { it to delivery }
  }.groupBy({ it.first }, { it.second })

  val orders = steps.flatMap { step ->
    val delivery = step.orderCodes().flatMap { deliveries[it].orEmpty() }.distinctBy { it.id }.singleOrNull()
    val destination = if (delivery != null) {
      PickupDestination(delivery.nombre, delivery.direccion, delivery.telefono, delivery.latitud, delivery.longitud)
    } else {
      PickupDestination("", "", null, "", "", unmatchedStepId = step.id)
    }
    val items = step.pedidos.ifEmpty {
      listOf(PedidoDelPasoDto(false, false, step.codigos, step.lineas))
    }
    items.mapIndexed { index, item -> PickupOrder(step.id, index, destination, item) }
      .sortedBy { it.order.adicional }
  }
  return PickupChecklist(steps, orders, received.intersect(orders.toSet()))
}

val PasoDto.confirmationIds: List<Int> get() = incluidas.ifEmpty { listOf(id) }
