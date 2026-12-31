package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.NoticeItem
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

@Composable
fun NotificationsScreen(
    notices: List<NoticeItem>,
    announcements: List<NoticeItem> = emptyList(),
    onBack: () -> Unit,
    onReload: () -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAll: () -> Unit,
) {
    val c = Mono.colors
    val hasUnread = notices.any { !it.read }
    var tab by remember { mutableStateOf("alerts") }
    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Space.x5, vertical = Space.x3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                )
                Spacer(Modifier.width(Space.x3))
                Text(
                    "Inbox",
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                )
                if (hasUnread) {
                    Text(
                        "Mark all read",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.ink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(R.pill))
                            .border(1.dp, c.line, RoundedCornerShape(R.pill))
                            .clickable(onClick = onMarkAll)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            PillTabs(
                options = listOf("alerts" to "Alerts", "announcements" to "Announcements"),
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = Space.x5),
            )
            Spacer(Modifier.height(Space.x2))
            val list = if (tab == "alerts") notices else announcements
            if (list.isEmpty()) {
                EmptyState(
                    if (tab == "alerts") "No alerts" else "No announcements",
                    if (tab == "alerts") "Chat, study and system messages appear here."
                    else "Official admin announcements appear here.",
                )
            } else {
                val today = list.filter { isToday(it.at) }
                val earlier = list.filterNot { isToday(it.at) }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = Space.x5, end = Space.x5, top = Space.x2, bottom = 32.dp),
                ) {
                    if (today.isNotEmpty()) {
                        item(key = "h-today") { SectionLabel(if (tab == "alerts") "Today" else "New announcements") }
                        itemsIndexed(today, key = { _, item -> item.id }) { i, notice ->
                            Appear(delayMs = (i * 40).coerceAtMost(320)) {
                                Column {
                                    NoticeRow(notice, tab == "alerts", onMarkRead)
                                    Hairline()
                                }
                            }
                        }
                    }
                    if (earlier.isNotEmpty()) {
                        item(key = "h-earlier") {
                            Spacer(Modifier.height(Space.x3))
                            SectionLabel("Earlier")
                        }
                        itemsIndexed(earlier, key = { _, item -> item.id }) { i, notice ->
                            Appear(delayMs = (i * 40).coerceAtMost(320)) {
                                Column {
                                    NoticeRow(notice, tab == "alerts", onMarkRead)
                                    Hairline()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeRow(notice: NoticeItem, markRead: Boolean, onMarkRead: (String) -> Unit) {
    val c = Mono.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (markRead && !notice.read) onMarkRead(notice.id) }
            .padding(vertical = Space.x4),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (!notice.read) {
                Box(Modifier.padding(top = 6.dp)) { UnreadDot() }
                Spacer(Modifier.width(Space.x3))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        notice.title.ifBlank { "Notification" },
                        style = MaterialTheme.typography.titleMedium,
                        color = c.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(Space.x3))
                    Text(noticeTime(notice.at), style = MaterialTheme.typography.labelMedium, color = c.muted)
                }
                if (notice.body.isNotBlank()) {
                    Spacer(Modifier.height(Space.x1))
                    Text(notice.body, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                }
            }
        }
    }
}
