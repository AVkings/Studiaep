package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.util.Log
import com.example.data.ProfileEffectPreset
import com.example.data.UserProfile

data class LauncherIconOption(
  val id: String,
  val name: String,
  val description: String,
  val premium: Boolean,
)

val LAUNCHER_ICONS: List<LauncherIconOption> = listOf(
  LauncherIconOption("none", "StudiKit", "Classic StudiKitEZ mark", premium = false),
  LauncherIconOption("gold", "Gold Foil", "Warm premium gold tile", premium = true),
  LauncherIconOption("ice", "Ice Blue", "Cool frosted blue tile", premium = true),
  LauncherIconOption("rose", "Rose", "Deep rose premium tile", premium = true),
)

object LauncherIconController {
  private val aliases = mapOf(
    "none" to "MainActivityDefault",
    "gold" to "MainActivityGold",
    "ice" to "MainActivityIce",
    "rose" to "MainActivityRose",
  )
  private val aliasPackage = MainActivity::class.java.name.substringBeforeLast('.')

  /**
   * Applies the launcher icon. When [explicitIcon] is provided (and the user is entitled)
   * it wins; otherwise we fall back to deriving the icon from the premium profile effect.
   */
  fun apply(
    context: Context,
    profile: UserProfile?,
    effects: List<ProfileEffectPreset>,
    explicitIcon: String? = null,
  ) {
    val premium = profile?.hasPremiumAccess() == true
    val explicit = explicitIcon
      ?.takeIf { aliases.containsKey(it) }
      ?.takeIf { it == "none" || premium }

    val icon = if (explicit != null) {
      explicit
    } else {
      val effectId = profile
        ?.takeIf { it.hasPremiumAccess() }
        ?.profileEffect
        ?.takeIf { it != "none" }
      when (effectId) {
        "gold", "ice", "rose" -> effectId
        null -> "none"
        else -> effects.firstOrNull { it.id == effectId }?.let { nearestPalette(it.startColor) } ?: "none"
      }
    }
    setIcon(context, icon)
  }

  fun setIcon(context: Context, iconId: String) {
    val icon = iconId.takeIf { aliases.containsKey(it) } ?: "none"
    val manager = context.packageManager
    val selectedAlias = aliases.getValue(icon)
    if (aliases.all { (key, alias) -> isEnabled(context, manager, alias) == (key == icon) }) {
      return
    }
    // Enable the new alias first so there is never a moment without a launcher entry,
    // then disable the rest. Every call is guarded: toggling components must never
    // take the running app down.
    runCatching {
      val selected = ComponentName(context, "$aliasPackage.$selectedAlias")
      manager.setComponentEnabledSetting(
        selected,
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP,
      )
    }.onFailure { Log.w("StudiKitEZ", "Could not enable launcher alias $selectedAlias", it) }

    aliases.filterKeys { it != icon }.values.forEach { alias ->
      runCatching {
        manager.setComponentEnabledSetting(
          ComponentName(context, "$aliasPackage.$alias"),
          PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
          PackageManager.DONT_KILL_APP,
        )
      }.onFailure { Log.w("StudiKitEZ", "Could not disable launcher alias $alias", it) }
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
