@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.studikitez.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studikitez.app.Graph
import com.studikitez.app.data.CommunityPost
import com.studikitez.app.data.ThreadSummary
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.Avatar
import com.studikitez.app.ui.components.EmptyState
import com.studikitez.app.ui.components.GlassCard
import com.studikitez.app.ui.components.Pill
import com.studikitez.app.ui.components.enterFade
import com.studikitez.app.ui.components.relativeTime
import com.studikitez.app.ui.theme.EffectText
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityScreen(vm: MainViewModel, onOpenChat: (ThreadSummary) -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val uid = ui.session.uid
  val posts by remember(uid) {
    if (uid.isBlank()) kotlinx.coroutines.flow.flowOf(emptyList()) else Graph.repo.observePosts(uid)
  }.collectAsStateWithLifecycle(initialValue = emptyList())

  var composing by remember { mutableStateOf(false) }
  var title by remember { mutableStateOf("") }
  var body by remember { mutableStateOf("") }
  var posting by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  AuroraBackground {
    LazyColumn(
      Modifier.fillMaxSize(),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Row(Modifier.enterFade(0), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text("Community", style = MaterialTheme.typography.displayLarge, fontSize = 38.sp)
            Text(
              "Notes, wins and questions from learners like you.",
              color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp,
            )
          }
          Box(
            Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
              .combinedClickable(onClick = { composing = true }),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "New post", tint = MaterialTheme.colorScheme.onPrimary)
          }
        }
      }

      item {
        GlassCard(
          Modifier.fillMaxWidth().enterFade(60),
          padding = 14.dp,
          onClick = {
            val lounge = ThreadSummary("community", "Community lounge", "Join the conversation", System.currentTimeMillis(), "community")
            onOpenChat(lounge)
          },
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              Modifier.size(42.dp).clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
              Text("Community lounge", style = MaterialTheme.typography.titleMedium, fontSize = 14.sp)
              Text("Live group chat with everyone", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            Pill("Open", filled = true)
          }
        }
      }

      if (posts.isEmpty()) {
        item {
          EmptyState("🌱", "Be the first to post", "Share a win, ask a doubt or drop your notes. Kindness is a rule.")
        }
      } else {
        itemsIndexed(posts) { index, post ->
          PostCard(
            post = post,
            design = ui.design,
            modifier = Modifier.enterFade(index * 40),
            onOpenAuthor = {
              if (post.uid.isNotBlank() && post.uid != uid) {
                val id = Graph.repo.dmId(uid, post.uid)
                onOpenChat(ThreadSummary(id, post.authorName, post.body.take(60), post.at, "dm", post.uid))
              }
            },
            onReact = {
              scope.launch {
                runCatching { Graph.repo.togglePostReaction(post.id, uid, !post.mine) }
                  .onFailure { vm.toast("Reaction failed. Try again.") }
              }
            },
          )
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (composing) {
    ModalBottomSheet(
      onDismissRequest = { composing = false },
      sheetState = sheet,
      containerColor = MaterialTheme.colorScheme.surface,
    ) {
      Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("New post", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
          value = title, onValueChange = { title = it.take(90) },
          label = { Text("Title (optional)") }, singleLine = true,
          modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
          value = body, onValueChange = { body = it.take(3000) },
          placeholder = { Text("What's on your mind?") }, minLines = 4,
          modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(14.dp))
        Button(
          onClick = {
            if (posting) return@Button
            posting = true
            scope.launch {
              val profile = ui.profile
              runCatching {
                Graph.repo.createPost(
                  session = ui.session,
                  name = profile?.displayName ?: ui.session.name,
                  title = title,
                  body = body,
                  effect = if (profile?.hasPremium == true) profile.profileEffect else "none",
                  color = profile?.nameColor.orEmpty(),
                  premium = profile?.hasPremium == true,
                )
              }.onSuccess {
                composing = false
                title = ""
                body = ""
                vm.toast("Posted to the community")
              }.onFailure {
                vm.toast(it.message ?: "Could not post")
              }
              posting = false
            }
          },
          enabled = !posting && body.trim().length >= 2,
          modifier = Modifier.fillMaxWidth().height(52.dp),
          shape = RoundedCornerShape(16.dp),
        ) {
          if (posting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
          else Text(if (ui.profile?.hasPremium == true) "Share with your style" else "Share", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = { composing = false }, modifier = Modifier.fillMaxWidth()) {
          Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(18.dp))
      }
    }
  }
}

@Composable
private fun PostCard(
  post: CommunityPost,
  design: com.studikitez.app.data.DesignCatalog?,
  modifier: Modifier = Modifier,
  onOpenAuthor: () -> Unit,
  onReact: () -> Unit,
) {
  var showReact by remember { mutableStateOf(false) }
  val heartScale by animateFloatAsState(
    targetValue = if (post.mine) 1.25f else 1f,
    animationSpec = spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium),
    label = "heart-${post.id}",
  )
  GlassCard(modifier.fillMaxWidth()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.combinedClickable(onClick = onOpenAuthor)) {
        Avatar(name = post.authorName, size = 40.dp)
      }
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          EffectText(
            text = post.authorName.ifBlank { "Learner" },
            effectId = if (post.premium) post.profileEffect else "none",
            design = design,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
          )
          if (post.authorRole.lowercase() in listOf("admin", "owner")) {
            Spacer(Modifier.width(6.dp))
            Pill("Studio", filled = true)
          } else if (post.premium) {
            Spacer(Modifier.width(6.dp))
            Pill("Premium")
          }
        }
        Text(relativeTime(post.at), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
      }
      if (post.body.isNotBlank()) {
        Box(
          Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onReact, onLongClick = { showReact = true }),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            if (post.mine) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = "React",
            tint = if (post.mine) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp).graphicsLayer { scaleX = heartScale; scaleY = heartScale },
          )
        }
      }
    }
    if (post.title.isNotBlank()) {
      Text(post.title, style = MaterialTheme.typography.titleLarge, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
    }
    Text(
      post.body,
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier.padding(top = 8.dp),
    )
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(
        "${post.reactionCount} ${if (post.reactionCount == 1) "heart" else "hearts"}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
      )
      Spacer(Modifier.weight(1f))
      Icon(Icons.Rounded.ChatBubble, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
      Spacer(Modifier.width(5.dp))
      Text("Reply in Messages", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    }
    AnimatedVisibility(
      visible = showReact,
      enter = fadeIn() + scaleIn(spring(dampingRatio = 0.5f)),
      exit = scaleOut(),
    ) {
      Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("❤️", "🔥", "👏", "🙏").forEach { emoji ->
          Box(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface)
              .combinedClickable(onClick = { showReact = false; onReact() })
              .padding(horizontal = 10.dp, vertical = 6.dp)
          ) { Text(emoji, fontSize = 15.sp) }
        }
      }
    }
  }
}
