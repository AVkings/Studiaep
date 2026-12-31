package studikitesz.avkings.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.feature.call.CallActivity
import studikitesz.avkings.app.model.AdminPresence
import studikitesz.avkings.app.model.ChatMessage
import studikitesz.avkings.app.model.PersonRow
import studikitesz.avkings.app.model.ThreadRow
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.model.str
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

private fun db(): FirebaseFirestore = FirebaseFirestore.getInstance()
private fun supportThread(uid: String) = "support__$uid"

private fun seenPrefs(context: Context) = context.getSharedPreferences("chat_seen", Context.MODE_PRIVATE)

@Composable
fun ChatsScreen(user: User?, onUnread: (Int) -> Unit) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()

    var rows by remember { mutableStateOf<List<ThreadRow>>(emptyList()) }
    var unreadMap by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<ThreadRow?>(null) }
    var showNew by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    var segment by remember { mutableStateOf("direct") }

    LaunchedEffect(uidKey(user), refresh) {
        val uid = user?.uid.orEmpty()
        if (uid.isBlank()) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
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
                    ),
                ).await()
            }
            val list = mutableListOf<ThreadRow>()
            db().collection("threads").get().await().documents.forEach { doc ->
                val id = doc.id
                val raw = doc.data ?: return@forEach
                val data = JSONObject(raw)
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
                if (visible) list.add(ThreadRow.from(id, data))
            }
            val named = list.map { row ->
                when {
                    row.kind == "support" -> row.copy(title = "Admin support")
                    row.kind == "group" || row.id == "community" -> row.copy(
                        title = row.title.ifBlank { if (row.id == "community") "Community room" else "Group" },
                    )
                    else -> {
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
                        row.copy(
                            title = name.ifBlank { row.title }.ifBlank { "Learner" },
                            lastByName = lastName,
                        )
                    }
                }
            }.sortedByDescending { it.lastAt }

            // Count unread messages after the last-seen timestamp.
            val prefs = seenPrefs(context)
            val unread = mutableMapOf<String, Int>()
            named.forEach { row ->
                val seen = prefs.getLong(row.id, 0L)
                val count = runCatching {
                    db().collection("threads").document(row.id).collection("messages")
                        .orderBy("at", Query.Direction.DESCENDING).limit(40).get().await()
                        .documents.count { doc ->
                            val at = (doc.get("at") as? Number)?.toLong() ?: 0L
                            val atMs = if (at in 1..9_999_999_999L) at * 1000 else at
                            val by = doc.getString("by") ?: doc.getString("from") ?: doc.getString("uid").orEmpty()
                            val text = doc.getString("text").orEmpty()
                            val isCallLog = doc.getString("kind") == "call" || doc.contains("callId")
                            atMs > seen && by != uid && (text.isNotBlank() || isCallLog)
                        }
                }.getOrDefault(0)
                unread[row.id] = count
            }
            rows = named
            unreadMap = unread
        }.onFailure {
            error = it.message ?: "Could not load messages."
        }
        loading = false
    }

    val totalUnread = unreadMap.values.sum()
    LaunchedEffect(totalUnread) { onUnread(totalUnread) }

    if (showNew) {
        NewChatScreen(
            user = user,
            onBack = { showNew = false },
            onCreated = { row ->
                showNew = false
                open = row
            },
        )
        return
    }

    val active = open
    if (active != null) {
        ChatScreen(
            thread = active,
            user = user,
            onBack = {
                open = null
                refresh++
            },
        )
        return
    }

    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Spacer(Modifier.height(Space.x4))
            Row(
                modifier = Modifier.padding(horizontal = Space.x5),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Chats",
                    style = MaterialTheme.typography.headlineLarge,
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                )
                RoundIcon(Icons.Rounded.Add, "New chat", onClick = { showNew = true })
            }
            Spacer(Modifier.height(Space.x3))
            PillTabs(
                options = listOf("direct" to "Direct", "support" to "Support", "community" to "Community"),
                selected = segment,
                onSelect = { segment = it },
                modifier = Modifier.padding(horizontal = Space.x5),
            )
            Spacer(Modifier.height(Space.x2))
            if (segment == "community") {
                CommunityFeed(user = user, modifier = Modifier.weight(1f))
                return@Column
            }
            val visible = rows.filter { row ->
                val inSegment = if (segment == "support") row.kind == "support" else row.kind != "support"
                inSegment && (
                    query.isBlank() || row.title.contains(query.trim(), true) || row.lastText.contains(query.trim(), true)
                    )
            }
            when {
                loading && rows.isEmpty() -> LoadingBox("Loading chats...")
                error != null && rows.isEmpty() -> Column(Modifier.padding(Space.x5)) { ErrorNote(error.orEmpty()) }
                visible.isEmpty() -> EmptyState(
                    if (segment == "support") "No support chat yet" else "No chats yet",
                    if (segment == "support") "Your chat with the admin team appears here."
                    else "Start a chat with a learner from the + button.",
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = Space.x5, end = Space.x5, bottom = 12.dp),
                ) {
                    itemsIndexed(visible, key = { _, row -> row.id }) { index, row ->
                        val unread = unreadMap[row.id] ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { open = row }
                                .padding(vertical = Space.x4),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MonoAvatar(
                                name = if (row.kind == "support") "Admin" else row.title,
                                size = 46.dp,
                            )
                            Spacer(Modifier.width(Space.x3))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        row.title.ifBlank { "Conversation" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (unread > 0) {
                                        Spacer(Modifier.width(Space.x2))
                                        UnreadDot()
                                    }
                                    Spacer(Modifier.width(Space.x2))
                                    Text(
                                        noticeTime(row.lastAt),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.muted,
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    if (row.lastByName.isNotBlank() && row.lastText.isNotBlank())
                                        "${row.lastByName}: ${row.lastText}"
                                    else row.lastText.ifBlank { "No messages yet" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (index != visible.lastIndex) Hairline()
                    }
                }
            }
        }
    }
}

private fun uidKey(user: User?): String = user?.uid.orEmpty()

@Composable
private fun NewChatScreen(
    user: User?,
    onBack: () -> Unit,
    onCreated: (ThreadRow) -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var people by remember { mutableStateOf<List<PersonRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(query) {
        loading = true
        runCatching { PersonRow.list(container.api.people(query.trim())) }
            .onSuccess { people = it.filter { row -> row.uid != user?.uid } }
            .onFailure { error = it.message ?: "Could not load people." }
        loading = false
    }

    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            MonoTopBar(title = "New chat", subtitle = "Pick a learner", onBack = onBack)
            Box(Modifier.padding(horizontal = Space.x5)) {
                MonoField(value = query, onValueChange = { query = it.take(40) }, placeholder = "Search name or mobile")
            }
            Spacer(Modifier.height(Space.x2))
            when {
                loading && people.isEmpty() -> LoadingBox()
                error != null && people.isEmpty() -> Column(Modifier.padding(Space.x4)) { ErrorNote(error.orEmpty()) }
                people.isEmpty() -> EmptyState("No people found", "Try another name or number.")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = Space.x5, vertical = Space.x2),
                ) {
                    itemsIndexed(people, key = { _, row -> row.uid }) { index, row ->
                        RowItem(
                            title = row.name.ifBlank { "Learner" },
                            subtitle = when {
                                row.isAdmin -> "Admin"
                                row.isPhoneLogin -> "Phone sign-in"
                                row.provider.isNotBlank() -> row.provider.replaceFirstChar { it.uppercase() }
                                else -> "Member"
                            },
                            leading = { MonoAvatar(row.name.ifBlank { "L" }, size = 40.dp) },
                            trailingText = "Chat",
                            onClick = {
                                val uid = user?.uid ?: return@RowItem
                                if (busy) return@RowItem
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
                                            SetOptions.merge(),
                                        ).await()
                                    }
                                    busy = false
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
                            },
                        )
                        if (index != people.lastIndex) Hairline()
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatScreen(
    thread: ThreadRow,
    user: User?,
    onBack: () -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val myUid = user?.uid.orEmpty()

    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var names by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var admins by remember { mutableStateOf<List<AdminPresence>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(thread.id) {
        if (thread.kind == "support") {
            runCatching { AdminPresence.list(container.api.onlineAdmins()) }.onSuccess { admins = it }
        }
    }

    DisposableEffect(thread.id) {
        val registration: ListenerRegistration = db()
            .collection("threads").document(thread.id)
            .collection("messages")
            .orderBy("at", Query.Direction.ASCENDING)
            .limit(150)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val list = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        ChatMessage.from(doc.id, JSONObject(data), myUid)
                    }
                    messages = list
                    val missing = list.map { it.authorId }.filter { it.isNotBlank() && it !in names }.distinct()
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
                                        .ifBlank { (data["email"] as? String).orEmpty() }
                                }
                            }
                            names = names + found
                        }
                    }
                    seenPrefs(context).edit().putLong(thread.id, System.currentTimeMillis()).apply()
                }
            }
        onDispose {
            registration.remove()
            seenPrefs(context).edit().putLong(thread.id, System.currentTimeMillis()).apply()
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(messages.lastIndex) }
        }
    }

    fun send() {
        val text = draft.trim()
        val me = user ?: return
        if (text.isEmpty() || sending) return
        draft = ""
        sending = true
        val now = System.currentTimeMillis()
        val authorName = me.name.ifBlank { "Learner" }
        scope.launch {
            runCatching {
                db().collection("threads").document(thread.id)
                    .collection("messages")
                    .document("${now}_${(1000..9999).random()}")
                    .set(
                        mapOf(
                            "text" to text.take(2000),
                            "by" to me.uid,
                            "from" to me.uid,
                            "fromName" to authorName,
                            "at" to now,
                            "role" to me.role,
                        ),
                    ).await()
                db().collection("threads").document(thread.id).set(
                    mapOf(
                        "id" to thread.id,
                        "kind" to thread.kind.ifBlank { "dm" },
                        "title" to thread.title,
                        "members" to if (thread.members.isNotEmpty()) thread.members else listOf(me.uid),
                        "lastText" to text.take(80),
                        "lastAt" to now,
                        "lastBy" to me.uid,
                        "lastByName" to authorName,
                    ),
                    SetOptions.merge(),
                ).await()
                runCatching { container.api.notifyMessage(thread.id, text.take(300), authorName) }
            }.onFailure {
                error = "Message did not send. Check your connection."
            }
            sending = false
        }
    }

    fun startCall(video: Boolean) {
        val me = user ?: return
        if (myUid.isBlank()) return
        val peers = when {
            thread.kind == "group" -> thread.members.filter { it.isNotBlank() && it != myUid }
            thread.kind == "support" -> emptyList()
            else -> thread.id.split("__").filter { it.isNotBlank() && it != myUid }
        }
        if (peers.isEmpty()) {
            error = "Calls work in direct chats and groups only."
            return
        }
        val group = thread.kind == "group"
        val now = System.currentTimeMillis()
        val callId = "call_$now"
        val kindLabel = if (video) "Video" else "Voice"
        val callText = if (group) "Group ${kindLabel.lowercase()} call" else "$kindLabel call"
        scope.launch {
            val created = runCatching {
                db().collection("calls").document(callId).set(
                    mapOf(
                        "from" to myUid,
                        "fromName" to (me.name.ifBlank { "Learner" }),
                        "to" to peers.first(),
                        "toUids" to peers,
                        "group" to group,
                        "threadId" to thread.id,
                        "title" to if (group) thread.title else me.name.ifBlank { "Call" },
                        "video" to video,
                        "state" to "ringing",
                        "createdAt" to now,
                    ),
                ).await()
            }
            if (created.isFailure) {
                error = "Could not start the call. Check your connection."
                return@launch
            }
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
                            "fromName" to me.name.ifBlank { "Learner" },
                            "at" to now,
                        ),
                    ).await()
                db().collection("threads").document(thread.id).set(
                    mapOf(
                        "lastText" to callText,
                        "lastAt" to now,
                        "lastBy" to myUid,
                        "lastByName" to me.name.ifBlank { "You" },
                    ),
                    SetOptions.merge(),
                ).await()
            }
            runCatching { container.api.notifyCall(callId, peers, thread.id, video) }
            runCatching {
                context.startActivity(
                    CallActivity.intent(
                        context = context,
                        callId = callId,
                        peerUid = peers.first(),
                        peerName = if (group) thread.title else thread.title.ifBlank { "Learner" },
                        video = video,
                        incoming = false,
                        peers = peers,
                        threadId = thread.id,
                        callMessageId = messageId,
                    ),
                )
            }.onFailure { error = "Could not start the call." }
        }
    }

    val canCall = thread.kind != "support" &&
        (thread.kind == "group" || thread.id.split("__").any { it.isNotBlank() && it != myUid })

    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            MonoTopBar(
                title = thread.title.ifBlank { "Conversation" },
                subtitle = when {
                    thread.kind == "support" -> {
                        val online = admins.filter { it.online }
                        if (online.isEmpty()) "Admin support" else "Admin online: ${online.joinToString(", ") { it.displayName }}"
                    }
                    thread.kind == "group" -> "${thread.members.size} members"
                    else -> "Direct chat"
                },
                onBack = onBack,
                trailing = {
                    if (canCall) {
                        RoundIcon(Icons.Rounded.Call, "Voice call", onClick = { startCall(false) })
                        Spacer(Modifier.width(Space.x2))
                        RoundIcon(Icons.Rounded.Videocam, "Video call", onClick = { startCall(true) })
                    }
                },
            )

            if (error != null) {
                Box(Modifier.padding(horizontal = Space.x4, vertical = Space.x1)) { ErrorNote(error.orEmpty()) }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = Space.x4, vertical = Space.x3),
                verticalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                items(messages, key = { it.id }) { message ->
                    MessageBubble(
                        message = message,
                        name = names[message.authorId].orEmpty().ifBlank { message.authorName },
                        showCall = canCall || thread.kind == "support",
                        onCallBack = { video -> startCall(video) },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.bg)
                    .border(1.dp, c.line, RoundedCornerShape(0.dp))
                    .padding(horizontal = Space.x3, vertical = Space.x2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoField(
                    value = draft,
                    onValueChange = { draft = it.take(2000) },
                    placeholder = "Message",
                    singleLine = false,
                    minLines = 1,
                    modifier = Modifier.weight(1f),
                    trailing = {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(R.pill))
                                .background(if (draft.isBlank()) c.alt else c.ink)
                                .clickable(enabled = draft.isNotBlank() && !sending) { send() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Send,
                                contentDescription = "Send",
                                tint = if (draft.isBlank()) c.muted else c.onInk,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    name: String,
    showCall: Boolean,
    onCallBack: (Boolean) -> Unit,
) {
    val c = Mono.colors
    if (message.isCall) {
        val missed = message.callState == "missed" || message.callState == "no_answer" || message.callState == "declined"
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(R.card))
                    .background(c.alt)
                    .padding(horizontal = Space.x4, vertical = Space.x3),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    message.text.ifBlank { if (message.callVideo) "Video call" else "Voice call" },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (missed) c.danger else c.ink,
                )
                if (message.callState == "ringing") {
                    Spacer(Modifier.height(2.dp))
                    Text("Ringing...", style = MaterialTheme.typography.labelSmall, color = c.muted)
                } else if (showCall) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Call back",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.ink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(R.pill))
                            .clickable { onCallBack(message.callVideo) }
                            .padding(horizontal = Space.x3, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(clockTime(message.at), style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start,
    ) {
        if (!message.mine && name.isNotBlank()) {
            Text(
                name,
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .clip(RoundedCornerShape(R.card))
                .background(if (message.mine) c.ink else c.alt)
                .padding(horizontal = Space.x3, vertical = Space.x2),
        ) {
            Column {
                Text(
                    message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.mine) c.onInk else c.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    clockTime(message.at),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.mine) c.onInk.copy(alpha = 0.65f) else c.muted,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
