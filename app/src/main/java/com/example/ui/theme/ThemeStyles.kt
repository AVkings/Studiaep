package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A selectable visual skin. Styles change geometry (corner radius, press depth,
 * border weight) *and* the surface mood (clean paper, bubble tint, manga paper,
 * anime sky), while the brand always stays black-and-white + blue/green.
 * Premium-only styles fall back to [DEFAULT_STYLE_ID] for free accounts.
 */
data class AppThemeStyle(
  val id: String,
  val name: String,
  val tagline: String,
  val premium: Boolean,
  val corner: Dp,
  val lip: Dp,
  val border: Dp,
  val glyph: String,
)

val APP_THEMES: List<AppThemeStyle> = listOf(
  AppThemeStyle("classic", "Classic", "Crisp paper, electric blue", premium = false, corner = 22.dp, lip = 3.dp, border = 0.dp, glyph = "S"),
  AppThemeStyle("bubble", "Bubble", "Soft rounded, springy press", premium = false, corner = 30.dp, lip = 5.dp, border = 0.dp, glyph = "◉"),
  AppThemeStyle("neon3d", "3D Pop", "Chunky depth, arcade lift", premium = true, corner = 20.dp, lip = 8.dp, border = 1.dp, glyph = "▣"),
  AppThemeStyle("manga", "Manga", "Ink panels & comic timing", premium = true, corner = 10.dp, lip = 2.dp, border = 2.dp, glyph = "✒"),
  AppThemeStyle("anime", "Anime", "Japanese summer, sky & sakura", premium = true, corner = 24.dp, lip = 4.dp, border = 0.dp, glyph = "☀"),
  AppThemeStyle("sunset", "Spotlight", "High-contrast focus mode", premium = true, corner = 18.dp, lip = 6.dp, border = 1.dp, glyph = "◆"),
)

const val DEFAULT_STYLE_ID = "classic"
const val DEFAULT_ACCENT_ID = "blue"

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
 * Blue and green lead the palette, with a few supporting shades. The app keeps
 * black & white as the base, so every option still reads as StudiKitEZ.
 */
val ACCENTS: List<AccentOption> = listOf(
  AccentOption("blue", "Electric Blue", BrandBlue, BrandBlueSoft, Color(0xFF6FA0FF), Color(0xFF152B5A)),
  AccentOption("green", "Emerald", BrandGreen, BrandGreenSoft, Color(0xFF4ADE80), Color(0xFF0C3B24)),
  AccentOption("sky", "Sky", BrandBlueBright, Color(0xFFDDEEFF), Color(0xFF7DD3FC), Color(0xFF0B3550)),
  AccentOption("teal", "Teal", BrandTeal, BrandTealSoft, Color(0xFF5EEAD4), Color(0xFF0B3B38)),
  AccentOption("violet", "Indigo", BrandIndigo, BrandIndigoSoft, Color(0xFFA5B4FC), Color(0xFF1E1B4B)),
  AccentOption("coral", "Rose", BrandRose, BrandRoseSoft, Color(0xFFFDA4AF), Color(0xFF4C0519)),
  AccentOption("gold", "Amber", BrandAmber, BrandAmberSoft, Color(0xFFFCD34D), Color(0xFF451A03)),
)

fun accentOption(id: String?): AccentOption =
  ACCENTS.firstOrNull { it.id == id } ?: ACCENTS.first()

/** Values copied from the theme so components can build their own 3D chrome. */
data class AppThemeSpec(
  val style: AppThemeStyle,
  val accent: AccentOption,
  val shapes: Shapes,
  val heroStart: Color = BrandBlue,
  val heroEnd: Color = BrandIndigo,
  val success: Color = BrandGreen,
  val brandGlyph: String = "S",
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
 * Per-style surface mood. Base colours stay in the brand family; each style just
 * shifts the temperature (plain paper, bubble tint, manga newsprint, anime sky).
 */
private fun paletteFor(styleId: String, dark: Boolean): SurfacePalette {
  if (dark) {
    return when (styleId) {
      "bubble" -> SurfacePalette(
        background = Color(0xFF0A0F1C), surface = Color(0xFF121A2A), surfaceVariant = Color(0xFF1B2639),
        outline = Color(0xFF2C3A55), onSurface = Color(0xFFEFF4FF), onSurfaceVariant = Color(0xFFA3B1CC),
      )
      "manga" -> SurfacePalette(
        background = Color(0xFF070707), surface = Color(0xFF111111), surfaceVariant = Color(0xFF1C1C1C),
        outline = Color(0xFFF2F2F2), onSurface = Color(0xFFFFFFFF), onSurfaceVariant = Color(0xFFBFBFBF),
      )
      "anime" -> SurfacePalette(
        background = Color(0xFF06121F), surface = Color(0xFF0B1B2C), surfaceVariant = Color(0xFF12283D),
        outline = Color(0xFF243F58), onSurface = Color(0xFFEAF7FF), onSurfaceVariant = Color(0xFF9EC4DA),
      )
      "neon3d", "sunset" -> SurfacePalette(
        background = Color(0xFF070B14), surface = Color(0xFF101727), surfaceVariant = Color(0xFF19233A),
        outline = Color(0xFF2A3854), onSurface = Color(0xFFEEF3FF), onSurfaceVariant = Color(0xFF9DABC6),
      )
      else -> SurfacePalette(
        background = DarkCanvas, surface = DarkSurface, surfaceVariant = DarkSurfaceElevated,
        outline = DarkBorder, onSurface = PureWhite, onSurfaceVariant = DarkMuted,
      )
    }
  }
  return when (styleId) {
    "bubble" -> SurfacePalette(
      background = Color(0xFFF4F8FF), surface = PureWhite, surfaceVariant = Color(0xFFEAF2FF),
      outline = Color(0xFFD8E5FA), onSurface = InkBlack, onSurfaceVariant = Color(0xFF5A6B87),
    )
    "manga" -> SurfacePalette(
      background = Color(0xFFFBF6EA), surface = Color(0xFFFFFDF7), surfaceVariant = Color(0xFFF1E9D6),
      outline = InkBlack, onSurface = InkBlack, onSurfaceVariant = Color(0xFF5B5345),
    )
    "anime" -> SurfacePalette(
      background = Color(0xFFF1F8FF), surface = PureWhite, surfaceVariant = Color(0xFFE2F1FF),
      outline = Color(0xFFCFE6FA), onSurface = Color(0xFF0B1B2E), onSurfaceVariant = Color(0xFF517087),
    )
    "neon3d", "sunset" -> SurfacePalette(
      background = Color(0xFFF3F6FF), surface = PureWhite, surfaceVariant = Color(0xFFE8EEFC),
      outline = Color(0xFFD5E0F5), onSurface = InkBlack, onSurfaceVariant = Color(0xFF5A6A86),
    )
    else -> SurfacePalette(
      background = PaperWhite, surface = PureWhite, surfaceVariant = OffWhite,
      outline = HairlineGray, onSurface = InkBlack, onSurfaceVariant = MutedGray,
    )
  }
}

fun buildAppColorScheme(styleId: String, accentId: String, dark: Boolean) = run {
  val palette = paletteFor(styleId, dark)
  val accent = accentOption(accentId)
  val primary = if (dark) accent.dark else accent.light
  val container = if (dark) accent.darkContainer else accent.lightContainer
  val onPrimary = if (primary.luminance() > 0.55f) InkBlack else PureWhite
  val onContainer = if (container.luminance() > 0.55f) InkBlack else PureWhite
  // Green stays as the success/secondary signal; blue sits in tertiary unless
  // the user picked green as the primary.
  val secondary = if (dark) BrandGreenBright else BrandGreen
  val secondaryContainer = if (dark) Color(0xFF0C3B24) else BrandGreenSoft
  val tertiary = if (dark) BrandBlueBright else BrandBlue
  val tertiaryContainer = if (dark) Color(0xFF152B5A) else BrandBlueSoft
  if (dark) {
    androidx.compose.material3.darkColorScheme(
      primary = primary,
      onPrimary = onPrimary,
      primaryContainer = container,
      onPrimaryContainer = onContainer,
      secondary = secondary,
      onSecondary = InkBlack,
      secondaryContainer = secondaryContainer,
      onSecondaryContainer = Color(0xFFDCFCE7),
      tertiary = tertiary,
      onTertiary = InkBlack,
      tertiaryContainer = tertiaryContainer,
      onTertiaryContainer = Color(0xFFDBEAFE),
      background = palette.background,
      onBackground = palette.onSurface,
      surface = palette.surface,
      onSurface = palette.onSurface,
      surfaceVariant = palette.surfaceVariant,
      onSurfaceVariant = palette.onSurfaceVariant,
      outline = palette.outline,
      outlineVariant = palette.outline,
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
      secondary = secondary,
      onSecondary = PureWhite,
      secondaryContainer = secondaryContainer,
      onSecondaryContainer = Color(0xFF064E3B),
      tertiary = tertiary,
      onTertiary = onPrimary,
      tertiaryContainer = tertiaryContainer,
      onTertiaryContainer = Color(0xFF1E3A8A),
      background = palette.background,
      onBackground = palette.onSurface,
      surface = palette.surface,
      onSurface = palette.onSurface,
      surfaceVariant = palette.surfaceVariant,
      onSurfaceVariant = palette.onSurfaceVariant,
      outline = palette.outline,
      outlineVariant = palette.outline,
      error = Color(0xFFD7263D),
      onError = PureWhite,
      errorContainer = Color(0xFFFFE3E5),
      onErrorContainer = Color(0xFF8C0F1D),
    )
  }
}

fun heroColors(styleId: String, accentId: String, dark: Boolean): Pair<Color, Color> {
  val accent = accentOption(accentId)
  val start = if (dark) accent.dark else accent.light
  val end = when (styleId) {
    "manga" -> if (dark) Color(0xFF3F3F46) else InkBlack
    "anime" -> if (dark) Color(0xFF0369A1) else BrandBlueBright
    "bubble" -> if (dark) Color(0xFF1D4ED8) else BrandIndigo
    else -> if (dark) Color(0xFF4338CA) else BrandIndigo
  }
  return start to end
}

fun shapesFor(styleId: String): Shapes {
  val corner = appThemeStyle(styleId).corner
  return Shapes(
    extraSmall = RoundedCornerShape(corner / 3),
    small = RoundedCornerShape(corner * 0.65f),
    medium = RoundedCornerShape(corner),
    large = RoundedCornerShape(corner * 1.15f),
    extraLarge = RoundedCornerShape(corner * 1.5f),
  )
}
