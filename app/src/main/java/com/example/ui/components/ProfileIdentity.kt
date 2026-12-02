package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.ProfileEffectPreset
import com.example.data.UserProfile

fun profileNameColor(profile: UserProfile?, fallback: Color): Color {
  if (profile == null || !profile.hasPremiumAccess()) return fallback
  return profileNameColor(profile.profileEffect, profile.nameColor, fallback, true)
}

fun profileNameColor(profileEffect: String, nameColor: String, fallback: Color, premiumActive: Boolean): Color {
  if (!premiumActive) return fallback
  val color = nameColor
  if (color.matches(Regex("#[0-9a-fA-F]{6}"))) {
    runCatching { return Color(AndroidColor.parseColor(color)) }
  }
  return when (profileEffect) {
    "gold" -> Color(0xFFC5A24A)
    "ice" -> Color(0xFF69A9D1)
    "rose" -> Color(0xFFD87C98)
    else -> fallback
  }
}

@Composable
fun PremiumNameText(
  text: String,
  profileEffect: String,
  nameColor: String,
  premiumActive: Boolean,
  effects: List<ProfileEffectPreset>,
  fallback: Color,
  style: TextStyle,
  modifier: Modifier = Modifier,
  maxLines: Int = Int.MAX_VALUE,
  overflow: TextOverflow = TextOverflow.Clip,
) {
  if (!premiumActive) {
    Text(text, modifier = modifier, color = fallback, style = style, maxLines = maxLines, overflow = overflow)
    return
  }

  if (nameColor.matches(Regex("#[0-9a-fA-F]{6}"))) {
    Text(text, modifier = modifier, color = Color(AndroidColor.parseColor(nameColor)), style = style, maxLines = maxLines, overflow = overflow)
    return
  }

  val effect = when (profileEffect) {
    "gold" -> ProfileEffectPreset("gold", "Gold", "#B38728", "#F6E5A5", "#B38728", "shimmer")
    "ice" -> ProfileEffectPreset("ice", "Ice", "#4A90B8", "#DEEFF7", "#4A90B8", "shimmer")
    "rose" -> ProfileEffectPreset("rose", "Rose", "#B94462", "#F6CAD6", "#B94462", "shimmer")
    else -> effects.firstOrNull { it.id == profileEffect && profileEffect != "none" }
  }
  if (effect == null) {
    Text(text, modifier = modifier, color = fallback, style = style, maxLines = maxLines, overflow = overflow)
    return
  }

  val transition = rememberInfiniteTransition(label = "profile-name-effect")
  val shift by transition.animateFloat(
    initialValue = -1f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1800, easing = LinearEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "profile-name-shimmer",
  )
  val colors = listOf(
    Color(AndroidColor.parseColor(effect.startColor)),
    Color(AndroidColor.parseColor(effect.highlightColor)),
    Color(AndroidColor.parseColor(effect.endColor)),
  )
  val brush = Brush.horizontalGradient(
    colors = colors,
    startX = if (effect.animation == "shimmer") shift * 300f else 0f,
    endX = if (effect.animation == "shimmer") (shift + 1f) * 300f else 300f,
  )
  val textStyle = if (effect.animation == "glow") {
    style.copy(
      brush = brush,
      shadow = Shadow(color = colors[1].copy(alpha = 0.72f), offset = Offset.Zero, blurRadius = 10f),
    )
  } else {
    style.copy(brush = brush)
  }
  Text(
    text,
    modifier = modifier,
    style = textStyle,
    maxLines = maxLines,
    overflow = overflow,
  )
}
