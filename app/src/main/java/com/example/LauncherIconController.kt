package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import com.example.data.ProfileEffectPreset
import com.example.data.UserProfile

object LauncherIconController {
  private val aliases = mapOf(
    "none" to "MainActivityDefault",
    "gold" to "MainActivityGold",
    "ice" to "MainActivityIce",
    "rose" to "MainActivityRose",
  )
  private val aliasPackage = MainActivity::class.java.name.substringBeforeLast('.')

  fun apply(context: Context, profile: UserProfile?, effects: List<ProfileEffectPreset>) {
    val effectId = profile
      ?.takeIf { it.hasPremiumAccess() }
      ?.profileEffect
      ?.takeIf { it != "none" }
    val icon = when (effectId) {
      "gold", "ice", "rose" -> effectId
      null -> "none"
      else -> effects.firstOrNull { it.id == effectId }?.let { nearestPalette(it.startColor) } ?: "none"
    }
    val manager = context.packageManager
    val selectedAlias = aliases.getValue(icon)
    if (aliases.all { (key, alias) ->
        isEnabled(context, manager, alias) == (key == icon)
      }) {
      return
    }
    val selected = ComponentName(context, "$aliasPackage.$selectedAlias")
    manager.setComponentEnabledSetting(
      selected,
      PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
      PackageManager.DONT_KILL_APP,
    )
    aliases.filterKeys { it != icon }.values.forEach { alias ->
      manager.setComponentEnabledSetting(
        ComponentName(context, "$aliasPackage.$alias"),
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
      )
    }
  }

  private fun isEnabled(context: Context, manager: PackageManager, alias: String): Boolean {
    val component = ComponentName(context, "$aliasPackage.$alias")
    return when (manager.getComponentEnabledSetting(component)) {
      PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
      PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
      PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
      PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
      else -> alias == aliases.getValue("none")
    }
  }

  private fun nearestPalette(hex: String?): String {
    val color = hex?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }?.let(Color::parseColor) ?: return "gold"
    val palettes = mapOf(
      "gold" to Color.parseColor("#B38728"),
      "ice" to Color.parseColor("#4A90B8"),
      "rose" to Color.parseColor("#B94462"),
    )
    return palettes.minBy { (_, palette) ->
      val red = Color.red(color) - Color.red(palette)
      val green = Color.green(color) - Color.green(palette)
      val blue = Color.blue(color) - Color.blue(palette)
      red * red + green * green + blue * blue
    }.key
  }
}
