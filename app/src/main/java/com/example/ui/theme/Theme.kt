package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme =
  darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = SoftCyanText,
    secondary = NeuralIndigo,
    onSecondary = OnNeuralIndigo,
    secondaryContainer = DeepIndigoContainer,
    onSecondaryContainer = SoftIndigoText,
    tertiary = WarmAmberTip,
    onTertiary = OnWarmAmber,
    tertiaryContainer = DeepAmberContainer,
    onTertiaryContainer = SoftAmberText,
    background = CosmicNavyBg,
    onBackground = SlateTextPrimary,
    surface = MidnightSlateSurface,
    onSurface = SlateTextPrimary,
    surfaceVariant = ElevatedSlateVariant,
    onSurfaceVariant = SlateTextSecondary,
    outline = SubtleOutlineDark,
    error = CoralError,
    onError = Color(0xFF4C0519),
  )

private val LightColorScheme =
  lightColorScheme(
    primary = CyanTealLight,
    onPrimary = Color.White,
    primaryContainer = CyanContainerLight,
    onPrimaryContainer = OnCyanContainerLight,
    secondary = IndigoLight,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainerLight,
    onSecondaryContainer = OnIndigoContainerLight,
    tertiary = AmberTipLight,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = OnAmberContainerLight,
    background = DaylightBg,
    onBackground = DaylightTextPrimary,
    surface = DaylightSurface,
    onSurface = DaylightTextPrimary,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = DaylightTextSecondary,
    outline = DaylightOutline,
    error = Color(0xFFE11D48),
    onError = Color.White,
  )

private val RoboTutorShapes =
  Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
  )

@Composable
fun RoboTutorTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = RoboTutorTypography,
    shapes = RoboTutorShapes,
    content = content,
  )
}
