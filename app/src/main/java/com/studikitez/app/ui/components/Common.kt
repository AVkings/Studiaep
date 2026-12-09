package com.studikitez.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.studikitez.app.data.DesignCatalog
import com.studikitez.app.ui.theme.EffectText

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
    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f))
    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), shape)
  if (onClick != null) box = box.clickable(onClick = onClick)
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
    Modifier.size(size).clip(CircleShape).background(
      Brush.linearGradient(
        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary),
        start = Offset(0f, 0f), end = Offset(140f, 140f),
      )
    ),
    contentAlignment = Alignment.Center,
  ) {
    Text(initial, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black, fontSize = (size.value * 0.42f).sp)
  }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: (() -> Unit)? = null) {
  val bg = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
  val fg = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
  var m = modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 11.dp, vertical = 6.dp)
  if (onClick != null) m = m.clickable(onClick = onClick)
  Text(text, modifier = m, color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}

@Composable
fun SectionTitle(title: String, action: String = "", onAction: (() -> Unit)? = null) {
  Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Text(title, style = MaterialTheme.typography.titleMedium)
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
  Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(emoji, fontSize = 38.sp)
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
  val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "ring")
  val angle by transition.animateFloat(
    initialValue = 0f, targetValue = 360f,
    animationSpec = androidx.compose.animation.core.infiniteRepeatable(
      androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)
    ),
    label = "angle",
  )
  androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
    val stroke = 3.dp.toPx()
    drawArc(
      color = Color.White.copy(alpha = 0.14f),
      startAngle = 0f, sweepAngle = 360f, useCenter = false,
      style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
      topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
      size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
    )
    drawArc(
      color = color, startAngle = angle, sweepAngle = 110f, useCenter = false,
      style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
      topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
      size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
    )
  }
}
