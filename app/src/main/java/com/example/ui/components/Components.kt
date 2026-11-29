package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.Charcoal
import com.example.ui.theme.InkBlack
import com.example.ui.theme.PureWhite

/**
 * Duolingo-inspired chunky tactile button with a 3D bottom lip in crisp White & Black.
 */
@Composable
fun TactileButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  primary: Boolean = true,
  height: Dp = 52.dp,
  content: @Composable RowScope.() -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val lipDepth = 4.dp
  val pressOffset by animateDpAsState(
    targetValue = if (pressed && enabled) lipDepth else 0.dp,
    animationSpec = spring(stiffness = 700f),
    label = "btnOffset",
  )

  val scheme = MaterialTheme.colorScheme
  val faceBg = when {
    !enabled -> scheme.surfaceVariant
    primary -> scheme.primary
    else -> scheme.surface
  }
  val faceFg = when {
    !enabled -> scheme.onSurfaceVariant
    primary -> scheme.onPrimary
    else -> scheme.onSurface
  }
  val borderColor = if (enabled) scheme.outlineVariant else scheme.outline
  val lipColor = when {
    !enabled -> scheme.outline
    primary -> if (scheme.primary == InkBlack) Charcoal else Color(0xFFD4D4D4)
    else -> scheme.outlineVariant
  }

  val shape = RoundedCornerShape(16.dp)

  Box(
    modifier = modifier
      .height(height + lipDepth)
      .clip(shape)
  ) {
    // Bottom 3D lip
    Box(
      modifier = Modifier
        .matchParentSize()
        .padding(top = lipDepth)
        .background(lipColor, shape)
    )
    // Interactive face
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .height(height)
        .offset(y = pressOffset)
        .clip(shape)
        .clickable(
          interactionSource = interactionSource,
          indication = ripple(color = faceFg.copy(alpha = 0.2f)),
          enabled = enabled,
          onClick = onClick,
        ),
      shape = shape,
      color = faceBg,
      contentColor = faceFg,
      border = BorderStroke(2.dp, borderColor),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
      )
    }
  }
}

/**
 * Duolingo-style crisp bordered card with subtle bottom weight lip.
 */
@Composable
fun TactileCard(
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  onClick: (() -> Unit)? = null,
  containerColor: Color = MaterialTheme.colorScheme.surface,
  content: @Composable ColumnScope.() -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val borderCol = if (selected) scheme.outlineVariant else scheme.outline
  val borderWidth = if (selected) 2.dp else 1.5.dp
  val shape = RoundedCornerShape(18.dp)

  Box(modifier = modifier) {
    // Bottom shadow lip
    Box(
      modifier = Modifier
        .matchParentSize()
        .padding(top = 3.dp)
        .background(if (selected) scheme.outlineVariant else scheme.outline, shape)
    )
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 3.dp)
        .clip(shape)
        .then(
          if (onClick != null) {
            Modifier.clickable(onClick = onClick)
          } else Modifier
        ),
      shape = shape,
      color = containerColor,
      border = BorderStroke(borderWidth, borderCol),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        content = content,
      )
    }
  }
}

@Composable
fun StatPill(
  icon: ImageVector,
  value: String,
  label: String? = null,
  inverted: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val scheme = MaterialTheme.colorScheme
  val bg = if (inverted) scheme.primary else scheme.surface
  val fg = if (inverted) scheme.onPrimary else scheme.onSurface
  val border = if (inverted) scheme.primary else scheme.outline

  Row(
    modifier = modifier
      .clip(CircleShape)
      .background(bg)
      .border(1.5.dp, border, CircleShape)
      .padding(horizontal = 11.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label ?: value,
      tint = fg,
      modifier = Modifier.size(15.dp),
    )
    Spacer(modifier = Modifier.width(5.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
      color = fg,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun DuolingoProgressBar(
  progress: Float,
  modifier: Modifier = Modifier,
  height: Dp = 12.dp,
) {
  val target = progress.coerceIn(0f, 1f)
  val animatedProgress by animateFloatAsState(
    targetValue = target,
    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
    label = "progressFill",
  )
  val scheme = MaterialTheme.colorScheme
  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(height)
      .clip(CircleShape)
      .background(scheme.surfaceVariant)
      .border(1.dp, scheme.outline, CircleShape)
  ) {
    if (animatedProgress > 0f) {
      Box(
        modifier = Modifier
          .fillMaxWidth(animatedProgress)
          .height(height)
          .clip(CircleShape)
          .background(scheme.primary)
      ) {
        // Subtle glossy highlight line like Duolingo's progress bar
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .height(2.dp)
            .clip(CircleShape)
            .background(PureWhite.copy(alpha = 0.25f))
        )
      }
    }
  }
}

@Composable
fun AnimatedCounterText(
  target: Int,
  suffix: String = "",
  style: TextStyle = MaterialTheme.typography.headlineSmall,
  color: Color = MaterialTheme.colorScheme.onSurface,
) {
  val animated by animateIntAsState(
    targetValue = target,
    animationSpec = tween(durationMillis = 650),
    label = "counter_$suffix",
  )
  Text(
    text = "$animated$suffix",
    style = style,
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
fun PulsingBadgeDot(
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.primary,
) {
  val inf = rememberInfiniteTransition(label = "pulseDot")
  val scale by inf.animateFloat(
    initialValue = 0.85f,
    targetValue = 1.25f,
    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
    label = "pulseScale",
  )
  Box(
    modifier = modifier
      .size(9.dp)
      .scale(scale)
      .clip(CircleShape)
      .background(color)
  )
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 36.dp) {
  val scheme = MaterialTheme.colorScheme
  Box(
    modifier = modifier
      .size(size)
      .clip(RoundedCornerShape(10.dp))
      .background(scheme.primary),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = "S",
      style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
      color = scheme.onPrimary,
    )
  }
}
