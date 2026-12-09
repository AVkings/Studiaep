package com.studikitez.app.ui.theme

import com.studikitez.app.data.DesignCatalog
import com.studikitez.app.data.NameEffect
import com.studikitez.app.data.ThemeSpec

object ThemeCatalog {
  val builtIn: List<ThemeSpec> = listOf(
    ThemeSpec("ink", "Ink", true, 0xFF000000, 0xFF08080B, 0xFF121218, 0xFFFFFFFF, 0xFF8B93FF, 0xFFF7F7FA, 0xFF9AA0AE),
    ThemeSpec("pearl", "Pearl", false, 0xFFF7F7FB, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0B0B0F, 0xFF5B5BFF, 0xFF0B0B0F, 0xFF6B7280),
    ThemeSpec("midnight", "Midnight", true, 0xFF04070F, 0xFF0A1120, 0xFF101A2E, 0xFF8FB4FF, 0xFF3D6BFF, 0xFFEAF1FF, 0xFF95A6C4),
    ThemeSpec("aurora", "Aurora", true, 0xFF030B0A, 0xFF071513, 0xFF0C211E, 0xFF64F5C5, 0xFF9A7BFF, 0xFFE9FFF9, 0xFF8FB8AE),
    ThemeSpec("ember", "Ember", true, 0xFF0D0502, 0xFF150A04, 0xFF221006, 0xFFFF9A3D, 0xFFFF4D5E, 0xFFFFF0E5, 0xFFC4A897),
    ThemeSpec("sakura", "Sakura", true, 0xFF120710, 0xFF1A0C16, 0xFF26121F, 0xFFFF8FC7, 0xFFFFC3E0, 0xFFFFF0F8, 0xFFC9A8BA),
    ThemeSpec("forest", "Forest", true, 0xFF040A05, 0xFF08130A, 0xFF0E1F10, 0xFF7FE06A, 0xFFB6F09C, 0xFFF0FFEA, 0xFF9BBA94),
    ThemeSpec("royal", "Royal", true, 0xFF08040F, 0xFF100818, 0xFF181024, 0xFFCDA45A, 0xFF8A6BFF, 0xFFF8F1E3, 0xFFB6A8C9),
    ThemeSpec("ocean", "Ocean", true, 0xFF020A12, 0xFF04121E, 0xFF08202F, 0xFF55D7FF, 0xFF2E8BFF, 0xFFEAFBFF, 0xFF8FB4C6),
    ThemeSpec("sunset", "Sunset", true, 0xFF10050A, 0xFF1A0910, 0xFF271019, 0xFFFF7A59, 0xFFFFC24B, 0xFFFFF2EC, 0xFFC9A79F),
    ThemeSpec("neon", "Neon", true, 0xFF050505, 0xFF0B0B0B, 0xFF121212, 0xFFB6FF3D, 0xFFFF3DD5, 0xFFF8FFE9, 0xFF9DA78F),
    ThemeSpec("sand", "Sand", false, 0xFFF6F0E4, 0xFFFFFAF1, 0xFFFFFFFF, 0xFF3B2F1E, 0xFFC2863C, 0xFF251C10, 0xFF7C6E59),
    ThemeSpec("slate", "Slate", false, 0xFFEEF1F5, 0xFFF8FAFC, 0xFFFFFFFF, 0xFF111827, 0xFF4F46E5, 0xFF0B1220, 0xFF64748B),
  )

  val builtInEffects: List<NameEffect> = listOf(
    NameEffect("none", "Classic", listOf(0xFFFFFFFF)),
    NameEffect("gold", "Gold shimmer", listOf(0xFFFFE29A, 0xFFFFC24B, 0xFFB8862F), "shimmer"),
    NameEffect("holo", "Holographic", listOf(0xFF7CFFEA, 0xFF8A7CFF, 0xFFFF7CE0, 0xFF7CFFC4), "shimmer"),
    NameEffect("fire", "Inferno", listOf(0xFFFFD166, 0xFFFF7B3D, 0xFFFF3D5E), "pulse"),
    NameEffect("mint", "Mint", listOf(0xFFB6FFE4, 0xFF5CFFC0, 0xFF2BD9A0), "shimmer"),
    NameEffect("rose", "Rose quartz", listOf(0xFFFFD6E8, 0xFFFF8FC7, 0xFFFF5CA8), "shimmer"),
    NameEffect("ice", "Glacier", listOf(0xFFE6FBFF, 0xFF9BE8FF, 0xFF55C4FF), "pulse"),
    NameEffect("rainbow", "Rainbow", listOf(0xFFFF5C5C, 0xFFFFC24B, 0xFF7CFF9B, 0xFF55D7FF, 0xFF9A7BFF, 0xFFFF7CE0), "shimmer"),
  )

  fun themes(remote: DesignCatalog?): List<ThemeSpec> {
    val map = LinkedHashMap<String, ThemeSpec>()
    builtIn.forEach { map[it.id] = it }
    remote?.themes?.forEach { map[it.id] = it }
    return map.values.toList()
  }

  fun effects(remote: DesignCatalog?): List<NameEffect> {
    val map = LinkedHashMap<String, NameEffect>()
    builtInEffects.forEach { map[it.id] = it }
    remote?.effects?.forEach { if (it.id != "none") map[it.id] = it }
    return map.values.toList()
  }

  fun resolve(id: String, remote: DesignCatalog?): ThemeSpec =
    themes(remote).firstOrNull { it.id == id } ?: builtIn.first()

  fun effect(id: String, remote: DesignCatalog?): NameEffect =
    effects(remote).firstOrNull { it.id == id } ?: builtInEffects.first()
}
