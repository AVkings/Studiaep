package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Kept for backwards compatibility with any callers that reference the default shape set. */
val AppShapes = Shapes(
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun StudiKitEZTheme(
  darkTheme: Boolean = false,
  styleId: String = DEFAULT_STYLE_ID,
  accentId: String = DEFAULT_ACCENT_ID,
  content: @Composable () -> Unit,
) {
  val colorScheme = buildAppColorScheme(styleId, accentId, darkTheme)
  val shapes = shapesFor(styleId)
  val spec = AppThemeSpec(appThemeStyle(styleId), accentOption(accentId), shapes)
  CompositionLocalProvider(LocalAppThemeSpec provides spec) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = shapes,
      content = content,
    )
  }
}
