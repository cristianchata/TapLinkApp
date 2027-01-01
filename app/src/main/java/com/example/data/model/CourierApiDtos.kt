package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.text.NumberFormat
import java.util.Locale

// ---- Sesión y dispositivo ----

@JsonClass(generateAdapter = true)
data class IniciarSesionRequest(
  val email: String,
  val password: String,
  @Json(name = "fcm_token") val fcmToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class RepartidorDto(
  val id: Long,
  val name: String,
  val conectado: Boolean,
)

@JsonClass(generateAdapter = true)
data class SesionLoginResponse(
  val token: String,
  @Json(name = "token_type") val tokenType: String,
  @Json(name = "expira_en") val expiraEn: String,
  val repartidor: RepartidorDto,
  @Json(name = "fcm_registrado") val fcmRegistrado: Boolean,
)

@JsonClass(generateAdapter = true)
data class SesionResponse(
  @Json(name = "expira_en") val expiraEn: String,
  val repartidor: RepartidorDto,
  @Json(name = "fcm_registrado") val fcmRegistrado: Boolean,
)

@JsonClass(generateAdapter = true)
data class DispositivoResponse(
  @Json(name = "fcm_registrado") val fcmRegistrado: Boolean,
)

@JsonClass(generateAdapter = true)
data class ConexionDto(
  val conectado: Boolean,
)

// ---- Ubicación privada ----

@JsonClass(generateAdapter = true)
data class PosicionDto(
  val latitud: Double,
  val longitud: Double,
  val instante: Long,
)

@JsonClass(generateAdapter = true)
data class UbicacionResponse(
  val actualizada: Boolean,
)

// ---- Viajes y ofertas ----

@JsonClass(generateAdapter = true)
data class ZonaDto(
  val latitud: Double,
  val longitud: Double,
)

/**
 * Representa un punto polimórfico de la oferta (RecojoOferta o EntregaOferta)
 * discriminado por [tipo] ("recojo" | "entrega").
 */
@JsonClass(generateAdapter = true)
data class PuntoOfertaDto(
  val tipo: String,
  val nombre: String? = null,
  val direccion: String? = null,
  val latitud: String? = null,
  val longitud: String? = null,
  val zona: ZonaDto? = null,
  @Json(name = "con_adicional") val conAdicional: Boolean? = null,
) {
  val isRecojo: Boolean get() = tipo == "recojo"
  val isEntrega: Boolean get() = tipo == "entrega"
  val latDouble: Double? get() = if (isRecojo) latitud?.toDoubleOrNull() else zona?.latitud
  val lngDouble: Double? get() = if (isRecojo) longitud?.toDoubleOrNull() else zona?.longitud
}

@JsonClass(generateAdapter = true)
data class OfertaDto(
  val id: Int,
  @Json(name = "bruto_centimos") val brutoCentimos: Int,
  @Json(name = "comision_delivery_bp") val comisionDeliveryBp: Int,
  @Json(name = "comision_delivery_centimos") val comisionDeliveryCentimos: Int,
  @Json(name = "ganancia_centimos") val gananciaCentimos: Int,
  @Json(name = "distancia_m") val distanciaM: Int? = null,
  @Json(name = "calculando_ruta") val calculandoRuta: Boolean,
  val origen: String,
  val direccion: String,
  val latitud: String,
  val longitud: String,
  @Json(name = "estado_recojo") val estadoRecojo: String,
  @Json(name = "paradas_count") val paradasCount: Int,
  @Json(name = "pasos_count") val pasosCount: Int,
  val recojos: Int,
  val puntos: List<PuntoOfertaDto> = emptyList(),
  @Json(name = "destinos_count") val destinosUnicos: Int? = null,
) {
  // La zona de una oferta es aproximada. Solo el servidor conoce al destinatario y su dirección.
  val destinosCount: Int get() = destinosUnicos ?: if (puntos.isNotEmpty()) {
    puntos.count { it.isEntrega }
  } else {
    (pasosCount - recojos).coerceAtLeast(0)
  }
  val hasAdicional: Boolean get() = puntos.any { it.conAdicional == true }
}

@JsonClass(generateAdapter = true)
data class ComponenteDto(
  @Json(name = "nombre_producto") val nombreProducto: String,
  val cantidad: Double,
  @Json(name = "grupo_nombre") val grupoNombre: String? = null,
  val notas: String? = null,
)

@JsonClass(generateAdapter = true)
data class LineaDto(
  @Json(name = "nombre_producto") val nombreProducto: String,
  val cantidad: Double,
  val notas: String? = null,
  val componentes: List<ComponenteDto> = emptyList(),
  @Json(name = "subtotal_centimos") val subtotalCentimos: Int? = null,
)

@JsonClass(generateAdapter = true)
data class PedidoDelPasoDto(
  val adicional: Boolean,
  val completado: Boolean,
  val codigos: List<String> = emptyList(),
  val lineas: List<LineaDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class SustitucionOpcionesDto(
  val version: String,
  val nombre: String,
  val telefono: String? = null,
  @Json(name = "whatsapp_url") val whatsappUrl: String? = null,
  val lineas: List<LineaSustituibleDto> = emptyList(),
  val cartas: List<CartaSustitucionDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class LineaSustituibleDto(
  val clave: String,
  val codigo: String,
  @Json(name = "producto_id") val productoId: Int,
  @Json(name = "variante_producto_id") val varianteProductoId: Int? = null,
  @Json(name = "categoria_slug") val categoriaSlug: String? = null,
  @Json(name = "precio_unitario_centimos") val precioCentimos: Int,
  val destinos: List<Int> = emptyList(),
  @Json(name = "nombre_producto") val nombreProducto: String,
  val cantidad: Double,
  val notas: String? = null,
  val componentes: List<ComponenteDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class CartaSustitucionDto(
  val parada: Int,
  val nombre: String,
  val codigo: String,
  val productos: List<ProductoSustitucionDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ProductoSustitucionDto(
  val id: Int,
  val titulo: String,
  val descripcion: String? = null,
  @Json(name = "categoria_slug") val categoriaSlug: String,
  @Json(name = "precio_centimos") val precioCentimos: Int,
  val disponible: Boolean,
  @Json(name = "tiene_variantes") val tieneVariantes: Boolean,
  val variantes: List<VarianteSustitucionDto> = emptyList(),
  @Json(name = "es_combo") val esCombo: Boolean,
  @Json(name = "grupos_opciones") val gruposOpciones: List<GrupoOpcionesSustitucionDto> = emptyList(),
  val categoria: String? = null,
  val componentes: List<OpcionSustitucionDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class VarianteSustitucionDto(val id: Int, val nombre: String, val disponible: Boolean, @Json(name = "precio_centimos") val precioCentimos: Int)

@JsonClass(generateAdapter = true)
data class GrupoOpcionesSustitucionDto(
  val id: Int,
  val nombre: String,
  @Json(name = "minimo_selecciones") val minimoSelecciones: Int,
  @Json(name = "maximo_selecciones") val maximoSelecciones: Int,
  val opciones: List<OpcionSustitucionDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OpcionSustitucionDto(
  @Json(name = "producto_id") val productoId: Int?,
  @Json(name = "variante_producto_id") val varianteProductoId: Int?,
  val nombre: String,
  val disponible: Boolean,
  @Json(name = "adicional_centimos") val adicionalCentimos: Int,
  val cantidad: Double = 1.0,
)

@JsonClass(generateAdapter = true)
data class CotizacionSustitucionDto(
  val firma: String? = null,
  val totales: List<TotalSustitucionDto> = emptyList(),
  val ajustes: List<AjusteSustitucionDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class TotalSustitucionDto(
  val codigo: String,
  val local: String,
  @Json(name = "antes_centimos") val antesCentimos: Int,
  @Json(name = "despues_centimos") val despuesCentimos: Int,
  val productos: List<LineaDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class AjusteSustitucionDto(
  val codigos: List<String>,
  @Json(name = "saldo_anterior_centimos") val saldoAnteriorCentimos: Int,
  @Json(name = "cambio_centimos") val cambioCentimos: Int,
  @Json(name = "diferencia_centimos") val diferenciaCentimos: Int,
  @Json(name = "pago_url") val pagoUrl: String? = null,
  val diferido: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class PasoDto(
  val id: Int,
  val tipo: String,
  val orden: Int,
  val estado: String,
  val direccion: String,
  val latitud: String,
  val longitud: String,
  val nombre: String,
  val telefono: String? = null,
  @Json(name = "whatsapp_url") val whatsappUrl: String? = null,
  val incluidas: List<Int> = emptyList(),
  val listo: Boolean,
  @Json(name = "puede_confirmar") val puedeConfirmar: Boolean,
  val codigos: List<String> = emptyList(),
  val lineas: List<LineaDto> = emptyList(),
  val pedidos: List<PedidoDelPasoDto> = emptyList(),
  @Json(name = "saldo_centimos") val saldoCentimos: Int = 0,
  @Json(name = "pagos_sustitucion") val pagosSustitucion: List<String> = emptyList(),
  @Json(name = "diferido_centimos") val diferidoCentimos: Int = 0,
) {
  val isRecojo: Boolean get() = tipo == "recojo"
  val isEntrega: Boolean get() = tipo == "entrega"
  val isPendiente: Boolean get() = estado == "pendiente"
  val isCompletada: Boolean get() = estado == "completada"
  val latDouble: Double? get() = latitud.toDoubleOrNull()
  val lngDouble: Double? get() = longitud.toDoubleOrNull()
  val hasGroupedPedidos: Boolean get() = pedidos.isNotEmpty()
  val hasAdicional: Boolean get() = pedidos.any { it.adicional }
}

@JsonClass(generateAdapter = true)
data class ViajeActivoDto(
  val id: Int,
  @Json(name = "bruto_centimos") val brutoCentimos: Int,
  @Json(name = "comision_delivery_bp") val comisionDeliveryBp: Int,
  @Json(name = "comision_delivery_centimos") val comisionDeliveryCentimos: Int,
  @Json(name = "ganancia_centimos") val gananciaCentimos: Int,
  @Json(name = "distancia_m") val distanciaM: Int? = null,
  @Json(name = "calculando_ruta") val calculandoRuta: Boolean,
  val estado: String,
  val paradas: List<PasoDto> = emptyList(),
) {
  val nextPendingStep: PasoDto? get() = paradas.firstOrNull { it.isPendiente }
}

@JsonClass(generateAdapter = true)
data class PanelViajesResponse(
  val viaje: ViajeActivoDto? = null,
  val ofertas: List<OfertaDto> = emptyList(),
  val posicionMovil: PosicionDto? = null,
)

@JsonClass(generateAdapter = true)
data class RevisarDespachoResponse(
  val actualizado: Boolean,
)

@JsonClass(generateAdapter = true)
data class AceptarRequest(
  @Json(name = "ganancia_centimos") val gananciaCentimos: Int,
  val paradas: Int,
)

@JsonClass(generateAdapter = true)
data class AceptarResponse(
  val estado: String,
)

@JsonClass(generateAdapter = true)
data class ConfirmarPasoRequest(
  val incluidas: List<Int>,
)

@JsonClass(generateAdapter = true)
data class ConfirmarPasoResponse(
  val estado: String,
)

@JsonClass(generateAdapter = true)
data class UbicacionEntregaRequest(
  @Json(name = "parada_id") val paradaId: Int,
  val instante: Long,
  val latitud: Double,
  val longitud: Double,
)

@JsonClass(generateAdapter = true)
data class CompartirUbicacionResponse(
  val recibida: Boolean,
)

@JsonClass(generateAdapter = true)
data class OcultarUbicacionRequest(
  @Json(name = "parada_id") val paradaId: Int,
)

@JsonClass(generateAdapter = true)
data class OcultarUbicacionResponse(
  val compartiendo: Boolean,
)

// ---- Billetera y retiros ----

@JsonClass(generateAdapter = true)
data class AbonoDto(
  @Json(name = "viaje_id") val viajeId: Int,
  @Json(name = "created_at") val createdAt: String,
  val centimos: Int,
  @Json(name = "bruto_centimos") val brutoCentimos: Int,
  @Json(name = "comision_delivery_centimos") val comisionDeliveryCentimos: Int,
  @Json(name = "comision_delivery_bp") val comisionDeliveryBp: Int,
)

@JsonClass(generateAdapter = true)
data class GananciasDto(
  val saldo: Int,
  val hoy: Int,
  val periodo: Int,
  val viajes: List<AbonoDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class RetiroDto(
  @Json(name = "monto_centimos") val montoCentimos: Int,
  val estado: String,
  @Json(name = "created_at") val createdAt: String,
  val referencia: String? = null,
)

@JsonClass(generateAdapter = true)
data class BilleteraResponse(
  val ganancias: GananciasDto,
  val retiros: List<RetiroDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class SolicitudRetiroRequest(
  @Json(name = "monto_centimos") val montoCentimos: Int,
  val destino: String,
  val clave: String,
)

@JsonClass(generateAdapter = true)
data class SolicitudRetiroResponse(
  val estado: String,
)

// ---- Errores ----

@JsonClass(generateAdapter = true)
data class ApiErrorBody(
  val message: String? = null,
  val errors: Map<String, List<String>>? = null,
)

// ---- Formateadores de dominio ----

object CourierFormatters {
  private val peruLocale = Locale.Builder().setLanguage("es").setRegion("PE").build()

  // Referencia visual estable. Las operaciones de la API siguen usando el ID original.
  fun tripCode(id: Int): String = java.security.MessageDigest.getInstance("SHA-256")
    .digest("pideteya:viaje:$id".toByteArray())
    .take(5).joinToString("") { "%02X".format(Locale.ROOT, it) }

  fun formatPen(centimos: Int): String {
    val soles = centimos / 100.0
    val nf = NumberFormat.getNumberInstance(peruLocale).apply {
      minimumFractionDigits = 2
      maximumFractionDigits = 2
    }
    return "S/ ${nf.format(soles)}"
  }

  fun formatCommissionPct(bp: Int): String {
    val pct = bp / 100.0
    return if (bp % 100 == 0) {
      "${bp / 100}%"
    } else {
      String.format(peruLocale, "%.2f%%", pct)
    }
  }

  fun formatDistance(distanciaM: Int?, calculandoRuta: Boolean): String {
    return when {
      distanciaM == null && calculandoRuta -> "Calculando recorrido"
      distanciaM == null -> "Distancia no disponible"
      distanciaM < 1000 -> "$distanciaM m"
      else -> String.format(peruLocale, "%.1f km", distanciaM / 1000.0)
    }
  }

  fun formatQuantity(qty: Double): String {
    return if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(peruLocale, "%.2f", qty)
  }

  fun formatShortDateTime(iso: String): String {
    // e.g. "2026-12-20T16:30:00-05:00" -> "20/12 · 16:30"
    val clean = iso.trim()
    if (clean.length >= 16 && clean[4] == '-' && clean[7] == '-') {
      val day = clean.substring(8, 10)
      val month = clean.substring(5, 7)
      val time = clean.substring(11, 16)
      return "$day/$month · $time"
    }
    return clean
  }

  fun formatIsoDateOnly(iso: String): String {
    val clean = iso.trim()
    if (clean.length >= 10 && clean[4] == '-' && clean[7] == '-') {
      return "${clean.substring(8, 10)}/${clean.substring(5, 7)}/${clean.substring(0, 4)}"
    }
    return clean
  }
}
