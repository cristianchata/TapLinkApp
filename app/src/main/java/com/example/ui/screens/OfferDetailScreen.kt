package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.data.model.CourierFormatters
import com.example.data.model.OfertaDto
import com.example.data.model.PosicionDto
import com.example.ui.components.MapPlotPoint
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RouteSchematicMap
import com.example.ui.components.StatusTag
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalTapLinkColors

@Composable
fun OfferDetailScreen(
  oferta: OfertaDto,
  posicionMovil: PosicionDto?,
  isAccepting: Boolean,
  noticeMessage: String?,
  onBack: () -> Unit,
  onAccept: (OfertaDto) -> Unit,
) {
  BackHandler(onBack = onBack)
  val ext = LocalTapLinkColors.current

  val mapPoints = oferta.puntos.mapNotNull { pt ->
    val lat = pt.latDouble ?: return@mapNotNull null
    val lng = pt.lngDouble ?: return@mapNotNull null
    MapPlotPoint(
      lat = lat,
      lng = lng,
      isPickup = pt.isRecojo,
      isApproximateZone = pt.isEntrega,
      label = pt.nombre ?: "Zona de entrega",
    )
  }

  Column(modifier = Modifier.fillMaxSize()) {
    // Cabecera compacta
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("offer_detail_back")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Oferta #${oferta.id}",
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = "${oferta.recojos} recojo(s) · ${oferta.destinosCount} destino(s)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    LazyColumn(
      verticalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier
        .weight(1f)
        .padding(horizontal = 16.dp),
    ) {
      if (!noticeMessage.isNullOrBlank()) {
        item { NoticeBanner(message = noticeMessage) }
      }

      item {
        RouteSchematicMap(
          points = mapPoints,
          courierLat = posicionMovil?.latitud,
          courierLng = posicionMovil?.longitud,
        )
      }

      // Desglose de ganancia
      item {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(18.dp),
          ) {
            Row(
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Ganancia neta", style = MaterialTheme.typography.titleMedium)
              Text(
                text = CourierFormatters.formatPen(oferta.gananciaCentimos),
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = JetBrainsMono,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            HorizontalDivider(color = ext.subtleBorder)
            FinanceRow("Tarifa bruta", CourierFormatters.formatPen(oferta.brutoCentimos))
            FinanceRow(
              "Comisión (${CourierFormatters.formatCommissionPct(oferta.comisionDeliveryBp)})",
              "- ${CourierFormatters.formatPen(oferta.comisionDeliveryCentimos)}",
            )
            FinanceRow(
              "Distancia estimada",
              CourierFormatters.formatDistance(oferta.distanciaM, oferta.calculandoRuta),
              icon = Icons.Rounded.Route,
            )
            if (oferta.paradasCount != oferta.pasosCount) {
              Text(
                text = "Incluye adicional agrupado: ${oferta.pasosCount} pasos físicos (${oferta.paradasCount} paradas internas).",
                style = MaterialTheme.typography.bodySmall,
                color = ext.warnAccent,
              )
            }
          }
        }
      }

      item {
        Text(
          text = "Puntos del recorrido",
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.padding(top = 4.dp),
        )
      }

      itemsIndexed(oferta.puntos) { idx, pt ->
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, ext.subtleBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(14.dp),
          ) {
            Icon(
              imageVector = if (pt.isRecojo) Icons.Outlined.Storefront else Icons.Outlined.LocationOn,
              contentDescription = null,
              tint = if (pt.isRecojo) ext.pickupAccent else MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = if (pt.isRecojo) {
                    "${idx + 1}. Recojo · ${pt.nombre ?: oferta.origen}"
                  } else {
                    "${idx + 1}. Entrega (zona aproximada)"
                  },
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              Spacer(Modifier.height(2.dp))
              Text(
                text = if (pt.isRecojo) {
                  pt.direccion ?: oferta.direccion
                } else {
                  "La dirección exacta, productos y contacto se revelan al aceptar."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (pt.conAdicional == true) {
                Spacer(Modifier.height(6.dp))
                StatusTag(
                  text = "Con adicional agrupado",
                  containerColor = ext.warnContainer,
                  contentColor = ext.warnAccent,
                  icon = Icons.Rounded.AddCircleOutline,
                )
              }
            }
          }
        }
      }

      item { Spacer(Modifier.height(12.dp)) }
    }

    // Botón fijo inferior de aceptación manual expresa
    Surface(
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, ext.subtleBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Button(
          onClick = { onAccept(oferta) },
          enabled = !isAccepting,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("accept_trip_button"),
        ) {
          if (isAccepting) {
            CircularProgressIndicator(
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text("Aceptando...")
          } else {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              "${stringResource(R.string.action_accept_trip)} · ${CourierFormatters.formatPen(oferta.gananciaCentimos)}",
              style = MaterialTheme.typography.titleMedium,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun FinanceRow(
  label: String,
  value: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
  Row(
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      fontFamily = JetBrainsMono,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}
