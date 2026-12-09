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
import studikitesz.avkings.app.model.str
import studikitesz.avkings.app.ui.components.EmptyState
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.motion.ShimmerCard
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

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

    DisposableEffect(Unit) {
        val registration: ListenerRegistration = FirebaseFirestore.getInstance()
            .collection("posts")
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    posts = snap.documents.map { doc ->
                        PostItem.from(doc.id, org.json.JSONObject(doc.data ?: emptyMap<String, Any>()))
                    }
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
        if (text.isEmpty()) return
        draft = ""
        showComposer = false
        val now = System.currentTimeMillis()
        scope.launch {
            runCatching {
                FirebaseFirestore.getInstance().collection("posts").document("${now}_${(1000..9999).random()}")
                    .set(
                        mapOf(
                            "text" to text.take(2000),
                            "by" to uid,
                            "uid" to uid,
                            "name" to user.name,
                            "at" to now,
                            "likes" to 0,
                            "comments" to 0,
                        )
                    ).await()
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
                Column {
                    Text("Community", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                    Text(
                        "Notes, wins and questions from everyone.",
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
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.x2)) {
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
                            Text(
                                post.authorName.ifBlank { "Learner" },
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.ink,
                                modifier = Modifier.padding(start = Spacing.x2),
                            )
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
