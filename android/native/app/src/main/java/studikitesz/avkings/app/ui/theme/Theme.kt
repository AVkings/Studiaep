package studikitesz.avkings.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studikitesz.avkings.app.core.ThemeChoice
import studikitesz.avkings.app.core.Themes

@Immutable
data class StudioColors(
    val background: Color,
    val surface: Color,
    val divider: Color,
    val ink: Color,
    val muted: Color,
    val isDark: Boolean,
) {
    val inverse: Color get() = if (isDark) Color.Black else Color.White
    val accent: Color get() = ink
}

private val LightDefaults = StudioColors(
    background = Color.White,
    surface = Color(0xFFF5F5F5),
    divider = Color(0xFFE5E5E5),
    ink = Color.Black,
    muted = Color(0xFF6B6B6B),
    isDark = false,
)

private val DarkDefaults = StudioColors(
    background = Color.Black,
    surface = Color(0xFF111111),
    divider = Color(0xFF222222),
    ink = Color.White,
    muted = Color(0xFF9A9A9A),
    isDark = true,
)

val LocalStudioColors = staticCompositionLocalOf { LightDefaults }

/** Active appearance pack ("", manga, bubble, 3d, pixar, mono, paper, noir). */
val LocalPack = staticCompositionLocalOf { "" }

object Studio {
    val colors: StudioColors
        @Composable get() = LocalStudioColors.current
}

fun StudioColors.fromTheme(theme: ThemeChoice): StudioColors = StudioColors(
    background = Color(theme.background),
    surface = Color(theme.surface),
    divider = Color(theme.divider),
    ink = Color(theme.ink),
    muted = Color(theme.ink).copy(alpha = 0.55f),
    isDark = theme.dark,
)

private val StudioTypography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-2).sp),
        displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.6).sp),
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontWeight = FontWeight.Normal, fontFamily = FontFamily.SansSerif),
        bodyMedium = base.bodyMedium.copy(fontWeight = FontWeight.Normal, fontFamily = FontFamily.SansSerif),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium),
    )
}

@Composable
fun StudioTheme(
    themeId: String,
    serverThemes: List<ThemeChoice> = emptyList(),
    pack: String = "",
    content: @Composable () -> Unit,
) {
    val chosen = if (themeId == "system") {
        if (isSystemInDarkTheme()) Themes.byId("ink", serverThemes) else Themes.byId("paper", serverThemes)
    } else {
        Themes.byId(themeId, serverThemes)
    }
    val colors = (if (chosen.dark) DarkDefaults else LightDefaults).fromTheme(chosen)

    val scheme = if (colors.isDark) {
        darkColorScheme(
            background = colors.background,
            surface = colors.surface,
            onBackground = colors.ink,
            onSurface = colors.ink,
            primary = colors.ink,
            onPrimary = colors.inverse,
            secondary = colors.ink,
            onSecondary = colors.inverse,
            outline = colors.divider,
            outlineVariant = colors.divider,
            surfaceVariant = colors.surface,
            onSurfaceVariant = colors.muted,
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            background = colors.background,
            surface = colors.surface,
            onBackground = colors.ink,
            onSurface = colors.ink,
            primary = colors.ink,
            onPrimary = colors.inverse,
            secondary = colors.ink,
            onSecondary = colors.inverse,
            outline = colors.divider,
            outlineVariant = colors.divider,
            surfaceVariant = colors.surface,
            onSurfaceVariant = colors.muted,
            scrim = Color.Black,
        )
    }

    CompositionLocalProvider(LocalStudioColors provides colors, LocalPack provides pack) {
        MaterialTheme(
            colorScheme = scheme,
            typography = StudioTypography,
            content = content,
        )
    }
}

object Spacing {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val x12 = 48.dp
}

object Radii {
    val card = 16.dp
    val button = 12.dp
    val pill = 24.dp
}
