package studikitesz.avkings.app.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import studikitesz.avkings.app.MainActivity

/**
 * Swaps the launcher icon per appearance pack. Android only allows icons
 * that ship in the APK, so each pack has an activity-alias with its own
 * icon; exactly one launcher component is enabled at a time. The admin
 * design catalog controls which packs exist — the artwork itself is baked
 * into the APK (see res/drawable/ic_launcher_<pack>.xml).
 */
object IconSwitcher {

    private val packAliases = mapOf(
        "manga" to "MainActivityManga",
        "bubble" to "MainActivityBubble",
        "3d" to "MainActivity3d",
        "pixar" to "MainActivityPixar",
    )

    fun apply(context: Context, pack: String) {
        runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            val target = ComponentName(pkg, "${pkg}.${packAliases[pack] ?: ""}")
            val main = ComponentName(context, MainActivity::class.java)
            val desired = if (packAliases.containsKey(pack)) target else main
            val flags = PackageManager.DONT_KILL_APP
            // Enable the new one first so the app never has no launcher icon.
            if (pm.getComponentEnabledSetting(desired) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(desired, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags)
            }
            val all = listOf(main) + packAliases.values.map { ComponentName(pkg, "$pkg.$it") }
            all.filter { it != desired }.forEach { component ->
                if (pm.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                    pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags)
                }
            }
        }
    }
}
