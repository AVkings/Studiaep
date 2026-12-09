package studikitesz.avkings.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.ChatMessage
import studikitesz.avkings.app.model.ThreadRow
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.model.str
import studikitesz.avkings.app.ui.components.EmptyState
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun db(): FirebaseFirestore = FirebaseFirestore.getInstance()

private fun supportThread(uid: String) = "support__$uid"

@Composable
fun MessagesScreen(user: User?) {
    val colors = Studio.colors
    val uid = user?.uid.orEmpty()
    var rows by remember { mutableStateOf<List<ThreadRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var open by remember { mutableStateOf<ThreadRow?>(null) }

    LaunchedEffect(uid) {
        if (uid.isBlank()) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching {
            // Support conversation is created on first open of the app.
            val supportId = supportThread(uid)
            db().collection("threads").document(supportId).get().await().let { doc ->
                if (!doc.exists()) {
                    db().collection("threads").document(supportId).set(
                        mapOf(
                            "id" to supportId,
                            "kind" to "support",
                            "uid" to uid,
                            "title" to "Admin support",
                            "lastText" to "",
                            "lastAt" to System.currentTimeMillis(),
                        )
                    ).await()
                }
            }
            val list = mutableListOf<ThreadRow>()
            db().collection("threads").get().await().documents.forEach { doc ->
                val id = doc.id
                val raw = doc.data ?: return@forEach
                val data = org.json.JSONObject(raw)
                val kind = data.str("kind")
                if (kind == "support" && data.str("uid") != uid) return@forEach
                if (id != "community" && kind != "support" && !id.contains(uid)) return@forEach
                list.add(ThreadRow.from(id, data))
            }
            list.sortByDescending { it.lastAt }
            list
        }.onSuccess { rows = it }
        loading = false
    }

    if (open != null) {
        ChatScreen(thread = open!!, user = user, onBack = { open = null })
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.x4),
    ) {
        Spacer(Modifier.height(Spacing.x3))
        Text("Messages", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
        Text(
            "Direct chats, batch groups and support. One row per conversation.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )
        Spacer(Modifier.height(Spacing.x3))

        when {
            loading -> Text("Loading…", color = colors.muted)
            rows.isEmpty() -> EmptyState(
                title = "No messages yet",
                body = "Your support chat appears here. Open it to talk to the team.",
            )

            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Spacing.x6),
            ) {
                items(rows, key = { it.id }) { row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radii.card))
                            .background(colors.surface)
                            .bounceClick { open = row }
                            .padding(Spacing.x4),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(Radii.pill))
                                .background(colors.divider)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (row.kind == "support") "S" else row.title.take(1).ifBlank { "C" },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.ink,
                            )
                        }
                        Column(Modifier.weight(1f).padding(start = Spacing.x3)) {
                            Text(
                                row.title.ifBlank {
                                    if (row.kind == "support") "Admin support" else "Conversation"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.ink,
                            )
                            Text(
                                row.lastText.ifBlank { "No messages yet" },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                                maxLines = 1,
                            )
                        }
                        Text(
                            timeAgo(row.lastAt),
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
private fun ChatScreen(thread: ThreadRow, user: User?, onBack: () -> Unit) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(true) }

    BackHandler { onBack() }

    DisposableEffect(thread.id) {
        val registration: ListenerRegistration = db()
            .collection("threads").document(thread.id)
            .collection("messages")
            .orderBy("at", Query.Direction.ASCENDING)
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    messages = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        ChatMessage.from(doc.id, org.json.JSONObject(data), user?.uid.orEmpty())
                    }
                    listening = false
                }
            }
        onDispose { registration.remove() }
    }

    LaunchedEffect(thread.id) {
        val uid = user?.uid ?: return@LaunchedEffect
        runCatching {
            db().collection("threads").document(thread.id)
                .update("reads.$uid", System.currentTimeMillis()).await()
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || user == null) return
        draft = ""
        val now = System.currentTimeMillis()
        scope.launch {
            runCatching {
                db().collection("threads").document(thread.id)
                    .collection("messages")
                    .document("${now}_${(1000..9999).random()}")
                    .set(
                        mapOf(
                            "text" to text.take(2000),
                            "by" to user.uid,
                            "from" to user.uid,
                            "fromName" to user.name,
                            "at" to now,
                            "role" to user.role,
                        )
                    ).await()
                db().collection("threads").document(thread.id).set(
                    mapOf(
                        "id" to thread.id,
                        "lastText" to text.take(80),
                        "lastAt" to now,
                        "lastBy" to user.uid,
                    ),
                    com.google.firebase.firestore.SetOptions.merge(),
                ).await()
            }.onFailure {
                container.banner.value = "Message did not send. Check your connection."
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Back",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier.bounceClick { onBack() }.padding(end = Spacing.x4),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    thread.title.ifBlank { if (thread.kind == "support") "Admin support" else "Chat" },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Text(
                    if (listening) "Connecting…" else "Live",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }
            Pill(text = "Call", onClick = {
                val myUid = user?.uid.orEmpty()
                val peerUid = thread.id.split("__")
                    .firstOrNull { it.isNotBlank() && it != myUid }
                    .orEmpty()
                if (myUid.isBlank() || peerUid.isBlank()) {
                    container.banner.value = "Calls work in direct chats only."
                } else {
                    val callId = "call_" + System.currentTimeMillis()
                    scope.launch {
                        runCatching {
                            db().collection("calls").document(callId).set(
                                mapOf(
                                    "from" to myUid,
                                    "to" to peerUid,
                                    "video" to true,
                                    "state" to "ringing",
                                    "createdAt" to System.currentTimeMillis(),
                                )
                            ).await()
                        }
                        runCatching {
                            context.startActivity(
                                studikitesz.avkings.app.feature.call.CallActivity.intent(
                                    context = context,
                                    callId = callId,
                                    peerUid = peerUid,
                                    peerName = if (thread.kind == "support") "Support" else thread.title,
                                    video = true,
                                    incoming = false,
                                )
                            )
                        }.onFailure {
                            container.banner.value = "Could not start the call."
                        }
                    }
                }
            })
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x4),
            verticalArrangement = Arrangement.spacedBy(Spacing.x2),
        ) {
            items(messages, key = { it.id }) { message ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (message.mine) Arrangement.End else Arrangement.Start,
                ) {
                    Column(
                        Modifier
                            .widthIn(max = 280.dp)
                            .clip(
                                RoundedCornerShape(
                                    topStart = 16.dp,
                                    topEnd = 16.dp,
                                    bottomStart = if (message.mine) 16.dp else 4.dp,
                                    bottomEnd = if (message.mine) 4.dp else 16.dp,
                                )
                            )
                            .background(if (message.mine) colors.ink else colors.surface)
                            .padding(Spacing.x3),
                    ) {
                        Text(
                            message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (message.mine) colors.inverse else colors.ink,
                        )
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(Spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                StudioField(
                    value = draft,
                    onValueChange = { draft = it.take(2000) },
                    placeholder = "Message",
                )
            }
            Box(
                Modifier
                    .padding(start = Spacing.x2)
                    .clip(RoundedCornerShape(Radii.button))
                    .background(if (draft.isBlank()) colors.divider else colors.ink)
                    .bounceClick(enabled = draft.isNotBlank()) { send() }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Text(
                    "Send",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (draft.isBlank()) colors.muted else colors.inverse,
                )
            }
        }
    }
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
