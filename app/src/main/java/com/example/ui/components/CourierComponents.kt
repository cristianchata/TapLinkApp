package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.network.ApiUrlNormalizer
import com.example.notifications.ForegroundOfferAlert
import com.example.ui.ConnectionUiStatus
import com.example.ui.theme.LocalTapLinkColors

@Composable
fun ConnectionStatusPill(
  status: ConnectionUiStatus,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val ext = LocalTapLinkColors.current
  val (bg, fg, icon, label) = when (status) {
    ConnectionUiStatus.ONLINE -> Quad(
      ext.successContainer,
      ext.successAccent,
      Icons.Rounded.RadioButtonChecked,
      stringResource(R.string.status_online),
    )
    ConnectionUiStatus.DISCONNECT_PENDING -> Quad(
      ext.warnContainer,
      ext.warnAccent,
      Icons.Outlined.Sync,
      stringResource(R.string.status_disconnect_pending),
    )
    ConnectionUiStatus.OFFLINE -> Quad(
      MaterialTheme.colorScheme.surfaceVariant,
      MaterialTheme.colorScheme.onSurfaceVariant,
      Icons.Outlined.CloudOff,
      stringResource(R.string.status_offline),
    )
  }

  Surface(
    shape = RoundedCornerShape(50),
    color = bg,
    border = BorderStroke(1.dp, fg.copy(alpha = 0.25f)),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(50))
      .clickable(onClick = onClick)
      .semantics { contentDescription = "Estado: $label. Toca para ver diagnóstico y permisos." }
      .testTag("connection_status_pill"),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = fg,
        modifier = Modifier.size(16.dp),
      )
      Spacer(Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = fg,
      )
    }
  }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun StatusTag(
  text: String,
  containerColor: Color,
  contentColor: Color,
  icon: ImageVector? = null,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = containerColor,
    modifier = modifier,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(4.dp))
      }
      Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = contentColor,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

data class MapPlotPoint(
  val lat: Double,
  val lng: Double,
  val isPickup: Boolean,
  val isApproximateZone: Boolean = false,
  val isCompleted: Boolean = false,
  val label: String = "",
)

/**
 * Mapa esquemático minimalista en Canvas (sin requerir API key externa).
 * Muestra recojos, zonas aproximadas en ofertas o coordenadas exactas en viajes activos,
 * línea punteada de ruta y posición actual del repartidor.
 */
@Composable
fun RouteSchematicMap(
  points: List<MapPlotPoint>,
  courierLat: Double? = null,
  courierLng: Double? = null,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val ext = LocalTapLinkColors.current
  val hasCourier = courierLat != null && courierLng != null

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = colors.surfaceVariant.copy(alpha = 0.65f),
    border = BorderStroke(1.dp, ext.subtleBorder),
    modifier = modifier
      .fillMaxWidth()
      .height(172.dp)
      .semantics {
        contentDescription = "Mapa esquemático de la ruta con ${points.size} puntos"
      },
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      Canvas(modifier = Modifier.fillMaxSize().padding(22.dp)) {
        // Grilla sutil estilo cartografía minimalista
        val gridStep = 40.dp.toPx()
        var gx = 0f
        while (gx < size.width) {
          drawLine(
            color = colors.outline.copy(alpha = 0.25f),
            start = Offset(gx, 0f),
            end = Offset(gx, size.height),
            strokeWidth = 1.dp.toPx(),
          )
          gx += gridStep
        }
        var gy = 0f
        while (gy < size.height) {
          drawLine(
            color = colors.outline.copy(alpha = 0.25f),
            start = Offset(0f, gy),
            end = Offset(size.width, gy),
            strokeWidth = 1.dp.toPx(),
          )
          gy += gridStep
        }

        if (points.isEmpty()) return@Canvas

        val allLats = points.map { it.lat } + listOfNotNull(courierLat)
        val allLngs = points.map { it.lng } + listOfNotNull(courierLng)
        val minLat = allLats.minOrNull() ?: 0.0
        val maxLat = allLats.maxOrNull() ?: 0.0
        val minLng = allLngs.minOrNull() ?: 0.0
        val maxLng = allLngs.maxOrNull() ?: 0.0
        val latSpan = (maxLat - minLat).takeIf { it > 0.0001 } ?: 0.01
        val lngSpan = (maxLng - minLng).takeIf { it > 0.0001 } ?: 0.01

        fun toOffset(lat: Double, lng: Double): Offset {
          val nx = if (allLngs.distinct().size == 1) 0.5f else ((lng - minLng) / lngSpan).toFloat()
          val ny = if (allLats.distinct().size == 1) 0.5f else (1f - ((lat - minLat) / latSpan).toFloat())
          val padX = 16.dp.toPx()
          val padY = 16.dp.toPx()
          return Offset(
            x = padX + nx * (size.width - padX * 2f).coerceAtLeast(1f),
            y = padY + ny * (size.height - padY * 2f).coerceAtLeast(1f),
          )
        }

        val plotted = points.map { it to toOffset(it.lat, it.lng) }

        // Línea punteada entre paradas en orden
        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
        for (i in 0 until plotted.size - 1) {
          drawLine(
            color = colors.onSurfaceVariant.copy(alpha = 0.55f),
            start = plotted[i].second,
            end = plotted[i + 1].second,
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = dash,
          )
        }

        // Posición privada del repartidor si existe
        if (hasCourier) {
          val cOffset = toOffset(courierLat!!, courierLng!!)
          drawCircle(
            color = colors.primary.copy(alpha = 0.2f),
            radius = 16.dp.toPx(),
            center = cOffset,
          )
          drawCircle(
            color = Color.White,
            radius = 7.dp.toPx(),
            center = cOffset,
          )
          drawCircle(
            color = colors.primary,
            radius = 5.dp.toPx(),
            center = cOffset,
          )
        }

        // Paradas (recojo = azul, entrega aproximada = círculo translúcido verde, entrega exacta = pin verde)
        plotted.forEach { (pt, pos) ->
          val dotColor = when {
            pt.isCompleted -> colors.onSurfaceVariant.copy(alpha = 0.45f)
            pt.isPickup -> ext.pickupAccent
            else -> colors.primary
          }
          if (pt.isApproximateZone) {
            drawCircle(
              color = dotColor.copy(alpha = 0.16f),
              radius = 24.dp.toPx(),
              center = pos,
            )
            drawCircle(
              color = dotColor.copy(alpha = 0.6f),
              radius = 24.dp.toPx(),
              center = pos,
              style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash),
            )
          }
          drawCircle(
            color = Color.White,
            radius = 9.dp.toPx(),
            center = pos,
          )
          drawCircle(
            color = dotColor,
            radius = 6.5.dp.toPx(),
            center = pos,
          )
        }
      }

      // Leyenda compacta inferior
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(horizontal = 12.dp, vertical = 8.dp)
          .background(colors.surface.copy(alpha = 0.88f), RoundedCornerShape(50))
          .padding(horizontal = 10.dp, vertical = 4.dp),
      ) {
        LegendDot(color = ext.pickupAccent, label = "Recojo")
        LegendDot(
          color = colors.primary,
          label = if (points.any { it.isApproximateZone }) "Zona aprox." else "Entrega",
        )
        if (hasCourier) {
          LegendDot(color = colors.primary, label = "Tú", outlined = true)
        }
      }
    }
  }
}

@Composable
private fun LegendDot(color: Color, label: String, outlined: Boolean = false) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Box(
      modifier = Modifier
        .size(8.dp)
        .clip(CircleShape)
        .background(if (outlined) color.copy(alpha = 0.35f) else color),
    )
    Spacer(Modifier.width(4.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
fun ForegroundOfferAlertBanner(
  alert: ForegroundOfferAlert?,
  onViewOffer: (Int) -> Unit,
  onSilence: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = alert != null,
    enter = slideInVertically { -it } + fadeIn(),
    exit = slideOutVertically { -it } + fadeOut(),
    modifier = modifier,
  ) {
    if (alert != null) {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp)
          .testTag("foreground_offer_alert"),
      ) {
        Column(modifier = Modifier.padding(16.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Outlined.NotificationsActive,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primaryContainer,
              modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = alert.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
              )
              Text(
                text = alert.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.85f),
              )
            }
          }
          Spacer(Modifier.height(12.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { onViewOffer(alert.viajeId) },
              colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("alert_view_offer_button"),
            ) {
              Text(stringResource(R.string.action_view_offer))
            }
            OutlinedButton(
              onClick = onSilence,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.4f)),
              modifier = Modifier
                .height(48.dp)
                .testTag("alert_silence_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.NotificationsOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                stringResource(R.string.action_silence),
                color = MaterialTheme.colorScheme.inverseOnSurface,
              )
            }
            TextButton(
              onClick = onDismiss,
              modifier = Modifier.height(48.dp),
            ) {
              Text(
                stringResource(R.string.action_close),
                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun EmptyStateCard(
  icon: ImageVector,
  title: String,
  message: String,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, LocalTapLinkColors.current.subtleBorder),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(56.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.surfaceVariant),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(28.dp),
        )
      }
      Spacer(Modifier.height(14.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(Modifier.height(6.dp))
      Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (actionLabel != null && onAction != null) {
        Spacer(Modifier.height(18.dp))
        Button(
          onClick = onAction,
          modifier = Modifier.height(48.dp),
        ) {
          Text(actionLabel)
        }
      }
    }
  }
}

@Composable
fun ErrorRetryCard(
  message: String,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.errorContainer,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Outlined.ErrorOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
          text = message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(Modifier.height(10.dp))
      OutlinedButton(
        onClick = onRetry,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.4f)),
        modifier = Modifier.height(48.dp).testTag("retry_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Refresh,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
          stringResource(R.string.action_retry),
          color = MaterialTheme.colorScheme.onErrorContainer,
        )
      }
    }
  }
}

@Composable
fun NoticeBanner(
  message: String,
  isWarning: Boolean = true,
  onDismiss: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val ext = LocalTapLinkColors.current
  val bg = if (isWarning) ext.warnContainer else ext.successContainer
  val fg = if (isWarning) ext.warnAccent else ext.successAccent
  val icon = if (isWarning) Icons.Rounded.Schedule else Icons.Rounded.CheckCircle

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = bg,
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(10.dp))
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = fg,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.weight(1f),
      )
      if (onDismiss != null) {
        TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
          Text("OK", color = fg, style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}

@Composable
fun ServerConfigDialog(
  currentBaseUrl: String,
  onDismiss: () -> Unit,
  onSave: (String, (Boolean, String?) -> Unit) -> Unit,
) {
  var domain by remember(currentBaseUrl) {
    mutableStateOf(ApiUrlNormalizer.displayDomain(currentBaseUrl))
  }
  var error by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
    title = { Text(stringResource(R.string.login_server_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.login_server_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = domain,
          onValueChange = {
            domain = it
            error = null
          },
          singleLine = true,
          label = { Text("Dominio HTTPS") },
          placeholder = { Text("reparto.taplink.test") },
          isError = error != null,
          supportingText = error?.let { msg -> { Text(msg) } },
          modifier = Modifier.fillMaxWidth().testTag("server_domain_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(domain) { ok, err ->
            if (ok) onDismiss() else error = err
          }
        },
        modifier = Modifier.height(48.dp).testTag("save_server_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
