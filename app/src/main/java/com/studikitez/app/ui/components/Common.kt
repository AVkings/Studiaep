package com.studikitez.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.studikitez.app.data.DesignCatalog

/** Staggered first-appearance entrance: fades and rises into place.
    Use on list items/sections with an index-based delay for a cascade. */
@Composable
fun Modifier.enterFade(delayMs: Int = 0): Modifier {
  val progress = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    progress.animateTo(
      1f,
      tween(380, delayMillis = delayMs.coerceIn(0, 450), easing = FastOutSlowInEasing),
    )
  }
  return graphicsLayer {
    alpha = progress.value
    translationY = (1f - progress.value) * 42f
  }
}

@Composable
fun GlassCard(
  modifier: Modifier = Modifier,
  padding: Dp = 18.dp,
  onClick: (() -> Unit)? = null,
  content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
  val shape = RoundedCornerShape(24.dp)
  var box = modifier
    .clip(shape)
    .background(MaterialTheme.colorScheme.surfaceVariant)
    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
  if (onClick != null) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
      targetValue = if (pressed) 0.97f else 1f,
      animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
      label = "card-press",
    )
    box = box
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .clickable(interactionSource = interaction, indication = null, onClick = onClick)
  }
  Column(box.padding(padding), content = content)
}

@Composable
fun Avatar(name: String, photo: String = "", size: Dp = 44.dp, effect: String = "", design: DesignCatalog? = null) {
  val initial = name.trim().take(1).uppercase().ifBlank { "S" }
  if (photo.startsWith("http")) {
    AsyncImage(
      model = photo, contentDescription = name,
      modifier = Modifier.size(size).clip(CircleShape),
      contentScale = ContentScale.Crop,
    )
    return
  }
  Box(
    Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
    contentAlignment = Alignment.Center,
  ) {
    Text(initial, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black, fontSize = (size.value * 0.42f).sp)
  }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: (() -> Unit)? = null) {
  val bg by animateColorAsState(
    targetValue = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
    animationSpec = tween(220),
    label = "pill-bg",
  )
  val fg by animateColorAsState(
    targetValue = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
    animationSpec = tween(220),
    label = "pill-fg",
  )
  var m = modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 11.dp, vertical = 6.dp)
  if (onClick != null) m = m.clickable(onClick = onClick)
  Text(text, modifier = m, color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}

@Composable
fun SectionTitle(title: String, action: String = "", onAction: (() -> Unit)? = null) {
  Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, fontSize = 17.sp)
    if (action.isNotBlank()) {
      Text(
        action, color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
        modifier = if (onAction != null) Modifier.clickable(onClick = onAction) else Modifier,
      )
    }
  }
}

@Composable
fun EmptyState(emoji: String, title: String, subtitle: String) {
  val t = rememberInfiniteTransition(label = "empty-bob")
  val bob by t.animateFloat(
    0f, 6f,
    infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse),
    label = "bob",
  )
  Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      emoji, fontSize = 38.sp,
      modifier = Modifier.graphicsLayer { translationY = -bob * density * 0.6f },
    )
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
    Text(
      subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, start = 12.dp, end = 12.dp),
      overflow = TextOverflow.Ellipsis,
    )
  }
}

fun relativeTime(millis: Long): String {
  if (millis <= 0) return ""
  val diff = System.currentTimeMillis() - millis
  return when {
    diff < 60_000 -> "now"
    diff < 3_600_000 -> "${diff / 60_000}m"
    diff < 86_400_000 -> "${diff / 3_600_000}h"
    diff < 7 * 86_400_000L -> "${diff / 86_400_000}d"
    else -> java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(millis))
  }
}

fun formatDuration(seconds: Long): String {
  val s = seconds.coerceAtLeast(0)
  val h = s / 3600
  val m = (s % 3600) / 60
  val sec = s % 60
  return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
  else String.format(java.util.Locale.US, "%d:%02d", m, sec)
}

@Composable
fun RingLoader(color: Color = MaterialTheme.colorScheme.primary) {
  val transition = rememberInfiniteTransition(label = "ring")
  val angle by transition.animateFloat(
    initialValue = 0f, targetValue = 360f,
    animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
    label = "angle",
  )
  androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
    val stroke = 3.dp.toPx()
    drawArc(
      color = Color.White.copy(alpha = 0.14f),
      startAngle = 0f, sweepAngle = 360f, useCenter = false,
      style = Stroke(stroke, cap = StrokeCap.Round),
      topLeft = Offset(stroke / 2, stroke / 2),
      size = Size(size.width - stroke, size.height - stroke),
    )
    drawArc(
      color = color, startAngle = angle, sweepAngle = 110f, useCenter = false,
      style = Stroke(stroke, cap = StrokeCap.Round),
      topLeft = Offset(stroke / 2, stroke / 2),
      size = Size(size.width - stroke, size.height - stroke),
    )
  }
}
