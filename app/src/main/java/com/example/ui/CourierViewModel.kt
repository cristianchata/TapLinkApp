package com.example.ui

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.TapLinkApplication
import com.example.data.local.PendingConfirmationEntity
import com.example.data.local.PendingWithdrawalEntity
import com.example.data.model.BilleteraResponse
import com.example.data.model.ChecklistOrder
import com.example.data.model.OfertaDto
import com.example.data.model.OrderChecklist
import com.example.data.model.PasoDto
import com.example.data.model.PosicionDto
import com.example.data.model.RepartidorDto
import com.example.data.model.ViajeActivoDto
import com.example.data.model.confirmationIds
import com.example.data.model.orderChecklist
import com.example.data.network.ApiResult
import com.example.data.network.ApiUrlNormalizer
import com.example.data.storage.AppPreferences
import com.example.diagnostics.DeviceDiagnosticsInspector
import com.example.diagnostics.DeviceDiagnosticsSnapshot
import com.example.location.CourierLocationService
import com.example.location.LocationTelemetry
import com.example.location.LocationTelemetryHolder
import com.example.notifications.FcmTokenHelper
import com.example.notifications.ForegroundOfferAlert
import com.example.notifications.OfferAlertManager
import com.example.overlay.FloatingOverlayService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AuthState {
  data object Checking : AuthState
  data object Unauthenticated : AuthState
  data class Authenticated(
    val repartidor: RepartidorDto,
    val expiraEn: String,
    val fcmRegistrado: Boolean,
  ) : AuthState
}

enum class ConnectionUiStatus {
  OFFLINE,
  ONLINE,
  DISCONNECT_PENDING,
}

data class TripsUiState(
  val isLoading: Boolean = false,
  val isRefreshingManual: Boolean = false,
  val viajeActivo: ViajeActivoDto? = null,
  val checklist: OrderChecklist? = viajeActivo?.orderChecklist(),
  val ofertas: List<OfertaDto> = emptyList(),
  val posicionMovil: PosicionDto? = null,
  val errorMessage: String? = null,
  val noticeMessage: String? = null,
  val acceptingOfferId: Int? = null,
  val confirmingParadaId: Int? = null,
  val sharingParadaId: Int? = null,
  val selectedOfferId: Int? = null,
  val pendingConfirmations: List<PendingConfirmationEntity> = emptyList(),
  val substitution: SubstitutionUiState? = null,
  val requiresTripRefresh: Boolean = false,
) {
  fun withTrip(trip: ViajeActivoDto?): TripsUiState {
    val previous = checklist.takeIf { trip?.id == viajeActivo?.id }
    val step = trip?.nextPendingStep
    val original = viajeActivo?.nextPendingStep
    val session = substitution?.let {
      when {
        it.result != null || it.invalid || it.saving && it.quote != null -> it
        trip?.id != it.viajeId || step?.id != it.paradaId || step.codigos != original?.codigos ||
          step.lineas != original.lineas || step.pedidos != original.pedidos ->
          it.invalidate("El pedido cambió. Revisa el recojo actualizado.")
        else -> it
      }
    }
    return copy(viajeActivo = trip, checklist = trip?.orderChecklist(previous), substitution = session)
  }

  // Solo se pueden adelantar recojos completos del mismo local, nunca entregas o fracciones de un paso.
  fun pickupsBefore(target: ChecklistOrder): List<PasoDto> {
    val list = checklist ?: return emptyList()
    if (!list.isPickup || target !in list.orders || confirmingParadaId != null || requiresTripRefresh) return emptyList()
    val earlier = list.steps.takeWhile { it.id != target.stepId }
    if (earlier.size == list.steps.size || earlier.any { !it.puedeConfirmar }) return emptyList()
    if (pendingConfirmations.any { it.viajeId == viajeActivo?.id }) return emptyList()
    return earlier.takeIf { steps ->
      list.orders.filter { item -> steps.any { it.id == item.stepId } }.all(list::isChecked)
    }.orEmpty()
  }

  fun afterConfirmation(step: PasoDto): TripsUiState {
    val trip = viajeActivo ?: return this
    val updated = trip.paradas.map {
      if (it.id == step.id) it.copy(estado = "completada", incluidas = emptyList()) else it
    }
    return withTrip(trip.copy(paradas = updated))
  }

  fun confirmableSteps(): List<PasoDto> {
    if (requiresTripRefresh || substitution != null) return emptyList()
    val trip = viajeActivo ?: return emptyList()
    val current = trip.nextPendingStep ?: return emptyList()
    val steps = checklist?.takeIf { it.canConfirm }?.steps ?: return emptyList()
    val pendingSync = pendingConfirmations.any { pending ->
      pending.viajeId == trip.id && steps.any { it.id == pending.paradaId }
    }
    return if (confirmingParadaId == null && current.puedeConfirmar && !pendingSync) steps else emptyList()
  }
}

data class WalletUiState(
  val isLoading: Boolean = false,
  val data: BilleteraResponse? = null,
  val desde: String? = null,
  val hasta: String? = null,
  val errorMessage: String? = null,
  val isSubmittingWithdrawal: Boolean = false,
  val withdrawalMessage: String? = null,
  val withdrawalError: String? = null,
  val pendingWithdrawal: PendingWithdrawalEntity? = null,
)

data class MainUiState(
  val authState: AuthState = AuthState.Checking,
  val connectionStatus: ConnectionUiStatus = ConnectionUiStatus.OFFLINE,
  val isTogglingConnection: Boolean = false,
  val loginLoading: Boolean = false,
  val loginError: String? = null,
  val loginEmailError: String? = null,
  val loginPasswordError: String? = null,
  val apiBaseUrl: String = "",
  val serverError: String? = null,
  val overlayEnabled: Boolean = false,
  val alertSoundEnabled: Boolean = true,
  val alertVibrationEnabled: Boolean = true,
  val logoutRevocationPending: Boolean = false,
  val fcmBusy: Boolean = false,
  val snackMessage: String? = null,
  val navigateToTripsSignal: Int = 0,
  val trips: TripsUiState = TripsUiState(),
  val wallet: WalletUiState = WalletUiState(),
  val telemetry: LocationTelemetry = LocationTelemetry(),
  val diagnostics: DeviceDiagnosticsSnapshot? = null,
  val activeAlert: ForegroundOfferAlert? = null,
)

class CourierViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as TapLinkApplication
  private val repo = app.container.repository

  private val _uiState = MutableStateFlow(MainUiState())
  val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

  private var pollingJob: Job? = null
  private var confirmationRevision = 0L
  private var deliveryShareJob: Job? = null
  private var accountObserversJob: Job? = null
  private var isScreenVisible = false
  private var lastKnownAccountId: Long = 0L

  fun openSubstitutions(item: ChecklistOrder) {
    val trips = _uiState.value.trips
    val trip = trips.viajeActivo ?: return
    val step = trip.nextPendingStep ?: return
    val list = trips.checklist ?: return
    if (trips.substitution != null || trips.confirmingParadaId != null || trips.requiresTripRefresh ||
      !step.isRecojo || item.stepId != step.id || item !in list.orders || item.order.completado ||
      trips.pendingConfirmations.any { it.viajeId == trip.id }) return
    val request = SubstitutionUiState(
      trip.id, step.id, step.nombre, item.order.codigos,
      list.orders.filter { it.stepId == step.id && it.order.adicional }.flatMap { it.order.codigos }.toSet(),
    )
    updateSession(null, request)
    fetchOptions(request)
  }

  fun confirmEarlierPickups(item: ChecklistOrder) {
    val trips = _uiState.value.trips
    val trip = trips.viajeActivo ?: return
    val earlier = trips.pickupsBefore(item)
    if (earlier.isNotEmpty() && trips.substitution == null) {
      confirmSteps(trip, earlier, continueWith = item)
    }
  }

  private fun updateSession(expected: SubstitutionUiState?, next: SubstitutionUiState?) {
    _uiState.update { state ->
      if (state.trips.substitution !== expected) state
      else state.copy(trips = state.trips.copy(substitution = next))
    }
  }

  private fun fetchOptions(request: SubstitutionUiState) {
    viewModelScope.launch {
      when (val result = repo.getSubstitutionOptions(request.viajeId, request.paradaId)) {
        is ApiResult.Success -> updateSession(request, request.copy(loading = false, options = result.data))
        is ApiResult.Error -> substitutionError(request, result)
      }
    }
  }

  fun retrySubstitutions() {
    val current = _uiState.value.trips.substitution ?: return
    if (current.invalid || current.loading || current.options != null) return
    val request = current.copy(loading = true, error = null)
    updateSession(current, request)
    fetchOptions(request)
  }

  fun editSubstitutions(draft: SubstitutionDraft) {
    val current = _uiState.value.trips.substitution ?: return
    if (current.saving || current.invalid || current.result != null) return
    updateSession(current, current.copy(draft = draft, error = null, quote = null))
  }

  fun quoteSubstitutions() {
    val current = _uiState.value.trips.substitution ?: return
    val options = current.options ?: return
    if (!current.draft.canQuote || current.saving || current.invalid || current.quote != null || current.result != null) return
    val request = current.copy(saving = true, error = null)
    updateSession(current, request)
    val body = mapOf("version" to options.version, "cambios" to current.draft.issues.map { it.change() })
    viewModelScope.launch {
      when (val result = repo.quoteSubstitutions(current.viajeId, current.paradaId, body)) {
        is ApiResult.Success -> updateSession(request, request.copy(saving = false, quote = result.data))
        is ApiResult.Error -> substitutionError(request, result)
      }
    }
  }

  fun confirmSubstitutions(channel: String) {
    val current = _uiState.value.trips.substitution ?: return
    val options = current.options ?: return
    val signature = current.quote?.firma ?: return
    if (current.saving || current.invalid || current.result != null || !current.draft.canQuote) return
    val contact = when (channel) {
      "llamada" -> options.telefono
      "whatsapp" -> options.whatsappUrl
      else -> null
    }
    if (contact.isNullOrBlank()) return
    val request = current.copy(saving = true, error = null)
    updateSession(current, request)
    val body = mapOf(
      "version" to options.version, "cambios" to current.draft.issues.map { it.change() },
      "firma" to signature, "canal" to channel, "cliente_confirmo" to true,
    )
    viewModelScope.launch {
      val result = repo.confirmSubstitutions(current.viajeId, current.paradaId, body)
      if (_uiState.value.trips.substitution !== request) return@launch
      when (result) {
        is ApiResult.Success -> refreshAfterChanges(request.copy(saving = false, result = result.data))
        is ApiResult.Error -> substitutionError(request, result)
      }
    }
  }

  private fun substitutionError(request: SubstitutionUiState, error: ApiResult.Error) {
    if (_uiState.value.trips.substitution !== request) return
    if (error.isUnauthorized) {
      handleSessionExpired()
      return
    }
    val uncertain = request.quote != null && (error.isNetworkError || error.code >= 500 || error.code <= 0 || error.code == 408 || error.code in 200..299)
    val failed = request.copy(loading = false, saving = false, quote = null, error = when {
      uncertain -> "No pudimos verificar el resultado. Revisa el pedido actualizado antes de hacer más cambios."
      error.isConflict -> "El pedido o los precios cambiaron. Vuelve a abrir Sustituciones."
      else -> error.summaryMessage()
    })
    if (uncertain || error.isConflict || error.isNotFound || error.isForbidden) {
      refreshAfterChanges(failed.invalidate(failed.error ?: error.message))
    } else {
      updateSession(request, failed)
    }
  }

  private fun refreshAfterChanges(session: SubstitutionUiState) {
    confirmationRevision++
    _uiState.update { state ->
      val trips = state.trips
      state.copy(trips = trips.copy(
        substitution = session, requiresTripRefresh = true,
        checklist = trips.checklist?.copy(checked = trips.checklist.checked.filterNot { it.stepId == session.paradaId }.toSet()),
      ))
    }
    loadTrips()
  }

  fun closeSubstitutions() {
    val current = _uiState.value.trips.substitution ?: return
    if (!current.saving) updateSession(current, null)
  }

  init {
    viewModelScope.launch {
      repo.preferencesFlow.collect { prefs: AppPreferences ->
        _uiState.update {
          it.copy(
            apiBaseUrl = prefs.apiBaseUrl,
            overlayEnabled = prefs.overlayEnabled,
            alertSoundEnabled = prefs.alertSoundEnabled,
            alertVibrationEnabled = prefs.alertVibrationEnabled,
            logoutRevocationPending = prefs.logoutRevocationPending,
          )
        }
      }
    }

    viewModelScope.launch {
      LocationTelemetryHolder.state.collect { telemetry ->
        _uiState.update { it.copy(telemetry = telemetry) }
        if (telemetry.disconnectedByServer) {
          LocationTelemetryHolder.clearDisconnectedFlag()
          handleRemoteDisconnectionDetected()
        }
        refreshDiagnostics()
      }
    }

    viewModelScope.launch {
      OfferAlertManager.activeAlert.collect { alert ->
        _uiState.update { it.copy(activeAlert = alert) }
      }
    }

    refreshDiagnostics()
    restoreSession()
  }

  private fun handleRemoteDisconnectionDetected() {
    FloatingOverlayService.stop(app)
    stopDeliverySharingInternal(callApi = false)
    _uiState.update { state ->
      val auth = state.authState
      val updatedAuth = if (auth is AuthState.Authenticated) {
        auth.copy(repartidor = auth.repartidor.copy(conectado = false))
      } else auth
      state.copy(
        authState = updatedAuth,
        connectionStatus = ConnectionUiStatus.OFFLINE,
        snackMessage = "Tu cuenta fue desconectada desde el servidor.",
      )
    }
  }

  fun onAppForegroundChanged(visible: Boolean) {
    isScreenVisible = visible
    OfferAlertManager.isAppInForeground = visible
    if (visible) {
      refreshDiagnostics()
      syncOverlayState()
      if (_uiState.value.authState is AuthState.Authenticated) {
        loadTrips(silent = true)
        startPollingIfEligible()
      }
    } else {
      pollingJob?.cancel()
      pollingJob = null
    }
  }

  fun restoreSession() {
    if (!repo.hasStoredToken()) {
      _uiState.update { it.copy(authState = AuthState.Unauthenticated) }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(authState = AuthState.Checking) }
      when (val res = repo.getSession()) {
        is ApiResult.Success -> {
          val s = res.data
          applyAuthenticatedSession(s.repartidor, s.expiraEn, s.fcmRegistrado)
          loadTrips(silent = false)
          loadWallet(silent = true)
          syncPendingFcmIfAvailable()
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) {
            handleSessionExpired()
          } else {
            // Error de red: mantener token local y mostrar pantalla de acceso con opción reintentar
            _uiState.update {
              it.copy(
                authState = AuthState.Unauthenticated,
                loginError = "No se pudo verificar tu sesión: ${res.message}",
              )
            }
          }
        }
      }
    }
  }

  private fun applyAuthenticatedSession(
    repartidor: RepartidorDto,
    expiraEn: String,
    fcmRegistrado: Boolean,
  ) {
    val auth = AuthState.Authenticated(
      repartidor = repartidor,
      expiraEn = expiraEn,
      fcmRegistrado = fcmRegistrado,
    )
    _uiState.update {
      it.copy(
        authState = auth,
        connectionStatus = if (repartidor.conectado) ConnectionUiStatus.ONLINE else ConnectionUiStatus.OFFLINE,
        loginError = null,
        loginEmailError = null,
        loginPasswordError = null,
      )
    }
    attachAccountObservers(repartidor.id)
    if (repartidor.conectado && CourierLocationService.hasLocationPermission(app)) {
      CourierLocationService.start(app)
      syncOverlayState()
    } else if (!repartidor.conectado) {
      CourierLocationService.stop(app)
      FloatingOverlayService.stop(app)
    }
    startPollingIfEligible()
  }

  private fun attachAccountObservers(accountId: Long) {
    if (lastKnownAccountId == accountId && accountObserversJob?.isActive == true) return
    lastKnownAccountId = accountId
    accountObserversJob?.cancel()
    accountObserversJob = viewModelScope.launch {
      launch {
        repo.observePendingConfirmations(accountId).collect { list ->
          _uiState.update { it.copy(trips = it.trips.copy(pendingConfirmations = list)) }
        }
      }
      launch {
        repo.observePendingWithdrawal(accountId).collect { pending ->
          _uiState.update { it.copy(wallet = it.wallet.copy(pendingWithdrawal = pending)) }
        }
      }
    }
  }

  fun login(email: String, password: String) {
    val trimmedEmail = email.trim()
    if (trimmedEmail.isEmpty() || !trimmedEmail.contains("@")) {
      _uiState.update { it.copy(loginEmailError = "Ingresa un correo electrónico válido.", loginPasswordError = null) }
      return
    }
    if (password.isEmpty()) {
      _uiState.update { it.copy(loginPasswordError = "Ingresa tu contraseña.", loginEmailError = null) }
      return
    }
    viewModelScope.launch {
      _uiState.update {
        it.copy(loginLoading = true, loginError = null, loginEmailError = null, loginPasswordError = null)
      }
      // Si Firebase está configurado y no hay token pendiente, intentar obtenerlo antes del ingreso
      if (repo.prefsStore.current().pendingFcmToken.isNullOrBlank()) {
        FcmTokenHelper.fetchCurrentTokenOrNull(app)?.let { token ->
          repo.prefsStore.setPendingFcmToken(token)
        }
      }
      when (val res = repo.login(trimmedEmail, password)) {
        is ApiResult.Success -> {
          val data = res.data
          _uiState.update { it.copy(loginLoading = false) }
          applyAuthenticatedSession(data.repartidor, data.expiraEn, data.fcmRegistrado)
          loadTrips(silent = false)
          loadWallet(silent = true)
        }
        is ApiResult.Error -> {
          val msg = when {
            res.isUnauthorized -> "Correo o contraseña incorrectos. Verifica tus credenciales."
            res.isForbidden -> "Tu cuenta aún no está aprobada o se encuentra inhabilitada."
            res.isRateLimited -> res.message
            else -> res.summaryMessage()
          }
          _uiState.update {
            it.copy(
              loginLoading = false,
              loginError = msg,
              loginEmailError = res.firstFieldError("email"),
              loginPasswordError = res.firstFieldError("password"),
            )
          }
        }
      }
    }
  }

  fun updateServerDomain(rawInput: String, onResult: (Boolean, String?) -> Unit) {
    val normalized = ApiUrlNormalizer.normalizeToApiBaseUrl(rawInput)
    normalized.fold(
      onSuccess = { url ->
        viewModelScope.launch {
          repo.prefsStore.setApiBaseUrl(url)
          _uiState.update {
            it.copy(
              apiBaseUrl = url,
              serverError = null,
              snackMessage = "Servidor actualizado a ${ApiUrlNormalizer.displayDomain(url)}",
            )
          }
          onResult(true, null)
        }
      },
      onFailure = { err ->
        val message = err.message ?: "Dominio HTTPS inválido."
        _uiState.update { it.copy(serverError = message) }
        onResult(false, message)
      },
    )
  }

  fun logout() {
    viewModelScope.launch {
      stopDeliverySharingInternal(callApi = false)
      CourierLocationService.stop(app)
      FloatingOverlayService.stop(app)
      OfferAlertManager.clearAllOfferNotifications(app)
      pollingJob?.cancel()
      pollingJob = null

      val res = repo.logout()
      val msg = if (res is ApiResult.Error && res.isNetworkError) {
        "Sesión cerrada en este teléfono. La revocación en el servidor quedó pendiente por falta de red."
      } else {
        null
      }
      resetToUnauthenticated(msg)
    }
  }

  private fun handleSessionExpired() {
    stopDeliverySharingInternal(callApi = false)
    CourierLocationService.stop(app)
    FloatingOverlayService.stop(app)
    OfferAlertManager.clearAllOfferNotifications(app)
    pollingJob?.cancel()
    pollingJob = null
    resetToUnauthenticated("Tu sesión venció o fue revocada. Ingresa nuevamente.")
  }

  private fun resetToUnauthenticated(message: String?) {
    accountObserversJob?.cancel()
    lastKnownAccountId = 0L
    _uiState.update { state ->
      state.copy(
        authState = AuthState.Unauthenticated,
        connectionStatus = ConnectionUiStatus.OFFLINE,
        trips = TripsUiState(),
        wallet = WalletUiState(),
        loginError = message,
      )
    }
  }

  fun toggleConnection(targetOnline: Boolean) {
    if (_uiState.value.isTogglingConnection) return
    viewModelScope.launch {
      if (!targetOnline) {
        // Detener GPS y alertas locales inmediatamente al tocar Desconectarme
        stopDeliverySharingInternal(callApi = false)
        CourierLocationService.stop(app)
        FloatingOverlayService.stop(app)
        OfferAlertManager.clearAllOfferNotifications(app)
      }
      _uiState.update { it.copy(isTogglingConnection = true) }

      when (val res = repo.setConnected(targetOnline)) {
        is ApiResult.Success -> {
          val confirmed = res.data.conectado
          _uiState.update { state ->
            val updatedAuth = (state.authState as? AuthState.Authenticated)?.let {
              it.copy(repartidor = it.repartidor.copy(conectado = confirmed))
            } ?: state.authState
            state.copy(
              authState = updatedAuth,
              isTogglingConnection = false,
              connectionStatus = if (confirmed) ConnectionUiStatus.ONLINE else ConnectionUiStatus.OFFLINE,
              snackMessage = if (confirmed) "Ahora estás en línea." else "Te desconectaste correctamente.",
            )
          }
          if (confirmed && CourierLocationService.hasLocationPermission(app)) {
            CourierLocationService.start(app)
            syncOverlayState()
          }
          loadTrips(silent = true)
          startPollingIfEligible()
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) {
            handleSessionExpired()
            return@launch
          }
          _uiState.update {
            it.copy(
              isTogglingConnection = false,
              connectionStatus = if (!targetOnline) ConnectionUiStatus.DISCONNECT_PENDING else it.connectionStatus,
              snackMessage = if (!targetOnline) {
                "Desconexión pendiente: ${res.message}"
              } else {
                res.message
              },
            )
          }
        }
      }
    }
  }

  fun loadTrips(
    ofertaPrioritariaId: Int? = null,
    silent: Boolean = false,
    manualDispatchReview: Boolean = false,
  ) {
    if (_uiState.value.authState !is AuthState.Authenticated) return
    if (_uiState.value.trips.confirmingParadaId != null) return
    val revision = confirmationRevision
    viewModelScope.launch {
      if (!silent) {
        _uiState.update {
          it.copy(
            trips = it.trips.copy(
              isLoading = !manualDispatchReview,
              isRefreshingManual = manualDispatchReview,
              errorMessage = null,
            ),
          )
        }
      }

      var noticeFromReview: String? = null
      if (manualDispatchReview) {
        when (val review = repo.triggerDispatchReview()) {
          is ApiResult.Success -> {
            if (!review.data.actualizado) {
              noticeFromReview = "Alguna revisión de despachos quedó pendiente."
            }
          }
          is ApiResult.Error -> {
            if (review.isUnauthorized) {
              handleSessionExpired()
              return@launch
            }
            if (review.isForbidden) {
              noticeFromReview = "Conéctate para revisar despachos pendientes."
              // Consultar sesión para sincronizar disponibilidad real
              refreshSessionSilently()
            }
          }
        }
      }

      val res = repo.getTrips(ofertaPrioritariaId)
      // Una respuesta iniciada antes del recojo no debe restaurar pasos ya aceptados.
      if (revision != confirmationRevision) return@launch
      when (res) {
        is ApiResult.Success -> {
          val panel = res.data
          var priorityNotice = noticeFromReview
          if (ofertaPrioritariaId != null && panel.viaje == null) {
            val found = panel.ofertas.any { it.id == ofertaPrioritariaId }
            if (!found) {
              priorityNotice = "Esta oferta ya no está disponible"
            }
          }
          val keepSelectedOffer = _uiState.value.trips.selectedOfferId?.takeIf { sel ->
            panel.viaje == null && panel.ofertas.any { it.id == sel }
          }
          if (panel.viaje != null) {
            // Limpiar alertas activas cuando ya hay un viaje en curso
            OfferAlertManager.dismissActiveAlert()
            // Si el paso activo cambió, apagar el compartido de ubicación
            val activeStepId = panel.viaje.nextPendingStep?.id
            val currentShared = _uiState.value.trips.sharingParadaId
            if (currentShared != null && currentShared != activeStepId) {
              stopDeliverySharingInternal(callApi = false)
            }
          }
          _uiState.update { state ->
            state.copy(
              trips = state.trips.withTrip(panel.viaje).copy(
                requiresTripRefresh = false,
                isLoading = false,
                isRefreshingManual = false,
                ofertas = panel.ofertas,
                posicionMovil = panel.posicionMovil,
                errorMessage = null,
                noticeMessage = priorityNotice,
                selectedOfferId = keepSelectedOffer,
              ),
            )
          }
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) {
            handleSessionExpired()
            return@launch
          }
          _uiState.update { state ->
            state.copy(
              trips = state.trips.copy(
                isLoading = false,
                isRefreshingManual = false,
                errorMessage = if (!silent || (state.trips.ofertas.isEmpty() && state.trips.viajeActivo == null)) {
                  res.message
                } else {
                  state.trips.errorMessage
                },
              ),
            )
          }
        }
      }
    }
  }

  private fun refreshSessionSilently() {
    viewModelScope.launch {
      when (val res = repo.getSession()) {
        is ApiResult.Success -> {
          val s = res.data
          _uiState.update { state ->
            state.copy(
              authState = AuthState.Authenticated(s.repartidor, s.expiraEn, s.fcmRegistrado),
              connectionStatus = if (s.repartidor.conectado) ConnectionUiStatus.ONLINE else ConnectionUiStatus.OFFLINE,
            )
          }
        }
        is ApiResult.Error -> if (res.isUnauthorized) handleSessionExpired()
      }
    }
  }

  private fun startPollingIfEligible() {
    pollingJob?.cancel()
    if (!isScreenVisible) return
    val state = _uiState.value
    if (state.authState !is AuthState.Authenticated) return
    val shouldPoll = state.connectionStatus == ConnectionUiStatus.ONLINE || state.trips.viajeActivo != null
    if (!shouldPoll) return

    pollingJob = viewModelScope.launch {
      while (isScreenVisible && _uiState.value.authState is AuthState.Authenticated) {
        delay(12_000L)
        if (_uiState.value.connectionStatus == ConnectionUiStatus.DISCONNECT_PENDING) continue
        loadTrips(silent = true)
      }
    }
  }

  fun handleOfferNotificationTap(viajeId: Int, eventoId: Long? = null) {
    OfferAlertManager.dismissActiveAlert(eventoId)
    _uiState.update {
      it.copy(
        navigateToTripsSignal = it.navigateToTripsSignal + 1,
        trips = it.trips.copy(selectedOfferId = viajeId),
      )
    }
    loadTrips(ofertaPrioritariaId = viajeId, silent = false)
  }

  fun acceptOffer(oferta: OfertaDto) {
    val trips = _uiState.value.trips
    if (trips.acceptingOfferId != null || trips.viajeActivo != null || oferta !in trips.ofertas) return
    viewModelScope.launch {
      _uiState.update {
        it.copy(trips = it.trips.copy(acceptingOfferId = oferta.id, errorMessage = null, noticeMessage = null))
      }
      when (val res = repo.acceptOffer(oferta)) {
        is ApiResult.Success -> {
          OfferAlertManager.dismissActiveAlert()
          _uiState.update {
            it.copy(
              trips = it.trips.copy(acceptingOfferId = null, selectedOfferId = null, ofertas = emptyList()),
              snackMessage = "Viaje aceptado. Revisa el primer paso.",
            )
          }
          loadTrips(silent = false)
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) {
            handleSessionExpired()
            return@launch
          }
          _uiState.update {
            it.copy(
              trips = it.trips.copy(
                acceptingOfferId = null,
                noticeMessage = if (res.isValidation && res.fieldErrors.containsKey("viaje")) {
                  "La oferta cambió. Revisa los nuevos datos antes de aceptar."
                } else {
                  res.summaryMessage()
                },
              ),
            )
          }
          // Reconsultar siempre ante cambio de oferta o timeout para evitar doble aceptación
          loadTrips(ofertaPrioritariaId = oferta.id, silent = true)
        }
      }
    }
  }

  fun toggleOrder(order: ChecklistOrder) {
    _uiState.update { state ->
      val trips = state.trips
      val checklist = trips.checklist ?: return@update state
      val pending = trips.pendingConfirmations.any {
        it.viajeId == trips.viajeActivo?.id && it.paradaId == order.stepId
      }
      if (trips.confirmingParadaId != null || pending) return@update state
      state.copy(trips = trips.copy(checklist = checklist.toggle(order)))
    }
  }

  fun confirmCurrentStep(viajeId: Int, steps: List<PasoDto>) {
    val state = _uiState.value
    val trip = state.trips.viajeActivo ?: return
    if (trip.id != viajeId || steps.isEmpty() || steps != state.trips.confirmableSteps()) return
    confirmSteps(trip, steps)
  }

  fun retryPendingConfirmation(entity: PendingConfirmationEntity) {
    val state = _uiState.value
    val auth = state.authState as? AuthState.Authenticated ?: return
    val trip = state.trips.viajeActivo ?: return
    val step = trip.nextPendingStep ?: return
    if (entity.accountId != auth.repartidor.id || entity.viajeId != trip.id ||
      entity.paradaId != step.id || entity !in state.trips.pendingConfirmations) return
    confirmSteps(trip, listOf(step), entity)
  }

  private fun confirmSteps(
    trip: ViajeActivoDto,
    steps: List<PasoDto>,
    retry: PendingConfirmationEntity? = null,
    continueWith: ChecklistOrder? = null,
  ) {
    val auth = _uiState.value.authState as? AuthState.Authenticated ?: return
    if (_uiState.value.trips.confirmingParadaId != null) return
    confirmationRevision++
    viewModelScope.launch {
      _uiState.update {
        it.copy(trips = it.trips.copy(
          confirmingParadaId = steps.first().id, noticeMessage = null,
          isLoading = false, isRefreshingManual = false,
        ))
      }
      // Una confirmación por paso de la API, siempre en orden. Solo se encola el
      // paso en curso para no adelantar los siguientes si la conexión se corta.
      for (step in steps) {
        val current = _uiState.value
        if ((current.authState as? AuthState.Authenticated)?.repartidor?.id != auth.repartidor.id ||
          current.trips.viajeActivo?.id != trip.id) return@launch
        val result = if (retry != null) {
          repo.retryPendingConfirmation(retry)
        } else {
          repo.confirmStep(auth.repartidor.id, trip.id, step.id, step.confirmationIds)
        }
        if (_uiState.value.trips.viajeActivo?.id != trip.id) return@launch
        if (result is ApiResult.Error) {
          if (result.isUnauthorized) {
            handleSessionExpired()
            return@launch
          }
          val msg = when {
            result.isConflict -> "El recorrido cambió. Revisa el paso actualizado antes de confirmar."
            result.isNetworkError -> "Pendiente de sincronizar. Reintenta cuando tengas conexión."
            else -> result.summaryMessage()
          }
          _uiState.update {
            it.copy(trips = it.trips.copy(confirmingParadaId = null, noticeMessage = msg), snackMessage = msg)
          }
          if (result.isConflict || result.isNotFound) loadTrips(silent = false)
          return@launch
        }
        if (_uiState.value.trips.sharingParadaId == step.id) {
          stopDeliverySharingInternal(callApi = false)
        }
        // Conservar los pasos ya aceptados aunque falle la siguiente petición.
        _uiState.update { state ->
          state.copy(trips = state.trips.afterConfirmation(step))
        }
      }
      val finished = _uiState.value.trips.viajeActivo?.nextPendingStep == null
      _uiState.update {
        it.copy(
          trips = it.trips.copy(confirmingParadaId = null),
          snackMessage = when {
            finished -> "¡Viaje completado! Billetera actualizada."
            retry != null -> "Confirmación pendiente sincronizada."
            steps.first().isRecojo -> "Recojo confirmado."
            else -> "Entrega confirmada."
          },
        )
      }
      loadTrips(silent = false)
      if (finished) loadWallet(silent = true)
      if (continueWith != null) openSubstitutions(continueWith)
    }
  }

  fun toggleShareDeliveryLocation(viajeId: Int, paradaId: Int, enable: Boolean) {
    if (enable) {
      if (_uiState.value.connectionStatus != ConnectionUiStatus.ONLINE) {
        _uiState.update { it.copy(snackMessage = "Debes estar en línea para compartir ubicación.") }
        return
      }
      val telemetry = _uiState.value.telemetry
      val lat = telemetry.lastLat
      val lng = telemetry.lastLng
      if (lat == null || lng == null) {
        _uiState.update {
          it.copy(snackMessage = "Esperando señal GPS actual. Activa la ubicación en Diagnóstico.")
        }
        return
      }
      stopDeliverySharingInternal(callApi = false)
      _uiState.update { it.copy(trips = it.trips.copy(sharingParadaId = paradaId)) }
      deliveryShareJob = viewModelScope.launch {
        while (_uiState.value.trips.sharingParadaId == paradaId) {
          val cur = _uiState.value.telemetry
          val curLat = cur.lastLat ?: lat
          val curLng = cur.lastLng ?: lng
          val now = System.currentTimeMillis()
          val res = repo.shareDeliveryLocation(viajeId, paradaId, curLat, curLng, now)
          if (res is ApiResult.Error) {
            if (res.isUnauthorized) {
              handleSessionExpired()
              return@launch
            }
            if (res.isConflict || res.isNotFound) {
              _uiState.update {
                it.copy(
                  trips = it.trips.copy(sharingParadaId = null),
                  snackMessage = "Ya no es posible compartir ubicación para esta parada.",
                )
              }
              return@launch
            }
          }
          delay(10_000L)
        }
      }
    } else {
      stopDeliverySharingInternal(callApi = true, viajeId = viajeId, paradaId = paradaId)
    }
  }

  private fun stopDeliverySharingInternal(
    callApi: Boolean,
    viajeId: Int? = null,
    paradaId: Int? = null,
  ) {
    val activeViaje = viajeId ?: _uiState.value.trips.viajeActivo?.id
    val activeParada = paradaId ?: _uiState.value.trips.sharingParadaId
    deliveryShareJob?.cancel()
    deliveryShareJob = null
    _uiState.update { it.copy(trips = it.trips.copy(sharingParadaId = null)) }
    if (callApi && activeViaje != null && activeParada != null) {
      viewModelScope.launch {
        repo.hideDeliveryLocation(activeViaje, activeParada)
      }
    }
  }

  // ---- Billetera y retiros ----

  fun loadWallet(desde: String? = _uiState.value.wallet.desde, hasta: String? = _uiState.value.wallet.hasta, silent: Boolean = false) {
    if (_uiState.value.authState !is AuthState.Authenticated) return
    viewModelScope.launch {
      if (!silent) {
        _uiState.update { it.copy(wallet = it.wallet.copy(isLoading = true, errorMessage = null, desde = desde, hasta = hasta)) }
      }
      when (val res = repo.getWallet(desde, hasta)) {
        is ApiResult.Success -> {
          _uiState.update {
            it.copy(
              wallet = it.wallet.copy(
                isLoading = false,
                data = res.data,
                desde = desde,
                hasta = hasta,
                errorMessage = null,
              ),
            )
          }
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) {
            handleSessionExpired()
            return@launch
          }
          _uiState.update {
            it.copy(wallet = it.wallet.copy(isLoading = false, errorMessage = res.summaryMessage()))
          }
        }
      }
    }
  }

  fun requestWithdrawal(montoCentimos: Int, destino: String, existingKey: String? = null) {
    val auth = _uiState.value.authState as? AuthState.Authenticated ?: return
    if (_uiState.value.wallet.isSubmittingWithdrawal) return
    if (montoCentimos <= 0) {
      _uiState.update { it.copy(wallet = it.wallet.copy(withdrawalError = "Ingresa un monto mayor a S/ 0.00.")) }
      return
    }
    if (destino.trim().isEmpty()) {
      _uiState.update { it.copy(wallet = it.wallet.copy(withdrawalError = "Indica el destino del retiro (por ejemplo, Yape).")) }
      return
    }
    viewModelScope.launch {
      _uiState.update {
        it.copy(wallet = it.wallet.copy(isSubmittingWithdrawal = true, withdrawalError = null, withdrawalMessage = null))
      }
      when (val res = repo.requestWithdrawal(auth.repartidor.id, montoCentimos, destino, existingKey)) {
        is ApiResult.Success -> {
          _uiState.update {
            it.copy(
              wallet = it.wallet.copy(
                isSubmittingWithdrawal = false,
                withdrawalMessage = "Retiro registrado (${res.data.estado}).",
              ),
            )
          }
          loadWallet(silent = false)
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) {
            handleSessionExpired()
            return@launch
          }
          _uiState.update {
            it.copy(
              wallet = it.wallet.copy(
                isSubmittingWithdrawal = false,
                withdrawalError = if (res.isNetworkError) {
                  "Sin conexión. Guardamos tu clave UUID para reintentar sin duplicar el retiro."
                } else {
                  res.summaryMessage()
                },
              ),
            )
          }
        }
      }
    }
  }

  fun clearWalletFeedback() {
    _uiState.update { it.copy(wallet = it.wallet.copy(withdrawalError = null, withdrawalMessage = null)) }
  }

  fun discardPendingWithdrawal(claveUuid: String) {
    viewModelScope.launch { repo.discardPendingWithdrawal(claveUuid) }
  }

  // ---- FCM y diagnóstico ----

  fun registerOrRefreshFcm() {
    viewModelScope.launch {
      _uiState.update { it.copy(fcmBusy = true) }
      val token = FcmTokenHelper.fetchCurrentTokenOrNull(app)
      if (token == null) {
        _uiState.update {
          it.copy(
            fcmBusy = false,
            snackMessage = if (FcmTokenHelper.isFirebaseConfigured(app)) {
              "No se pudo obtener el token FCM en este momento."
            } else {
              "Agrega google-services.json del proyecto del servidor para registrar FCM."
            },
          )
        }
        return@launch
      }
      when (val res = repo.updateFcmToken(token)) {
        is ApiResult.Success -> {
          _uiState.update { state ->
            val updatedAuth = (state.authState as? AuthState.Authenticated)?.copy(fcmRegistrado = res.data.fcmRegistrado)
              ?: state.authState
            state.copy(
              authState = updatedAuth,
              fcmBusy = false,
              snackMessage = "Token FCM registrado en el servidor.",
            )
          }
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) handleSessionExpired()
          else _uiState.update { it.copy(fcmBusy = false, snackMessage = res.summaryMessage()) }
        }
      }
    }
  }

  fun removeFcmRegistration() {
    viewModelScope.launch {
      _uiState.update { it.copy(fcmBusy = true) }
      when (val res = repo.updateFcmToken(null)) {
        is ApiResult.Success -> {
          _uiState.update { state ->
            val updatedAuth = (state.authState as? AuthState.Authenticated)?.copy(fcmRegistrado = res.data.fcmRegistrado)
              ?: state.authState
            state.copy(
              authState = updatedAuth,
              fcmBusy = false,
              snackMessage = "Registro FCM retirado.",
            )
          }
        }
        is ApiResult.Error -> {
          if (res.isUnauthorized) handleSessionExpired()
          else _uiState.update { it.copy(fcmBusy = false, snackMessage = res.summaryMessage()) }
        }
      }
    }
  }

  private fun syncPendingFcmIfAvailable() {
    viewModelScope.launch {
      val auth = _uiState.value.authState as? AuthState.Authenticated ?: return@launch
      val pending = repo.prefsStore.current().pendingFcmToken
      if (!pending.isNullOrBlank() && !auth.fcmRegistrado) {
        val res = repo.updateFcmToken(pending)
        if (res is ApiResult.Success) {
          _uiState.update { state ->
            val upd = (state.authState as? AuthState.Authenticated)?.copy(fcmRegistrado = res.data.fcmRegistrado)
              ?: state.authState
            state.copy(authState = upd)
          }
        }
      }
    }
  }

  fun setOverlayEnabled(enabled: Boolean) {
    viewModelScope.launch {
      val allowed = Settings.canDrawOverlays(app)
      if (enabled && !allowed) {
        _uiState.update { it.copy(snackMessage = "Autoriza 'Sobre otras apps' antes de activar el acceso flotante.") }
        return@launch
      }
      repo.prefsStore.setOverlayEnabled(enabled)
      if (enabled && _uiState.value.connectionStatus == ConnectionUiStatus.ONLINE) {
        FloatingOverlayService.startIfAllowed(app)
      } else {
        FloatingOverlayService.stop(app)
      }
    }
  }

  private fun syncOverlayState() {
    val state = _uiState.value
    val allowed = Settings.canDrawOverlays(app)
    if (state.overlayEnabled && allowed && state.connectionStatus == ConnectionUiStatus.ONLINE) {
      FloatingOverlayService.startIfAllowed(app)
    } else {
      FloatingOverlayService.stop(app)
    }
  }

  fun setAlertSoundEnabled(enabled: Boolean) {
    viewModelScope.launch { repo.prefsStore.setAlertSoundEnabled(enabled) }
  }

  fun setAlertVibrationEnabled(enabled: Boolean) {
    viewModelScope.launch { repo.prefsStore.setAlertVibrationEnabled(enabled) }
  }

  fun triggerLocalTestAlert() {
    val s = _uiState.value
    OfferAlertManager.triggerLocalTestAlert(
      context = app,
      soundEnabled = s.alertSoundEnabled,
      vibrationEnabled = s.alertVibrationEnabled,
    )
    _uiState.update { it.copy(snackMessage = "Prueba local iniciada. Puedes bloquear la pantalla.") }
  }

  fun refreshDiagnostics() {
    val snap = DeviceDiagnosticsInspector.inspect(app, _uiState.value.telemetry.isRunning)
    _uiState.update { it.copy(diagnostics = snap) }
  }

  fun onLocationPermissionGranted() {
    refreshDiagnostics()
    if (_uiState.value.connectionStatus == ConnectionUiStatus.ONLINE) {
      CourierLocationService.start(app)
    }
  }

  fun consumeSnackMessage() {
    _uiState.update { it.copy(snackMessage = null) }
  }

  fun clearTripNotice() {
    _uiState.update { it.copy(trips = it.trips.copy(noticeMessage = null)) }
  }

  fun silenceAlert() = OfferAlertManager.silenceActiveAlert()

  fun dismissAlert() = OfferAlertManager.dismissActiveAlert()
}
