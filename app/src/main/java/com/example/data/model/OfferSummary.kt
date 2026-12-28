package com.example.data.model

internal data class RestaurantPickup(val name: String, val orders: Int, val extras: Int)

// El panel ya agrupa cada adicional con su pedido base. Los puntos de entrega
// también pueden tener con_adicional y no deben contarse de nuevo.
internal fun OfertaDto.restaurantPickups(): List<RestaurantPickup> {
  val pickups = puntos.filter { it.isRecojo }.ifEmpty {
    listOf(PuntoOfertaDto("recojo", origen, direccion, latitud, longitud))
  }
  return pickups.groupBy {
    val name = it.nombre?.trim().orEmpty().ifBlank { origen.trim() }
    Triple(name.lowercase(), it.direccion?.trim()?.lowercase(), it.latDouble to it.lngDouble)
  }.values.map { group ->
    RestaurantPickup(
      name = group.first().nombre?.trim().orEmpty().ifBlank { origen },
      orders = group.size,
      extras = group.count { it.conAdicional == true },
    )
  }
}
