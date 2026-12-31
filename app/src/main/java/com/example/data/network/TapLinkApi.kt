package com.example.data.network

import com.example.data.model.AceptarRequest
import com.example.data.model.AceptarResponse
import com.example.data.model.BilleteraResponse
import com.example.data.model.CompartirUbicacionResponse
import com.example.data.model.ConexionDto
import com.example.data.model.ConfirmarPasoRequest
import com.example.data.model.ConfirmarPasoResponse
import com.example.data.model.DispositivoResponse
import com.example.data.model.IniciarSesionRequest
import com.example.data.model.OcultarUbicacionRequest
import com.example.data.model.OcultarUbicacionResponse
import com.example.data.model.PanelViajesResponse
import com.example.data.model.PosicionDto
import com.example.data.model.RevisarDespachoResponse
import com.example.data.model.SesionLoginResponse
import com.example.data.model.SesionResponse
import com.example.data.model.SolicitudRetiroRequest
import com.example.data.model.SolicitudRetiroResponse
import com.example.data.model.UbicacionEntregaRequest
import com.example.data.model.UbicacionResponse
import com.example.data.model.SustitucionOpcionesDto
import com.example.data.model.CotizacionSustitucionDto
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface TapLinkApi {

  @POST("sesion")
  suspend fun iniciarSesion(@Body body: IniciarSesionRequest): Response<SesionLoginResponse>

  @GET("sesion")
  suspend fun consultarSesion(): Response<SesionResponse>

  @DELETE("sesion")
  suspend fun cerrarSesion(): Response<Unit>

  /**
   * Usa RequestBody serializado con explicit nulls para garantizar que
   * {"fcm_token":null} se envíe literalmente al retirar el token FCM.
   */
  @PUT("dispositivo")
  suspend fun actualizarDispositivo(@Body body: RequestBody): Response<DispositivoResponse>

  @PUT("conexion")
  suspend fun cambiarConexion(@Body body: ConexionDto): Response<ConexionDto>

  @PUT("ubicacion")
  suspend fun actualizarUbicacion(@Body body: PosicionDto): Response<UbicacionResponse>

  @GET("viajes")
  suspend fun consultarViajes(@Query("oferta") ofertaId: Int? = null): Response<PanelViajesResponse>

  @POST("viajes/actualizar")
  suspend fun revisarDespacho(): Response<RevisarDespachoResponse>

  @POST("viajes/{id}/aceptar")
  suspend fun aceptarOferta(
    @Path("id") viajeId: Int,
    @Body body: AceptarRequest,
  ): Response<AceptarResponse>

  @POST("viajes/{id}/paradas/{parada}")
  suspend fun confirmarPaso(
    @Path("id") viajeId: Int,
    @Path("parada") paradaId: Int,
    @Body body: ConfirmarPasoRequest,
  ): Response<ConfirmarPasoResponse>

  @GET("viajes/{id}/paradas/{parada}/sustituciones")
  suspend fun consultarSustituciones(@Path("id") viajeId: Int, @Path("parada") paradaId: Int): Response<SustitucionOpcionesDto>

  @POST("viajes/{id}/paradas/{parada}/sustituciones/cotizar")
  suspend fun cotizarSustituciones(
    @Path("id") viajeId: Int,
    @Path("parada") paradaId: Int,
    @Body body: RequestBody,
  ): Response<CotizacionSustitucionDto>

  @POST("viajes/{id}/paradas/{parada}/sustituciones/confirmar")
  suspend fun confirmarSustituciones(
    @Path("id") viajeId: Int,
    @Path("parada") paradaId: Int,
    @Body body: RequestBody,
  ): Response<CotizacionSustitucionDto>

  @PUT("viajes/{id}/ubicacion")
  suspend fun compartirUbicacion(
    @Path("id") viajeId: Int,
    @Body body: UbicacionEntregaRequest,
  ): Response<CompartirUbicacionResponse>

  @HTTP(method = "DELETE", path = "viajes/{id}/ubicacion", hasBody = true)
  suspend fun ocultarUbicacion(
    @Path("id") viajeId: Int,
    @Body body: OcultarUbicacionRequest,
  ): Response<OcultarUbicacionResponse>

  @GET("billetera")
  suspend fun consultarBilletera(
    @Query("desde") desde: String? = null,
    @Query("hasta") hasta: String? = null,
  ): Response<BilleteraResponse>

  @POST("retiros")
  suspend fun solicitarRetiro(@Body body: SolicitudRetiroRequest): Response<SolicitudRetiroResponse>
}
