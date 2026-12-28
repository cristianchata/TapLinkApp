package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.data.model.CourierFormatters
import com.example.data.model.OfertaDto
import com.example.data.model.PuntoOfertaDto
import com.example.data.model.RestaurantPickup
import com.example.data.model.restaurantPickups
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalTapLinkColors
import com.example.ui.theme.TapLinkTheme

@Composable
internal fun OfferCard(oferta: OfertaDto, acceptingOfferId: Int?, onAccept: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val restaurants = remember(oferta) { oferta.restaurantPickups() }
  val code = remember(oferta.id) { CourierFormatters.tripCode(oferta.id) }
  val accepting = acceptingOfferId == oferta.id
  val count = oferta.destinosCount
  val countNoun = if (oferta.destinosUnicos == null && count > 1) "entrega" else "destino"
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.outline),
    modifier = Modifier.fillMaxWidth().testTag("offer_card_$code"),
  ) {
    BoxWithConstraints {
      val stacked = maxWidth < 310.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
      Column {
        OfferHeader(code, restaurants.size, CourierFormatters.formatPen(oferta.gananciaCentimos), stacked)
        Column(Modifier.padding(horizontal = 16.dp)) {
          restaurants.forEachIndexed { index, pickup ->
            PickupRow(index + 1, pickup, stacked)
            HorizontalDivider(color = LocalTapLinkColors.current.subtleBorder)
          }
          AdaptiveLine(stacked, Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Outlined.LocationOn, null, Modifier.size(21.dp), tint = colors.primary)
              Spacer(Modifier.width(4.dp))
              Text(
                countLabel(count, countNoun),
                style = MaterialTheme.typography.titleMedium,
              )
            }
            Button(
              onClick = onAccept,
              enabled = acceptingOfferId == null,
              shape = RoundedCornerShape(14.dp),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
              modifier = Modifier.then(if (stacked) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = 50.dp).testTag("accept_offer_$code"),
            ) {
              if (accepting) {
                CircularProgressIndicator(Modifier.size(18.dp), color = colors.primary, strokeWidth = 2.dp)
              } else {
                Icon(Icons.Rounded.Check, null, Modifier.size(19.dp))
              }
              Spacer(Modifier.width(6.dp))
              Text(if (accepting) "Aceptando…" else "Aceptar pedido", fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OfferHeader(code: String, count: Int, pay: String, stacked: Boolean) {
  val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val green = if (dark) Color(0xFF074B3D) else Color(0xFF00674E)
  AdaptiveLine(stacked, Modifier.fillMaxWidth().background(green).padding(16.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Text("Oferta #$code", color = Color.White, style = MaterialTheme.typography.labelLarge,
        fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Storefront, null, Modifier.size(18.dp), tint = Color.White)
        Spacer(Modifier.width(5.dp))
        Text(countLabel(count, "restaurante"), color = Color.White, style = MaterialTheme.typography.bodyMedium)
      }
    }
    Column(horizontalAlignment = if (stacked) Alignment.Start else Alignment.End) {
      Text("Pago neto", color = Color.White, style = MaterialTheme.typography.labelMedium)
      Text(pay, color = Color(0xFFFFDF48), style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
private fun PickupRow(number: Int, pickup: RestaurantPickup, stacked: Boolean) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().padding(vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Box(Modifier.sizeIn(minWidth = 30.dp, minHeight = 30.dp).background(colors.primaryContainer, CircleShape),
      contentAlignment = Alignment.Center) {
      Text("$number", color = colors.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(pickup.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      if (stacked) OrderCount(pickup)
    }
    if (!stacked) OrderCount(pickup)
  }
}

@Composable
private fun OrderCount(pickup: RestaurantPickup) {
  val ext = LocalTapLinkColors.current
  Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(countLabel(pickup.orders, "pedido"), color = MaterialTheme.colorScheme.onSurface,
      style = MaterialTheme.typography.labelLarge)
    if (pickup.extras > 0) {
      Surface(color = ext.warnContainer, contentColor = ext.warnAccent, shape = RoundedCornerShape(8.dp)) {
        Text("+" + countLabel(pickup.extras, "adicional", "es"), Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
      }
    }
  }
}

private fun countLabel(count: Int, noun: String, suffix: String = "s") =
  "$count $noun" + if (count == 1) "" else suffix

@Composable
private fun AdaptiveLine(stacked: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
  if (stacked) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
  } else {
    Row(modifier, horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically) { content() }
  }
}

@Preview(widthDp = 340)
@Preview(widthDp = 340, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(widthDp = 288, fontScale = 1.4f)
@Composable
private fun OfferPreview() {
  TapLinkTheme {
    val pickup = PuntoOfertaDto("recojo", "La Estación")
    OfferCard(
      OfertaDto(
        id = 129, brutoCentimos = 1500, comisionDeliveryBp = 1000,
        comisionDeliveryCentimos = 150, gananciaCentimos = 1350,
        calculandoRuta = false, origen = "La Estación", direccion = "", latitud = "", longitud = "",
        estadoRecojo = "listo", paradasCount = 8, pasosCount = 6, recojos = 3, destinosUnicos = 2,
        puntos = listOf(pickup, pickup.copy(conAdicional = true),
          pickup.copy(nombre = "Pollería El Rincón de Cieneguilla")),
      ), null, {},
    )
  }
}
