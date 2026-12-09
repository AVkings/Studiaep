package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.AdminPresence
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.components.StudioCard
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.delay

/**
 * Polls GET /api/auth/app-presence?admins=1 while this composable is on
 * screen. The backend decides "online" from the 60s app heartbeat
 * (3-minute window); this just re-reads it twice a minute.
 */
@Composable
fun rememberOnlineAdmins(): List<AdminPresence> {
    val context = LocalContext.current
    val container = remember { context.studi }
    var admins by remember { mutableStateOf<List<AdminPresence>>(emptyList()) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { AdminPresence.list(container.api.onlineAdmins()) }
                .onSuccess { admins = it }
            delay(45_000)
        }
    }
    return admins
}

fun onlineAdminLabel(admins: List<AdminPresence>): String {
    val online = admins.filter { it.online }
    return when {
        online.isEmpty() -> "No admin online right now"
        online.size == 1 -> "${online.first().displayName} is online"
        else -> "${online.size} admins online"
    }
}

/** Dashboard card: which admins are in the app right now. */
@Composable
fun AdminOnlineCard(admins: List<AdminPresence>) {
    val colors = Studio.colors
    val online = admins.filter { it.online }
    StudioCard(Modifier.fillMaxWidth()) {
        Column {
            Text(
                "Admin support",
                style = MaterialTheme.typography.titleSmall,
                color = colors.ink,
            )
            Spacer(Modifier.height(Spacing.x2))
            if (admins.isEmpty()) {
                Text(
                    "Checking who is online…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            } else if (online.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PresenceDot(online = false)
                    Spacer(Modifier.width(Spacing.x2))
                    Text(
                        "No admin online right now. Messages still reach the team.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            } else {
                online.forEachIndexed { index, admin ->
                    if (index > 0) Spacer(Modifier.height(Spacing.x2))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PresenceDot(online = true)
                        Spacer(Modifier.width(Spacing.x2))
                        Text(
                            "${admin.displayName} is online",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Chat below",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresenceDot(online: Boolean) {
    Box(
        Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(if (online) Color(0xFF2E9E5B) else Color(0xFF9A9A9A))
            .padding(0.dp),
    )
}
