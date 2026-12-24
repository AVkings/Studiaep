package studikitesz.avkings.app.ui

import android.app.Activity
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import studikitesz.avkings.app.model.LeaderRow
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
import com.google.firebase.firestore.FieldValue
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
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val uid = user?.uid.orEmpty()
    var rows by remember { mutableStateOf<List<ThreadRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var open by remember { mutableStateOf<ThreadRow?>(null) }
    var showGroup by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    var showRooms by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(uid, refresh) {
        if (uid.isBlank()) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching {
            val supportId = supportThread(uid)
            val supportDoc = db().collection("threads").document(supportId).get().await()
            if (!supportDoc.exists()) {
                db().collection("threads").document(supportId).set(
                    mapOf(
                        "id" to supportId,
                        "kind" to "support",
                        "uid" to uid,
                        "title" to "Admin support",
                        "lastText" to "",
                        "lastAt" to System.currentTimeMillis(),
                        "members" to listOf(uid),
                    )
                ).await()
            }

            val list = mutableListOf<ThreadRow>()
            db().collection("threads").get().await().documents.forEach { doc ->
                val id = doc.id
                val raw = doc.data ?: return@forEach
                val data = org.json.JSONObject(raw)
                val kind = data.str("kind")
                val members = data.optJSONArray("members")?.let { array ->
                    (0 until array.length()).mapNotNull { array.optString(it).takeIf { s -> s.isNotBlank() } }
                }.orEmpty()

                val visible = when {
                    id == "community" -> true
                    kind == "support" -> data.str("uid") == uid
                    kind == "group" -> members.contains(uid)
                    else -> id.contains(uid)
                }
                if (!visible) return@forEach
                list.add(ThreadRow.from(id, data))
            }

            // Resolve the other person's name for direct chats.
            list.map { row ->
                if (row.kind == "support") return@map ThreadRow(
                    id = row.id, title = "Admin support", lastText = row.lastText,
                    lastAt = row.lastAt, lastBy = row.lastBy, lastByName = row.lastByName,
                    kind = "support", unread = row.unread, members = row.members,
                )
                if (row.kind == "group" || row.id == "community") {
                    val title = row.title.ifBlank { if (row.id == "community") "Community room" else "Group" }
                    return@map row.copy(title = title)
                }
                val peer = row.id.split("__").firstOrNull { it.isNotBlank() && it != uid }.orEmpty()
                val name = if (peer.isBlank()) "" else runCatching {
                    val doc = db().collection("users").document(peer).get().await()
                    val data = doc.data ?: emptyMap()
                    (data["displayName"] as? String).orEmpty()
                        .ifBlank { (data["name"] as? String).orEmpty() }
                        .ifBlank { (data["mobile"] as? String).orEmpty() }
                        .ifBlank { (data["email"] as? String).orEmpty() }
                }.getOrDefault("")
                val lastName = when {
                    row.lastBy.isBlank() -> ""
                    row.lastBy == uid -> "You"
                    row.lastByName.isNotBlank() -> row.lastByName
                    else -> name
                }
                row.copy(title = name.ifBlank { row.title }.ifBlank { "Learner" }, lastByName = lastName)
            }.sortedByDescending { it.lastAt }
        }.onSuccess { rows = it }
        loading = false
    }

    if (showRooms) {
        StudyRoomsScreen(user = user, onBack = { showRooms = false })
        return
    }

    if (open != null) {
        ChatScreen(
            thread = open!!,
            user = user,
            onBack = {
                open = null
                refresh++
            },
        )
        return
    }

    val visibleRows = rows.filter { row ->
        query.isBlank() ||
            row.title.contains(query, ignoreCase = true) ||
            row.lastText.contains(query, ignoreCase = true)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.x4),
    ) {
        Spacer(Modifier.height(Spacing.x3))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Messages", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                Text(
                    "Direct chats, groups and admin support.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
            Pill(text = "+ Chat", onClick = { showChat = true })
            Spacer(Modifier.width(Spacing.x2))
            Pill(text = "Rooms", onClick = { showRooms = true })
            Spacer(Modifier.width(Spacing.x2))
            Pill(text = "+ Group", onClick = { showGroup = true })
        }
        Spacer(Modifier.height(Spacing.x2))
        StudioField(
            value = query,
            onValueChange = { query = it.take(60) },
            placeholder = "Search chats",
        )
        Spacer(Modifier.height(Spacing.x3))

        when {
            loading -> Text("Loading…", color = colors.muted)
            rows.isEmpty() -> EmptyState(
                title = "No messages yet",
                body = "Your support chat appears here. Start a group with the button above.",
            )

            visibleRows.isEmpty() -> EmptyState(
                title = "No chats match",
                body = "Try a different name or message search.",
            )

            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Spacing.x6),
            ) {
                items(visibleRows, key = { it.id }) { row ->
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
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (row.kind == "support" || row.kind == "group") colors.ink else colors.divider),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                when (row.kind) {
                                    "support" -> "S"
                                    "group" -> "G"
                                    else -> row.title.take(1).uppercase().ifBlank { "C" }
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = if (row.kind == "support" || row.kind == "group") colors.inverse else colors.ink,
                            )
                        }
                        Column(Modifier.weight(1f).padding(start = Spacing.x3)) {
                            Text(
                                row.title.ifBlank { "Conversation" },
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.ink,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (row.lastByName.isNotBlank() && row.lastText.isNotBlank()) {
                                    Text(
                                        "${row.lastByName}: ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.ink,
                                    )
                                }
                                Text(
                                    row.lastText.ifBlank { "No messages yet" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.muted,
                                    maxLines = 1,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                timeAgo(row.lastAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                            if (row.kind == "group") {
                                Text(
                                    "${row.members.size} members",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                )
                            }
                            if (row.unread > 0) {
                                Spacer(Modifier.height(Spacing.x1))
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(colors.ink)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        "${row.unread}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.inverse,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGroup) {
        NewGroupDialog(
            user = user,
            onDismiss = { showGroup = false },
            onCreated = { created ->
                showGroup = false
                rows = listOf(created) + rows
                open = created
            },
        )
    }

    if (showChat) {
        NewChatDialog(
            user = user,
            onDismiss = { showChat = false },
            onCreated = { created ->
                showChat = false
                if (rows.none { it.id == created.id }) rows = listOf(created) + rows
                open = created
            },
        )
    }
}

/** Pick any learner (Google or phone sign-in) and start/open a 1:1 chat. */
@Composable
private fun NewChatDialog(
    user: User?,
    onDismiss: () -> Unit,
    onCreated: (ThreadRow) -> Unit,
) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var people by remember { mutableStateOf<List<LeaderRow>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        kotlinx.coroutines.delay(350)
        runCatching { LeaderRow.list(container.api.people(query.trim())) }
            .onSuccess { people = it.filter { row -> row.uid != user?.uid } }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("New chat") },
        text = {
            Column {
                StudioField(query, { query = it.take(40) }, "Search name or mobile")
                Spacer(Modifier.height(Spacing.x3))
                LazyColumn(Modifier.height(260.dp)) {
                    items(people, key = { it.uid }) { row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radii.button))
                                .background(colors.surface)
                                .bounceClick {
                                    val uid = user?.uid ?: return@bounceClick
                                    if (busy) return@bounceClick
                                    busy = true
                                    scope.launch {
                                        val id = listOf(uid, row.uid).sorted().joinToString("__")
                                        val now = System.currentTimeMillis()
                                        runCatching {
                                            db().collection("threads").document(id).set(
                                                mapOf(
                                                    "id" to id,
                                                    "kind" to "dm",
                                                    "title" to row.name,
                                                    "members" to listOf(uid, row.uid),
                                                    "lastText" to "",
                                                    "lastAt" to now,
                                                    "lastBy" to uid,
                                                    "lastByName" to (user?.name ?: "You"),
                                                ),
                                                com.google.firebase.firestore.SetOptions.merge(),
                                            ).await()
                                        }
                                        onCreated(
                                            ThreadRow(
                                                id = id,
                                                title = row.name,
                                                lastText = "",
                                                lastAt = now,
                                                kind = "dm",
                                                members = listOf(uid, row.uid),
                                            ),
                                        )
                                    }
                                }
                                .padding(Spacing.x3),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    row.name.ifBlank { "Learner" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.ink,
                                )
                                Text(
                                    when {
                                        row.isAdmin -> "Admin"
                                        row.isPhoneLogin -> "Phone sign-in"
                                        row.provider.isNotBlank() -> row.provider.replaceFirstChar { it.uppercase() }
                                        else -> "Google sign-in"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                )
                            }
                            Text("Chat", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                        }
                        Spacer(Modifier.height(Spacing.x2))
                    }
                }
            }
        },
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
    )
}

@Composable
private fun NewGroupDialog(
    user: User?,
    onDismiss: () -> Unit,
    onCreated: (ThreadRow) -> Unit,
) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var people by remember { mutableStateOf<List<LeaderRow>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // People picker (not the XP leaderboard): everyone who can be added,
        // including new/phone signups with no gamification data yet.
        runCatching { LeaderRow.list(container.api.people()) }
            .onSuccess { people = it.filter { row -> row.uid != user?.uid } }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = !busy && name.isNotBlank() && selected.isNotEmpty(),
                onClick = {
                    val uid = user?.uid ?: return@TextButton
                    busy = true
                    scope.launch {
                        val id = "group_${System.currentTimeMillis()}"
                        val members = (selected + uid).toList()
                        val now = System.currentTimeMillis()
                        runCatching {
                            db().collection("threads").document(id).set(
                                mapOf(
                                    "id" to id,
                                    "kind" to "group",
                                    "title" to name.trim().take(60),
                                    "members" to members,
                                    "createdBy" to uid,
                                    "createdAt" to now,
                                    "lastText" to "Group created",
                                    "lastAt" to now,
                                    "lastBy" to uid,
                                    "lastByName" to (user?.name ?: "You"),
                                )
                            ).await()
                        }.onSuccess {
                            onCreated(
                                ThreadRow(
                                    id = id,
                                    title = name.trim(),
                                    lastText = "Group created",
                                    lastAt = now,
                                    lastBy = uid,
                                    lastByName = user?.name ?: "You",
                                    kind = "group",
                                    members = members,
                                )
                            )
                        }.onFailure {
                            container.banner.value = "Could not create the group."
                        }
                        busy = false
                    }
                },
            ) { Text(if (busy) "Creating…" else "Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("New group") },
        text = {
            Column {
                StudioField(name, { name = it.take(60) }, "Group name")
                Spacer(Modifier.height(Spacing.x3))
                Text(
                    "Pick members. They can chat and join a group call.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(Spacing.x2))
                LazyColumn(Modifier.height(220.dp)) {
                    items(people, key = { it.uid }) { row ->
                        val on = selected.contains(row.uid)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radii.button))
                                .background(if (on) colors.ink else colors.surface)
                                .bounceClick {
                                    selected = if (on) selected - row.uid else selected + row.uid
                                }
                                .padding(Spacing.x3),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                row.name.ifBlank { "Learner" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (on) colors.inverse else colors.ink,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (on) "Selected" else "Add",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (on) colors.inverse else colors.muted,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        },
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
    )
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
    var names by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val onlineAdmins = rememberOnlineAdmins()
    var typingLabel by remember { mutableStateOf("") }
    var showSummary by remember { mutableStateOf(false) }
    var summaryText by remember { mutableStateOf("") }
    var summaryBusy by remember { mutableStateOf(false) }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (spoken.isNotBlank()) draft = (draft + " " + spoken).trim().take(2000)
        }
    }

    BackHandler { onBack() }

    // Typing presence: others write threads/{id}/typing/{uid}; we mirror
    // while composing and clear ours on dispose/send.
    DisposableEffect(thread.id) {
        val myUid = user?.uid.orEmpty()
        val registration: ListenerRegistration = db()
            .collection("threads").document(thread.id)
            .collection("typing")
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val now = System.currentTimeMillis()
                    val who = snap.documents.mapNotNull { doc ->
                        if (doc.id == myUid) return@mapNotNull null
                        val at = (doc.data?.get("at") as? Number)?.toLong() ?: 0L
                        if (at <= 0 || now - at > 6_000) return@mapNotNull null
                        names[doc.id].orEmpty()
                            .ifBlank { (doc.data?.get("name") as? String).orEmpty() }
                            .ifBlank { "Someone" }
                    }
                    typingLabel = when {
                        who.isEmpty() -> ""
                        who.size == 1 -> "${who.first()} is typing…"
                        else -> "${who.size} people are typing…"
                    }
                }
            }
        onDispose {
            registration.remove()
            if (myUid.isNotBlank()) {
                scope.launch {
                    runCatching {
                        db().collection("threads").document(thread.id)
                            .collection("typing").document(myUid).delete().await()
                    }
                }
            }
        }
    }

    LaunchedEffect(draft.isNotEmpty(), thread.id) {
        val myUid = user?.uid.orEmpty()
        if (myUid.isBlank() || draft.isEmpty()) return@LaunchedEffect
        while (draft.isNotEmpty()) {
            runCatching {
                db().collection("threads").document(thread.id)
                    .collection("typing").document(myUid)
                    .set(
                        mapOf(
                            "name" to (user?.name.orEmpty().ifBlank { "Learner" }),
                            "at" to System.currentTimeMillis(),
                        )
                    ).await()
            }
            kotlinx.coroutines.delay(4_000)
        }
    }

    fun fetchSummary() {
        if (summaryBusy) return
        val transcript = messages.takeLast(80).joinToString("\n") { message ->
            val who = names[message.authorId].orEmpty()
                .ifBlank { message.authorName }
                .ifBlank { if (message.mine) "Me" else "Them" }
            "$who: ${message.text.take(400)}"
        }
        if (transcript.isBlank()) return
        summaryBusy = true
        summaryText = ""
        scope.launch {
            runCatching {
                container.api.aiStudio(
                    action = "summarize",
                    title = thread.title.ifBlank { "Conversation" },
                    text = transcript.take(12000),
                    kind = "course",
                    contextTitle = thread.title,
                )
            }.onSuccess { json ->
                summaryText = json.optString("reply").trim().ifBlank {
                    "The AI returned an empty summary. Try again."
                }
            }.onFailure {
                summaryText = it.message ?: "Could not summarise this chat right now."
            }
            summaryBusy = false
        }
    }

    DisposableEffect(thread.id) {
        val registration: ListenerRegistration = db()
            .collection("threads").document(thread.id)
            .collection("messages")
            .orderBy("at", Query.Direction.ASCENDING)
            .limit(120)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    messages = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        ChatMessage.from(doc.id, org.json.JSONObject(data), user?.uid.orEmpty())
                    }
                    val missing = messages.map { it.authorId }.filter { it.isNotBlank() && it !in names }.distinct()
                    if (missing.isNotEmpty()) {
                        scope.launch {
                            val found = mutableMapOf<String, String>()
                            missing.forEach { author ->
                                runCatching {
                                    val doc = db().collection("users").document(author).get().await()
                                    val data = doc.data ?: emptyMap()
                                    found[author] = (data["displayName"] as? String).orEmpty()
                                        .ifBlank { (data["name"] as? String).orEmpty() }
                                        .ifBlank { (data["mobile"] as? String).orEmpty() }
                                }
                            }
                            names = names + found.filterValues { it.isNotBlank() }
                        }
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
                .set(
                    mapOf(
                        "id" to thread.id,
                        "kind" to thread.kind.ifBlank { "dm" },
                        "title" to thread.title,
                        "members" to if (thread.members.isNotEmpty()) thread.members else listOf(uid),
                        "lastAt" to thread.lastAt,
                    ),
                    com.google.firebase.firestore.SetOptions.merge(),
                ).await()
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
        val authorName = user.name.ifBlank { "Learner" }
        val mentionsSallie = text.contains("@sallie", ignoreCase = true)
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
                            "fromName" to authorName,
                            "at" to now,
                            "role" to user.role,
                        )
                    ).await()
                db().collection("threads").document(thread.id).set(
                    mapOf(
                        "id" to thread.id,
                        "kind" to thread.kind.ifBlank { "dm" },
                        "title" to thread.title,
                        "members" to if (thread.members.isNotEmpty()) thread.members else listOf(user.uid),
                        "lastText" to text.take(80),
                        "lastAt" to now,
                        "lastBy" to user.uid,
                        "lastByName" to authorName,
                    ),
                    com.google.firebase.firestore.SetOptions.merge(),
                ).await()
            }.onFailure {
                container.banner.value = "Message did not send. Check your connection."
            }
            // Invite Sallie into the conversation when @sallie is mentioned.
            if (mentionsSallie) {
                val myUid = user.uid
                runCatching {
                    container.api.aiSallie(thread.id, text, authorName)
                }.onFailure {
                    container.banner.value = "Sallie could not join this conversation right now."
                }
            }
        }
    }

    fun startCall(video: Boolean = true) {
        val myUid = user?.uid.orEmpty()
        if (myUid.isBlank()) return
        val peers = when {
            thread.kind == "group" -> thread.members.filter { it.isNotBlank() && it != myUid }
            thread.kind == "support" -> emptyList()
            else -> thread.id.split("__").filter { it.isNotBlank() && it != myUid }
        }
        if (peers.isEmpty()) {
            container.banner.value = "Calls work in direct chats and groups only."
            return
        }
        val group = thread.kind == "group"
        val now = System.currentTimeMillis()
        val callId = "call_$now"
        val kindLabel = if (video) "Video" else "Voice"
        val callText = if (group) "Group ${kindLabel.lowercase()} call" else "$kindLabel call"
        scope.launch {
            // 1) Call document the callee's watcher + push endpoint read.
            runCatching {
                db().collection("calls").document(callId).set(
                    mapOf(
                        "from" to myUid,
                        "fromName" to (user?.name ?: "Learner"),
                        "to" to peers.first(),
                        "toUids" to peers,
                        "group" to group,
                        "threadId" to thread.id,
                        "title" to if (group) thread.title else (user?.name ?: "Call"),
                        "video" to video,
                        "state" to "ringing",
                        "createdAt" to now,
                    )
                ).await()
            }
            // 2) Call-log entry in the chat itself; CallActivity rewrites it
            //    with the outcome (answered duration / missed / no answer)
            //    and the bubble carries a "Call back" action.
            val messageId = "${now}_call"
            runCatching {
                db().collection("threads").document(thread.id)
                    .collection("messages").document(messageId)
                    .set(
                        mapOf(
                            "kind" to "call",
                            "type" to "call",
                            "text" to callText,
                            "state" to "ringing",
                            "callId" to callId,
                            "video" to video,
                            "by" to myUid,
                            "from" to myUid,
                            "fromName" to (user?.name ?: "Learner"),
                            "at" to now,
                        )
                    ).await()
                db().collection("threads").document(thread.id).set(
                    mapOf(
                        "lastText" to callText,
                        "lastAt" to now,
                        "lastBy" to myUid,
                        "lastByName" to (user?.name ?: "You"),
                    ),
                    com.google.firebase.firestore.SetOptions.merge(),
                ).await()
            }
            // 3) Ring the other devices with a full-screen push (best
            //    effort: the Firestore watcher still covers app-open users).
            runCatching { container.api.notifyCall(callId, peers, thread.id, video) }
            // 4) Open the call screen for the caller.
            runCatching {
                context.startActivity(
                    studikitesz.avkings.app.feature.call.CallActivity.intent(
                        context = context,
                        callId = callId,
                        peerUid = peers.first(),
                        peerName = if (group) thread.title else thread.title.ifBlank { "Learner" },
                        video = video,
                        incoming = false,
                        peers = peers,
                        threadId = thread.id,
                        callMessageId = messageId,
                    )
                )
            }.onFailure {
                container.banner.value = "Could not start the call."
            }
        }
    }

    // No imePadding here: the window is adjustResize, so Compose insets
    // would lift the composer twice (the old "floating input" bug).
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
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
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.ink),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    when (thread.kind) {
                        "support" -> "S"
                        "group" -> "G"
                        else -> thread.title.take(1).uppercase().ifBlank { "C" }
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inverse,
                )
            }
            Column(Modifier.weight(1f).padding(start = Spacing.x3)) {
                Text(
                    thread.title.ifBlank { if (thread.kind == "support") "Admin support" else "Chat" },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 1,
                )
                Text(
                    when {
                        typingLabel.isNotBlank() -> typingLabel
                        thread.kind == "group" -> "${thread.members.size} members · ${if (listening) "Connecting…" else "Live"}"
                        thread.kind == "support" -> if (onlineAdmins.isEmpty()) {
                            "Private with the team"
                        } else {
                            onlineAdminLabel(onlineAdmins)
                        }
                        else -> if (listening) "Connecting…" else "Live"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (typingLabel.isNotBlank()) colors.ink else colors.muted,
                    maxLines = 1,
                )
            }
            if (messages.isNotEmpty()) {
                Pill(text = "AI summary", onClick = {
                    showSummary = true
                    if (summaryText.isBlank()) fetchSummary()
                })
                Spacer(Modifier.width(Spacing.x2))
            }
            if (thread.kind != "support") {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .bounceClick { startCall(video = false) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Call, contentDescription = "Voice call", tint = colors.ink, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(Spacing.x2))
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(colors.ink)
                        .bounceClick { startCall(video = true) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = colors.inverse, modifier = Modifier.size(20.dp))
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x4),
            verticalArrangement = Arrangement.spacedBy(Spacing.x2),
        ) {
            itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                val author = names[message.authorId]
                    .orEmpty()
                    .ifBlank { message.authorName }
                    .ifBlank { if (message.mine) "You" else "Learner" }
                val isSallie = message.authorId == "sallie" || message.authorName.equals("Sallie", ignoreCase = true)
                val previous = messages.getOrNull(index - 1)
                val newDay = previous == null || !sameDay(previous.at, message.at)
                val grouped = previous != null &&
                    previous.authorId == message.authorId &&
                    message.at - previous.at < 5 * 60_000L &&
                    !newDay
                if (newDay && message.at > 0) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = Spacing.x1),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(colors.surface)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                dayLabel(message.at),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (message.mine) Arrangement.End else Arrangement.Start,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (!message.mine && (thread.kind == "group" || thread.kind == "support")) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(colors.divider),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (grouped) "" else author.take(1).uppercase().ifBlank { "L" },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.ink,
                            )
                        }
                        Spacer(Modifier.width(Spacing.x2))
                    }
                    Column(
                        Modifier
                            .widthIn(max = 300.dp)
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
                        if (!grouped && (thread.kind == "group" || !message.mine)) {
                            Text(
                                if (message.mine) "You" else author,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (message.mine) colors.inverse.copy(alpha = 0.75f) else colors.muted,
                            )
                        }
                        Text(
                            message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (message.mine) colors.inverse else colors.ink,
                        )
                        Text(
                            clock(message.at),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.mine) colors.inverse.copy(alpha = 0.7f) else colors.muted,
                            modifier = Modifier.align(Alignment.End),
                        )
                        if (message.isCall && thread.kind != "support") {
                            Spacer(Modifier.height(Spacing.x2))
                            Pill(
                                text = "Call back",
                                selected = true,
                                onClick = { startCall(message.callVideo) },
                            )
                        }
                    }
                }
            }
            if (typingLabel.isNotBlank()) {
                item {
                    Row(horizontalArrangement = Arrangement.Start) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surface)
                                .padding(horizontal = Spacing.x3, vertical = Spacing.x2),
                        ) {
                            Text("● ● ●", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                        }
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
                    placeholder = "Message…",
                )
            }
            if (draft.isBlank()) {
                Box(
                    Modifier
                        .padding(start = Spacing.x2)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .bounceClick {
                            runCatching { speechLauncher.launch(speechIntent()) }
                                .onFailure { container.banner.value = "Voice input is not available on this device." }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = "Speak message", tint = colors.ink, modifier = Modifier.size(22.dp))
                }
            } else {
                Box(
                    Modifier
                        .padding(start = Spacing.x2)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.ink)
                        .bounceClick { send() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Send, contentDescription = "Send", tint = colors.inverse, modifier = Modifier.size(22.dp))
                }
            }
        }
    }

    if (showSummary) {
        AlertDialog(
            onDismissRequest = { showSummary = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        summaryText = ""
                        fetchSummary()
                    },
                    enabled = !summaryBusy,
                ) { Text("Regenerate") }
            },
            dismissButton = { TextButton(onClick = { showSummary = false }) { Text("Close") } },
            title = { Text("AI chat summary") },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                ) {
                    Text(
                        when {
                            summaryBusy -> "Reading this conversation and writing your summary…"
                            summaryText.isNotBlank() -> summaryText
                            else -> "No summary yet."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                    )
                }
            },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            textContentColor = colors.ink,
        )
    }
}

private fun clock(at: Long): String =
    if (at <= 0) "" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))

private fun sameDay(a: Long, b: Long): Boolean {
    if (a <= 0 || b <= 0) return a == b
    val calA = java.util.Calendar.getInstance().apply { timeInMillis = a }
    val calB = java.util.Calendar.getInstance().apply { timeInMillis = b }
    return calA.get(java.util.Calendar.YEAR) == calB.get(java.util.Calendar.YEAR) &&
        calA.get(java.util.Calendar.DAY_OF_YEAR) == calB.get(java.util.Calendar.DAY_OF_YEAR)
}

private fun dayLabel(at: Long): String {
    val now = System.currentTimeMillis()
    val yesterday = now - 86_400_000L
    return when {
        sameDay(at, now) -> "Today"
        sameDay(at, yesterday) -> "Yesterday"
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(at))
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
