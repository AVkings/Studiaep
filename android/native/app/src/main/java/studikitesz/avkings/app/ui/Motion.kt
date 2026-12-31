package studikitesz.avkings.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import studikitesz.avkings.app.ui.theme.Mono

/** Clickable with a springy press-down scale. Used on cards, chips and buttons. */
@Composable
fun Modifier.pressScale(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 650f),
        label = "pressScale",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/** 0..1 breathing value with a smooth in/out curve. */
@Composable
fun rememberBreath(periodMs: Int = 1800, min: Float = 0f, max: Float = 1f): Float {
    val transition = rememberInfiniteTransition(label = "breath")
    val value by transition.animateFloat(
        initialValue = min,
        targetValue = max,
        animationSpec = infiniteRepeatable(
            animation = tween(periodMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathValue",
    )
    return value
}

/** 0..1 looping rotation driver (0 to 360 degrees as a fraction). */
@Composable
fun rememberSpin(durationMs: Int = 2600): Float {
    val transition = rememberInfiniteTransition(label = "spin")
    val value by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spinValue",
    )
    return value
}

/** Soft pulsing glow behind a composable. Draws flame-like rings in the ink color. */
@Composable
fun Aura(glow: Color, modifier: Modifier = Modifier, intensity: Float = 1f, content: @Composable BoxScope.() -> Unit) {
    val breath = rememberBreath(periodMs = 2200)
    val spin = rememberSpin(4200)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val center = Offset(w / 2f, h / 2f)
            val base = maxOf(w, h) * 0.52f * (0.82f + 0.18f * breath)
            val halo = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = 0.34f * intensity), glow.copy(alpha = 0.12f * intensity), Color.Transparent),
                center = center,
                radius = base * 1.35f,
            )
            drawCircle(brush = halo, radius = base * 1.35f, center = center)
            // Three small orbiting flame sparks.
            for (i in 0 until 3) {
                val angle = Math.toRadians((spin + i * 120.0) % 360.0)
                val rx = w * 0.46f
                val ry = h * 0.34f
                val pos = Offset(center.x + (Math.cos(angle) * rx).toFloat(), center.y + (Math.sin(angle) * ry).toFloat())
                val r = (maxOf(w, h) * 0.045f) * (0.6f + 0.4f * breath)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glow.copy(alpha = 0.7f * intensity), Color.Transparent),
                        center = pos,
                        radius = r * 2.4f,
                    ),
                    radius = r * 2.4f,
                    center = pos,
                )
            }
        }
        content()
    }
}

/** Fade + rise entrance. Delay makes lists feel alive. */
@Composable
fun Appear(
    modifier: Modifier = Modifier,
    delayMs: Int = 0,
    rise: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        shown = true
    }
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(420, delayMillis = 0, easing = FastOutSlowInEasing),
        label = "appearAlpha",
    )
    val ty by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (shown) 0.dp else rise,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f),
        label = "appearRise",
    )
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            translationY = ty.toPx()
        },
        content = content,
    )
}

/** Number that counts up/down smoothly when the value changes. */
@Composable
fun CountingText(
    value: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val animated by animateIntAsState(
        targetValue = value,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "count",
    )
    Text("$animated", style = style, color = color, modifier = modifier)
}

/** Three bouncing dots for "Sallie is typing". */
@Composable
fun TypingDots(color: Color, modifier: Modifier = Modifier) {
    val t = rememberBreath(periodMs = 900)
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 3) {
            val phase = ((t + i * 0.22f) % 1f)
            val lift = (kotlin.math.sin(phase * Math.PI).toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        translationY = -lift * 6.dp.toPx()
                        alpha = 0.45f + 0.55f * lift
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** Shimmering placeholder line while content loads. */
@Composable
fun ShimmerLine(modifier: Modifier = Modifier, height: Dp = 14.dp) {
    val c = Mono.colors
    val t = rememberBreath(periodMs = 1100)
    Box(
        modifier = modifier
            .graphicsLayer { alpha = 0.35f + 0.4f * t }
            .size(width = 220.dp, height = height)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .background(c.high),
    )
}

/** Tiny pulsing "LIVE" dot. */
@Composable
fun PulsingDot(color: Color = Mono.colors.badge, size: Dp = 7.dp) {
    val t = rememberBreath(periodMs = 850)
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = 0.85f + 0.35f * t
                scaleY = 0.85f + 0.35f * t
                alpha = 0.55f + 0.45f * t
            }
            .clip(CircleShape)
            .background(color),
    )
}

/** Style alias so callers can write MaterialTheme.typography.titleLarge etc. */
@Composable
fun labelStyle(): TextStyle = MaterialTheme.typography.labelMedium
