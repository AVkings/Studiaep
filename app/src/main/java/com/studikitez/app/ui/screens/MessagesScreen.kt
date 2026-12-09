@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.studikitez.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studikitez.app.Graph
import com.studikitez.app.data.CallInvite
import com.studikitez.app.data.ChatMessage
import com.studikitez.app.data.DesignCatalog
import com.studikitez.app.data.FirestoreRepo
import com.studikitez.app.data.ThreadSummary
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.Avatar
import com.studikitez.app.ui.components.EmptyState
import com.studikitez.app.ui.components.GlassCard
import com.studikitez.app.ui.components.Pill
import com.studikitez.app.ui.components.enterFade
import com.studikitez.app.ui.components.relativeTime
import com.studikitez.app.ui.theme.EffectText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagesScreen(
  vm: MainViewModel,
  onOpenChat: (ThreadSummary) -> Unit,
  onStartCall: (CallInvite) -> Unit,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val uid = ui.session.uid
  val threads by remember(uid) {
    if (uid.isBlank()) flowOf(emptyList<ThreadSummary>()) else Graph.repo.observeThreads(uid)
  }.collectAsStateWithLifecycle(initialValue = emptyList())

  var query by rememberSaveable { mutableStateOf("") }
  var newChat by remember { mutableStateOf(false) }
  var groupCall by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()

  val visible = remember(threads, query) {
    val q = query.trim().lowercase()
    if (q.isBlank()) threads else threads.filter { it.title.lowercase().contains(q) || it.lastText.lowercase().contains(q) }
  }

  AuroraBackground {
    LazyColumn(
      Modifier.fillMaxSize(),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        Row(Modifier.enterFade(0), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text("Messages", style = MaterialTheme.typography.displayLarge, fontSize = 38.sp)
            Text(
              "Chats, study groups and calls.",
              color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp,
            )
          }
          IconButton(
            onClick = { groupCall = true },
            modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
          ) {
            Icon(Icons.Rounded.Groups, contentDescription = "Group call", tint = MaterialTheme.colorScheme.primary)
          }
          Spacer(Modifier.width(8.dp))
          IconButton(
            onClick = { newChat = true },
            modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "New chat", tint = MaterialTheme.colorScheme.onPrimary)
          }
        }
      }

      item {
        OutlinedTextField(
          value = query, onValueChange = { query = it.take(40) },
          placeholder = { Text("Search people and chats") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
          singleLine = true, modifier = Modifier.enterFade(60).fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        )
      }

      if (uid.isNotBlank()) {
        item {
          val support = threads.firstOrNull { it.kind == "support" }
            ?: ThreadSummary("support__$uid", "Studio support", "Appeals and help", 0, "support")
          ThreadRow(
            title = "Studio support",
            text = support.lastText.ifBlank { "Report a problem or appeal a decision" },
            at = support.lastAt,
            badge = "Support",
            onClick = { onOpenChat(support) },
            icon = Icons.Rounded.SupportAgent,
          )
        }
      }

      if (visible.isEmpty()) {
        item {
          EmptyState("💬", "No conversations yet", "Start a chat from here or tap a learner in Community.")
        }
      } else {
        itemsIndexed(visible) { index, thread ->
          ThreadRow(
            title = thread.title,
            text = thread.lastText.ifBlank { if (thread.kind == "community") "Say hello to everyone" else "Start the conversation" },
            at = thread.lastAt,
            badge = when (thread.kind) {
              "community" -> "Lounge"
              "support" -> "Support"
              else -> ""
            },
            onClick = { onOpenChat(thread) },
            icon = if (thread.kind == "community") Icons.Rounded.Forum else null,
            modifier = Modifier.animateItem().enterFade(index * 35),
          )
        }
      }
      item { Spacer(Modifier.height(20.dp)) }
    }
  }

  if (newChat) {
    ModalBottomSheet(
      onDismissRequest = { newChat = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = MaterialTheme.colorScheme.surface,
    ) {
      PeoplePicker(
        selfUid = uid,
        title = "New chat",
        actionLabel = "Open chat",
        onDismiss = { newChat = false },
        onConfirm = { people ->
          if (people.isEmpty()) return@PeoplePicker
          val person = people.first()
          scope.launch {
            runCatching { Graph.repo.ensureDm(uid, person.uid) }
            newChat = false
            onOpenChat(ThreadSummary(Graph.repo.dmId(uid, person.uid), person.name, "", System.currentTimeMillis(), "dm", person.uid))
          }
        },
      )
    }
  }

  if (groupCall) {
    ModalBottomSheet(
      onDismissRequest = { groupCall = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = MaterialTheme.colorScheme.surface,
    ) {
      var video by remember { mutableStateOf(true) }
      PeoplePicker(
        selfUid = uid,
        title = "Group call",
        subtitle = "Pick up to 3 people. Everyone joins a secure mesh call.",
        actionLabel = if (video) "Start video call" else "Start voice call",
        max = 3,
        onDismiss = { groupCall = false },
        onConfirm = { people ->
          if (people.isEmpty()) return@PeoplePicker
          scope.launch {
            val me = ui.session
            val name = ui.profile?.displayName ?: me.name
            val id = runCatching {
              Graph.repo.createCall(me.uid, name, video, people.map { it.uid to it.name })
            }.getOrElse {
              vm.toast("Could not start the call. Check your connection and try again")
              return@launch
            }
            groupCall = false
            onStartCall(CallInvite(id, me.uid, name, video, false, listOf(me.uid) + people.map { it.uid }))
          }
        },
      )
      Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Video", filled = video, onClick = { video = true })
        Pill("Voice only", filled = !video, onClick = { video = false })
      }
      Spacer(Modifier.height(20.dp))
    }
  }
}

@Composable
private fun ThreadRow(
  title: String,
  text: String,
  at: Long,
  badge: String,
  onClick: () -> Unit,
  icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
  modifier: Modifier = Modifier,
) {
  GlassCard(modifier.fillMaxWidth(), padding = 12.dp, onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (icon != null) {
        Box(
          Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
      } else {
        Avatar(name = title, size = 44.dp)
      }
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
          if (badge.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Pill(badge)
          }
        }
        Text(
          text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.5.sp,
          maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
      }
      if (at > 0) Text(relativeTime(at), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeoplePicker(
  selfUid: String,
  title: String,
  actionLabel: String,
  onDismiss: () -> Unit,
  onConfirm: (List<FirestoreRepo.Person>) -> Unit,
  subtitle: String = "",
  max: Int = 1,
) {
  var query by remember { mutableStateOf("") }
  var people by remember { mutableStateOf<List<FirestoreRepo.Person>>(emptyList()) }
  var loading by remember { mutableStateOf(true) }
  val selected = remember { mutableStateListOf<FirestoreRepo.Person>() }

  LaunchedEffect(query) {
    loading = true
    delay(if (query.isBlank()) 0 else 260)
    people = runCatching { Graph.repo.searchPeople(query, selfUid) }.getOrDefault(emptyList())
    loading = false
  }

  Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        if (subtitle.isNotBlank()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
      }
      IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
    }
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
      value = query, onValueChange = { query = it.take(40) },
      placeholder = { Text("Search by name or number") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
    )
    Spacer(Modifier.height(10.dp))
    if (loading) {
      Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
    } else if (people.isEmpty()) {
      EmptyState("🙂", "No learners found", "Try a different name.")
    } else {
      LazyColumn(Modifier.fillMaxWidth().height(300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(people) { index, person ->
          val on = selected.any { it.uid == person.uid }
          GlassCard(
            Modifier.fillMaxWidth().enterFade(index * 30), padding = 12.dp,
            onClick = {
              if (on) selected.removeAll { it.uid == person.uid }
              else if (selected.size < max) selected.add(person)
            },
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Avatar(name = person.name, size = 36.dp)
              Spacer(Modifier.width(10.dp))
              Column(Modifier.weight(1f)) {
                Text(person.name, style = MaterialTheme.typography.titleMedium, fontSize = 13.5.sp)
                if (person.subtitle.isNotBlank()) {
                  Text(person.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1)
                }
              }
              val checkScale by animateFloatAsState(
                if (on) 1f else 0.5f,
                spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                label = "pick-check",
              )
              Box(
                Modifier.size(24.dp).clip(CircleShape).background(
                  if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                ).graphicsLayer { scaleX = checkScale; scaleY = checkScale },
                contentAlignment = Alignment.Center,
              ) {
                if (on) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
              }
            }
          }
        }
      }
    }
    Spacer(Modifier.height(12.dp))
    Button(
      onClick = { onConfirm(selected.toList()) },
      enabled = selected.isNotEmpty(),
      modifier = Modifier.fillMaxWidth().height(52.dp),
      shape = RoundedCornerShape(16.dp),
    ) { Text("$actionLabel (${selected.size})", fontWeight = FontWeight.Bold) }
    Spacer(Modifier.height(20.dp))
  }
}

@Composable
fun ChatScreen(
  vm: MainViewModel,
  threadId: String,
  title: String,
  otherUid: String,
  kind: String,
  onBack: () -> Unit,
  onStartCall: (CallInvite) -> Unit,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val uid = ui.session.uid
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()
  var draft by rememberSaveable { mutableStateOf("") }
  var reactingTo by remember { mutableStateOf<String?>(null) }
  var startingCall by remember { mutableStateOf(false) }

  val messages by remember(threadId, uid) {
    if (uid.isBlank()) flowOf(emptyList<ChatMessage>()) else Graph.repo.observeMessages(threadId, uid)
  }.collectAsStateWithLifecycle(initialValue = emptyList())
  val typing by remember(threadId, uid) {
    if (uid.isBlank()) flowOf("") else Graph.repo.observeTyping(threadId, uid)
  }.collectAsStateWithLifecycle(initialValue = "")

  LaunchedEffect(threadId, uid) {
    if (uid.isNotBlank()) {
      runCatching { Graph.repo.markRead(threadId, uid) }
      if (kind == "dm" && otherUid.isNotBlank()) runCatching { Graph.repo.ensureDm(uid, otherUid) }
    }
  }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) runCatching { listState.animateScrollToItem(messages.lastIndex) }
  }

  LaunchedEffect(draft) {
    if (uid.isBlank()) return@LaunchedEffect
    if (draft.isNotBlank()) {
      Graph.repo.typing(threadId, uid, ui.profile?.displayName ?: ui.session.name, true)
      delay(1500)
      Graph.repo.typing(threadId, uid, ui.session.name, false)
    }
  }

  fun send() {
    val text = draft.trim()
    if (text.isBlank() || uid.isBlank()) return
    draft = ""
    scope.launch {
      runCatching {
        Graph.repo.sendMessage(
          threadId = threadId,
          session = ui.session,
          displayName = ui.profile?.displayName ?: ui.session.name,
          text = text,
          otherUid = otherUid,
          kind = kind,
        )
      }.onFailure { vm.toast(it.message ?: "Message not sent") }
      Graph.repo.typing(threadId, uid, ui.session.name, false)
    }
  }

  fun call(video: Boolean) {
    if (uid.isBlank() || otherUid.isBlank() || startingCall) return
    startingCall = true
    scope.launch {
      val name = ui.profile?.displayName ?: ui.session.name
      val id = runCatching { Graph.repo.createCall(uid, name, video, listOf(otherUid to title)) }.getOrNull()
      startingCall = false
      if (id == null) {
        vm.toast("Could not start the call. Check your connection and try again")
      } else {
        onStartCall(CallInvite(id, uid, name, video, false, listOf(uid, otherUid)))
      }
    }
  }

  // NOTE: no imePadding on the root — the window does not resize (edge-to-edge),
  // and only the input bar insets itself above keyboard/nav bar. Padding the
  // whole screen double-lifted the composer far above the keyboard.
  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Row(
      Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
      Avatar(name = title, size = 38.dp)
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          when {
            typing.isNotBlank() -> "$typing is typing…"
            kind == "community" -> "Everyone can see this"
            kind == "support" -> "The studio team replies here"
            else -> "Direct message"
          },
          color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp,
        )
      }
      if (otherUid.isNotBlank()) {
        IconButton(onClick = { call(false) }, enabled = !startingCall) {
          Icon(Icons.Rounded.Call, contentDescription = "Voice call", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = { call(true) }, enabled = !startingCall) {
          Icon(Icons.Rounded.Videocam, contentDescription = "Video call", tint = MaterialTheme.colorScheme.primary)
        }
      }
    }

    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (messages.isEmpty()) {
        item { EmptyState("👋", "Say hello", "This is the start of your conversation.") }
      }
      itemsIndexed(messages) { index, message ->
        MessageBubble(
          message = message,
          mine = message.from == uid,
          showName = kind == "community" || message.role.lowercase() in listOf("admin", "owner"),
          design = ui.design,
          reacting = reactingTo == message.id,
          onLongPress = { reactingTo = if (reactingTo == message.id) null else message.id },
          onReact = { emoji ->
            reactingTo = null
            scope.launch {
              runCatching {
                Graph.repo.setMessageReaction(threadId, message.id, uid, if (message.mine == emoji) null else emoji)
              }
            }
          },
          modifier = Modifier.animateItem().enterFade(minOf(index, 6) * 35),
        )
      }
    }

    AnimatedVisibility(visible = typing.isNotBlank(), enter = fadeIn()) {
      TypingDots(name = typing)
    }

    val sendScale by animateFloatAsState(
      if (draft.trim().isNotBlank()) 1f else 0.85f,
      spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
      label = "send-scale",
    )
    Row(
      Modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
        .padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 12.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      OutlinedTextField(
        value = draft,
        onValueChange = { draft = it.take(2000) },
        placeholder = { Text("Message") },
        modifier = Modifier.weight(1f),
        shape = RoundedCornerShape(22.dp),
        maxLines = 5,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
      )
      Spacer(Modifier.width(8.dp))
      IconButton(
        onClick = { send() },
        enabled = draft.trim().isNotBlank(),
        modifier = Modifier.size(48.dp).clip(CircleShape)
          .background(if (draft.trim().isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
          .graphicsLayer { scaleX = sendScale; scaleY = sendScale },
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.Send, contentDescription = "Send",
          tint = if (draft.trim().isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun TypingDots(name: String) {
  val t = rememberInfiniteTransition(label = "typing")
  Row(
    Modifier.padding(start = 16.dp, bottom = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    repeat(3) { i ->
      val phase by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(900, easing = LinearEasing, delayMillis = i * 160)),
        label = "dot-$i",
      )
      Box(
        Modifier.size(7.dp).clip(CircleShape)
          .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f + phase * 0.6f))
          .graphicsLayer { translationY = -phase * 5f }
      )
    }
    Spacer(Modifier.width(4.dp))
    Text("$name is typing", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp)
  }
}

@Composable
private fun MessageBubble(
  message: ChatMessage,
  mine: Boolean,
  showName: Boolean,
  design: DesignCatalog?,
  reacting: Boolean,
  onLongPress: () -> Unit,
  onReact: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier.fillMaxWidth(),
    horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
  ) {
    if (showName) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, bottom = 3.dp)) {
        EffectText(
          text = message.name.ifBlank { "Learner" },
          effectId = if (message.role.lowercase() in listOf("admin", "owner")) "gold" else "none",
          design = design,
          style = MaterialTheme.typography.labelSmall,
        )
        if (message.role.lowercase() in listOf("admin", "owner")) {
          Spacer(Modifier.width(5.dp))
          Pill("Studio")
        }
      }
    }
    Box(
      Modifier.fillMaxWidth(0.82f).clip(
        RoundedCornerShape(
          topStart = 20.dp, topEnd = 20.dp,
          bottomStart = if (mine) 20.dp else 6.dp,
          bottomEnd = if (mine) 6.dp else 20.dp,
        )
      ).background(
        if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
      ).combinedClickable(onClick = {}, onLongClick = onLongPress).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
      Column {
        Text(
          message.text,
          color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
          fontSize = 14.sp,
          lineHeight = 20.sp,
        )
        Row(Modifier.align(Alignment.End).padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(
            relativeTime(message.at),
            color = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 9.5.sp,
          )
          if (message.reactions.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(
              message.reactions.entries.joinToString(" ") { "${it.key}${if (it.value > 1) it.value else ""}" },
              fontSize = 10.sp,
            )
          }
        }
      }
    }
    AnimatedVisibility(
      visible = reacting,
      enter = fadeIn() + scaleIn(spring(dampingRatio = 0.5f)),
      exit = scaleOut(),
    ) {
      Row(
        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50))
          .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        listOf("❤️", "🔥", "👏", "👍", "😮", "🙏").forEach { emoji ->
          Text(
            emoji, fontSize = 17.sp, modifier = Modifier.clip(CircleShape)
              .combinedClickable(onClick = { onReact(emoji) }).padding(horizontal = 6.dp, vertical = 3.dp),
          )
        }
      }
    }
  }
}
