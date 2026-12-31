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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studikitesz.avkings.app.R

/** Strict monochrome editorial palette. Red only for unread, live and decline. */
@Immutable
data class MonoColors(
    val bg: Color,
    val surface: Color,
    val low: Color,
    val alt: Color,
    val high: Color,
    val ink: Color,
    val muted: Color,
    val outline: Color,
    val line: Color,
    val isDark: Boolean,
    val danger: Color = Color(0xFFDC2626),
    val badge: Color = Color(0xFFDC2626),
    val ok: Color = Color(0xFF12805C),
) {
    val onInk: Color get() = bg
}

private val LightMono = MonoColors(
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    low = Color(0xFFFAFAFA),
    alt = Color(0xFFF4F4F5),
    high = Color(0xFFE4E4E7),
    ink = Color(0xFF0A0A0A),
    muted = Color(0xFF52525B),
    outline = Color(0xFF71717A),
    line = Color(0xFFE4E4E7),
    isDark = false,
    danger = Color(0xFFDC2626),
    badge = Color(0xFFDC2626),
)

private val DarkMono = MonoColors(
    bg = Color(0xFF0E0E0E),
    surface = Color(0xFF0E0E0E),
    low = Color(0xFF161616),
    alt = Color(0xFF1C1C1E),
    high = Color(0xFF27272A),
    ink = Color(0xFFF4F4F5),
    muted = Color(0xFFA1A1AA),
    outline = Color(0xFF71717A),
    line = Color(0xFF27272A),
    isDark = true,
    danger = Color(0xFFEF4444),
    badge = Color(0xFFEF4444),
    ok = Color(0xFF3DDC97),
)

val LocalMonoColors = staticCompositionLocalOf { LightMono }

object Mono {
    val colors: MonoColors
        @Composable get() = LocalMonoColors.current
}

object Space {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
}

object R {
    val small = 12.dp
    val card = 20.dp
    val button = 14.dp
    val pill = 999.dp
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val MonoType = Typography(
    displayLarge = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp,
        letterSpacing = (-1.2).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 40.sp,
        letterSpacing = (-1.1).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp,
        letterSpacing = (-0.96).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp,
        letterSpacing = (-0.7).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp,
        letterSpacing = (-0.44).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp,
        letterSpacing = (-0.44).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp,
        letterSpacing = (-0.27).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp,
        letterSpacing = (-0.16).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp,
        letterSpacing = (-0.15).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp,
        letterSpacing = (-0.075).sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp,
        letterSpacing = (-0.07).sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp,
        letterSpacing = (-0.14).sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp,
    ),
)

@Composable
fun MonoTheme(themeMode: String, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkMono else LightMono
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInk,
            primaryContainer = colors.alt,
            onPrimaryContainer = colors.ink,
            secondary = colors.ink,
            onSecondary = colors.onInk,
            secondaryContainer = colors.alt,
            onSecondaryContainer = colors.ink,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.alt,
            onSurfaceVariant = colors.muted,
            outline = colors.line,
            outlineVariant = colors.line,
            error = colors.danger,
            onError = Color.White,
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInk,
            primaryContainer = colors.alt,
            onPrimaryContainer = colors.ink,
            secondary = colors.ink,
            onSecondary = colors.onInk,
            secondaryContainer = colors.alt,
            onSecondaryContainer = colors.ink,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.alt,
            onSurfaceVariant = colors.muted,
            outline = colors.line,
            outlineVariant = colors.line,
            error = colors.danger,
            onError = Color.White,
            scrim = Color.Black,
        )
    }
    CompositionLocalProvider(LocalMonoColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = MonoType, content = content)
    }
}
