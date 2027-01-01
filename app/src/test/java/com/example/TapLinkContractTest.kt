package com.example

import com.example.data.model.CourierFormatters
import com.example.data.model.CotizacionSustitucionDto
import com.example.data.model.PanelViajesResponse
import com.example.data.model.PasoDto
import com.example.data.network.ApiUrlNormalizer
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TapLinkContractTest {

  private val moshi = Moshi.Builder().build()

  @Test
  fun substitutionAndDeliveryKeepDeferredAndImmediateAmountsSeparate() {
    val quote = moshi.adapter(CotizacionSustitucionDto::class.java).fromJson("""
      {"firma":"signed","totales":[],"ajustes":[
        {"codigos":["M-A"],"saldo_anterior_centimos":-200,"cambio_centimos":290,"diferencia_centimos":90,"diferido":true},
        {"codigos":["M-X"],"saldo_anterior_centimos":0,"cambio_centimos":200,"diferencia_centimos":200,"diferido":false}
      ]}
    """)!!
    assertEquals(listOf(true, false), quote.ajustes.map { it.diferido })
    assertEquals(90, quote.ajustes.first().diferenciaCentimos)

    val adapter = moshi.adapter(PasoDto::class.java)
    val step = """
      "id":201,"orden":3,"tipo":"entrega","estado":"pendiente","nombre":"Ana","direccion":"Casa",
      "latitud":"-12.1","longitud":"-76.8","listo":true,"incluidas":[201,204],"codigos":["M-A","M-X"]
    """
    val mixed = adapter.fromJson("""
      {$step,"puede_confirmar":false,"diferido_centimos":90,"saldo_centimos":200,
       "pagos_sustitucion":["https://example.org/pago"]}
    """)!!
    assertEquals(90, mixed.diferidoCentimos)
    assertEquals(200, mixed.saldoCentimos)
    assertEquals(listOf("https://example.org/pago"), mixed.pagosSustitucion)
    val deferred = adapter.fromJson("""{$step,"puede_confirmar":true,"diferido_centimos":90}""")!!
    assertEquals(0, deferred.saldoCentimos)
    assertTrue(deferred.pagosSustitucion.isEmpty())
    assertEquals(0, adapter.fromJson("""{$step,"puede_confirmar":true}""")!!.diferidoCentimos)
  }

  @Test
  fun formatPenAndCommissionBp_matchesSpec() {
    assertEquals("S/ 5.76", CourierFormatters.formatPen(576))
    assertEquals("S/ 12.00", CourierFormatters.formatPen(1200))
    assertEquals("20%", CourierFormatters.formatCommissionPct(2000))
    assertEquals("12.50%", CourierFormatters.formatCommissionPct(1250))
  }

  @Test
  fun formatDistance_handlesNullAndCalculatingFlag() {
    assertEquals("Calculando recorrido", CourierFormatters.formatDistance(null, true))
    assertEquals("Distancia no disponible", CourierFormatters.formatDistance(null, false))
    assertEquals("850 m", CourierFormatters.formatDistance(850, false))
    assertEquals("2.4 km", CourierFormatters.formatDistance(2400, false))
  }

  @Test
  fun urlNormalizer_enforcesHttpsOnly() {
    assertEquals(
      "https://reparto.taplink.test/api/v1/",
      ApiUrlNormalizer.normalizeToApiBaseUrl("reparto.taplink.test").getOrNull(),
    )
    assertEquals(
      "https://api.example.org/api/v1/",
      ApiUrlNormalizer.normalizeToApiBaseUrl("https://api.example.org/api/v1/").getOrNull(),
    )
    assertTrue(ApiUrlNormalizer.normalizeToApiBaseUrl("http://insecure.example.org").isFailure)
    assertTrue(ApiUrlNormalizer.normalizeToApiBaseUrl("https://user:pass@example.org").isFailure)
    assertTrue(ApiUrlNormalizer.normalizeToApiBaseUrl("   ").isFailure)
  }

  @Test
  fun parsePanelViajes_polymorphicOfferPointsAndGroupedPedidos() {
    val sampleJson = """
      {
        "viaje": null,
        "posicionMovil": {"latitud": -12.095, "longitud": -76.770, "instante": 1797802200000},
        "ofertas": [
          {
            "id": 42,
            "bruto_centimos": 720,
            "comision_delivery_bp": 2000,
            "comision_delivery_centimos": 144,
            "ganancia_centimos": 576,
            "distancia_m": 2150,
            "calculando_ruta": false,
            "origen": "Restaurante Central",
            "direccion": "Av. Principal 123",
            "latitud": "-12.091",
            "longitud": "-76.768",
            "estado_recojo": "listo",
            "paradas_count": 5,
            "pasos_count": 3,
            "recojos": 2,
            "puntos": [
              {
                "tipo": "recojo",
                "nombre": "Restaurante Central",
                "direccion": "Av. Principal 123",
                "latitud": "-12.091",
                "longitud": "-76.768",
                "con_adicional": true
              },
              {
                "tipo": "entrega",
                "zona": {"latitud": -12.101, "longitud": -76.775},
                "con_adicional": false
              }
            ]
          }
        ]
      }
    """.trimIndent()

    val parsed = moshi.adapter(PanelViajesResponse::class.java).fromJson(sampleJson)
    assertNotNull(parsed)
    assertNull(parsed!!.viaje)
    assertNotNull(parsed.posicionMovil)
    val oferta = parsed.ofertas.single()
    assertEquals(42, oferta.id)
    assertEquals(576, oferta.gananciaCentimos)
    assertEquals(5, oferta.paradasCount)
    assertEquals(3, oferta.pasosCount)
    assertEquals(1, oferta.destinosCount)
    assertTrue(oferta.hasAdicional)
    assertTrue(oferta.puntos[0].isRecojo)
    assertTrue(oferta.puntos[1].isEntrega)
    assertFalse(oferta.puntos[1].isRecojo)
    assertEquals(-12.101, oferta.puntos[1].latDouble!!, 0.0001)
  }
}
