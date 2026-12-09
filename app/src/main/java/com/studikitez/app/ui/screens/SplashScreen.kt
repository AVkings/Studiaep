package com.studikitez.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clean flat splash: the S springs in with an overshoot, two rings expand
 * gently behind it, then the whole mark zooms forward and fades as the app
 * cross-fades in underneath — the "frame zooming out of the S" exit.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
  val bg = MaterialTheme.colorScheme.background
  val accent = MaterialTheme.colorScheme.primary
  val enter = remember { Animatable(0f) }
  val exit = remember { Animatable(0f) }
  val ring1 = remember { Animatable(0f) }
  val ring2 = remember { Animatable(0f) }

  LaunchedEffect(Unit) {
    launch { ring1.animateTo(1f, tween(950, easing = FastOutSlowInEasing)) }
    launch {
      delay(240)
      ring2.animateTo(1f, tween(950, easing = FastOutSlowInEasing))
    }
    enter.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessLow))
    delay(620)
    exit.animateTo(1f, tween(540, easing = FastOutSlowInEasing))
    onDone()
  }

  Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.Center) {
    ExpandingRing(ring1.value, accent)
    ExpandingRing(ring2.value, accent)
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.graphicsLayer {
        val e = enter.value
        val x = exit.value
        val s = (0.55f + 0.45f * e) * (1f + 2.6f * x)
        scaleX = s
        scaleY = s
        alpha = e * (1f - x * x)
        translationY = (1f - e) * 60f
      },
    ) {
      LiquidS(size = 186.dp)
      Spacer(Modifier.height(20.dp))
      Text(
        "STUDIKITEZ",
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 16.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = 8.sp,
      )
      Spacer(Modifier.height(6.dp))
      Text(
        "learn loud",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
        letterSpacing = 5.sp,
      )
    }
  }
}

@Composable
private fun ExpandingRing(progress: Float, color: Color) {
  Box(
    Modifier.size(200.dp).graphicsLayer {
      val s = 0.55f + progress * 1.25f
      scaleX = s
      scaleY = s
      alpha = (1f - progress) * 0.55f
    }.border(2.dp, color, CircleShape)
  )
}

@Composable
fun LiquidS(size: Dp = 200.dp, fill: Float = 1f, phase: Float = 0f) {
  val accent = MaterialTheme.colorScheme.primary
  Box(Modifier.size(size), contentAlignment = Alignment.Center) {
    Box(
      Modifier.fillMaxSize()
        .border(2.5.dp, accent.copy(alpha = 0.55f), CircleShape)
    )
    Text(
      "S",
      color = accent,
      fontSize = (size.value * 0.58f).sp,
      lineHeight = (size.value * 0.58f).sp,
      fontWeight = FontWeight.Black,
    )
  }
}

/** Flat living background: pure background colour with two slowly drifting
    solid discs at very low alpha. No gradients anywhere. */
@Composable
fun AuroraBackground(content: @Composable () -> Unit) {
  val t = rememberInfiniteTransition(label = "bg-drift")
  val a by t.animateFloat(
    0f, 1f,
    infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Reverse),
    label = "a",
  )
  val b by t.animateFloat(
    0f, 1f,
    infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse),
    label = "b",
  )
  val bg = MaterialTheme.colorScheme.background
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  Box(Modifier.fillMaxSize().background(bg)) {
    Box(
      Modifier.size(340.dp).align(Alignment.TopStart)
        .offset(x = (-90f + a * 150f).dp, y = (-70f + a * 55f).dp)
        .background(primary.copy(alpha = 0.07f), CircleShape)
    )
    Box(
      Modifier.size(300.dp).align(Alignment.BottomEnd)
        .offset(x = (80f - b * 130f).dp, y = (60f - b * 45f).dp)
        .background(secondary.copy(alpha = 0.06f), CircleShape)
    )
    content()
  }
}
