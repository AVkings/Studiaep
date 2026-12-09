package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.launch

private data class TourCard(
    val badge: String,
    val title: String,
    val body: String,
)

private val cards = listOf(
    TourCard(
        "PLAYER",
        "A better video and PDF player",
        "Tap full screen to watch sideways. Open Live chat to talk to the class while the video plays. " +
            "Tap the small picture icon for the floating player.",
    ),
    TourCard(
        "PDF",
        "Notes that feel like paper",
        "Swipe page by page, zoom with two fingers, read in Night mode and jump to any page. " +
            "Download notes and videos to keep them in the app.",
    ),
    TourCard(
        "DASHBOARD",
        "Your week at a glance",
        "The dashboard shows your 7-day activity track. Tap a batch to open its folders and lessons. " +
            "Each folder shows how many videos and PDFs it holds.",
    ),
    TourCard(
        "CHAT",
        "Names, time and groups",
        "Every message shows who sent it and when. Create a group from Messages. " +
            "Groups can start a group call too.",
    ),
    TourCard(
        "FEED",
        "Polls in the community",
        "Post a note, add a poll, and vote on other polls. The feed now loads old posts as well.",
    ),
    TourCard(
        "PROFILE",
        "Make it yours",
        "Edit your name, username and bio. Try the Manga pack and name effects. " +
            "The first three appearance packs and three name effects are free.",
    ),
    TourCard(
        "SAFE",
        "Screens are protected",
        "Screenshots of the app are blocked and reported. One strike is recorded for each attempt. " +
            "Three strikes ban the account.",
    ),
)

@Composable
fun FeatureTourDialog(onDone: () -> Unit) {
    val colors = Studio.colors
    var index by remember { mutableStateOf(0) }
    val card = cards[index]

    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = {
            TextButton(onClick = {
                if (index < cards.lastIndex) index++ else onDone()
            }) {
                Text(if (index < cards.lastIndex) "Next" else "Start learning")
            }
        },
        dismissButton = {
            TextButton(onClick = onDone) { Text("Skip") }
        },
        title = {
            Column {
                Text(
                    card.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                Text(card.title, style = MaterialTheme.typography.titleLarge, color = colors.ink)
            }
        },
        text = {
            Column {
                Text(card.body, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                Spacer(Modifier.height(Spacing.x4))
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    cards.forEachIndexed { i, _ ->
                        Box(
                            Modifier
                                .size(if (i == index) 18.dp else 7.dp, 7.dp)
                                .clip(CircleShape)
                                .background(if (i <= index) colors.ink else colors.divider),
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.x2))
                Text(
                    "${index + 1} of ${cards.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }
        },
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
    )
}

@Composable
fun TelegramJoinDialog(onVerified: () -> Unit = {}, onDone: () -> Unit) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        // Real verification flow (same as the website):
                        // mint a one-time link token, open the bot with it;
                        // the server flips telegramVerified when the bot
                        // confirms the user.
                        val url = runCatching { container.api.telegramLink() }
                            .getOrNull()?.optString("url").orEmpty()
                        if (url.isNotBlank()) {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                )
                            }.onFailure { openTelegram(context) }
                        } else {
                            openTelegram(context)
                        }
                        busy = false
                        onVerified()
                        onDone()
                    }
                },
            ) { Text(if (busy) "Opening…" else "Verify with Telegram") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Later") } },
        title = { Text("Verify your Telegram") },
        text = {
            Column {
                Text(
                    "Members who verify Telegram get lesson alerts and faster support. " +
                        "Tap below, press Start in the bot, and your StudiKitEZ account links automatically. " +
                        "This reminder only shows until you're verified.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink,
                )
                Spacer(Modifier.height(Spacing.x3))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.button))
                        .background(colors.background)
                        .padding(Spacing.x3),
                ) {
                    Text(
                        "@Studikitesbot",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.ink,
                    )
                }
            }
        },
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
    )
}
