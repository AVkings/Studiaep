package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A selectable visual "skin" for the app. The style drives corner rounding, the chunky
 * 3D lip on buttons/cards, border weight and the base surface palette. Some styles are
 * premium-only; the theme layer falls back to [DEFAULT_STYLE_ID] when the user is not
 * entitled, so nothing premium leaks to free accounts.
 */
data class AppThemeStyle(
  val id: String,
  val name: String,
  val tagline: String,
  val premium: Boolean,
  val corner: Dp,
  val lip: Dp,
  val border: Dp,
  val emoji: String,
)

val APP_THEMES: List<AppThemeStyle> = listOf(
  AppThemeStyle("classic", "Classic", "Bright Duolingo energy", premium = false, corner = 16.dp, lip = 4.dp, border = 1.5.dp, emoji = "🟢"),
  AppThemeStyle("bubble", "Bubble", "Pillowy pastels & bounce", premium = false, corner = 27.dp, lip = 6.dp, border = 2.dp, emoji = "🫧"),
  AppThemeStyle("neon3d", "3D Neon", "Chunky depth, arcade glow", premium = true, corner = 18.dp, lip = 9.dp, border = 2.dp, emoji = "🎮"),
  AppThemeStyle("manga", "Manga", "Ink panels, bold red ink", premium = true, corner = 9.dp, lip = 5.dp, border = 3.dp, emoji = "📕"),
  AppThemeStyle("anime", "Anime", "Sakura dusk, soft glow", premium = true, corner = 23.dp, lip = 5.dp, border = 2.dp, emoji = "🌸"),
  AppThemeStyle("sunset", "Sunset", "Warm amber after-hours", premium = true, corner = 20.dp, lip = 7.dp, border = 2.dp, emoji = "🌅"),
)

const val DEFAULT_STYLE_ID = "classic"
const val DEFAULT_ACCENT_ID = "green"

fun appThemeStyle(id: String?): AppThemeStyle =
  APP_THEMES.firstOrNull { it.id == id } ?: APP_THEMES.first()

data class AccentOption(
  val id: String,
  val name: String,
  val light: Color,
  val lightContainer: Color,
  val dark: Color,
  val darkContainer: Color,
)

val ACCENTS: List<AccentOption> = listOf(
  AccentOption("green", "Sprout", Color(0xFF58CC02), Color(0xFFD9FFBC), Color(0xFF7BE45A), Color(0xFF22470F)),
  AccentOption("sky", "Sky", Color(0xFF1CB0F6), Color(0xFFD3F0FF), Color(0xFF6FD3FF), Color(0xFF0F3546)),
  AccentOption("violet", "Violet", Color(0xFF8B5CF6), Color(0xFFEADFFF), Color(0xFFC4A7FF), Color(0xFF2A1A4F)),
  AccentOption("coral", "Coral", Color(0xFFFF5A5F), Color(0xFFFFDCDC), Color(0xFFFF9B9B), Color(0xFF4A1517)),
  AccentOption("gold", "Gold", Color(0xFFE8A800), Color(0xFFFFF1C2), Color(0xFFFFCC4D), Color(0xFF493700)),
  AccentOption("teal", "Teal", Color(0xFF0FA37F), Color(0xFFC6F5E7), Color(0xFF5FE3BF), Color(0xFF093B2E)),
  AccentOption("pink", "Bubblegum", Color(0xFFFF4FA3), Color(0xFFFFD9EA), Color(0xFFFF8CC4), Color(0xFF4A112D)),
)

fun accentOption(id: String?): AccentOption =
  ACCENTS.firstOrNull { it.id == id } ?: ACCENTS.first()

/** Values copied from the theme so components can build their own 3D chrome. */
data class AppThemeSpec(
  val style: AppThemeStyle,
  val accent: AccentOption,
  val shapes: Shapes,
)

val LocalAppThemeSpec = staticCompositionLocalOf {
  AppThemeSpec(appThemeStyle(DEFAULT_STYLE_ID), accentOption(DEFAULT_ACCENT_ID), Shapes())
}

private data class SurfacePalette(
  val background: Color,
  val surface: Color,
  val surfaceVariant: Color,
  val outline: Color,
  val onSurface: Color,
  val onSurfaceVariant: Color,
)

private fun paletteFor(styleId: String, dark: Boolean): SurfacePalette = when (styleId) {
  "bubble" -> if (dark) SurfacePalette(
    background = Color(0xFF191017),
    surface = Color(0xFF241820),
    surfaceVariant = Color(0xFF34232F),
    outline = Color(0xFF5C3B4E),
    onSurface = Color(0xFFFFEAF4),
    onSurfaceVariant = Color(0xFFCBA5BA),
  ) else SurfacePalette(
    background = Color(0xFFFFF7FB),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFFFEAF4),
    outline = Color(0xFFFFC9E3),
    onSurface = Color(0xFF3D2433),
    onSurfaceVariant = Color(0xFF8A6478),
  )

  "neon3d" -> if (dark) SurfacePalette(
    background = Color(0xFF07060E),
    surface = Color(0xFF12101F),
    surfaceVariant = Color(0xFF1E1932),
    outline = Color(0xFF3B2F68),
    onSurface = Color(0xFFEDE9FF),
    onSurfaceVariant = Color(0xFFA79FD0),
  ) else SurfacePalette(
    background = Color(0xFFF2F1FF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE5E2FF),
    outline = Color(0xFFB9B3FF),
    onSurface = Color(0xFF171235),
    onSurfaceVariant = Color(0xFF5B548C),
  )

  "manga" -> if (dark) SurfacePalette(
    background = Color(0xFF0B0B0B),
    surface = Color(0xFF171717),
    surfaceVariant = Color(0xFF232323),
    outline = Color(0xFFF5F5F5),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFB9B9B9),
  ) else SurfacePalette(
    background = Color(0xFFFFFDF5),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF2EEE2),
    outline = Color(0xFF111111),
    onSurface = Color(0xFF111111),
    onSurfaceVariant = Color(0xFF57534A),
  )

  "anime" -> if (dark) SurfacePalette(
    background = Color(0xFF160A13),
    surface = Color(0xFF221020),
    surfaceVariant = Color(0xFF32182E),
    outline = Color(0xFF6B3358),
    onSurface = Color(0xFFFFE9F6),
    onSurfaceVariant = Color(0xFFD6A6C3),
  ) else SurfacePalette(
    background = Color(0xFFFFF5FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFFFE7F3),
    outline = Color(0xFFF4B8D8),
    onSurface = Color(0xFF3B1630),
    onSurfaceVariant = Color(0xFF8A5477),
  )

  "sunset" -> if (dark) SurfacePalette(
    background = Color(0xFF140C06),
    surface = Color(0xFF20140C),
    surfaceVariant = Color(0xFF2E1D11),
    outline = Color(0xFF6B4525),
    onSurface = Color(0xFFFFEBD8),
    onSurfaceVariant = Color(0xFFD0A985),
  ) else SurfacePalette(
    background = Color(0xFFFFF8F0),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFFFE9D2),
    outline = Color(0xFFF3C79A),
    onSurface = Color(0xFF3A2412),
    onSurfaceVariant = Color(0xFF8A6A4E),
  )

  else -> if (dark) SurfacePalette(
    background = DarkCanvas,
    surface = DarkSurface,
    surfaceVariant = DarkSurfaceElevated,
    outline = DarkBorder,
    onSurface = PureWhite,
    onSurfaceVariant = DarkMuted,
  ) else SurfacePalette(
    background = PureWhite,
    surface = PureWhite,
    surfaceVariant = OffWhite,
    outline = HairlineGray,
    onSurface = InkBlack,
    onSurfaceVariant = MutedGray,
  )
}

fun buildAppColorScheme(styleId: String, accentId: String, dark: Boolean) = run {
  val palette = paletteFor(styleId, dark)
  val accent = accentOption(accentId)
  val primary = if (dark) accent.dark else accent.light
  val container = if (dark) accent.darkContainer else accent.lightContainer
  val onPrimary = if (primary.luminance() > 0.55f) InkBlack else PureWhite
  val onContainer = if (container.luminance() > 0.55f) InkBlack else PureWhite
  val scheme = if (dark) {
    androidx.compose.material3.darkColorScheme(
      primary = primary,
      onPrimary = onPrimary,
      primaryContainer = container,
      onPrimaryContainer = onContainer,
      secondary = primary,
      onSecondary = onPrimary,
      secondaryContainer = palette.surfaceVariant,
      onSecondaryContainer = palette.onSurface,
      tertiary = palette.onSurfaceVariant,
      onTertiary = palette.surface,
      background = palette.background,
      onBackground = palette.onSurface,
      surface = palette.surface,
      onSurface = palette.onSurface,
      surfaceVariant = palette.surfaceVariant,
      onSurfaceVariant = palette.onSurfaceVariant,
      outline = palette.outline,
      outlineVariant = palette.onSurface,
      error = Color(0xFFFF6B6B),
      onError = PureWhite,
      errorContainer = Color(0xFF3A1111),
      onErrorContainer = Color(0xFFFFB4B4),
    )
  } else {
    androidx.compose.material3.lightColorScheme(
      primary = primary,
      onPrimary = onPrimary,
      primaryContainer = container,
      onPrimaryContainer = onContainer,
      secondary = primary,
      onSecondary = onPrimary,
      secondaryContainer = palette.surfaceVariant,
      onSecondaryContainer = palette.onSurface,
      tertiary = palette.onSurfaceVariant,
      onTertiary = palette.surface,
      background = palette.background,
      onBackground = palette.onSurface,
      surface = palette.surface,
      onSurface = palette.onSurface,
      surfaceVariant = palette.surfaceVariant,
      onSurfaceVariant = palette.onSurfaceVariant,
      outline = palette.outline,
      outlineVariant = palette.onSurface,
      error = Color(0xFFD7263D),
      onError = PureWhite,
      errorContainer = Color(0xFFFFE3E5),
      onErrorContainer = Color(0xFF8C0F1D),
    )
  }
  scheme
}

fun shapesFor(styleId: String): Shapes {
  val corner = appThemeStyle(styleId).corner
  return Shapes(
    extraSmall = RoundedCornerShape(corner / 3),
    small = RoundedCornerShape(corner * 0.7f),
    medium = RoundedCornerShape(corner),
    large = RoundedCornerShape(corner * 1.2f),
    extraLarge = RoundedCornerShape(corner * 1.6f),
  )
}
