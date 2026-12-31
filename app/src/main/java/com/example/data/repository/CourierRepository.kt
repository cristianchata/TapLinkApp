package com.example.data.repository

import com.example.data.local.OperationalQueueDao
import com.example.data.local.PendingConfirmationEntity
import com.example.data.local.PendingWithdrawalEntity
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
import com.example.data.model.OfertaDto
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
import com.example.data.network.ApiClientFactory
import com.example.data.network.ApiResult
import com.example.data.network.safeApiCall
import com.example.data.network.safeEmptyApiCall
import com.example.data.storage.AppPreferences
import com.example.data.storage.AppPreferencesStore
import com.example.data.storage.SecureSessionStore
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.flow.Flow

class CourierRepository(
  private val apiFactory: ApiClientFactory,
  private val sessionStore: SecureSessionStore,
  val prefsStore: AppPreferencesStore,
  private val queueDao: OperationalQueueDao,
) {
  val preferencesFlow: Flow<AppPreferences> = prefsStore.preferences

  fun hasStoredToken(): Boolean = !sessionStore.getToken().isNullOrBlank()

  private suspend fun currentApi() = apiFactory.apiFor(prefsStore.current().apiBaseUrl)

  suspend fun login(email: String, password: String): ApiResult<SesionLoginResponse> {
    val prefs = prefsStore.current()
    val api = apiFactory.apiFor(prefs.apiBaseUrl)
    val result = safeApiCall(apiFactory.moshi) {
      api.iniciarSesion(
        IniciarSesionRequest(
          email = email.trim(),
          password = password,
          fcmToken = prefs.pendingFcmToken?.takeIf { it.isNotBlank() },
        ),
      )
    }
    if (result is ApiResult.Success) {
      val prevAccount = prefs.lastAccountId
      if (prevAccount != 0L && prevAccount != result.data.repartidor.id) {
        queueDao.clearConfirmationsForAccount(prevAccount)
        queueDao.clearWithdrawalsForAccount(prevAccount)
      }
      sessionStore.saveToken(result.data.token)
      prefsStore.setLastAccountId(result.data.repartidor.id)
      prefsStore.setLogoutRevocationPending(false)
    }
    return result
  }

  suspend fun getSession(): ApiResult<SesionResponse> {
    val api = currentApi()
    val result = safeApiCall(apiFactory.moshi) { api.consultarSesion() }
    if (result is ApiResult.Success) {
      prefsStore.setLastAccountId(result.data.repartidor.id)
    } else if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun logout(): ApiResult<Unit> {
    val api = currentApi()
    val result = safeEmptyApiCall(apiFactory.moshi) { api.cerrarSesion() }
    when {
      result is ApiResult.Success -> {
        prefsStore.setLogoutRevocationPending(false)
        clearLocalSession()
      }
      result is ApiResult.Error && result.isUnauthorized -> {
        prefsStore.setLogoutRevocationPending(false)
        clearLocalSession()
      }
      result is ApiResult.Error && result.isNetworkError -> {
        // La revocación en el servidor quedó pendiente; limpiar token local
        prefsStore.setLogoutRevocationPending(true)
        clearLocalSession()
      }
    }
    return result
  }

  suspend fun clearLocalSession() {
    val lastId = prefsStore.current().lastAccountId
    if (lastId != 0L) {
      queueDao.clearConfirmationsForAccount(lastId)
    }
    sessionStore.clear()
  }

  suspend fun updateFcmToken(fcmToken: String?): ApiResult<DispositivoResponse> {
    val clean = fcmToken?.trim()?.takeIf { it.isNotEmpty() }
    if (clean != null) {
      prefsStore.setPendingFcmToken(clean)
    }
    val api = currentApi()
    val body = ApiClientFactory.buildDispositivoRequestBody(clean)
    val result = safeApiCall(apiFactory.moshi) { api.actualizarDispositivo(body) }
    if (result is ApiResult.Success && clean == null) {
      prefsStore.setPendingFcmToken(null)
    } else if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun setConnected(conectado: Boolean): ApiResult<ConexionDto> {
    val api = currentApi()
    val result = safeApiCall(apiFactory.moshi) { api.cambiarConexion(ConexionDto(conectado)) }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun sendPrivateLocation(posicion: PosicionDto): ApiResult<UbicacionResponse> {
    val api = currentApi()
    val result = safeApiCall(apiFactory.moshi) { api.actualizarUbicacion(posicion) }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun getTrips(ofertaPrioritariaId: Int? = null): ApiResult<PanelViajesResponse> {
    val api = currentApi()
    val result = safeApiCall(apiFactory.moshi) { api.consultarViajes(ofertaPrioritariaId) }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun triggerDispatchReview(): ApiResult<RevisarDespachoResponse> {
    val api = currentApi()
    val result = safeApiCall(apiFactory.moshi) { api.revisarDespacho() }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun acceptOffer(oferta: OfertaDto): ApiResult<AceptarResponse> {
    val api = currentApi()
    val req = AceptarRequest(
      gananciaCentimos = oferta.gananciaCentimos,
      paradas = oferta.paradasCount,
    )
    val result = safeApiCall(apiFactory.moshi) { api.aceptarOferta(oferta.id, req) }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  fun observePendingConfirmations(accountId: Long): Flow<List<PendingConfirmationEntity>> =
    queueDao.observeConfirmationsForAccount(accountId)

  /**
   * Persiste la confirmación exacta antes de enviar a la API.
   * Garantiza reintento con la misma cuenta, viaje, parada e IDs incluidas.
   */
  suspend fun confirmStep(
    accountId: Long,
    viajeId: Int,
    paradaId: Int,
    incluidas: List<Int>,
  ): ApiResult<ConfirmarPasoResponse> {
    val key = "$accountId:$viajeId:$paradaId"
    val entity = PendingConfirmationEntity(
      key = key,
      accountId = accountId,
      viajeId = viajeId,
      paradaId = paradaId,
      incluidasCsv = incluidas.joinToString(","),
      createdAtMs = System.currentTimeMillis(),
    )
    queueDao.upsertConfirmation(entity)
    return executeConfirmationEntity(entity)
  }

  suspend fun getSubstitutionOptions(viajeId: Int, paradaId: Int): ApiResult<SustitucionOpcionesDto> {
    val result = safeApiCall(apiFactory.moshi) { currentApi().consultarSustituciones(viajeId, paradaId) }
    if (result is ApiResult.Error && result.isUnauthorized) clearLocalSession()
    return result
  }

  suspend fun quoteSubstitutions(viajeId: Int, paradaId: Int, body: Map<String, Any?>): ApiResult<CotizacionSustitucionDto> {
    val request = substitutionRequestBody(body)
    val result = safeApiCall(apiFactory.moshi) { currentApi().cotizarSustituciones(viajeId, paradaId, request) }
    if (result is ApiResult.Error && result.isUnauthorized) clearLocalSession()
    return result
  }

  suspend fun confirmSubstitutions(viajeId: Int, paradaId: Int, body: Map<String, Any?>): ApiResult<CotizacionSustitucionDto> {
    val request = substitutionRequestBody(body)
    val result = safeApiCall(apiFactory.moshi) { currentApi().confirmarSustituciones(viajeId, paradaId, request) }
    if (result is ApiResult.Error && result.isUnauthorized) clearLocalSession()
    return result
  }

  /** Moshi omite valores null por defecto. La API exige reemplazo:null al retirar unidades. */
  private fun substitutionRequestBody(values: Map<String, Any?>): RequestBody {
    fun jsonValue(value: Any?): Any = when (value) {
      null -> JSONObject.NULL
      is Map<*, *> -> JSONObject().apply {
        value.forEach { (key, item) -> if (key is String) put(key, jsonValue(item)) }
      }
      is Iterable<*> -> JSONArray().apply { value.forEach { put(jsonValue(it)) } }
      else -> value
    }

    val json = jsonValue(values) as JSONObject
    return json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
  }

  suspend fun retryPendingConfirmation(entity: PendingConfirmationEntity): ApiResult<ConfirmarPasoResponse> =
    executeConfirmationEntity(entity)

  private suspend fun executeConfirmationEntity(
    entity: PendingConfirmationEntity,
  ): ApiResult<ConfirmarPasoResponse> {
    val api = currentApi()
    val req = ConfirmarPasoRequest(incluidas = entity.incluidasList())
    val result = safeApiCall(apiFactory.moshi) {
      api.confirmarPaso(entity.viajeId, entity.paradaId, req)
    }
    when {
      result is ApiResult.Success -> queueDao.deleteConfirmation(entity.key)
      result is ApiResult.Error && result.isUnauthorized -> clearLocalSession()
      result is ApiResult.Error && (result.isConflict || result.isNotFound || result.isValidation) -> {
        // Paso cambió o no corresponde: eliminar cola y reconciliar desde servidor
        queueDao.deleteConfirmation(entity.key)
      }
      // Si es error de red o 5xx, se conserva en la cola para reintentar
    }
    return result
  }

  suspend fun shareDeliveryLocation(
    viajeId: Int,
    paradaId: Int,
    latitud: Double,
    longitud: Double,
    instanteMs: Long,
  ): ApiResult<CompartirUbicacionResponse> {
    val api = currentApi()
    val req = UbicacionEntregaRequest(
      paradaId = paradaId,
      instante = instanteMs,
      latitud = latitud,
      longitud = longitud,
    )
    val result = safeApiCall(apiFactory.moshi) { api.compartirUbicacion(viajeId, req) }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun hideDeliveryLocation(
    viajeId: Int,
    paradaId: Int,
  ): ApiResult<OcultarUbicacionResponse> {
    val api = currentApi()
    val result = safeApiCall(apiFactory.moshi) {
      api.ocultarUbicacion(viajeId, OcultarUbicacionRequest(paradaId = paradaId))
    }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  suspend fun getWallet(desde: String?, hasta: String?): ApiResult<BilleteraResponse> {
    val api = currentApi()
    val result = safeApiCall(apiFactory.moshi) { api.consultarBilletera(desde, hasta) }
    if (result is ApiResult.Error && result.isUnauthorized) {
      clearLocalSession()
    }
    return result
  }

  fun observePendingWithdrawal(accountId: Long): Flow<PendingWithdrawalEntity?> =
    queueDao.observePendingWithdrawal(accountId)

  /**
   * Genera y persiste una clave UUID por retiro confirmado. Reutiliza la misma clave
   * si existe un retiro pendiente idéntico por fallo de red.
   */
  suspend fun requestWithdrawal(
    accountId: Long,
    montoCentimos: Int,
    destino: String,
    existingKey: String? = null,
  ): ApiResult<SolicitudRetiroResponse> {
    val cleanDestino = destino.trim()
    val uuid = existingKey ?: UUID.randomUUID().toString()
    val entity = PendingWithdrawalEntity(
      claveUuid = uuid,
      accountId = accountId,
      montoCentimos = montoCentimos,
      destino = cleanDestino,
      createdAtMs = System.currentTimeMillis(),
    )
    queueDao.upsertWithdrawal(entity)

    val api = currentApi()
    val req = SolicitudRetiroRequest(
      montoCentimos = montoCentimos,
      destino = cleanDestino,
      clave = uuid,
    )
    val result = safeApiCall(apiFactory.moshi) { api.solicitarRetiro(req) }
    when {
      result is ApiResult.Success -> queueDao.deleteWithdrawal(uuid)
      result is ApiResult.Error && result.isUnauthorized -> clearLocalSession()
      result is ApiResult.Error && (result.isValidation || result.isConflict || result.isNotFound) -> {
        queueDao.deleteWithdrawal(uuid)
      }
      // Red/5xx conserva entity con la misma clave UUID para reintento seguro
    }
    return result
  }

  suspend fun discardPendingWithdrawal(claveUuid: String) {
    queueDao.deleteWithdrawal(claveUuid)
  }
}
