package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.InkBlack
import com.example.ui.theme.LocalAppThemeSpec
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Duolingo-inspired chunky tactile button with 3D bottom lip & bouncy spring press.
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
  val spec = LocalAppThemeSpec.current
  val lipDepth = spec.style.lip
  val pressOffset by animateDpAsState(
    targetValue = if (pressed && enabled) lipDepth else 0.dp,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 700f),
    label = "btnOffset",
  )
  val pressScale by animateFloatAsState(
    targetValue = if (pressed && enabled) 0.97f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 700f),
    label = "btnScale",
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
    primary -> lerp(faceBg, InkBlack, 0.28f)
    else -> scheme.outline
  }

  val shape = RoundedCornerShape(spec.style.corner)

  Box(
    modifier = modifier
      .scale(pressScale)
      .height(height + lipDepth)
      .clip(shape)
  ) {
    Box(
      modifier = Modifier
        .matchParentSize()
        .padding(top = lipDepth)
        .background(lipColor, shape)
    )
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
      border = BorderStroke(spec.style.border, borderColor),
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
 * Duolingo-style crisp bordered card with subtle bottom weight lip & interactive spring bounce.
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
  val spec = LocalAppThemeSpec.current
  val borderCol = if (selected) scheme.outlineVariant else scheme.outline
  val borderWidth = if (selected) spec.style.border + 0.5.dp else spec.style.border
  val shape = RoundedCornerShape(spec.style.corner)
  val lipDepth = (spec.style.lip / 2).coerceAtLeast(2.dp)
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val cardScale by animateFloatAsState(
    targetValue = if (pressed && onClick != null) 0.975f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 650f),
    label = "cardScale",
  )

  Box(modifier = modifier.scale(cardScale)) {
    Box(
      modifier = Modifier
        .matchParentSize()
        .padding(top = lipDepth)
        .background(if (selected) scheme.outlineVariant else scheme.outline, shape)
    )
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = lipDepth)
        .clip(shape)
        .then(
          if (onClick != null) {
            Modifier.clickable(
              interactionSource = interactionSource,
              indication = ripple(),
              onClick = onClick,
            )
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
fun StaggeredEntrance(
  index: Int = 0,
  content: @Composable () -> Unit,
) {
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay((index.coerceIn(0, 8) * 42L))
    visible = true
  }
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(260)) +
      slideInVertically(
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        initialOffsetY = { it / 4 },
      ) +
      scaleIn(
        initialScale = 0.96f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
      ),
  ) {
    content()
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
    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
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
    animationSpec = tween(durationMillis = 700),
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
    targetValue = 1.3f,
    animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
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
fun BrandMark(
  modifier: Modifier = Modifier,
  size: Dp = 36.dp,
  onBoop: (() -> Unit)? = null,
) {
  val scheme = MaterialTheme.colorScheme
  val scope = rememberCoroutineScope()
  val scaleAnim = remember { Animatable(1f) }
  val rotAnim = remember { Animatable(0f) }

  Box(
    modifier = modifier
      .size(size)
      .scale(scaleAnim.value)
      .rotate(rotAnim.value)
      .clip(RoundedCornerShape(10.dp))
      .background(scheme.primary)
      .then(
        if (onBoop != null) {
          Modifier.clickable {
            onBoop()
            scope.launch {
              scaleAnim.snapTo(1.22f)
              rotAnim.snapTo(-14f)
              launch { scaleAnim.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy)) }
              launch { rotAnim.animateTo(0f, spring(dampingRatio = Spring.DampingRatioHighBouncy)) }
            }
          }
        } else Modifier
      ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = "S",
      style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
      color = scheme.onPrimary,
    )
  }
}

private data class ConfettiParticle(
  val angle: Float,
  val speed: Float,
  val size: Float,
  val isFilled: Boolean,
  val spinSpeed: Float,
)

@Composable
fun MonochromeConfettiBurst(
  triggerKey: Int,
  modifier: Modifier = Modifier,
) {
  if (triggerKey <= 0) return
  val progress = remember { Animatable(0f) }
  val particles = remember(triggerKey) {
    List(36) {
      ConfettiParticle(
        angle = Random.nextFloat() * (Math.PI.toFloat() * 2f),
        speed = 240f + Random.nextFloat() * 520f,
        size = 8f + Random.nextFloat() * 10f,
        isFilled = Random.nextBoolean(),
        spinSpeed = (Random.nextFloat() - 0.5f) * 360f,
      )
    }
  }

  LaunchedEffect(triggerKey) {
    progress.snapTo(0f)
    progress.animateTo(1f, tween(durationMillis = 1150))
  }

  if (progress.value >= 1f) return
  val primary = MaterialTheme.colorScheme.primary
  val surface = MaterialTheme.colorScheme.surface
  val t = progress.value
  val alpha = (1f - t).coerceIn(0f, 1f)

  Canvas(modifier = modifier.fillMaxSize()) {
    val cx = size.width / 2f
    val cy = size.height * 0.25f
    particles.forEach { p ->
      val dist = p.speed * t
      val gravity = 460f * t * t
      val x = cx + cos(p.angle) * dist
      val y = cy + sin(p.angle) * dist + gravity
      val col = (if (p.isFilled) primary else surface).copy(alpha = alpha)
      drawRect(
        color = col,
        topLeft = Offset(x, y),
        size = Size(p.size, p.size * 0.7f),
      )
    }
  }
}
