package com.studikitez.app.ui.screens

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * The liquid "S" mark. A wave of light rises through the S, then the whole frame
 * zooms out into the app (the splash-to-home transition requested for launch).
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
  val fill = remember { Animatable(0f) }
  val scale = remember { Animatable(1.12f) }
  val alpha = remember { Animatable(1f) }
  val wave = rememberInfiniteTransition(label = "wave")
  val phase by wave.animateFloat(
    initialValue = 0f, targetValue = (2 * PI).toFloat(),
    animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
    label = "phase",
  )

  LaunchedEffect(Unit) {
    fill.animateTo(1f, tween(1500, easing = FastOutSlowInEasing))
    delay(350)
    coroutineScope { launch { scale.animateTo(0.86f, tween(620, easing = FastOutSlowInEasing)) } }
    alpha.animateTo(0f, tween(420))
    onDone()
  }

  Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer {
      scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value
    }) {
      LiquidS(size = 220.dp, fill = fill.value, phase = phase)
      Spacer(Modifier.height(10.dp))
      Text(
        "STUDIKITEZ",
        color = Color(0xFFEDEFF5),
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 7.sp,
      )
      Text(
        "learn loud",
        color = Color(0xFF8B93FF),
        fontSize = 11.sp,
        letterSpacing = 4.sp,
        modifier = Modifier.height(20.dp),
      )
    }
  }
}

@Composable
fun LiquidS(size: Dp = 200.dp, fill: Float = 1f, phase: Float = 0f) {
  Canvas(Modifier.size(size)) {
    val w = this.size.width
    val h = this.size.height
    val textSize = h * 0.86f
    val baseline = h * 0.88f

    val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0x1FFFFFFF
      this.textSize = textSize
      typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
      textAlign = Paint.Align.CENTER
    }
    drawIntoCanvas { it.nativeCanvas.drawText("S", w / 2f, baseline, base) }

    val clipped = (h * (1f - fill)).coerceIn(0f, h)
    if (fill > 0.01f) {
      val amp = h * 0.035f
      val path = Path().apply {
        moveTo(0f, clipped + sin(phase) * amp)
        var x = 0f
        while (x <= w) {
          lineTo(x, clipped + sin(phase + x / w * 2.2f * PI.toFloat()) * amp)
          x += w / 28f
        }
        lineTo(w, h)
        lineTo(0f, h)
        close()
      }
      clipPath(path) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
          this.textSize = textSize
          typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
          textAlign = Paint.Align.CENTER
          shader = LinearGradient(
            0f, clipped, w, h,
            intArrayOf(0xFF8B93FF.toInt(), 0xFFE9F9FF.toInt(), 0xFF7CFFEA.toInt(), 0xFF9A7BFF.toInt()),
            null, Shader.TileMode.CLAMP,
          )
        }
        drawIntoCanvas { it.nativeCanvas.drawText("S", w / 2f, baseline, paint) }
        drawRect(
          Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color.Transparent), startY = clipped, endY = clipped + h * 0.18f),
          size = Size(w, h * 0.18f),
          topLeft = Offset(0f, clipped),
        )
      }
    }
    drawCircle(
      brush = Brush.radialGradient(listOf(Color(0x338B93FF), Color.Transparent), center = Offset(w / 2, h / 2), radius = w * 0.7f),
      radius = w * 0.7f, center = Offset(w / 2, h / 2),
    )
  }
}

@Composable
fun AuroraBackground(content: @Composable () -> Unit) {
  val t = rememberInfiniteTransition(label = "aurora")
  val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
  val b by t.animateFloat(1f, 0f, infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
  val bg = MaterialTheme.colorScheme.background
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  Box(
    Modifier.fillMaxSize().background(bg)
      .drawWithContent {
        drawContent()
        drawCircle(
          brush = Brush.radialGradient(
            listOf(primary.copy(alpha = 0.16f), Color.Transparent),
            center = Offset(size.width * (0.2f + a * 0.5f), size.height * 0.12f),
            radius = size.width * 0.85f,
          ),
          radius = size.width * 0.85f,
          center = Offset(size.width * (0.2f + a * 0.5f), size.height * 0.12f),
        )
        drawCircle(
          brush = Brush.radialGradient(
            listOf(secondary.copy(alpha = 0.13f), Color.Transparent),
            center = Offset(size.width * (0.9f - b * 0.5f), size.height * 0.55f),
            radius = size.width * 0.7f,
          ),
          radius = size.width * 0.7f,
          center = Offset(size.width * (0.9f - b * 0.5f), size.height * 0.55f),
        )
      },
  ) { content() }
}
