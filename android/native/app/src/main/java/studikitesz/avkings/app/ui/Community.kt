package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import studikitesz.avkings.app.model.PostItem
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.EmptyState
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.motion.ShimmerCard
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CommunityScreen(user: User?) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()

    var posts by remember { mutableStateOf<List<PostItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var draft by remember { mutableStateOf("") }
    var liked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showComposer by remember { mutableStateOf(false) }
    var pollQuestion by remember { mutableStateOf("") }
    var pollA by remember { mutableStateOf("") }
    var pollB by remember { mutableStateOf("") }
    var addPoll by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        // No orderBy: older posts do not all carry an `at` field, and a server
        // order would hide them. Sort on the client so the feed always loads.
        val registration: ListenerRegistration = FirebaseFirestore.getInstance()
            .collection("posts")
            .limit(80)
            .addSnapshotListener { snap, error ->
                if (snap != null) {
                    posts = snap.documents
                        .map { doc -> PostItem.from(doc.id, org.json.JSONObject(doc.data ?: emptyMap<String, Any>())) }
                        .filter { it.text.isNotBlank() || it.image.isNotBlank() || it.hasPoll }
                        .sortedByDescending { it.at }
                    loading = false
                } else if (error != null) {
                    loading = false
                }
            }
        onDispose { registration.remove() }
    }

    fun like(post: PostItem) {
        val uid = user?.uid ?: return
        val nowLiked = !liked.contains(post.id)
        liked = if (nowLiked) liked + post.id else liked - post.id
        scope.launch {
            runCatching {
                val ref = FirebaseFirestore.getInstance().collection("posts").document(post.id)
                if (nowLiked) {
                    ref.collection("likes").document(uid).set(mapOf("at" to System.currentTimeMillis())).await()
                } else {
                    ref.collection("likes").document(uid).delete().await()
                }
            }
        }
    }

    fun publish() {
        val text = draft.trim()
        val uid = user?.uid ?: return
        if (text.isEmpty() && pollQuestion.isBlank()) return
        val poll = if (addPoll && pollQuestion.isNotBlank() && pollA.isNotBlank() && pollB.isNotBlank()) {
            mapOf(
                "question" to pollQuestion.trim().take(140),
                "options" to listOf(
                    mapOf("id" to "o0", "text" to pollA.trim().take(80)),
                    mapOf("id" to "o1", "text" to pollB.trim().take(80)),
                ),
            )
        } else {
            null
        }
        draft = ""
        pollQuestion = ""
        pollA = ""
        pollB = ""
        addPoll = false
        showComposer = false
        val now = System.currentTimeMillis()
        scope.launch {
            runCatching {
                val doc: MutableMap<String, Any> = mapOf(
                    "text" to text.take(2000),
                    "by" to uid,
                    "uid" to uid,
                    "name" to user.name,
                    "at" to now,
                    "likes" to 0,
                    "comments" to 0,
                ).toMutableMap()
                if (poll != null) doc["poll"] = poll
                FirebaseFirestore.getInstance().collection("posts")
                    .document("${now}_${(1000..9999).random()}")
                    .set(doc)
                    .await()
            }.onFailure { container.banner.value = "Post did not publish." }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        Column(Modifier.padding(horizontal = Spacing.x4)) {
            Spacer(Modifier.height(Spacing.x3))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Community", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                    Text(
                        "Notes, wins, polls and questions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Radii.pill))
                        .background(colors.ink)
                        .bounceClick { showComposer = !showComposer }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text("Post", style = MaterialTheme.typography.labelMedium, color = colors.inverse)
                }
            }
            Spacer(Modifier.height(Spacing.x3))
        }

        if (showComposer) {
            Column(Modifier.padding(horizontal = Spacing.x4)) {
                StudioField(draft, { draft = it.take(2000) }, "Share something useful")
                Spacer(Modifier.height(Spacing.x2))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(
                        text = if (addPoll) "Poll on" else "Add poll",
                        selected = addPoll,
                        onClick = { addPoll = !addPoll },
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Radii.button))
                            .background(colors.ink)
                            .bounceClick { publish() }
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                    ) {
                        Text("Publish", style = MaterialTheme.typography.labelMedium, color = colors.inverse)
                    }
                    Text(
                        "Cancel",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                        modifier = Modifier
                            .bounceClick { showComposer = false }
                            .padding(16.dp),
                    )
                }
                if (addPoll) {
                    Spacer(Modifier.height(Spacing.x2))
                    StudioField(pollQuestion, { pollQuestion = it.take(140) }, "Poll question")
                    Spacer(Modifier.height(Spacing.x2))
                    StudioField(pollA, { pollA = it.take(80) }, "Option 1")
                    Spacer(Modifier.height(Spacing.x2))
                    StudioField(pollB, { pollB = it.take(80) }, "Option 2")
                }
                Spacer(Modifier.height(Spacing.x2))
            }
        }

        when {
            loading -> Column(Modifier.padding(Spacing.x4)) {
                ShimmerCard(height = 120.dp)
                Spacer(Modifier.height(Spacing.x2))
                ShimmerCard(height = 120.dp)
            }

            posts.isEmpty() -> EmptyState(
                title = "Nothing here yet",
                body = "Be the first to share a note with everyone.",
            )

            else -> LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.x4,
                    end = Spacing.x4,
                    bottom = Spacing.x8,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                items(posts, key = { it.id }) { post ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radii.card))
                            .background(colors.surface)
                            .padding(Spacing.x4),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(Radii.pill))
                                    .background(colors.divider)
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    post.authorName.take(1).ifBlank { "S" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.ink,
                                )
                            }
                            Column(Modifier.weight(1f).padding(start = Spacing.x2)) {
                                Text(
                                    post.authorName.ifBlank { "Learner" },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.ink,
                                )
                                Text(
                                    timeAgo(post.at),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted,
                                )
                            }
                        }
                        if (post.text.isNotBlank()) {
                            Text(
                                post.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                                modifier = Modifier.padding(top = Spacing.x2),
                            )
                        }
                        if (post.image.isNotBlank()) {
                            AsyncImage(
                                model = post.image,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .padding(top = Spacing.x2)
                                    .clip(RoundedCornerShape(Radii.button)),
                            )
                        }
                        if (post.hasPoll) {
                            PollBlock(post = post, uid = user?.uid.orEmpty())
                        }
                        Row(
                            Modifier.padding(top = Spacing.x2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (liked.contains(post.id)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = "Like",
                                tint = colors.ink,
                                modifier = Modifier
                                    .height(20.dp)
                                    .bounceClick(scaleTo = 0.85f) { like(post) },
                            )
                            Text(
                                " ${post.likes + if (liked.contains(post.id)) 1 else 0}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.muted,
                            )
                            Text(
                                "   ${post.comments} comments",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Poll attached to a feed post. Votes live in posts/{id}/votes/{uid}. */
@Composable
private fun PollBlock(post: PostItem, uid: String) {
    val context = LocalContext.current
    val colors = Studio.colors
    val scope = rememberCoroutineScope()
    var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var mine by remember { mutableStateOf("") }

    DisposableEffect(post.id) {
        val registration: ListenerRegistration = FirebaseFirestore.getInstance()
            .collection("posts").document(post.id)
            .collection("votes")
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val next = mutableMapOf<String, Int>()
                    var myVote = ""
                    snap.documents.forEach { doc ->
                        val option = doc.getString("option").orEmpty()
                        if (option.isBlank()) return@forEach
                        next[option] = (next[option] ?: 0) + 1
                        if (doc.id == uid) myVote = option
                    }
                    counts = next
                    mine = myVote
                }
            }
        onDispose { registration.remove() }
    }

    val total = counts.values.sum()

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = Spacing.x3)
            .clip(RoundedCornerShape(Radii.button))
            .border(1.dp, colors.divider, RoundedCornerShape(Radii.button))
            .padding(Spacing.x3),
    ) {
        Text(
            post.pollQuestion,
            style = MaterialTheme.typography.titleSmall,
            color = colors.ink,
        )
        Text(
            if (total == 0) "No votes yet" else "$total vote${if (total == 1) "" else "s"}",
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
        )
        Spacer(Modifier.height(Spacing.x2))
        post.pollOptions.forEach { option ->
            val selected = mine == option.id
            val count = counts[option.id] ?: 0
            val ratio = if (total == 0) 0f else count.toFloat() / total
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(Radii.button))
                    .background(colors.background)
                    .bounceClick {
                        if (uid.isBlank()) return@bounceClick
                        scope.launch {
                            runCatching {
                                FirebaseFirestore.getInstance()
                                    .collection("posts").document(post.id)
                                    .collection("votes").document(uid)
                                    .set(mapOf("option" to option.id, "at" to System.currentTimeMillis()))
                            }
                        }
                    },
            ) {
                // Result bar.
                Box(
                    Modifier
                        .fillMaxWidth(ratio)
                        .height(42.dp)
                        .background(if (selected) colors.ink else colors.divider),
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .padding(horizontal = Spacing.x3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        option.text,
                        style = MaterialTheme.typography.bodySmall,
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
