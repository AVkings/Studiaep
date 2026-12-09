package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import studikitesz.avkings.app.model.str
import studikitesz.avkings.app.studi
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class LiveLine(
    val id: String,
    val name: String,
    val text: String,
    val at: Long,
    val mine: Boolean,
    val admin: Boolean,
)

/**
 * Chat attached to one lesson. Every app and website user in the same lesson
 * sees the same room, so the class can talk while the video plays.
 */
@Composable
fun LiveChat(
    courseId: String,
    contentId: String,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val session = remember { container.sessions.read() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val room = "${courseId}_${contentId}"
    var lines by remember { mutableStateOf<List<LiveLine>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    val ink = if (overlay) Color.White else studikitesz.avkings.app.ui.theme.Studio.colors.ink
    val muted = if (overlay) Color.White.copy(alpha = 0.65f) else studikitesz.avkings.app.ui.theme.Studio.colors.muted
    val surface = if (overlay) Color.Black.copy(alpha = 0.45f) else studikitesz.avkings.app.ui.theme.Studio.colors.surface

    DisposableEffect(room) {
        val registration: ListenerRegistration = FirebaseFirestore.getInstance()
            .collection("lecture_chats").document(room)
            .collection("messages")
            .orderBy("at", Query.Direction.ASCENDING)
            .limit(60)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val cutoff = System.currentTimeMillis() - 12 * 60 * 60 * 1000L
                    lines = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val json = org.json.JSONObject(data)
                        val at = json.optLong("at", 0L)
                        if (at in 1..cutoff) return@mapNotNull null
                        LiveLine(
                            id = doc.id,
                            name = json.str("name", "Learner"),
                            text = json.str("text"),
                            at = at,
                            mine = json.str("uid") == session?.uid,
                            admin = json.str("authorRole") == "admin",
                        )
                    }
                }
            }
        onDispose { registration.remove() }
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) runCatching { listState.animateScrollToItem(lines.lastIndex) }
    }

    fun send() {
        val text = draft.trim()
        val uid = session?.uid ?: return
        if (text.isEmpty()) return
        draft = ""
        scope.launch {
            runCatching {
                FirebaseFirestore.getInstance()
                    .collection("lecture_chats").document(room)
                    .collection("messages")
                    .document("${System.currentTimeMillis()}_${(1000..9999).random()}")
                    .set(
                        mapOf(
                            "uid" to uid,
                            "name" to session.displayName.ifBlank { "Learner" }.take(40),
                            "authorRole" to "user",
                            "text" to text.take(300),
                            "at" to System.currentTimeMillis(),
                            "deleteAt" to System.currentTimeMillis() + 12 * 60 * 60 * 1000L,
                        )
                    )
            }.onFailure { container.banner.value = "Chat message did not send." }
        }
    }

    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (overlay) Color.White else ink))
            Spacer(Modifier.width(6.dp))
            Text(
                "Live class chat",
                style = MaterialTheme.typography.labelMedium,
                color = ink,
            )
            Spacer(Modifier.weight(1f))
            Text("${lines.size}", style = MaterialTheme.typography.labelSmall, color = muted)
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).height(if (overlay) 150.dp else 180.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (lines.isEmpty()) {
                item {
                    Text(
                        "No messages yet. Ask your doubt first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
            }
            items(lines, key = { it.id }) { line ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        if (line.admin) "ADMIN" else line.name,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (line.mine) ink else if (line.admin) ink else muted,
                        modifier = Modifier.width(64.dp),
                    )
                    Text(
                        line.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        clock(line.at),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (overlay) Color.White.copy(alpha = 0.16f) else studikitesz.avkings.app.ui.theme.Studio.colors.divider)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (draft.isEmpty()) {
                    Text("Message the class", style = MaterialTheme.typography.bodySmall, color = muted)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it.take(300) },
                    singleLine = true,
                    textStyle = TextStyle(color = ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(ink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (overlay) Color.White else ink)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    "Send",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (overlay) Color.Black else studikitesz.avkings.app.ui.theme.Studio.colors.inverse,
                    modifier = Modifier.clickable { send() },
                )
            }
        }
    }
}

private fun clock(at: Long): String =
    if (at <= 0) "" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))
