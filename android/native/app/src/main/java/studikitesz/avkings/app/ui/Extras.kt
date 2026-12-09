package studikitesz.avkings.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import studikitesz.avkings.app.core.Downloads
import studikitesz.avkings.app.model.LeaderRow
import studikitesz.avkings.app.model.NoticeItem
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.EmptyState
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.components.StudioCard
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ------------------------------------------------------------------ leader */

@Composable
fun LeaderboardScreen(user: User?, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    var rows by remember { mutableStateOf<List<LeaderRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { LeaderRow.list(container.api.leaderboard(40)) }
            .onSuccess { rows = it }
            .onFailure { error = it.message }
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        HeaderRow("Leaderboard", onBack)
        Text(
            "Weekly XP decides the rank. Hide yourself from the website settings if you want privacy.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
            modifier = Modifier.padding(horizontal = Spacing.x4),
        )
        Spacer(Modifier.height(Spacing.x3))

        when {
            loading -> Text("Loading…", color = colors.muted, modifier = Modifier.padding(Spacing.x4))
            error != null -> Text(error.orEmpty(), color = colors.ink, modifier = Modifier.padding(Spacing.x4))
            rows.isEmpty() -> EmptyState("No ranks yet", "Finish a lesson to earn XP.")
            else -> LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.x4, end = Spacing.x4, bottom = Spacing.x8,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                itemsIndexed(rows) { index, row ->
                    val mine = row.uid == user?.uid
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radii.card))
                            .background(if (mine) colors.ink else colors.surface)
                            .padding(Spacing.x4),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (mine) colors.inverse else colors.muted,
                            modifier = Modifier.width(32.dp),
                        )
                        Text(
                            row.name.ifBlank { "Learner" },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (mine) colors.inverse else colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        if (row.isAdmin) {
                            Pill(text = "Admin", selected = false)
                            Spacer(Modifier.width(6.dp))
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${row.xp} XP",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (mine) colors.inverse else colors.ink,
                            )
                            Text(
                                "${row.streak}d streak",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (mine) colors.inverse.copy(alpha = 0.7f) else colors.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------ notifications */

@Composable
fun NotificationsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<NoticeItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        runCatching { NoticeItem.list(container.api.notifications()) }.onSuccess { items = it }
        loading = false
    }

    fun markRead(item: NoticeItem) {
        items = items.map { if (it.id == item.id) it.copy(read = true) else it }
        scope.launch { runCatching { container.api.markNotificationRead(item.id) } }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.x4, vertical = Spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Back",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier.bounceClick { onBack() }.padding(end = Spacing.x4),
            )
            Text("Notifications", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
            Spacer(Modifier.weight(1f))
            Text(
                "Mark all read",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                modifier = Modifier.bounceClick {
                    items = items.map { it.copy(read = true) }
                    scope.launch { runCatching { container.api.markNotificationRead(all = true) } }
                },
            )
        }

        when {
            loading -> Text("Loading…", color = colors.muted, modifier = Modifier.padding(Spacing.x4))
            items.isEmpty() -> EmptyState("All clear", "Announcements and admin notices appear here.")
            else -> LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.x4, end = Spacing.x4, bottom = Spacing.x8,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                items(items, key = { it.id }) { item ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radii.card))
                            .background(colors.surface)
                            .bounceClick { markRead(item) }
                            .padding(Spacing.x4),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!item.read) {
                                Box(
                                    Modifier.size(7.dp).clip(CircleShape).background(colors.ink)
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                item.title.ifBlank { "StudiKitEZ" },
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.ink,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                timeAgo(item.at),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        if (item.body.isNotBlank()) {
                            Text(
                                item.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- downloads */

@Composable
fun DownloadsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = Studio.colors
    var items by remember { mutableStateOf(Downloads.list(context)) }
    var playing by remember { mutableStateOf<studikitesz.avkings.app.core.DownloadItem?>(null) }

    if (playing != null) {
        val item = playing!!
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.x4, vertical = Spacing.x3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Close",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                    modifier = Modifier.bounceClick { playing = null }.padding(end = Spacing.x4),
                )
                Text(item.title, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1)
            }
            Box(Modifier.weight(1f)) {
                if (item.isPdf) {
                    PdfLesson(
                        url = item.file,
                        courseId = "offline",
                        contentId = item.id,
                        title = item.title,
                    )
                } else {
                    VideoLesson(
                        url = "file://" + item.file,
                        courseId = "offline",
                        contentId = item.id,
                        title = item.title,
                        live = false,
                    )
                }
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        HeaderRow("Downloads", onBack)
        Text(
            "These files sit in the app's private folder. No other app can open them.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
            modifier = Modifier.padding(horizontal = Spacing.x4),
        )
        Spacer(Modifier.height(Spacing.x3))
        if (items.isEmpty()) {
            EmptyState("No downloads", "Tap the download icon in a video or PDF to save it here.")
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.x4, end = Spacing.x4, bottom = Spacing.x8,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                items(items, key = { it.file }) { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radii.card))
                            .background(colors.surface)
                            .bounceClick { playing = item }
                            .padding(Spacing.x4),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.ink,
                                maxLines = 1,
                            )
                            Text(
                                "${if (item.isPdf) "PDF" else "Video"} · ${size(item.bytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        Text(
                            "Play",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.ink,
                            modifier = Modifier.padding(horizontal = Spacing.x2),
                        )
                        Text(
                            "Delete",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.muted,
                            modifier = Modifier
                                .bounceClick {
                                    Downloads.remove(context, item.id)
                                    items = Downloads.list(context)
                                }
                                .padding(Spacing.x2),
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------- edit profile */

@Composable
fun EditProfileDialog(user: User?, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(user?.name.orEmpty()) }
    var username by remember { mutableStateOf(user?.username.orEmpty()) }
    var bio by remember { mutableStateOf(user?.bio.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        runCatching {
                            container.api.customize(
                                JSONObject()
                                    .put("displayName", name.trim())
                                    .put("username", username.trim())
                                    .put("bio", bio.trim())
                            )
                        }.onSuccess {
                            busy = false
                            onSaved()
                            onDismiss()
                        }.onFailure {
                            busy = false
                            error = it.message ?: "Could not save."
                        }
                    }
                },
            ) { Text(if (busy) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Edit profile") },
        text = {
            Column {
                StudioField(name, { name = it.take(40) }, "Display name")
                Spacer(Modifier.height(8.dp))
                StudioField(username, { username = it.take(30) }, "Username")
                Spacer(Modifier.height(8.dp))
                StudioField(bio, { bio = it.take(160) }, "Bio")
                if (error != null) {
                    Text(
                        error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
    )
}

/* ----------------------------------------------------------------- telegram */

/** Opens the Telegram app when it exists, otherwise the Telegram website. */
fun openTelegram(context: Context) {
    val direct = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=Studikitesbot"))
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/Studikitesbot"))
    val resolved = runCatching { context.packageManager.resolveActivity(direct, 0) }.getOrNull()
    runCatching {
        if (resolved != null) context.startActivity(direct) else context.startActivity(web)
    }.onFailure { runCatching { context.startActivity(web) } }
}

/* ------------------------------------------------------------------ visuals */

/** Manga pack: a black-and-white halftone banner, no colour. */
@Composable
fun MangaBanner(modifier: Modifier = Modifier, height: Int = 96) {
    val colors = Studio.colors
    Box(
        modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(RoundedCornerShape(Radii.card))
            .background(colors.surface)
            .border(1.dp, colors.divider, RoundedCornerShape(Radii.card)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 9.dp.toPx()
            var y = 0f
            var row = 0
            while (y < size.height) {
                var x = if (row % 2 == 0) 0f else step / 2
                while (x < size.width) {
                    drawCircle(
                        color = colors.ink.copy(alpha = 0.18f),
                        radius = (2.2f + (row % 3)).dp.toPx(),
                        center = Offset(x, y),
                    )
                    x += step
                }
                y += step
                row++
            }
        }
        Text(
            "MANGA",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black,
            color = colors.ink,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(Spacing.x4),
        )
    }
}

@Composable
private fun HeaderRow(title: String, onBack: () -> Unit) {
    val colors = Studio.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.x4, vertical = Spacing.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Back",
            style = MaterialTheme.typography.labelMedium,
            color = colors.muted,
            modifier = Modifier.bounceClick { onBack() }.padding(end = Spacing.x4),
        )
        Text(title, style = MaterialTheme.typography.headlineSmall, color = colors.ink)
    }
}

private fun size(bytes: Long): String = when {
    bytes > 1024 * 1024 -> "%.1f MB".format(bytes / 1024f / 1024f)
    bytes > 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

private fun timeAgo(at: Long): String {
    if (at <= 0) return ""
    val diff = System.currentTimeMillis() - at
    return when {
        diff < 60_000 -> "now"
        diff < 3_600_000 -> "${diff / 60_000}m"
        diff < 86_400_000 -> "${diff / 3_600_000}h"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(at))
    }
}
