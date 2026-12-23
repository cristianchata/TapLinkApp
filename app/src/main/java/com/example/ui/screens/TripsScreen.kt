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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeliveryDining
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PendingConfirmationEntity
import com.example.data.model.CourierFormatters
import com.example.data.model.OfertaDto
import com.example.ui.ConnectionUiStatus
import com.example.ui.TripsUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusTag
import com.example.ui.theme.JetBrainsMono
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
  onOpenOffer: (Int) -> Unit,
  onCloseOffer: () -> Unit,
  onAcceptOffer: (OfertaDto) -> Unit,
  onConfirmStep: (Int, Int, List<Int>) -> Unit,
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
        viaje = activeTrip,
        posicionMovil = tripsState.posicionMovil,
        confirmingParadaId = tripsState.confirmingParadaId,
        sharingParadaId = tripsState.sharingParadaId,
        isOnline = connectionStatus == ConnectionUiStatus.ONLINE,
        pendingConfirmations = tripsState.pendingConfirmations,
        noticeMessage = tripsState.noticeMessage,
        onRefresh = onRefresh,
        onConfirmStep = onConfirmStep,
        onRetryPending = onRetryPending,
        onToggleShareLocation = onToggleShareLocation,
        onDismissNotice = onDismissNotice,
      )
    }
    return
  }

  // Si hay una oferta seleccionada, mostrar el detalle de la oferta concreta
  val selectedOffer = tripsState.selectedOfferId?.let { id ->
    tripsState.ofertas.firstOrNull { it.id == id }
  }
  if (selectedOffer != null) {
    OfferDetailScreen(
      oferta = selectedOffer,
      posicionMovil = tripsState.posicionMovil,
      isAccepting = tripsState.acceptingOfferId == selectedOffer.id,
      noticeMessage = tripsState.noticeMessage,
      onBack = onCloseOffer,
      onAccept = onAcceptOffer,
    )
    return
  }

  // Lista principal de ofertas y estado de turno
  Column(modifier = Modifier.fillMaxSize()) {
    TripsTopBar(
      courierName = courierName,
      connectionStatus = connectionStatus,
      onOpenDiagnostics = onOpenDiagnostics,
    )

    LazyColumn(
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
              onClick = { onOpenOffer(oferta.id) },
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

@Composable
private fun OfferCard(
  oferta: OfertaDto,
  onClick: () -> Unit,
) {
  val ext = LocalTapLinkColors.current

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.subtleBorder),
    modifier = Modifier.fillMaxWidth().testTag("offer_card_${oferta.id}"),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.padding(16.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = oferta.origen,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = oferta.direccion,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = CourierFormatters.formatPen(oferta.gananciaCentimos),
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = JetBrainsMono,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "neto",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      HorizontalDivider(color = ext.subtleBorder)

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        OfferMetricPill(
          icon = Icons.Outlined.Storefront,
          label = "${oferta.recojos} recojo${if (oferta.recojos == 1) "" else "s"}",
        )
        OfferMetricPill(
          icon = Icons.Outlined.LocationOn,
          label = "${oferta.destinosCount} destino${if (oferta.destinosCount == 1) "" else "s"}",
        )
        OfferMetricPill(
          icon = Icons.Rounded.Route,
          label = CourierFormatters.formatDistance(oferta.distanciaM, oferta.calculandoRuta),
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
      ) {
        if (oferta.hasAdicional) {
          StatusTag(
            text = "Con adicional",
            containerColor = ext.warnContainer,
            contentColor = ext.warnAccent,
            icon = Icons.Rounded.AddCircleOutline,
          )
        } else {
          Text(
            text = "Comisión ${CourierFormatters.formatCommissionPct(oferta.comisionDeliveryBp)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "Revisar oferta",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(Modifier.width(4.dp))
          Icon(
            Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun OfferMetricPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(15.dp),
    )
    Spacer(Modifier.width(4.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
