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

/**
 * Styles only change geometry + motion (corners, 3D lip, border weight). The palette
 * itself always stays StudiKitEZ monochrome — ink black on paper white — so the brand
 * identity never changes, no matter which style is selected.
 */
val APP_THEMES: List<AppThemeStyle> = listOf(
  AppThemeStyle("classic", "Classic", "The iconic ink-on-paper look", premium = false, corner = 16.dp, lip = 4.dp, border = 1.5.dp, emoji = "◼"),
  AppThemeStyle("bubble", "Bubble", "Pillowy, springy press", premium = false, corner = 27.dp, lip = 6.dp, border = 2.dp, emoji = "◯"),
  AppThemeStyle("neon3d", "3D Pop", "Chunky depth, arcade lift", premium = true, corner = 18.dp, lip = 9.dp, border = 2.dp, emoji = "▣"),
  AppThemeStyle("manga", "Manga", "Hard ink panels, comic timing", premium = true, corner = 7.dp, lip = 3.dp, border = 3.dp, emoji = "✒"),
  AppThemeStyle("anime", "Anime", "Fluid motion transitions", premium = true, corner = 23.dp, lip = 5.dp, border = 2.dp, emoji = "◈"),
  AppThemeStyle("sunset", "Spotlight", "High-contrast focus mode", premium = true, corner = 20.dp, lip = 7.dp, border = 2.dp, emoji = "◉"),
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

/**
 * Accent = the shade of ink used for primary buttons and highlights. Everything stays
 * inside the black-and-white brand system: white → black in light mode, black → white
 * in dark mode. IDs are kept from the previous palette so saved selections still apply.
 */
val ACCENTS: List<AccentOption> = listOf(
  AccentOption("green", "Ink", Color(0xFF0A0A0A), Color(0xFFF0F0F0), Color(0xFFFFFFFF), Color(0xFF1C1C1C)),
  AccentOption("sky", "Graphite", Color(0xFF262626), Color(0xFFF2F2F2), Color(0xFFEDEDED), Color(0xFF202020)),
  AccentOption("violet", "Slate", Color(0xFF3D3D3D), Color(0xFFF3F3F3), Color(0xFFD8D8D8), Color(0xFF252525)),
  AccentOption("coral", "Steel", Color(0xFF565656), Color(0xFFF4F4F4), Color(0xFFC2C2C2), Color(0xFF2A2A2A)),
  AccentOption("gold", "Ash", Color(0xFF6E6E6E), Color(0xFFF5F5F5), Color(0xFFABABAB), Color(0xFF303030)),
  AccentOption("teal", "Pearl", Color(0xFF777777), Color(0xFFF7F7F7), Color(0xFF949494), Color(0xFF353535)),
  AccentOption("pink", "Carbon", Color(0xFF1A1A1A), Color(0xFFEDEDED), Color(0xFFF5F5F5), Color(0xFF181818)),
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

/**
 * One brand palette for every style. Styles differ only in shape/3D chrome, never in
 * colour, so the app always reads as StudiKitEZ black & white.
 */
private fun paletteFor(dark: Boolean): SurfacePalette = if (dark) SurfacePalette(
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

fun buildAppColorScheme(styleId: String, accentId: String, dark: Boolean) = run {
  val palette = paletteFor(dark)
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
