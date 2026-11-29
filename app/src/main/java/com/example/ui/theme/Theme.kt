package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
  primary = InkBlack,
  onPrimary = PureWhite,
  primaryContainer = SoftGray,
  onPrimaryContainer = InkBlack,
  secondary = Charcoal,
  onSecondary = PureWhite,
  secondaryContainer = OffWhite,
  onSecondaryContainer = InkBlack,
  tertiary = MutedGray,
  onTertiary = PureWhite,
  background = PureWhite,
  onBackground = InkBlack,
  surface = PureWhite,
  onSurface = InkBlack,
  surfaceVariant = OffWhite,
  onSurfaceVariant = MutedGray,
  outline = HairlineGray,
  outlineVariant = InkBlack,
  error = AlertRed,
  onError = PureWhite,
  errorContainer = AlertRedSoft,
  onErrorContainer = AlertRed,
)

private val DarkColorScheme = darkColorScheme(
  primary = PureWhite,
  onPrimary = InkBlack,
  primaryContainer = DarkSurfaceElevated,
  onPrimaryContainer = PureWhite,
  secondary = OffWhite,
  onSecondary = InkBlack,
  secondaryContainer = DarkSurface,
  onSecondaryContainer = PureWhite,
  tertiary = DarkMuted,
  onTertiary = InkBlack,
  background = DarkCanvas,
  onBackground = PureWhite,
  surface = DarkSurface,
  onSurface = PureWhite,
  surfaceVariant = DarkSurfaceElevated,
  onSurfaceVariant = DarkMuted,
  outline = DarkBorder,
  outlineVariant = PureWhite,
  error = AlertRed,
  onError = PureWhite,
)

val AppShapes = Shapes(
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun StudiKitEZTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = AppShapes,
    content = content,
  )
}
