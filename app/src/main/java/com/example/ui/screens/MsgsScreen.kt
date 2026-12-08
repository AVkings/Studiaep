package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.AdminNoticeItem
import com.example.data.ChatMessageItem
import com.example.data.ChatThreadSummary
import com.example.data.InboxMessageItem
import com.example.data.LearnerLookupItem
import com.example.data.ProfileEffectPreset
import com.example.ui.components.PulsingBadgeDot
import com.example.ui.components.PremiumNameText
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.DoneAll
import com.example.ui.components.StaggeredEntrance

@Composable
fun MsgsScreen(
  currentUid: String,
  isGuest: Boolean,
  threads: List<ChatThreadSummary>,
  activeThread: ChatThreadSummary?,
  threadMessages: List<ChatMessageItem>,
  threadsLoading: Boolean,
  messagesLoading: Boolean,
  threadError: String?,
  sendingMessage: Boolean,
  adminNotices: List<AdminNoticeItem>,
  inboxItems: List<InboxMessageItem>,
  learnerResults: List<LearnerLookupItem>,
  profileEffects: List<ProfileEffectPreset>,
  learnersLoading: Boolean,
  onRefresh: () -> Unit,
  onOpenThread: (ChatThreadSummary) -> Unit,
  onCloseThread: () -> Unit,
  onSendMessage: (String) -> Unit,
  onDismissNotice: (String) -> Unit,
  onMarkInboxRead: (String) -> Unit,
  onSearchLearners: (String) -> Unit,
  onStartDirectChat: (LearnerLookupItem) -> Unit,
  onOpenReportIssue: () -> Unit,
  onOpenLogin: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme

  AnimatedContent(
    targetState = activeThread,
    transitionSpec = {
      if (targetState != null) {
        (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
      } else {
        fadeIn() togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
      }
    },
    label = "msgsThreadTransition",
  ) { thread ->
    if (thread != null) {
      ThreadChatPane(
        thread = thread,
        currentUid = currentUid,
        messages = threadMessages,
        profileEffects = profileEffects,
        loading = messagesLoading,
        error = threadError,
        sending = sendingMessage,
        onRetry = { onOpenThread(thread) },
        onBack = onCloseThread,
        onSend = onSendMessage,
      )
    } else {
      var selectedTab by remember { mutableIntStateOf(0) } // 0 = Chats, 1 = Alerts
      var showNewDmDialog by remember { mutableStateOf(false) }
      var threadQuery by remember { mutableStateOf("") }
      val visibleThreads = remember(threads, threadQuery) {
        val q = threadQuery.trim()
        if (q.isBlank()) threads
        else threads.filter {
          it.title.contains(q, ignoreCase = true) ||
            it.subtitle.contains(q, ignoreCase = true) ||
            it.lastText.contains(q, ignoreCase = true)
        }
      }

      Column(
        modifier = Modifier
          .fillMaxSize()
          .background(scheme.background)
          .padding(horizontal = 20.dp, vertical = 16.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text("Messages", style = MaterialTheme.typography.headlineMedium)
            Text(
              text = "Chats, admin support & notices",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IconButton(
              onClick = onOpenReportIssue,
              modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .border(1.5.dp, scheme.outline, CircleShape)
                .testTag("msgs_report_button"),
            ) {
              Icon(Icons.Default.BugReport, contentDescription = "Report an issue")
            }
            if (!isGuest) {
              IconButton(
                onClick = onRefresh,
                modifier = Modifier
                  .size(48.dp)
                  .clip(CircleShape)
                  .border(1.5.dp, scheme.outline, CircleShape)
                  .testTag("msgs_refresh_button"),
              ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh messages")
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (isGuest) {
          TactileCard(selected = true) {
            Text("Sign in to chat & receive notices", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              "Join the Community Room, message learners directly, chat with Admin Support, and get admin announcements.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            TactileButton(
              onClick = onOpenLogin,
              modifier = Modifier.fillMaxWidth().testTag("msgs_signin_button"),
            ) {
              Text("Sign In Now", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(modifier = Modifier.height(10.dp))
            TactileButton(
              onClick = onOpenReportIssue,
              primary = false,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Report an Issue", style = MaterialTheme.typography.labelLarge)
            }
          }
          return@Column
        }

        // Segmented monochrome tabs: Chats | Alerts
        val alertBadge = adminNotices.size + inboxItems.count { !it.read }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf("Chats" to 0, "Alerts" to alertBadge).forEachIndexed { idx, (label, badge) ->
            val selected = selectedTab == idx
            Box(
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) scheme.primary else scheme.surface)
                .border(1.5.dp, if (selected) scheme.primary else scheme.outline, RoundedCornerShape(14.dp))
                .clickable { selectedTab = idx }
                .testTag("msgs_tab_$idx"),
              contentAlignment = Alignment.Center,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelLarge,
                  color = if (selected) scheme.onPrimary else scheme.onSurface,
                )
                if (badge > 0) {
                  Spacer(modifier = Modifier.width(6.dp))
                  Box(
                    modifier = Modifier
                      .clip(CircleShape)
                      .background(if (selected) scheme.onPrimary else scheme.primary)
                      .padding(horizontal = 6.dp, vertical = 2.dp),
                  ) {
                    Text(
                      text = "$badge",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = if (selected) scheme.primary else scheme.onPrimary,
                    )
                  }
                }
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (selectedTab == 0) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              "CONVERSATIONS",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            TactileButton(
              onClick = {
                onSearchLearners("")
                showNewDmDialog = true
              },
              primary = false,
              height = 42.dp,
              modifier = Modifier.width(126.dp).testTag("new_dm_button"),
            ) {
              Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("New DM", style = MaterialTheme.typography.labelMedium)
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          OutlinedTextField(
            value = threadQuery,
            onValueChange = { threadQuery = it },
            placeholder = { Text("Search chats, support, learners…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("msgs_search_input"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = scheme.outlineVariant,
              unfocusedBorderColor = scheme.outline,
            ),
          )

          Spacer(modifier = Modifier.height(10.dp))

          if (threadsLoading && threads.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(color = scheme.primary)
            }
          } else if (visibleThreads.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              TactileCard {
                Text(
                  if (threadQuery.isBlank()) "No conversations yet. Start a New DM or visit the Community Room."
                  else "No chats match “$threadQuery”.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = scheme.onSurfaceVariant,
                )
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.spacedBy(10.dp),
              contentPadding = PaddingValues(bottom = 16.dp),
            ) {
              items(visibleThreads, key = { it.id }) { item ->
                val icon = when (item.kind) {
                  "community" -> Icons.Default.Forum
                  "support" -> Icons.Default.SupportAgent
                  else -> Icons.Default.PersonSearch
                }
                TactileCard(
                  selected = item.kind != "dm",
                  onClick = { onOpenThread(item) },
                  modifier = Modifier.testTag("thread_${item.id}"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (item.kind == "community") scheme.primary else scheme.surfaceVariant)
                        .border(1.5.dp, scheme.outline, CircleShape),
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (item.kind == "community") scheme.onPrimary else scheme.onSurface,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Text(
                          text = item.title,
                          style = MaterialTheme.typography.titleMedium,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f),
                        )
                        if (item.lastAt > 0L) {
                          Text(
                            text = formatShortTime(item.lastAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                          )
                        }
                      }
                      Spacer(modifier = Modifier.height(2.dp))
                      Text(
                        text = item.lastText.ifBlank { item.subtitle },
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
              }
            }
          }
        } else {
          AlertsTabPane(
            adminNotices = adminNotices,
            inboxItems = inboxItems,
            onDismissNotice = onDismissNotice,
            onMarkInboxRead = onMarkInboxRead,
          )
        }
      }

      if (showNewDmDialog) {
        NewDmLearnerDialog(
          learners = learnerResults,
          loading = learnersLoading,
          onSearch = onSearchLearners,
          onSelect = { learner ->
            showNewDmDialog = false
            onStartDirectChat(learner)
          },
          onDismiss = { showNewDmDialog = false },
        )
      }
    }
  }
}

@Composable
private fun AlertsTabPane(
  adminNotices: List<AdminNoticeItem>,
  inboxItems: List<InboxMessageItem>,
  onDismissNotice: (String) -> Unit,
  onMarkInboxRead: (String) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current

  if (adminNotices.isEmpty() && inboxItems.isEmpty()) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      TactileCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Notifications, contentDescription = null)
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text("All caught up", style = MaterialTheme.typography.titleMedium)
            Text(
              "Admin announcements and direct inbox alerts will appear here.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    return
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    contentPadding = PaddingValues(bottom = 16.dp),
  ) {
    if (adminNotices.isNotEmpty()) {
      item {
        Text("ADMIN NOTICES", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
      }
      items(adminNotices, key = { "n_${it.id}" }) { notice ->
        TactileCard(selected = true) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              PulsingBadgeDot()
              Spacer(modifier = Modifier.width(8.dp))
              Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(notice.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(
              onClick = { onDismissNotice(notice.id) },
              modifier = Modifier.size(40.dp).testTag("dismiss_notice_${notice.id}"),
            ) {
              Icon(Icons.Default.Close, contentDescription = "Dismiss notice", modifier = Modifier.size(18.dp))
            }
          }
          if (notice.body.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(notice.body, style = MaterialTheme.typography.bodyMedium)
          }
          val safeLink = notice.link.trim()
          if (safeLink.startsWith("https://") || safeLink.startsWith("http://")) {
            Spacer(modifier = Modifier.height(10.dp))
            TactileButton(
              onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeLink))) }
              },
              height = 42.dp,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Open Link", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
    }

    if (inboxItems.isNotEmpty()) {
      item {
        Spacer(modifier = Modifier.height(4.dp))
        Text("INBOX", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
      }
      items(inboxItems, key = { "in_${it.id}" }) { item ->
        TactileCard(
          selected = !item.read,
          onClick = if (!item.read) {
            { onMarkInboxRead(item.id) }
          } else null,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              if (!item.read) {
                PulsingBadgeDot()
                Spacer(modifier = Modifier.width(6.dp))
              }
              Text(item.fromName, style = MaterialTheme.typography.titleMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              if (item.read) {
                Icon(Icons.Default.DoneAll, contentDescription = "Read", modifier = Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
              }
              if (item.at > 0L) {
                Text(formatShortTime(item.at), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
              }
            }
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(item.text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
      }
    }
  }
}

@Composable
private fun ThreadChatPane(
  thread: ChatThreadSummary,
  currentUid: String,
  messages: List<ChatMessageItem>,
  profileEffects: List<ProfileEffectPreset>,
  loading: Boolean,
  error: String?,
  sending: Boolean,
  onRetry: () -> Unit,
  onBack: () -> Unit,
  onSend: (String) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var draft by remember { mutableStateOf("") }
  val listState = rememberLazyListState()

  BackHandler { onBack() }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .imePadding(),
  ) {
    // Top bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(scheme.surface)
        .border(1.dp, scheme.outline)
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.size(48.dp).testTag("thread_back_button"),
      ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to messages")
      }
      Spacer(modifier = Modifier.width(6.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(thread.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = thread.subtitle.ifBlank { "Live sync enabled" },
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurfaceVariant,
        )
      }
    }

    // Error bar if network/auth failed
    if (!error.isNullOrBlank()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(scheme.surfaceVariant)
          .border(1.dp, scheme.outline)
          .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = error,
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Retry",
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.clickable(onClick = onRetry),
        )
      }
    }

    // Message list
    if (loading && messages.isEmpty()) {
      Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = scheme.primary)
      }
    } else if (messages.isEmpty()) {
      Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = "No messages yet. Say hi to start the conversation!",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(12.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Hey everyone!", "Any study tips?").forEach { chip ->
              Box(
                modifier = Modifier
                  .clip(CircleShape)
                  .background(scheme.surfaceVariant)
                  .border(1.dp, scheme.outline, CircleShape)
                  .clickable { onSend(chip) }
                  .padding(horizontal = 12.dp, vertical = 8.dp),
              ) {
                Text(chip, style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
      }
    } else {
      LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(messages, key = { it.id }) { msg ->
          val isMine = msg.fromUid == currentUid
          val isPending = msg.id.startsWith("local_")
          StaggeredEntrance(index = 0) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
            ) {
              Column(
                modifier = Modifier
                  .widthIn(max = 285.dp)
                  .clip(
                    RoundedCornerShape(
                      topStart = 16.dp,
                      topEnd = 16.dp,
                      bottomStart = if (isMine) 16.dp else 4.dp,
                      bottomEnd = if (isMine) 4.dp else 16.dp,
                    )
                  )
                  .background(if (isMine) scheme.primary else scheme.surface)
                  .border(
                    1.5.dp,
                    if (isMine) scheme.primary else scheme.outline,
                    RoundedCornerShape(
                      topStart = 16.dp,
                      topEnd = 16.dp,
                      bottomStart = if (isMine) 16.dp else 4.dp,
                      bottomEnd = if (isMine) 4.dp else 16.dp,
                    ),
                  )
                  .padding(horizontal = 14.dp, vertical = 10.dp),
              ) {
                if (!isMine) {
                  val badge = if (msg.authorRole == "admin") " · ADMIN" else ""
                  PremiumNameText(
                    text = "${msg.senderName}$badge",
                    profileEffect = msg.profileEffect,
                    nameColor = msg.nameColor,
                    premiumActive = msg.premiumActive,
                    effects = profileEffects,
                    fallback = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                }
                Text(
                  text = msg.text,
                  style = MaterialTheme.typography.bodyMedium,
                  color = if (isMine) scheme.onPrimary else scheme.onSurface,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                  text = if (isPending) "Sending…" else formatShortTime(msg.at),
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isMine) scheme.onPrimary.copy(alpha = 0.7f) else scheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }

    // Quick reply strip
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 12.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf("Hi!", "Need help", "Thank you!", "Notes updated?").forEach { quick ->
        Box(
          modifier = Modifier
            .clip(CircleShape)
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outline, CircleShape)
            .clickable { onSend(quick) }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
          Text(quick, style = MaterialTheme.typography.labelSmall)
        }
      }
    }

    // Input bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(scheme.surface)
        .border(1.dp, scheme.outline)
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        placeholder = { Text("Write a message…") },
        modifier = Modifier.weight(1f).testTag("chat_message_input"),
        shape = RoundedCornerShape(14.dp),
        maxLines = 3,
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = scheme.outlineVariant,
          unfocusedBorderColor = scheme.outline,
        ),
      )
      Spacer(modifier = Modifier.width(8.dp))
      TactileButton(
        onClick = {
          val toSend = draft.trim()
          if (toSend.isNotEmpty()) {
            draft = ""
            onSend(toSend)
          }
        },
        enabled = draft.isNotBlank() && !sending,
        height = 48.dp,
        modifier = Modifier.width(58.dp).testTag("chat_send_button"),
      ) {
        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message", modifier = Modifier.size(18.dp))
      }
    }
  }
}

@Composable
private fun NewDmLearnerDialog(
  learners: List<LearnerLookupItem>,
  loading: Boolean,
  onSearch: (String) -> Unit,
  onSelect: (LearnerLookupItem) -> Unit,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var query by remember { mutableStateOf("") }

  Dialog(onDismissRequest = onDismiss) {
    TactileCard(selected = true) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Start Direct Message", style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Close")
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedTextField(
        value = query,
        onValueChange = {
          query = it
          onSearch(it)
        },
        placeholder = { Text("Search learner name or email…") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("dm_search_input"),
        shape = RoundedCornerShape(14.dp),
      )
      Spacer(modifier = Modifier.height(10.dp))
      if (loading) {
        Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = scheme.primary)
        }
      } else if (learners.isEmpty()) {
        Text(
          "No matching learners found.",
          style = MaterialTheme.typography.bodyMedium,
          color = scheme.onSurfaceVariant,
        )
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().height(240.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(learners, key = { it.uid }) { learner ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, scheme.outline, RoundedCornerShape(12.dp))
                .clickable { onSelect(learner) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(scheme.primary),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = learner.name.firstOrNull()?.uppercaseChar()?.toString() ?: "L",
                  style = MaterialTheme.typography.labelLarge,
                  color = scheme.onPrimary,
                )
              }
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(learner.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(learner.subtitle, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }
    }
  }
}

private fun formatShortTime(millis: Long): String {
  if (millis <= 0L) return ""
  return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(millis))
}
