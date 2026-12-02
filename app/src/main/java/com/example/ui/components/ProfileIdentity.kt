package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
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
