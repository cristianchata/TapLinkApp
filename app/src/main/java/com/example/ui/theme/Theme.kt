package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class TapLinkExtendedColors(
  val pickupAccent: Color,
  val pickupContainer: Color,
  val warnAccent: Color,
  val warnContainer: Color,
  val subtleBorder: Color,
  val successAccent: Color,
  val successContainer: Color,
)

private val LightExtendedColors = TapLinkExtendedColors(
  pickupAccent = PickupBlueLight,
  pickupContainer = PickupBlueContainerLight,
  warnAccent = AmberWarnLight,
  warnContainer = AmberWarnContainerLight,
  subtleBorder = OutlineSubtleLight,
  successAccent = EmeraldSignal,
  successContainer = EmeraldContainerLight,
)

private val DarkExtendedColors = TapLinkExtendedColors(
  pickupAccent = PickupBlueDark,
  pickupContainer = PickupBlueContainerDark,
  warnAccent = AmberWarnDark,
  warnContainer = AmberWarnContainerDark,
  subtleBorder = OutlineSubtleDark,
  successAccent = EmeraldSignalDark,
  successContainer = EmeraldContainerDark,
)

val LocalTapLinkColors = staticCompositionLocalOf { LightExtendedColors }

private val DarkColorScheme = darkColorScheme(
  primary = EmeraldSignalDark,
  onPrimary = Color(0xFF022C1C),
  primaryContainer = EmeraldContainerDark,
  onPrimaryContainer = OnEmeraldContainerDark,
  secondary = PickupBlueDark,
  onSecondary = Color(0xFF062038),
  secondaryContainer = PickupBlueContainerDark,
  onSecondaryContainer = Color(0xFFD6E9FF),
  tertiary = AmberWarnDark,
  onTertiary = Color(0xFF331B00),
  tertiaryContainer = AmberWarnContainerDark,
  onTertiaryContainer = Color(0xFFFDE68A),
  background = CanvasDark,
  onBackground = InkDark,
  surface = SurfaceDark,
  onSurface = InkDark,
  surfaceVariant = SurfaceVariantDark,
  onSurfaceVariant = InkMutedDark,
  outline = OutlineDark,
  outlineVariant = OutlineSubtleDark,
  error = ErrorDark,
  onError = Color(0xFF3B0505),
  errorContainer = ErrorContainerDark,
  onErrorContainer = Color(0xFFFECACA),
)

private val LightColorScheme = lightColorScheme(
  primary = EmeraldSignal,
  onPrimary = Color.White,
  primaryContainer = EmeraldContainerLight,
  onPrimaryContainer = OnEmeraldContainerLight,
  secondary = PickupBlueLight,
  onSecondary = Color.White,
  secondaryContainer = PickupBlueContainerLight,
  onSecondaryContainer = Color(0xFF0C304A),
  tertiary = AmberWarnLight,
  onTertiary = Color.White,
  tertiaryContainer = AmberWarnContainerLight,
  onTertiaryContainer = Color(0xFF522800),
  background = CanvasLight,
  onBackground = InkLight,
  surface = SurfaceLight,
  onSurface = InkLight,
  surfaceVariant = SurfaceVariantLight,
  onSurfaceVariant = InkMutedLight,
  outline = OutlineLight,
  outlineVariant = OutlineSubtleLight,
  error = ErrorLight,
  onError = Color.White,
  errorContainer = ErrorContainerLight,
  onErrorContainer = Color(0xFF7F1D1D),
)

private val TapLinkShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TapLinkTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

  CompositionLocalProvider(LocalTapLinkColors provides extendedColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = TapLinkTypography,
      shapes = TapLinkShapes,
      content = content,
    )
  }
}

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) = TapLinkTheme(darkTheme = darkTheme, content = content)
