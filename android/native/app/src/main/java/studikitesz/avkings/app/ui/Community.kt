package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Send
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

private data class Post(
    val id: String = "",
    val uid: String = "",
    val authorName: String = "",
    val authorRole: String = "",
    val title: String = "",
    val body: String = "",
    val at: Long = 0L,
    val likeCount: Int = 0,
    val commentCount: Int = 0,
    val tag: String = "",
) {
    val isAdmin: Boolean get() = authorRole == "admin"
}

private data class Comment(
    val id: String = "",
    val name: String = "",
    val text: String = "",
    val at: Long = 0L,
)

private fun postOf(id: String, data: Map<String, Any?>): Post = Post(
    id = id,
    uid = (data["uid"] as? String).orEmpty(),
    authorName = (data["authorName"] as? String).orEmpty(),
    authorRole = (data["authorRole"] as? String).orEmpty(),
    title = (data["title"] as? String).orEmpty(),
    body = (data["body"] as? String).orEmpty(),
    at = (data["at"] as? Number)?.toLong() ?: 0L,
    likeCount = (data["likeCount"] as? Number)?.toInt() ?: 0,
    commentCount = (data["commentCount"] as? Number)?.toInt() ?: 0,
    tag = (data["tag"] as? String).orEmpty(),
)

@Composable
fun CommunityFeed(user: User?, modifier: Modifier = Modifier) {
    val c = Mono.colors
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("Doubt") }
    var sending by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(tick) {
        loading = posts.isEmpty()
        runCatching {
            db.collection("posts").orderBy("at", Query.Direction.DESCENDING).limit(60).get().await()
                .documents.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    postOf(doc.id, data)
                }
        }.onSuccess {
            posts = it
            error = null
        }.onFailure {
            error = it.message ?: "Could not load the community."
        }
        loading = false
    }

    fun publish() {
        val me = user ?: return
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        sending = true
        error = null
        val now = System.currentTimeMillis()
        val id = "${now}_${(1000..9999).random()}"
        val name = if (me.isAdmin) "Admin" else me.name.ifBlank { "Learner" }
        val doc = mapOf(
            "uid" to me.uid,
            "authorName" to name,
            "authorRole" to if (me.isAdmin) "admin" else "user",
            "title" to title.trim().take(120),
            "body" to text.take(5000),
            "tag" to tag,
            "at" to now,
            "likeCount" to 0,
            "commentCount" to 0,
        )
        scope.launch {
            runCatching { db.collection("posts").document(id).set(doc).await() }
                .onSuccess {
                    draft = ""
                    title = ""
                    tick++
                }
                .onFailure { error = "Post did not send. Check your connection." }
            sending = false
        }
    }

    Column(modifier.fillMaxWidth()) {
        // Composer
        MonoCard(padding = PaddingValues(Space.x3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                listOf("Doubt", "Issue", "Thread").forEach { option ->
                    val active = tag == option
                    val shape = RoundedCornerShape(R.pill)
                    Text(
                        option,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) c.onInk else c.muted,
                        modifier = Modifier
                            .clip(shape)
                            .background(if (active) c.ink else c.alt)
                            .border(1.dp, if (active) c.ink else c.line, shape)
                            .pressScale { tag = option }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(Space.x2))
            MonoField(
                value = title,
                onValueChange = { title = it.take(120) },
                placeholder = "Headline (optional)",
            )
            Spacer(Modifier.height(Space.x2))
            MonoField(
                value = draft,
                onValueChange = { draft = it.take(5000) },
                placeholder = "Ask a doubt, report an issue, start a thread...",
                singleLine = false,
                minLines = 2,
            )
            Spacer(Modifier.height(Space.x2))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${draft.length} / 5000",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    modifier = Modifier.weight(1f),
                )
                val canSend = draft.isNotBlank() && !sending
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(R.pill))
                        .background(if (canSend) c.ink else c.alt)
                        .pressScale(enabled = canSend) { publish() }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Send,
                        contentDescription = null,
                        tint = if (canSend) c.onInk else c.muted,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (sending) "Posting..." else "Post",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (canSend) c.onInk else c.muted,
                    )
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(Space.x2))
            ErrorNote(error.orEmpty())
        }
        Spacer(Modifier.height(Space.x2))
        when {
            loading -> LoadingBox("Loading community...")
            posts.isEmpty() -> EmptyState("No posts yet", "Be the first to start a thread or ask a doubt.")
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(Space.x3),
            ) {
                itemsIndexed(posts, key = { _, p -> p.id }) { index, post ->
                    Appear(delayMs = (index * 40).coerceAtMost(280)) {
                        PostCard(post = post, user = user, onDeleted = { tick++ })
                    }
                }
            }
        }
    }
}

@Composable
private fun PostCard(post: Post, user: User?, onDeleted: () -> Unit) {
    val c = Mono.colors
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    val myUid = user?.uid.orEmpty()

    var likeCount by remember(post.id) { mutableStateOf(post.likeCount) }
    var liked by remember(post.id) { mutableStateOf(false) }
    var showComments by remember(post.id) { mutableStateOf(false) }
    var comments by remember(post.id) { mutableStateOf<List<Comment>>(emptyList()) }
    var commentDraft by remember(post.id) { mutableStateOf("") }
    var commentCount by remember(post.id) { mutableStateOf(post.commentCount) }
    var busy by remember(post.id) { mutableStateOf(false) }
    var error by remember(post.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(post.id, myUid) {
        if (myUid.isNotBlank()) {
            runCatching { db.collection("posts").document(post.id).collection("likes").document(myUid).get().await().exists() }
                .onSuccess { liked = it }
        }
    }

    DisposableEffect(post.id, showComments) {
        if (!showComments) return@DisposableEffect onDispose {}
        val reg: ListenerRegistration = db.collection("posts").document(post.id)
            .collection("comments").orderBy("at", Query.Direction.ASCENDING).limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    comments = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        Comment(
                            id = doc.id,
                            name = (data["name"] as? String).orEmpty().ifBlank { "Learner" },
                            text = (data["text"] as? String).orEmpty(),
                            at = (data["at"] as? Number)?.toLong() ?: 0L,
                        )
                    }
                    commentCount = comments.size
                }
            }
        onDispose { reg.remove() }
    }

    fun toggleLike() {
        if (myUid.isBlank() || busy) return
        busy = true
        scope.launch {
            runCatching {
                val likeRef = db.collection("posts").document(post.id).collection("likes").document(myUid)
                if (liked) {
                    likeRef.delete().await()
                    liked = false
                    likeCount = (likeCount - 1).coerceAtLeast(0)
                } else {
                    likeRef.set(mapOf("at" to System.currentTimeMillis())).await()
                    liked = true
                    likeCount += 1
                }
                db.collection("posts").document(post.id).set(mapOf("likeCount" to likeCount), SetOptions.merge()).await()
            }.onFailure { error = "Could not update like." }
            busy = false
        }
    }

    fun sendComment() {
        val me = user ?: return
        val text = commentDraft.trim()
        if (text.isEmpty() || busy) return
        busy = true
        val cid = "${System.currentTimeMillis()}_${(1000..9999).random()}"
        val doc = mapOf(
            "uid" to me.uid,
            "name" to (if (me.isAdmin) "Admin" else me.name.ifBlank { "Learner" }),
            "authorRole" to if (me.isAdmin) "admin" else "user",
            "text" to text.take(500),
            "at" to System.currentTimeMillis(),
        )
        scope.launch {
            runCatching {
                db.collection("posts").document(post.id).collection("comments").document(cid).set(doc).await()
                commentCount += 1
                db.collection("posts").document(post.id).set(mapOf("commentCount" to commentCount), SetOptions.merge()).await()
                commentDraft = ""
            }.onFailure { error = "Comment did not send." }
            busy = false
        }
    }

    fun deletePost() {
        if (myUid.isBlank() || post.uid != myUid) return
        scope.launch {
            runCatching {
                db.collection("posts").document(post.id).collection("comments").get().await()
                    .documents.forEach { it.reference.delete().await() }
                db.collection("posts").document(post.id).delete().await()
            }.onSuccess { onDeleted() }.onFailure { error = "Could not delete the post." }
        }
    }

    MonoCard(padding = PaddingValues(Space.x3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoAvatar(name = if (post.isAdmin) "Admin" else post.authorName.ifBlank { "Learner" }, size = 34.dp)
            Spacer(Modifier.width(Space.x2))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (post.isAdmin) "Admin" else post.authorName.ifBlank { "Learner" },
                        style = MaterialTheme.typography.titleSmall,
                        color = c.ink,
                    )
                    if (post.tag.isNotBlank()) {
                        Spacer(Modifier.width(Space.x2))
                        MonoTag(post.tag, filled = post.tag == "Issue", danger = post.tag == "Issue")
                    }
                }
                Text(timeAgo(post.at), style = MaterialTheme.typography.labelSmall, color = c.muted)
            }
            if (post.uid == myUid && myUid.isNotBlank()) {
                Text(
                    "Delete",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(R.pill))
                        .pressScale { deletePost() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        if (post.title.isNotBlank()) {
            Spacer(Modifier.height(Space.x2))
            Text(post.title, style = MaterialTheme.typography.titleMedium, color = c.ink)
        }
        if (post.body.isNotBlank()) {
            Spacer(Modifier.height(Space.x1))
            Text(post.body, style = MaterialTheme.typography.bodyMedium, color = c.ink)
        }
        Spacer(Modifier.height(Space.x2))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(R.pill))
                    .pressScale { toggleLike() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.FavoriteBorder,
                    contentDescription = "Like",
                    tint = if (liked) c.badge else c.muted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text("$likeCount", style = MaterialTheme.typography.labelMedium, color = if (liked) c.ink else c.muted)
            }
            Text(
                if (showComments) "Hide comments" else "Comments ($commentCount)",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(R.pill))
                    .pressScale { showComments = !showComments }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
        if (error != null) {
            Spacer(Modifier.height(Space.x2))
            ErrorNote(error.orEmpty())
        }
        if (showComments) {
            Spacer(Modifier.height(Space.x2))
            Hairline()
            Spacer(Modifier.height(Space.x2))
            if (comments.isEmpty()) {
                Text("No comments yet. Write the first one.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            } else {
                comments.forEach { comment ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                comment.name,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(timeAgo(comment.at), style = MaterialTheme.typography.labelSmall, color = c.muted)
                        }
                        Text(comment.text, style = MaterialTheme.typography.bodySmall, color = c.ink)
                    }
                }
            }
            Spacer(Modifier.height(Space.x2))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it.take(500) },
                    placeholder = "Write a comment",
                    modifier = Modifier.weight(1f),
                    trailing = {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(R.pill))
                                .background(if (commentDraft.isBlank()) c.alt else c.ink)
                                .pressScale(enabled = commentDraft.isNotBlank() && !busy) { sendComment() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Send,
                                contentDescription = "Send comment",
                                tint = if (commentDraft.isBlank()) c.muted else c.onInk,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}
