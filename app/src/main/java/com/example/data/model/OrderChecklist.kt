package com.example.data.model

data class OrderLocation(
  val name: String,
  val address: String,
  val phone: String?,
  val latitude: String,
  val longitude: String,
  val unmatchedStepId: Int? = null,
)

data class ChecklistOrder(
  val stepId: Int,
  val index: Int,
  val location: OrderLocation,
  val order: PedidoDelPasoDto,
  val parentCode: String? = null,
)

data class OrderChecklist(
  val steps: List<PasoDto>,
  val orders: List<ChecklistOrder>,
  val checked: Set<ChecklistOrder> = emptySet(),
) {
  val isPickup = steps.first().isRecojo
  val byLocation = orders.groupBy { it.location }
  fun isChecked(item: ChecklistOrder) = item.order.completado || item in checked
  val checkedCount = orders.count(::isChecked)
  val canConfirm = orders.isNotEmpty() && checkedCount == orders.size && steps.all { it.puedeConfirmar }

  fun toggle(item: ChecklistOrder): OrderChecklist {
    if (item !in orders || item.order.completado) return this
    return copy(checked = if (item in checked) checked - item else checked + item)
  }
}

private fun PasoDto.location() = OrderLocation(nombre, direccion, telefono, latitud, longitud)

private fun PasoDto.orderCodes() = (codigos + pedidos.flatMap { it.codigos }).filter { it.isNotBlank() }.distinct()

private fun PasoDto.orderDetails() = pedidos.ifEmpty {
  listOf(PedidoDelPasoDto(false, false, codigos, lineas))
}

private fun unknownLocation(stepId: Int) = OrderLocation("", "", null, "", "", unmatchedStepId = stepId)

private fun ViajeActivoDto.pickupOrders(steps: List<PasoDto>): List<ChecklistOrder> {
  val deliveries = paradas.filter { it.isEntrega }.flatMap { delivery ->
    delivery.orderCodes().map { it to delivery }
  }.groupBy({ it.first }, { it.second })

  return steps.flatMap { step ->
    val delivery = step.orderCodes().flatMap { deliveries[it].orEmpty() }.distinctBy { it.id }.singleOrNull()
    val destination = delivery?.location() ?: unknownLocation(step.id)
    val items = step.orderDetails()
    val mainCode = items.firstOrNull { !it.adicional }?.codigos?.firstOrNull()
    items.mapIndexed { index, item ->
      ChecklistOrder(step.id, index, destination, item, mainCode.takeIf { item.adicional })
    }.sortedBy { it.order.adicional }
  }
}

private data class PickupDetail(val restaurant: OrderLocation, val order: PedidoDelPasoDto, val parentCode: String?)

// La entrega de una compra puede incluir códigos de varios restaurantes. Los
// productos vienen del recojo, pero el estado de entrega siempre es independiente.
private fun ViajeActivoDto.deliveryOrders(steps: List<PasoDto>): List<ChecklistOrder> {
  val deliveryCount = paradas.filter { it.isEntrega }.flatMap { it.orderCodes() }.groupingBy { it }.eachCount()
  val pickups = paradas.filter { it.isRecojo }.flatMap { pickup ->
    val items = pickup.orderDetails()
    val main = items.firstOrNull { !it.adicional }?.codigos?.singleOrNull()
    items.mapNotNull { item ->
      val code = item.codigos.singleOrNull()?.takeIf { deliveryCount[it] == 1 } ?: return@mapNotNull null
      code to PickupDetail(pickup.location(), item, main.takeIf { item.adicional })
    }
  }.groupBy({ it.first }, { it.second })

  return steps.flatMap { step ->
    val items = step.orderDetails()
    val main = step.pedidos.singleOrNull { !it.adicional }?.codigos?.singleOrNull()
    val codes = step.orderCodes()
    val rows = items.flatMap { item ->
      // Si ya vienen líneas sin desglose por código, mostrarlas una sola vez.
      if (item.lineas.isNotEmpty() || item.codigos.isEmpty()) listOf(item)
      else item.codigos.distinct().map { item.copy(codigos = listOf(it)) }
    }.mapIndexed { index, item ->
      val source = pickups[item.codigos.singleOrNull()]?.singleOrNull()
      val extra = item.adicional || source?.order?.adicional == true
      val order = item.copy(
        adicional = extra,
        lineas = item.lineas.ifEmpty { source?.order?.lineas.orEmpty() },
      )
      val parent = if (extra) source?.parentCode?.takeIf { it in codes } ?: main else null
      val restaurant = source?.restaurant ?: pickups[parent]?.singleOrNull()?.restaurant
      ChecklistOrder(step.id, index, restaurant ?: unknownLocation(step.id), order, parent)
    }
    // Conservar el vínculo aunque la entrega enumere los códigos en otro orden.
    rows.groupBy { it.parentCode ?: it.order.codigos.firstOrNull() }
      .values.flatMap { group -> group.sortedBy { it.order.adicional } }
  }
}

// La agrupación visual no modifica el orden de los pasos ni sus IDs.
fun ViajeActivoDto.orderChecklist(previous: OrderChecklist? = null): OrderChecklist? {
  val first = nextPendingStep ?: return null
  val location = first.location()
  val steps = paradas.filter { it.isPendiente }.takeWhile { it.tipo == first.tipo && it.location() == location }
  val orders = if (first.isRecojo) pickupOrders(steps) else deliveryOrders(steps)
  val checked = previous?.takeIf { it.isPickup == first.isRecojo && it.steps.first().location() == location }
    ?.checked.orEmpty().intersect(orders.toSet())
  return OrderChecklist(steps, orders, checked)
}

val PasoDto.confirmationIds: List<Int> get() = incluidas.ifEmpty { listOf(id) }
