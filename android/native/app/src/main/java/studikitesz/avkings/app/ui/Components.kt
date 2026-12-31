package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

@Composable
fun MonoBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Mono.colors.bg),
        content = content,
    )
}

@Composable
fun BrandMark(size: Dp = 22.dp, color: Color = Mono.colors.ink) {
    Icon(
        Icons.Outlined.Diamond,
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(size),
    )
}

@Composable
fun MonoTopBar(
    title: String,
    subtitle: String = "",
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Mono.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.x5, vertical = Space.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
            Spacer(Modifier.width(Space.x3))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

@Composable
fun RoundIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: (() -> Unit)? = null,
    badge: Int = 0,
    dark: Boolean = false,
) {
    val c = Mono.colors
    val fg = if (dark) Color.White else c.ink
    val line = if (dark) Color.White.copy(alpha = 0.28f) else c.line
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(1.dp, line, CircleShape)
            .then(if (onClick != null) Modifier.pressScale { onClick() } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = fg, modifier = Modifier.size(18.dp))
        if (badge > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(c.badge),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (badge > 9) "9+" else "$badge",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontSize = 9.sp,
                )
            }
        }
    }
}

@Composable
fun MonoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    secondary: Boolean = false,
    icon: ImageVector? = null,
    aura: Boolean = false,
) {
    val c = Mono.colors
    val shape = RoundedCornerShape(R.button)
    val active = enabled && !busy
    val bg = if (secondary) Color.Transparent else c.ink
    val fg = if (secondary) c.ink else c.onInk
    val button: @Composable () -> Unit = {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(shape)
                .background(if (active) bg else bg.copy(alpha = if (secondary) 1f else 0.30f))
                .border(1.dp, if (secondary) c.line else Color.Transparent, shape)
                .pressScale(enabled = active, onClick = onClick)
                .padding(horizontal = Space.x4),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = fg,
                )
                Spacer(Modifier.width(Space.x2))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Space.x2))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
        }
    }
    if (aura && active && !secondary) {
        Aura(glow = c.ink, intensity = 0.9f, modifier = Modifier.fillMaxWidth()) { button() }
    } else {
        button()
    }
}

@Composable
fun MonoField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Mono.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(R.button)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(if (focused) 1.5.dp else 1.dp, if (focused) c.ink else c.line, shape)
            .padding(horizontal = Space.x4, vertical = 14.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        if (prefix != null) {
            Text(prefix, style = MaterialTheme.typography.titleMedium, color = c.muted)
            Spacer(Modifier.width(Space.x2))
        }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                interactionSource = interaction,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.ink),
                cursorBrush = SolidColor(c.ink),
                keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(Space.x2))
            trailing()
        }
    }
}

@Composable
fun MonoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(Space.x4),
    filled: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Mono.colors
    val shape = RoundedCornerShape(R.card)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (filled) c.alt else c.surface)
            .border(1.dp, c.line, shape)
            .then(if (onClick != null) Modifier.pressScale { onClick() } else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Small outlined or filled tag, used for VIDEO, PDF, LIVE, NOTICE. */
@Composable
fun MonoTag(
    text: String,
    filled: Boolean = false,
    danger: Boolean = false,
) {
    val c = Mono.colors
    val bg = when {
        filled && danger -> c.badge
        filled -> c.ink
        else -> Color.Transparent
    }
    val fg = when {
        filled && danger -> Color.White
        filled -> c.onInk
        danger -> c.badge
        else -> c.muted
    }
    val shape = RoundedCornerShape(R.pill)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, if (filled) bg else c.line, shape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun MonoAvatar(name: String, photo: String = "", size: Dp = 44.dp) {
    val c = Mono.colors
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(c.alt)
            .border(1.dp, c.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (photo.isNotBlank()) {
            AsyncImage(
                model = photo,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                initials(name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
            )
        }
    }
}

fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val letters = when {
        parts.isEmpty() -> "S"
        parts.size == 1 -> parts[0].take(2)
        else -> parts[0].take(1) + parts[1].take(1)
    }
    return letters.uppercase()
}

@Composable
fun RowItem(
    title: String,
    subtitle: String = "",
    leading: (@Composable () -> Unit)? = null,
    trailingText: String = "",
    leadingText: String = "",
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = Mono.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(Space.x3))
        }
        if (leadingText.isNotBlank()) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(R.small))
                    .background(c.alt),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    leadingText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = c.ink,
                )
            }
            Spacer(Modifier.width(Space.x3))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingText.isNotBlank()) {
            Spacer(Modifier.width(Space.x2))
            Text(trailingText, style = MaterialTheme.typography.labelMedium, color = c.muted)
        }
        if (trailing != null) {
            Spacer(Modifier.width(Space.x2))
            trailing()
        }
    }
}

/** Full pill segmented control: active segment fills with ink. */
@Composable
fun PillTabs(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Mono.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(R.pill))
            .background(c.alt)
            .padding(4.dp),
    ) {
        options.forEach { (key, label) ->
            val active = key == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(R.pill))
                    .background(if (active) c.ink else Color.Transparent)
                    .clickable { onSelect(key) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) c.onInk else c.muted,
                )
            }
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    val c = Mono.colors
    val animated by androidx.compose.animation.core.animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = androidx.compose.animation.core.tween(900),
        label = "progress",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(R.pill))
            .background(c.high),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated)
                .height(4.dp)
                .clip(RoundedCornerShape(R.pill))
                .background(c.ink),
        )
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Mono.colors.line),
    )
}

@Composable
fun UnreadDot(size: Dp = 7.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Mono.colors.badge),
    )
}

@Composable
fun EmptyState(title: String, body: String = "") {
    val c = Mono.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = Space.x5),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink)
        if (body.isNotBlank()) {
            Spacer(Modifier.height(Space.x2))
            Text(body, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

@Composable
fun LoadingBox(text: String = "Loading...") {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Mono.colors.ink)
            Spacer(Modifier.height(Space.x3))
            Text(text, style = MaterialTheme.typography.bodySmall, color = Mono.colors.muted)
        }
    }
}

@Composable
fun ErrorNote(message: String, modifier: Modifier = Modifier) {
    val c = Mono.colors
    Text(
        message,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(R.button))
            .background(c.alt)
            .border(1.dp, c.line, RoundedCornerShape(R.button))
            .padding(Space.x3),
        style = MaterialTheme.typography.bodySmall,
        color = c.danger,
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(vertical = Space.x2),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = Mono.colors.muted,
    )
}

fun timeAgo(at: Long): String {
    if (at <= 0) return ""
    val diff = System.currentTimeMillis() - at
    return when {
        diff < 60_000 -> "now"
        diff < 3_600_000 -> "${diff / 60_000}m"
        diff < 86_400_000 -> "${diff / 3_600_000}h"
        diff < 7 * 86_400_000L -> "${diff / 86_400_000}d"
        else -> java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(at))
    }
}

/** Clock time for today's items, short date for older items (matches the design). */
fun noticeTime(at: Long): String {
    if (at <= 0) return ""
    val cal = java.util.Calendar.getInstance()
    val now = java.util.Calendar.getInstance()
    cal.timeInMillis = at
    val sameDay = cal.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
        cal.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)
    return if (sameDay) {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at))
    } else {
        java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(at))
    }
}

fun isToday(at: Long): Boolean {
    if (at <= 0) return false
    val cal = java.util.Calendar.getInstance()
    val now = java.util.Calendar.getInstance()
    cal.timeInMillis = at
    return cal.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
        cal.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)
}

fun clockTime(at: Long): String =
    java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(at))

fun greeting(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}

fun todayLabel(): String =
    java.text.SimpleDateFormat("EEEE, MMM d", java.util.Locale.getDefault()).format(java.util.Date())

/** Six rounded boxes that share one hidden text input. */
@Composable
fun OtpBoxes(value: String, onValueChange: (String) -> Unit) {
    val c = Mono.colors
    val focus = remember { FocusRequester() }
    BasicTextField(
        value = value,
        onValueChange = { input -> onValueChange(input.filter { it.isDigit() }.take(6)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        cursorBrush = SolidColor(Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { focus.requestFocus() },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    for (i in 0 until 6) {
                        val digit = value.getOrNull(i)?.toString().orEmpty()
                        val shape = RoundedCornerShape(R.small)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(shape)
                                .background(if (digit.isNotBlank()) c.alt else c.surface)
                                .border(
                                    if (digit.isNotBlank()) 1.5.dp else 1.dp,
                                    if (digit.isNotBlank()) c.ink else c.line,
                                    shape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                digit.ifBlank { "·" },
                                style = MaterialTheme.typography.titleLarge,
                                color = if (digit.isBlank()) c.muted else c.ink,
                            )
                        }
                    }
                }
                Box(Modifier.matchParentSize().alpha(0.01f)) { inner() }
            }
        },
    )
}
