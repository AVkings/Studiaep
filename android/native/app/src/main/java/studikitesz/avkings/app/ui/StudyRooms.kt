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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import studikitesz.avkings.app.model.User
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

private data class StudyRoom(
    val id: String,
    val title: String,
    val topic: String = "",
    val createdBy: String = "",
    val members: List<String> = emptyList(),
    val createdAt: Long = 0L,
) {
    companion object {
        fun from(id: String, data: Map<String, Any>): StudyRoom {
            val members = (data["members"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val createdAt = when (val raw = data["createdAt"]) {
                is Number -> raw.toLong()
                is com.google.firebase.Timestamp -> raw.toDate().time
                else -> 0L
            }
            return StudyRoom(
                id = id,
                title = (data["title"] as? String).orEmpty().ifBlank { (data["name"] as? String).orEmpty() },
                topic = (data["topic"] as? String).orEmpty(),
                createdBy = (data["createdBy"] as? String).orEmpty(),
                members = members,
                createdAt = createdAt,
            )
        }
    }
}

private val POPULAR_ROOMS = listOf(
    StudyRoom("room_jee_sprint", "JEE Sprint Room", "Physics, Chemistry & Maths drills together"),
    StudyRoom("room_neet_revision", "NEET Revision Room", "Bio diagrams, NCERT lines and mock debriefs"),
    StudyRoom("room_class10_boards", "Class 10 Board Prep", "Chapter revision and last-minute doubt clearing"),
    StudyRoom("room_doubts", "Doubt Clearing Room", "Ask any doubt — seniors and toppers help here"),
)

private fun roomsDb(): FirebaseFirestore = FirebaseFirestore.getInstance()

/**
 * Study rooms: shared focus spaces where learners chat, share notes and
 * clear doubts together (Firestore `focus_rooms/{room}/messages`).
 */
@Composable
fun StudyRoomsScreen(user: User?, onBack: () -> Unit) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val uid = user?.uid.orEmpty()

    var rooms by remember { mutableStateOf<List<StudyRoom>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var showCreate by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<StudyRoom?>(null) }

    DisposableEffect(Unit) {
        val registration: ListenerRegistration = roomsDb().collection("focus_rooms")
            .limit(60)
            .addSnapshotListener { snap, error ->
                if (snap != null) {
                    rooms = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        StudyRoom.from(doc.id, data).takeIf { it.title.isNotBlank() }
                    }.sortedByDescending { it.createdAt }
                    loading = false
                } else if (error != null) {
                    loading = false
                }
            }
        onDispose { registration.remove() }
    }

    fun join(room: StudyRoom) {
        open = room
        if (uid.isBlank() || room.members.contains(uid)) return
        scope.launch {
            runCatching {
                roomsDb().collection("focus_rooms").document(room.id).set(
                    mapOf(
                        "title" to room.title,
                        "topic" to room.topic,
                        "createdBy" to room.createdBy.ifBlank { uid },
                        "createdAt" to if (room.createdAt > 0) room.createdAt else System.currentTimeMillis(),
                        "members" to FieldValue.arrayUnion(uid),
                    ),
                    com.google.firebase.firestore.SetOptions.merge(),
                ).await()
            }
        }
    }

    if (open != null) {
        RoomChatScreen(room = open!!, user = user, onBack = { open = null })
        return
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
            Column(Modifier.weight(1f)) {
                Text("Study Rooms", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                Text(
                    "Focus together, share notes and clear doubts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
            Pill(text = "+ Room", selected = true, onClick = { showCreate = true })
        }

        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x4),
            verticalArrangement = Arrangement.spacedBy(Spacing.x2),
        ) {
            item {
                Text("Popular rooms", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            }
            items(POPULAR_ROOMS, key = { it.id }) { preset ->
                val live = rooms.firstOrNull { it.id == preset.id }
                RoomRow(room = live ?: preset, joined = live?.members?.contains(uid) == true, onClick = { join(live ?: preset) })
            }

            item {
                Spacer(Modifier.height(Spacing.x2))
                Text("Community rooms", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            }
            if (loading) {
                item { Text("Loading rooms…", color = colors.muted) }
            } else {
                val community = rooms.filter { room -> POPULAR_ROOMS.none { it.id == room.id } }
                if (community.isEmpty()) {
                    item {
                        EmptyState(
                            title = "No rooms yet",
                            body = "Create the first room above, or join a popular room to get started.",
                        )
                    }
                } else {
                    items(community, key = { it.id }) { room ->
                        RoomRow(room = room, joined = room.members.contains(uid), onClick = { join(room) })
                    }
                }
            }
            item { Spacer(Modifier.height(Spacing.x6)) }
        }
    }

    if (showCreate) {
        CreateRoomDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, topic ->
                showCreate = false
                val now = System.currentTimeMillis()
                val id = "room_${now}_${(1000..9999).random()}"
                val room = StudyRoom(
                    id = id,
                    title = name,
                    topic = topic,
                    createdBy = uid,
                    members = listOf(uid).filter { it.isNotBlank() },
                    createdAt = now,
                )
                scope.launch {
                    runCatching {
                        roomsDb().collection("focus_rooms").document(id).set(
                            mapOf(
                                "title" to name,
                                "topic" to topic,
                                "createdBy" to uid,
                                "createdAt" to now,
                                "members" to room.members,
                            )
                        ).await()
                    }.onSuccess { open = room }
                        .onFailure { container.banner.value = "Could not create the room. Try again." }
                }
            },
        )
    }
}

@Composable
private fun RoomRow(room: StudyRoom, joined: Boolean, onClick: () -> Unit) {
    val colors = Studio.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.card))
            .background(colors.surface)
            .bounceClick(onClick = onClick)
            .padding(Spacing.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.ink),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                room.title.take(1).uppercase().ifBlank { "S" },
                style = MaterialTheme.typography.titleMedium,
                color = colors.inverse,
            )
        }
        Column(Modifier.weight(1f).padding(start = Spacing.x3)) {
            Text(room.title, style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 1)
            if (room.topic.isNotBlank()) {
                Text(room.topic, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 2)
            }
            Text(
                buildString {
                    append("${room.members.size} studying")
                    if (room.createdAt > 0) append(" · ${roomTimeAgo(room.createdAt)}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        Pill(text = if (joined) "Open" else "Join", selected = joined)
    }
}

@Composable
private fun CreateRoomDialog(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    val colors = Studio.colors
    var name by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onCreate(name.trim().take(60), topic.trim().take(140)) },
            ) { Text("Create room") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("New study room") },
        text = {
            Column {
                StudioField(name, { name = it.take(60) }, "Room name, e.g. Physics Warriors")
                Spacer(Modifier.height(Spacing.x2))
                StudioField(topic, { topic = it.take(140) }, "What's the focus? (optional)")
            }
        },
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
    )
}

private data class RoomMessage(
    val id: String,
    val text: String,
    val authorId: String,
    val authorName: String,
    val at: Long,
    val mine: Boolean,
)

@Composable
private fun RoomChatScreen(room: StudyRoom, user: User?, onBack: () -> Unit) {
    val colors = Studio.colors
    val roomContext = LocalContext.current
    val container = remember { roomContext.studi }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var messages by remember { mutableStateOf<List<RoomMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(true) }

    BackHandler { onBack() }

    DisposableEffect(room.id) {
        val registration: ListenerRegistration = roomsDb()
            .collection("focus_rooms").document(room.id)
            .collection("messages")
            .orderBy("at", Query.Direction.ASCENDING)
            .limit(150)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    messages = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val author = (data["by"] as? String).orEmpty()
                            .ifBlank { (data["from"] as? String).orEmpty() }
                            .ifBlank { (data["uid"] as? String).orEmpty() }
                        val at = when (val raw = data["at"]) {
                            is Number -> raw.toLong().let { if (it in 1..9_999_999_999L) it * 1000 else it }
                            is com.google.firebase.Timestamp -> raw.toDate().time
                            else -> 0L
                        }
                        RoomMessage(
                            id = doc.id,
                            text = (data["text"] as? String).orEmpty().ifBlank { (data["message"] as? String).orEmpty() },
                            authorId = author,
                            authorName = (data["fromName"] as? String).orEmpty()
                                .ifBlank { (data["name"] as? String).orEmpty() },
                            at = at,
                            mine = author == user?.uid.orEmpty() && author.isNotBlank(),
                        )
                    }.filter { it.text.isNotBlank() }
                    listening = false
                }
            }
        onDispose { registration.remove() }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send() {
        val text = draft.trim()
        val uid = user?.uid.orEmpty()
        if (text.isEmpty() || uid.isBlank()) return
        draft = ""
        val now = System.currentTimeMillis()
        val authorName = user?.name.orEmpty().ifBlank { "Learner" }
        scope.launch {
            runCatching {
                roomsDb().collection("focus_rooms").document(room.id)
                    .collection("messages")
                    .document("${now}_${(1000..9999).random()}")
                    .set(
                        mapOf(
                            "text" to text.take(2000),
                            "by" to uid,
                            "from" to uid,
                            "fromName" to authorName,
                            "at" to now,
                        )
                    ).await()
            }.onFailure { container.banner.value = "Message did not send. Check your connection." }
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
            Modifier.fillMaxWidth().padding(horizontal = Spacing.x4, vertical = Spacing.x3),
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
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.ink),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    room.title.take(1).uppercase().ifBlank { "S" },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inverse,
                )
            }
            Column(Modifier.weight(1f).padding(start = Spacing.x3)) {
                Text(room.title, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1)
                Text(
                    buildString {
                        append("${room.members.size} studying")
                        if (listening) append(" · Connecting…") else append(" · Live")
                        if (room.topic.isNotBlank()) append(" · ${room.topic}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    maxLines = 1,
                )
            }
        }

        if (messages.isEmpty() && !listening) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(Spacing.x4)
                    .clip(RoundedCornerShape(Radii.card))
                    .background(colors.surface)
                    .padding(Spacing.x4),
            ) {
                Text("Say hello and share your goal", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                Text(
                    "Introduce yourself, drop today's target, or share a note link. Keep it kind and on-topic.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = Spacing.x1),
                )
            }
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
                        if (!message.mine) {
                            Text(
                                message.authorName.ifBlank { "Learner" },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        Text(
                            message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (message.mine) colors.inverse else colors.ink,
                        )
                        Text(
                            roomClock(message.at),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.mine) colors.inverse.copy(alpha = 0.7f) else colors.muted,
                            modifier = Modifier.align(Alignment.End),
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
                    placeholder = "Message the room…",
                )
            }
            Box(
                Modifier
                    .padding(start = Spacing.x2)
                    .clip(RoundedCornerShape(Radii.button))
                    .background(if (draft.isBlank()) colors.divider else colors.ink)
                    .bounceClick(enabled = draft.isNotBlank()) { send() }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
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

private fun roomClock(at: Long): String =
    if (at <= 0) "" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))

private fun roomTimeAgo(at: Long): String {
    if (at <= 0) return ""
    val diff = System.currentTimeMillis() - at
    return when {
        diff < 60_000 -> "just now"
        diff < 3_600_000 -> "${diff / 60_000}m ago"
        diff < 86_400_000 -> "${diff / 3_600_000}h ago"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(at))
    }
}
