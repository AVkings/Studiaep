package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.launch

private data class LockPoll(val question: String, val options: List<Pair<String, String>>)

private data class LockMessage(
    val title: String,
    val text: String,
    val poll: LockPoll?,
    val canLeave: Boolean,
)

/**
 * Admin "force message": a full-screen notice that stays until the team
 * releases it. It can carry a poll. Votes go to forceMsgs/{uid}/votes/{uid}.
 */
@Composable
fun ForceLockWatcher(uid: String) {
    if (uid.isBlank()) return
    var lock by remember { mutableStateOf<LockMessage?>(null) }

    DisposableEffect(uid) {
        val registration: ListenerRegistration = FirebaseFirestore.getInstance()
            .collection("forceMsgs").document(uid)
            .addSnapshotListener { snap, _ ->
                val data = snap?.data
                if (data == null) {
                    lock = null
                    return@addSnapshotListener
                }
                val active = data["active"] as? Boolean ?: true
                val canLeave = data["allowLeave"] as? Boolean ?: false
                if (!active || canLeave) {
                    lock = null
                    return@addSnapshotListener
                }
                val pollMap = data["poll"] as? Map<*, *>
                val options = mutableListOf<Pair<String, String>>()
                (pollMap?.get("options") as? List<*>)?.forEach { entry ->
                    val map = entry as? Map<*, *> ?: return@forEach
                    val id = map["id"] as? String ?: return@forEach
                    val text = map["text"] as? String ?: return@forEach
                    options.add(id to text)
                }
                lock = LockMessage(
                    title = (data["title"] as? String).orEmpty().ifBlank { "A message for you" },
                    text = (data["text"] as? String).orEmpty(),
                    poll = if (options.size >= 2) {
                        LockPoll((pollMap?.get("question") as? String).orEmpty(), options)
                    } else {
                        null
                    },
                    canLeave = canLeave,
                )
            }
        onDispose { registration.remove() }
    }

    val current = lock ?: return
    ForceLockScreen(uid = uid, message = current)
}

@Composable
private fun ForceLockScreen(uid: String, message: LockMessage) {
    val colors = Studio.colors
    val scope = rememberCoroutineScope()
    var mine by remember { mutableStateOf("") }
    var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    DisposableEffect(uid) {
        val registration = FirebaseFirestore.getInstance()
            .collection("forceMsgs").document(uid)
            .collection("votes")
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val next = mutableMapOf<String, Int>()
                    var voted = ""
                    snap.documents.forEach { doc ->
                        val option = doc.getString("option").orEmpty()
                        if (option.isBlank()) return@forEach
                        next[option] = (next[option] ?: 0) + 1
                        if (doc.id == uid) voted = option
                    }
                    counts = next
                    mine = voted
                }
            }
        onDispose { registration.remove() }
    }

    val total = counts.values.sum()

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(Spacing.x6),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(Spacing.x8))
            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(colors.ink),
                contentAlignment = Alignment.Center,
            ) {
                Text("S", style = MaterialTheme.typography.headlineMedium, color = colors.inverse)
            }
            Spacer(Modifier.height(Spacing.x4))
            Text(
                "MESSAGE FROM THE TEAM",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(Spacing.x2))
            Text(
                message.title,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.ink,
                textAlign = TextAlign.Center,
            )
            if (message.text.isNotBlank()) {
                Spacer(Modifier.height(Spacing.x3))
                Text(
                    message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                )
            }

            val poll = message.poll
            if (poll != null) {
                Spacer(Modifier.height(Spacing.x6))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.card))
                        .background(colors.surface)
                        .padding(Spacing.x4),
                ) {
                    Text(poll.question, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Text(
                        if (total == 0) "Be the first to answer" else "$total answer${if (total == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(Spacing.x2))
                    poll.options.forEach { (id, text) ->
                        val selected = mine == id
                        val count = counts[id] ?: 0
                        val ratio = if (total == 0) 0f else count.toFloat() / total
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(Radii.button))
                                .background(colors.background)
                                .bounceClick {
                                    scope.launch {
                                        runCatching {
                                            FirebaseFirestore.getInstance()
                                                .collection("forceMsgs").document(uid)
                                                .collection("votes").document(uid)
                                                .set(
                                                    mapOf(
                                                        "option" to id,
                                                        "at" to System.currentTimeMillis(),
                                                    )
                                                )
                                        }
                                    }
                                },
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(ratio)
                                    .height(44.dp)
                                    .background(if (selected) colors.ink else colors.divider),
                            )
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .padding(horizontal = Spacing.x3),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) colors.inverse else colors.ink,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    if (total == 0) "" else "${(ratio * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) colors.inverse else colors.muted,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            Text(
                "This screen closes when the team releases the message.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Spacing.x4))
        }
    }
}
