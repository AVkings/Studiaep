package studikitesz.avkings.app.ui.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.delay

/** The spring language of the app: every press and entrance uses it. */
object Motion {
    private const val DAMPING = 0.6f
    private const val STIFFNESS = 400f

    fun <T> springSpec() = spring<T>(dampingRatio = DAMPING, stiffness = STIFFNESS)
    fun <T> softSpring() = spring<T>(dampingRatio = 0.8f, stiffness = 260f)

    /** Stagger step for list entrances. */
    const val STAGGER_MS = 40
}

/**
 * Scale-on-press. 0.96 down, overshoot on release, plus an optional haptic.
 */
@Composable
fun Modifier.pressScale(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        scale.animateTo(
            targetValue = if (pressed && enabled) pressedScale else 1f,
            animationSpec = Motion.springSpec(),
        )
    }
    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Entrance: fade + slide up 24dp, delayed by index*40ms. */
@Composable
fun StaggeredAppear(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(14) * Motion.STAGGER_MS.toLong())
        visible = true
    }
    val alpha = remember { Animatable(0f) }
    val shift = remember { Animatable(24f) }
    LaunchedEffect(visible) {
        if (visible) {
            alpha.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
            shift.animateTo(0f, Motion.springSpec())
        }
    }
    val density = LocalDensity.current
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha.value }
            .offset(y = with(density) { shift.value.dp }),
    ) {
        content()
    }
}

/**
 * Loading shimmer: a solid block sweeps across, no gradients.
 */
@Composable
fun Modifier.shimmer(): Modifier {
    val colors = Studio.colors
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "sweep",
    )
    val sweep = if (colors.isDark) Color.White else Color.Black
    return this
        .background(colors.surface)
        .drawWithContent {
            drawContent()
            val width = size.width * 0.28f
            val x = progress * size.width
            drawRect(
                color = sweep.copy(alpha = 0.10f),
                topLeft = Offset(x - width / 2f, 0f),
                size = Size(width, size.height),
            )
        }
}

/** Shimmer placeholder card. */
@Composable
fun ShimmerCard(height: Dp = 96.dp, width: Dp? = null, radius: Dp = 16.dp) {
    var base = Modifier.height(height)
    base = if (width != null) base.width(width) else base.fillMaxWidth()
    Box(
        base
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(radius))
            .shimmer()
            .background(Studio.colors.surface),
    )
}

/** Slot-machine digits, one column per place value. */
@Composable
fun RollingNumber(
    value: Int,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
) {
    val text = value.toString()
    androidx.compose.foundation.layout.Row(modifier = modifier) {
        text.forEachIndexed { index, digit ->
            AnimatedContent(
                targetState = digit,
                transitionSpec = {
                    (slideInVertically(Motion.springSpec()) { it } + fadeIn(tween(120)))
                        .togetherWith(slideOutVertically(Motion.springSpec()) { -it } + fadeOut(tween(120)))
                },
                label = "digit$index",
            ) { d ->
                androidx.compose.material3.Text(
                    text = d.toString(),
                    style = style,
                    color = Studio.colors.ink,
                )
            }
        }
    }
}

/** Three bouncing typing dots. */
@Composable
fun TypingDots(
    modifier: Modifier = Modifier,
    color: Color = Studio.colors.muted,
    dot: Dp = 6.dp,
) {
    val transition = rememberInfiniteTransition(label = "typing")
    androidx.compose.foundation.layout.Row(modifier = modifier) {
        repeat(3) { index ->
            val lift by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(520, easing = FastOutSlowInEasing),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    initialStartOffset = androidx.compose.animation.core.StartOffset(index * 120),
                ),
                label = "dot$index",
            )
            Box(
                Modifier
                    .offset(y = (-lift * 4).dp)
                    .size(dot)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.4f + 0.6f * lift)),
            )
        }
    }
}

/** Success pulse: quick 0.96 -> 1.0 bounce. */
@Composable
fun SuccessPulse(trigger: Int, content: @Composable () -> Unit) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            scale.snapTo(0.96f)
            scale.animateTo(1.08f, Motion.springSpec())
            scale.animateTo(1f, Motion.springSpec())
        }
    }
    Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { content() }
}
