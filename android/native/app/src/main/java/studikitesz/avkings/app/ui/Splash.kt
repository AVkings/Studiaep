package studikitesz.avkings.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studikitesz.avkings.app.ui.motion.Motion
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.delay

/**
 * Bold S springs in (0.5 -> 1.1 -> 1.0), two rings expand behind it, then the
 * mark zooms to 1.4 and dissolves. Total ~1.2s.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val colors = Studio.colors
    val scale = remember { Animatable(0.5f) }
    val ring = remember { Animatable(0f) }
    val ring2 = remember { Animatable(0f) }
    val dissolve = remember { Animatable(0f) }
    val zoom = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        scale.animateTo(1.1f, Motion.springSpec())
        scale.animateTo(1f, Motion.springSpec())
        ring.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(120)
        ring2.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(700)
        dissolve.animateTo(1f, tween(260))
        zoom.animateTo(1.4f, tween(420, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(1180)
        onDone()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(260.dp)) {
            fun drawRing(progress: Float) {
                if (progress <= 0f) return
                val radius = size.minDimension * (0.18f + 0.32f * progress)
                drawCircle(
                    color = colors.ink.copy(alpha = (1f - progress) * 0.5f),
                    radius = radius,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
            drawRing(ring.value)
            drawRing(ring2.value)
        }

        Text(
            text = "S",
            fontSize = 96.sp,
            lineHeight = 96.sp,
            fontWeight = FontWeight.Bold,
            color = colors.ink,
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value * zoom.value
                scaleY = scale.value * zoom.value
                alpha = 1f - dissolve.value
            },
        )
    }
}
