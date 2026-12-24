package studikitesz.avkings.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import studikitesz.avkings.app.model.NameEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studikitesz.avkings.app.ui.motion.Motion
import studikitesz.avkings.app.ui.theme.LocalPack
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio

/** Press scale + click, with the shared spring. */
@Composable
fun Modifier.bounceClick(
    enabled: Boolean = true,
    scaleTo: Float = 0.96f,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        scale.animateTo(
            if (pressed && enabled) scaleTo else 1f,
            Motion.springSpec(),
        )
    }
    return this
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    radius: Dp = Radii.card,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(Spacing.x4),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Studio.colors
    // Appearance packs restyle every card: manga = sharp inked panels,
    // bubble = soft pills, 3d = lifted slabs, pixar = warm rounded cards.
    val pack = LocalPack.current
    val shape = RoundedCornerShape(
        when (pack) {
            "manga" -> 4.dp
            "bubble" -> 28.dp
            "3d" -> 20.dp
            "pixar" -> 24.dp
            else -> radius
        },
    )
    var base = modifier
    if (pack == "3d") {
        base = base.shadow(6.dp, shape)
    }
    base = base
        .clip(shape)
        .background(colors.surface)
    if (pack == "manga") {
        base = base.border(1.5.dp, colors.ink, shape)
    } else if (pack == "bubble" || pack == "pixar") {
        base = base.border(1.dp, colors.divider, shape)
    }
    if (onClick != null) base = base.bounceClick(onClick = onClick)
    Column(modifier = base.padding(padding)) { content() }
}

@Composable
fun PrimaryButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = Studio.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(Radii.button))
            .background(if (enabled) colors.ink else colors.divider)
            .bounceClick(enabled = enabled, scaleTo = 0.97f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) colors.inverse else colors.muted,
        )
    }
}

@Composable
fun GhostButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = Studio.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(Radii.button))
            .border(1.dp, colors.divider, RoundedCornerShape(Radii.button))
            .bounceClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = colors.ink)
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = Studio.colors
    var modifier = Modifier
        .clip(RoundedCornerShape(Radii.pill))
        .background(if (selected) colors.ink else colors.surface)
    if (onClick != null) modifier = modifier.bounceClick(scaleTo = 0.94f, onClick = onClick)
    Box(modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.inverse else colors.ink,
        )
    }
}

/**
 * Name rendered with an admin-published effect (flat pure colours only — no
 * gradients). Supports classic animated colours or safe declarative scripts
 * (preset + palette + particles + speed/intensity). Falls back to plain ink
 * when the effect is missing/unknown.
 */
@Composable
fun EffectText(
    text: String,
    effect: NameEffect?,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    modifier: Modifier = Modifier,
) {
    val colors = Studio.colors
    fun parse(hex: String, fallback: Color) = runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)
    if (effect == null) {
        Text(text, style = style, color = colors.ink, modifier = modifier)
        return
    }
    val start = parse(effect.startColor, colors.ink)
    val highlight = parse(effect.highlightColor, start)
    val end = parse(effect.endColor, start)
    val isScript = effect.style == "script" || effect.script.isNotBlank()

    if (!isScript) {
        // Classic flat-colour effect: solid highlight sweep (no gradient).
        val transition = rememberInfiniteTransition(label = "effect-${effect.id}")
        val sweep by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Restart),
            label = "sweep",
        )
        val shift = sweep * 600f - 200f
        val isMoving = shift > 0f
        val baseColor = if (isMoving) highlight else start
        Text(text, style = style.copy(color = baseColor), modifier = modifier)
        return
    }

    // Scripted effect: flat base colour + optional particle badge.
    val base = parse(
        effect.startColor.takeIf { it.isNotBlank() }.orEmpty(),
        highlight,
    )
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = style.copy(color = base))
        when (effect.animation) {
            "wave" -> ParticleRow(particle = "~", color = highlight, count = 3, speed = effect.speed)
            "flicker" -> ParticleRow(particle = "✦", color = end, count = 2, speed = effect.speed * 1.4f)
            "drift" -> ParticleRow(particle = "•", color = highlight, count = 4, speed = effect.speed * 0.8f)
            "glow" -> ParticleRow(particle = "◦", color = end, count = 3, speed = effect.speed)
            "pulse" -> ParticleRow(particle = "●", color = highlight, count = 2, speed = effect.speed * 1.2f)
            else -> ParticleRow(particle = "•", color = highlight, count = 2, speed = effect.speed)
        }
    }
}

/** Tiny flat-colour particle trail that drifts behind scripted name effects. */
@Composable
private fun ParticleRow(
    particle: String,
    color: Color,
    count: Int,
    speed: Double,
) {
    val transition = rememberInfiniteTransition(label = "particle-${particle.hashCode()}")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween((2200.0 / speed.coerceIn(0.2, 4.0)).toInt()), RepeatMode.Restart),
        label = "drift",
    )
    val shift = sweep * 240f - 80f
    Row(
        modifier = Modifier
            .width(IntrinsicSize.Min)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .graphicsLayer { translationX = shift },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            Text(
                text = particle,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = color.copy(alpha = 0.8f),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    trailing: String? = null,
    onTrailing: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Studio.colors.ink,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = Studio.colors.muted,
                modifier = if (onTrailing != null) {
                    Modifier.bounceClick(onClick = onTrailing)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(Spacing.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Studio.colors.ink)
        Box(Modifier.height(Spacing.x2))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Studio.colors.muted)
    }
}
