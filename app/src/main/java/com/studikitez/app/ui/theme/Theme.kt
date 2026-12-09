package com.studikitez.app.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.studikitez.app.data.DesignCatalog
import com.studikitez.app.data.ThemeSpec

fun ThemeSpec.scheme() = if (dark) {
  darkColorScheme(
    primary = Color(accent), onPrimary = Color(bg),
    secondary = Color(accent2), onSecondary = Color(bg),
    background = Color(bg), onBackground = Color(text),
    surface = Color(surface), onSurface = Color(text),
    surfaceVariant = Color(card), onSurfaceVariant = Color(muted),
    outline = Color(muted).copy(alpha = 0.35f),
    error = Color(0xFFFF5C6C), onError = Color.White,
  )
} else {
  lightColorScheme(
    primary = Color(accent), onPrimary = Color(0xFFFFFFFF),
    secondary = Color(accent2), onSecondary = Color(0xFFFFFFFF),
    background = Color(bg), onBackground = Color(text),
    surface = Color(surface), onSurface = Color(text),
    surfaceVariant = Color(card), onSurfaceVariant = Color(muted),
    outline = Color(muted).copy(alpha = 0.35f),
    error = Color(0xFFD32F2F), onError = Color.White,
  )
}

private val AppTypography = Typography(
  displayLarge = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
  headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
  titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
  titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
  bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
  bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp),
  labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp),
  labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

@Composable
fun StudiKitTheme(spec: ThemeSpec, content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = spec.scheme(), typography = AppTypography, content = content)
}

@Composable
fun effectBrush(effectId: String, design: DesignCatalog?, animate: Boolean = true): Brush? {
  val effect = ThemeCatalog.effect(effectId, design)
  val colors = effect.colors.map { Color(it) }
  if (colors.size <= 1 || effect.id == "none") return null
  if (!animate) return Brush.linearGradient(colors)
  val transition = rememberInfiniteTransition(label = "name-$effectId")
  val shift by transition.animateFloat(
    initialValue = 0f, targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(if (effect.animation == "pulse") 1500 else 2600, easing = LinearEasing), RepeatMode.Restart),
    label = "shift",
  )
  val x = shift * 1400f
  return Brush.linearGradient(colors + colors.first(), start = Offset(x - 700f, 0f), end = Offset(x, 260f))
}

@Composable
fun EffectText(
  text: String,
  effectId: String,
  design: DesignCatalog?,
  style: TextStyle,
  modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
  val effect = ThemeCatalog.effect(effectId, design)
  val brush = effectBrush(effectId, design)
  if (brush == null) {
    val color = if (effect.colors.isNotEmpty()) Color(effect.colors.first()) else MaterialTheme.colorScheme.onBackground
    androidx.compose.material3.Text(text, modifier = modifier, style = style, color = color)
  } else {
    androidx.compose.material3.Text(text, modifier = modifier, style = style.copy(brush = brush))
  }
}
