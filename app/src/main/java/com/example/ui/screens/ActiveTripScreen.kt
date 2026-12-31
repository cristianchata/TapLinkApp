package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PendingConfirmationEntity
import com.example.data.model.ChecklistOrder
import com.example.data.model.CourierFormatters
import com.example.data.model.LineaDto
import com.example.data.model.OrderChecklist
import com.example.data.model.PasoDto
import com.example.ui.TripsUiState
import com.example.ui.components.MapPlotPoint
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RouteSchematicMap
import com.example.ui.components.StatusTag
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalTapLinkColors
import com.example.util.ExternalIntents

@Composable
fun ActiveTripContent(
  trips: TripsUiState,
  isOnline: Boolean,
  onRefresh: () -> Unit,
  onToggleOrder: (ChecklistOrder) -> Unit,
  onSubstitute: (ChecklistOrder) -> Unit = {},
  onConfirmEarlier: (ChecklistOrder) -> Unit = {},
  onConfirmStep: (viajeId: Int, steps: List<PasoDto>) -> Unit,
  onRetryPending: (PendingConfirmationEntity) -> Unit,
  onToggleShareLocation: (viajeId: Int, paradaId: Int, enable: Boolean) -> Unit,
  onDismissNotice: () -> Unit,
  listState: LazyListState = rememberLazyListState(),
) {
  val viaje = trips.viajeActivo ?: return
  val checklist = trips.checklist
  val posicionMovil = trips.posicionMovil
  val noticeMessage = trips.noticeMessage
  val isBusy = trips.confirmingParadaId != null
  val context = LocalContext.current
  val ext = LocalTapLinkColors.current
  var upcoming by remember(viaje.id) { mutableStateOf<ChecklistOrder?>(null) }
  upcoming?.takeIf { checklist?.orders?.contains(it) == true }?.let { target ->
    val previous = trips.pickupsBefore(target)
    val codes = previous.flatMap { it.codigos }.joinToString()
    AlertDialog(
      onDismissRequest = { upcoming = null },
      title = { Text("Primero, el recojo anterior") },
      text = {
        Text(if (previous.isEmpty()) "Marca los pedidos anteriores de este local cuando los tengas en tus manos. Después podrás cambiar los productos de este pedido."
          else "¿Ya tienes los pedidos $codes? Al confirmar su recojo podrás sustituir productos de ${target.order.codigos.joinToString()}.")
      },
      confirmButton = {
        if (previous.isNotEmpty()) TextButton(onClick = {
          upcoming = null
          onConfirmEarlier(target)
        }) { Text("Confirmar recojo y seguir") }
        else TextButton(onClick = { upcoming = null }) { Text("Entendido") }
      },
      dismissButton = {
        if (previous.isNotEmpty()) TextButton(onClick = { upcoming = null }) { Text("Cancelar") }
      },
    )
  }
  var showFullRoute by remember(viaje.id) { mutableStateOf(false) }

  val currentStep = viaje.nextPendingStep
  val steps = checklist?.steps ?: listOfNotNull(currentStep)
  val completedCount = viaje.paradas.count { it.isCompletada }
  val totalSteps = viaje.paradas.size
  val pendingForCurrent = trips.pendingConfirmations.firstOrNull {
    currentStep != null && it.viajeId == viaje.id && it.paradaId == currentStep.id
  }

  val mapPoints = viaje.paradas.mapNotNull { p ->
    val lat = p.latDouble ?: return@mapNotNull null
    val lng = p.lngDouble ?: return@mapNotNull null
    MapPlotPoint(
      lat = lat,
      lng = lng,
      isPickup = p.isRecojo,
      isApproximateZone = false,
      isCompleted = p.isCompletada,
      label = p.nombre,
    )
  }

  LazyColumn(
    state = listState,
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp),
  ) {
    // Resumen del viaje en curso
    item {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Viaje en curso #${CourierFormatters.tripCode(viaje.id)}",
            style = MaterialTheme.typography.titleLarge,
          )
          Text(
            text = "Paso ${if (currentStep != null) completedCount + 1 else totalSteps} de $totalSteps · ${CourierFormatters.formatPen(viaje.gananciaCentimos)} neto",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onRefresh, enabled = !isBusy, modifier = Modifier.testTag("active_trip_refresh")) {
          Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
        }
      }
    }

    if (!noticeMessage.isNullOrBlank()) {
      item { NoticeBanner(message = noticeMessage, onDismiss = onDismissNotice) }
    }

    // Cola pendiente de sincronizar si falló la red al confirmar
    if (pendingForCurrent != null) {
      item {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = ext.warnContainer,
          modifier = Modifier.fillMaxWidth().testTag("pending_sync_card"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp),
          ) {
            Icon(Icons.Outlined.Sync, contentDescription = null, tint = ext.warnAccent)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.pending_sync),
                style = MaterialTheme.typography.titleSmall,
                color = ext.warnAccent,
              )
              Text(
                text = "IDs guardadas: ${pendingForCurrent.incluidasCsv}",
                style = MaterialTheme.typography.labelSmall,
                color = ext.warnAccent,
              )
            }
            TextButton(
              onClick = { onRetryPending(pendingForCurrent) },
              enabled = !isBusy,
              modifier = Modifier.height(48.dp).testTag("retry_pending_step_button"),
            ) {
              Text("Reintentar", color = ext.warnAccent)
            }
          }
        }
      }
    }

    // Tarjeta destacada del paso actual
    if (currentStep != null) {
      item {
        val isSharing = trips.sharingParadaId == currentStep.id
        val hasPendingSync = pendingForCurrent != null

        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(
            width = 1.5.dp,
            color = if (currentStep.isRecojo) ext.pickupAccent else MaterialTheme.colorScheme.primary,
          ),
          modifier = Modifier.fillMaxWidth().testTag("current_step_card"),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              StatusTag(
                text = (if (currentStep.isRecojo) "RECOJO" else "ENTREGA") +
                  if (steps.size > 1) " · PASOS ${currentStep.orden}–${steps.last().orden}"
                  else " · PASO ${currentStep.orden}",
                containerColor = if (currentStep.isRecojo) ext.pickupContainer else ext.successContainer,
                contentColor = if (currentStep.isRecojo) ext.pickupAccent else ext.successAccent,
                icon = if (currentStep.isRecojo) Icons.Outlined.Storefront else Icons.Outlined.LocationOn,
              )
              if (currentStep.isRecojo && steps.all { it.listo }) {
                StatusTag(
                  text = "Listo",
                  containerColor = ext.successContainer,
                  contentColor = ext.successAccent,
                  icon = Icons.Outlined.CheckCircle,
                )
              }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = currentStep.nombre,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = currentStep.direccion,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            // Acciones de navegación y contacto (solo al tocar)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              val lat = currentStep.latDouble
              val lng = currentStep.lngDouble
              if (lat != null && lng != null) {
                OutlinedButton(
                  onClick = { ExternalIntents.openNavigation(context, lat, lng, currentStep.nombre) },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.weight(1f).height(48.dp).testTag("step_navigate_button"),
                ) {
                  Icon(Icons.Outlined.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(stringResource(R.string.action_navigate))
                }
              }
              if (currentStep.isEntrega && !currentStep.whatsappUrl.isNullOrBlank()) {
                OutlinedButton(
                  onClick = { ExternalIntents.openWhatsApp(context, currentStep.whatsappUrl) },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.weight(1f).height(48.dp).testTag("step_whatsapp_button"),
                ) {
                  Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(stringResource(R.string.action_whatsapp))
                }
              }
              if (currentStep.isEntrega && !currentStep.telefono.isNullOrBlank()) {
                OutlinedButton(
                  onClick = { ExternalIntents.openDialer(context, currentStep.telefono) },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.height(48.dp).testTag("step_call_button"),
                ) {
                  Icon(Icons.Outlined.Phone, contentDescription = stringResource(R.string.action_call), modifier = Modifier.size(18.dp))
                }
              }
            }

            if (currentStep.isEntrega && currentStep.saldoCentimos > 0) {
              PaymentReminder(currentStep, onRefresh)
            }
            if (trips.requiresTripRefresh) {
              TextButton(onClick = onRefresh) { Text("Actualizar pedidos antes de continuar") }
            }
            if (checklist != null) {
              OrderSection(
                checklist,
                enabled = !isBusy && !hasPendingSync && !trips.requiresTripRefresh,
                onToggle = onToggleOrder,
                onSubstitute = { item ->
                  if (item.stepId == currentStep.id) onSubstitute(item) else upcoming = item
                },
                currentStepId = currentStep.id,
              )
            }

            // Compartir GPS en vivo con el cliente (solo en la parada de entrega actual)
            if (currentStep.isEntrega) {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.MyLocation,
                    contentDescription = null,
                    tint = if (isSharing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                  )
                  Spacer(Modifier.width(10.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = stringResource(R.string.share_location_label),
                      style = MaterialTheme.typography.bodySmall,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = if (isSharing) {
                        "Enviando posición en tiempo real al cliente"
                      } else if (!isOnline) {
                        "Conéctate para compartir tu ubicación"
                      } else {
                        "Independiente del GPS privado del turno"
                      },
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Switch(
                    checked = isSharing,
                    onCheckedChange = { enable ->
                      onToggleShareLocation(viaje.id, currentStep.id, enable)
                    },
                    modifier = Modifier.testTag("share_delivery_location_switch"),
                  )
                }
              }
            }

            // Un solo botón de confirmación para todo el paso actual
            val confirmable = trips.confirmableSteps()
            Button(
              onClick = { onConfirmStep(viaje.id, confirmable) },
              enabled = confirmable.isNotEmpty(),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("confirm_step_button"),
            ) {
              if (isBusy || hasPendingSync) {
                CircularProgressIndicator(
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.pending_sync))
              } else {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                  text = if (currentStep.isRecojo) {
                    stringResource(R.string.action_confirm_pickup)
                  } else {
                    stringResource(R.string.action_confirm_delivery)
                  },
                  style = MaterialTheme.typography.titleMedium,
                )
              }
            }

            if (steps.any { !it.puedeConfirmar } && !hasPendingSync) {
              Text(
                text = if (currentStep.isRecojo) "El local aún no habilitó el recojo de todos los pedidos."
                  else "Aún no se puede confirmar este paso. Actualiza para verificar su estado.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    item { RouteSchematicMap(mapPoints, posicionMovil?.latitud, posicionMovil?.longitud) }

    // Desplegable con el recorrido completo
    item {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        onClick = { showFullRoute = !showFullRoute },
        modifier = Modifier.fillMaxWidth().testTag("toggle_full_route_button"),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
          Text(
            text = "Ver todo el recorrido ($completedCount/$totalSteps)",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
          )
          Icon(
            imageVector = if (showFullRoute) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
          )
        }
      }
    }

    item {
      AnimatedVisibility(visible = showFullRoute) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          viaje.paradas.forEach { paso ->
            ItineraryStepRow(paso = paso, isCurrent = paso.id == currentStep?.id)
          }
        }
      }
    }

    item { Spacer(Modifier.height(20.dp)) }
  }
}

@Composable
private fun OrderSection(
  checklist: OrderChecklist,
  enabled: Boolean,
  onToggle: (ChecklistOrder) -> Unit,
  onSubstitute: (ChecklistOrder) -> Unit,
  currentStepId: Int,
) {
  val ext = LocalTapLinkColors.current
  val pickup = checklist.isPickup
  val tag = if (pickup) "pickup" else "delivery"
  val total = checklist.orders.size
  val count = checklist.checkedCount
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = if (pickup) "Pedidos recibidos · $count de $total" else "Pedidos entregados · $count de $total",
      style = MaterialTheme.typography.titleMedium,
    )
    LinearProgressIndicator(
      progress = { count.toFloat() / total },
      modifier = Modifier.fillMaxWidth(),
      color = if (count == total) ext.successAccent else ext.pickupAccent,
    )
    if (count < total) {
      Text(
        text = if (pickup) "Marca cada pedido cuando te lo entreguen."
          else "Marca cada pedido cuando se lo entregues al cliente.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
  checklist.byLocation.forEach { (location, items) ->
    HorizontalDivider(color = ext.subtleBorder)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(
        text = location.name.ifBlank { if (pickup) "Cliente sin identificar" else "Restaurante sin identificar" },
        style = MaterialTheme.typography.titleMedium,
      )
      if (pickup || location.address.isNotBlank()) {
        Text(
          text = location.address.ifBlank { "Destino sin identificar" },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    items.forEach { item ->
      val order = item.order
      val checked = checklist.isChecked(item)
      val background = when {
        checked -> ext.successContainer
        order.adicional -> ext.warnContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
      }
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = background.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, if (checked) ext.successAccent else ext.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column {
          Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
              .testTag("${tag}_order_${item.stepId}_${item.index}")
              .toggleable(
                value = checked,
                enabled = enabled && !order.completado,
                role = Role.Checkbox,
                onValueChange = { onToggle(item) },
              )
              .padding(12.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = if (order.adicional) "Pedido adicional" else "Pedido principal",
                  style = MaterialTheme.typography.titleSmall,
                  color = if (order.adicional) ext.warnAccent else MaterialTheme.colorScheme.onSurface,
                )
                if (order.adicional) {
                  item.parentCode?.let { code ->
                    Text(
                      text = "Junto a $code",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                if (order.codigos.isNotEmpty()) CodesRow(order.codigos)
              }
              if (checked) {
                Text(if (pickup) "Recibido" else "Entregado", style = MaterialTheme.typography.labelMedium, color = ext.successAccent)
                Spacer(Modifier.width(6.dp))
              }
              Checkbox(checked = checked, onCheckedChange = null, enabled = enabled && !order.completado)
            }
            order.lineas.forEach { LineaRow(it, checked = checked) }
          }
          if (pickup && !order.completado) {
            val active = item.stepId == currentStepId
            HorizontalDivider(color = ext.subtleBorder)
            Surface(
              onClick = { onSubstitute(item) },
              enabled = enabled,
              color = MaterialTheme.colorScheme.surface,
              contentColor = if (active) ext.pickupAccent else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth().testTag("substitute_order_${item.stepId}_${item.index}"),
            ) {
              Row(
                Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = if (active) ext.pickupContainer else MaterialTheme.colorScheme.surfaceVariant,
                  contentColor = if (active) ext.pickupAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                  Icon(if (active) Icons.Outlined.SwapHoriz else Icons.Outlined.Lock, null, Modifier.padding(6.dp).size(20.dp))
                }
                Text("Sustituir productos", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CodesRow(codigos: List<String>) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    codigos.forEach { code ->
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
      ) {
        Text(
          text = code,
          style = MaterialTheme.typography.labelMedium,
          fontFamily = JetBrainsMono,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

@Composable
private fun LineaRow(linea: LineaDto, checked: Boolean) {
  val decoration = if (checked) TextDecoration.LineThrough else null
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(verticalAlignment = Alignment.Top) {
      Text(
        text = "${CourierFormatters.formatQuantity(linea.cantidad)}x",
        textDecoration = decoration,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.width(34.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = linea.nombreProducto,
          textDecoration = decoration,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        if (!linea.notas.isNullOrBlank()) {
          Text(
            text = "Nota: ${linea.notas}",
            textDecoration = decoration,
            style = MaterialTheme.typography.bodySmall,
            color = LocalTapLinkColors.current.warnAccent,
          )
        }
        linea.componentes.forEach { comp ->
          val groupPrefix = comp.grupoNombre?.takeIf { it.isNotBlank() }?.let { "$it: " } ?: ""
          Text(
            text = "• ${CourierFormatters.formatQuantity(comp.cantidad)}x $groupPrefix${comp.nombreProducto}",
            textDecoration = decoration,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (!comp.notas.isNullOrBlank()) {
            Text(
              text = "   (${comp.notas})",
              textDecoration = decoration,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ItineraryStepRow(paso: PasoDto, isCurrent: Boolean) {
  val ext = LocalTapLinkColors.current
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, if (isCurrent) MaterialTheme.colorScheme.primary else ext.subtleBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(12.dp),
    ) {
      Icon(
        imageVector = when {
          paso.isCompletada -> Icons.Rounded.CheckCircle
          isCurrent -> Icons.Outlined.MyLocation
          else -> Icons.Rounded.RadioButtonUnchecked
        },
        contentDescription = null,
        tint = when {
          paso.isCompletada -> ext.successAccent
          isCurrent -> MaterialTheme.colorScheme.primary
          else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.size(20.dp),
      )
      Spacer(Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "${paso.orden}. ${if (paso.isRecojo) "Recojo" else "Entrega"} · ${paso.nombre}",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
        )
        Text(
          text = paso.direccion,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
