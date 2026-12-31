package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PendingConfirmationEntity
import com.example.data.model.ChecklistOrder
import com.example.data.model.OfertaDto
import com.example.data.model.PasoDto
import com.example.ui.ConnectionUiStatus
import com.example.ui.TripsUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.NoticeBanner
import com.example.ui.theme.LocalTapLinkColors

@Composable
fun TripsScreen(
  courierName: String,
  connectionStatus: ConnectionUiStatus,
  isTogglingConnection: Boolean,
  tripsState: TripsUiState,
  onOpenDiagnostics: () -> Unit,
  onToggleConnection: (Boolean) -> Unit,
  onRefresh: () -> Unit,
  onAcceptOffer: (OfertaDto) -> Unit,
  onToggleOrder: (ChecklistOrder) -> Unit,
  onSubstitute: (Int, Int) -> Unit,
  onQuoteSubstitutions: (List<Map<String, Any?>>) -> Unit,
  onConfirmSubstitutions: (String) -> Unit,
  onCloseSubstitutions: () -> Unit,
  onConfirmStep: (Int, List<PasoDto>) -> Unit,
  onRetryPending: (PendingConfirmationEntity) -> Unit,
  onToggleShareLocation: (Int, Int, Boolean) -> Unit,
  onDismissNotice: () -> Unit,
) {
  // Si hay viaje activo, abrir el paso pendiente directamente
  val activeTrip = tripsState.viajeActivo
  if (activeTrip != null) {
    Column(modifier = Modifier.fillMaxSize()) {
      TripsTopBar(
        courierName = courierName,
        connectionStatus = connectionStatus,
        onOpenDiagnostics = onOpenDiagnostics,
      )
      ActiveTripContent(
        trips = tripsState,
        isOnline = connectionStatus == ConnectionUiStatus.ONLINE,
        onRefresh = onRefresh,
        onToggleOrder = onToggleOrder,
        onSubstitute = onSubstitute,
        onQuoteSubstitutions = onQuoteSubstitutions,
        onConfirmSubstitutions = onConfirmSubstitutions,
        onCloseSubstitutions = onCloseSubstitutions,
        onConfirmStep = onConfirmStep,
        onRetryPending = onRetryPending,
        onToggleShareLocation = onToggleShareLocation,
        onDismissNotice = onDismissNotice,
      )
    }
    return
  }

  val listState = rememberLazyListState()
  val target = tripsState.ofertas.indexOfFirst { it.id == tripsState.selectedOfferId }
  LaunchedEffect(tripsState.selectedOfferId, target >= 0, tripsState.noticeMessage, tripsState.errorMessage) {
    when {
      !tripsState.noticeMessage.isNullOrBlank() || !tripsState.errorMessage.isNullOrBlank() ->
        listState.scrollToItem(0)
      // Sin avisos, solo el turno y el título preceden a las ofertas.
      target >= 0 -> listState.scrollToItem(2 + target)
    }
  }
  Column(modifier = Modifier.fillMaxSize()) {
    TripsTopBar(
      courierName = courierName,
      connectionStatus = connectionStatus,
      onOpenDiagnostics = onOpenDiagnostics,
    )

    LazyColumn(
      state = listState,
      verticalArrangement = Arrangement.spacedBy(12.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      // Control rápido de turno / disponibilidad
      item {
        ShiftControlCard(
          connectionStatus = connectionStatus,
          isBusy = isTogglingConnection,
          onToggle = onToggleConnection,
        )
      }

      if (!tripsState.noticeMessage.isNullOrBlank()) {
        item {
          NoticeBanner(message = tripsState.noticeMessage, onDismiss = onDismissNotice)
        }
      }

      if (!tripsState.errorMessage.isNullOrBlank()) {
        item {
          ErrorRetryCard(
            message = tripsState.errorMessage,
            onRetry = onRefresh,
          )
        }
      }

      // Encabezado de ofertas
      item {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
          Text(
            text = "Ofertas disponibles",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
          )
          if (tripsState.isRefreshingManual) {
            CircularProgressIndicator(
              strokeWidth = 2.dp,
              modifier = Modifier.padding(end = 12.dp).size(18.dp),
            )
          }
          IconButton(
            onClick = onRefresh,
            modifier = Modifier.testTag("refresh_offers_button"),
          ) {
            Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
          }
        }
      }

      when {
        tripsState.isLoading && tripsState.ofertas.isEmpty() -> {
          item {
            Surface(
              shape = RoundedCornerShape(20.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, LocalTapLinkColors.current.subtleBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(28.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                Spacer(Modifier.height(12.dp))
                Text("Buscando ofertas...", style = MaterialTheme.typography.titleMedium)
                Text(
                  "Consultando viajes disponibles en tu zona",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        connectionStatus == ConnectionUiStatus.OFFLINE && tripsState.ofertas.isEmpty() -> {
          item {
            EmptyStateCard(
              icon = Icons.Outlined.CloudOff,
              title = "Estás desconectado",
              message = "Conéctate para compartir tu disponibilidad y recibir ofertas de reparto.",
              actionLabel = stringResource(R.string.action_connect),
              onAction = { onToggleConnection(true) },
            )
          }
        }

        tripsState.ofertas.isEmpty() && tripsState.errorMessage == null -> {
          item {
            EmptyStateCard(
              icon = Icons.Outlined.DeliveryDining,
              title = "Sin ofertas por ahora",
              message = "Mantente en línea. Te avisaremos apenas haya un nuevo viaje disponible.",
              actionLabel = stringResource(R.string.action_refresh),
              onAction = onRefresh,
            )
          }
        }

        else -> {
          items(tripsState.ofertas, key = { it.id }) { oferta ->
            OfferCard(
              oferta = oferta,
              acceptingOfferId = tripsState.acceptingOfferId,
              onAccept = { onAcceptOffer(oferta) },
            )
          }
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}

@Composable
private fun TripsTopBar(
  courierName: String,
  connectionStatus: ConnectionUiStatus,
  onOpenDiagnostics: () -> Unit,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .fillMaxWidth()
      .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = stringResource(R.string.nav_trips),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = courierName,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    ConnectionStatusPill(
      status = connectionStatus,
      onClick = onOpenDiagnostics,
    )
  }
}

@Composable
private fun ShiftControlCard(
  connectionStatus: ConnectionUiStatus,
  isBusy: Boolean,
  onToggle: (Boolean) -> Unit,
) {
  val ext = LocalTapLinkColors.current
  val isOnline = connectionStatus == ConnectionUiStatus.ONLINE
  val isPending = connectionStatus == ConnectionUiStatus.DISCONNECT_PENDING

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = if (isOnline) ext.successContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface,
    border = BorderStroke(
      1.dp,
      if (isOnline) ext.successAccent.copy(alpha = 0.3f) else ext.subtleBorder,
    ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(14.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = when {
            isPending -> "Desconexión pendiente"
            isOnline -> "Recibiendo ofertas"
            else -> "Turno en pausa"
          },
          style = MaterialTheme.typography.titleMedium,
          color = if (isOnline) ext.successAccent else MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = when {
            isPending -> "GPS detenido. Reintenta confirmar con el servidor."
            isOnline -> "Tu posición se actualiza durante el turno"
            else -> "Activa tu conexión para empezar a repartir"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(Modifier.width(12.dp))
      if (isOnline || isPending) {
        OutlinedButton(
          onClick = { onToggle(false) },
          enabled = !isBusy,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.height(48.dp).testTag("disconnect_button"),
        ) {
          if (isBusy) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
          } else {
            Text(stringResource(R.string.action_disconnect))
          }
        }
      } else {
        Button(
          onClick = { onToggle(true) },
          enabled = !isBusy,
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
          modifier = Modifier.height(48.dp).testTag("connect_button"),
        ) {
          if (isBusy) {
            CircularProgressIndicator(
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(16.dp),
            )
          } else {
            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_connect))
          }
        }
      }
    }
  }
}
