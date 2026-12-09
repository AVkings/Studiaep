package com.studikitez.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.studikitez.app.Graph
import com.studikitez.app.data.Batch
import com.studikitez.app.data.ContentItem
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.EmptyState
import com.studikitez.app.ui.components.GlassCard
import com.studikitez.app.ui.components.Pill
import com.studikitez.app.ui.components.RingLoader
import com.studikitez.app.ui.components.SectionTitle
import com.studikitez.app.ui.components.enterFade
import com.studikitez.app.ui.components.formatDuration

@Composable
fun ExploreScreen(vm: MainViewModel, onOpenBatch: (Batch) -> Unit, onOpenPlayer: (ContentItem) -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  var query by rememberSaveable { mutableStateOf("") }
  LaunchedEffect(Unit) { vm.loadBatches() }

  val results = remember(ui.batches, query) {
    val q = query.trim().lowercase()
    if (q.isBlank()) ui.batches else ui.batches.filter { it.title.lowercase().contains(q) || it.id.lowercase().contains(q) }
  }

  AuroraBackground {
    LazyColumn(
      Modifier.fillMaxSize(),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Column(Modifier.enterFade(0)) {
          Text("Explore", style = MaterialTheme.typography.displayLarge, fontSize = 38.sp)
          Text(
            "Every batch, note and live class in one place.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
          )
        }
      }
      item {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it.take(40) },
          placeholder = { Text("Search batches") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier.enterFade(70).fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
        )
      }
      if (ui.loadingBatches && ui.batches.isEmpty()) {
        item {
          Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { RingLoader() }
        }
      } else if (results.isEmpty()) {
        item {
          EmptyState(
            "🔍", "Nothing matched",
            if (ui.batches.isEmpty()) "Batches will appear once published." else "Try a different batch name.",
          )
        }
      } else {
        item { SectionTitle("${results.size} batches", if (query.isBlank()) "Newest first" else "Results") }
        itemsIndexed(results) { index, batch ->
          ExploreBatchCard(batch, Modifier.enterFade(index * 45)) { onOpenBatch(batch) }
        }
      }
      if (ui.screens.isNotEmpty()) {
        item { SectionTitle("From the studio") }
        items(ui.screens) { screen ->
          GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(screen.emoji.ifBlank { "📣" }, fontSize = 22.sp)
              Spacer(Modifier.width(12.dp))
              Column(Modifier.weight(1f)) {
                Text(screen.title, style = MaterialTheme.typography.titleMedium)
                if (screen.subtitle.isNotBlank()) {
                  Text(screen.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
              }
              screen.badges.firstOrNull()?.let { Pill(it) }
            }
          }
        }
      }
      item { Spacer(Modifier.height(20.dp)) }
    }
  }
}

@Composable
private fun ExploreBatchCard(batch: Batch, modifier: Modifier = Modifier, onClick: () -> Unit) {
  var box = modifier
    .fillMaxWidth()
    .clip(RoundedCornerShape(24.dp))
    .clickable(onClick = onClick)
  Box(box.height(138.dp)) {
    if (batch.thumbnail.startsWith("http")) {
      AsyncImage(
        model = batch.thumbnail, contentDescription = batch.title,
        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
      )
    } else {
      Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          batch.title.trim().take(2).uppercase(),
          color = MaterialTheme.colorScheme.primary, fontSize = 34.sp, fontWeight = FontWeight.Black,
        )
      }
    }
    Box(
      Modifier.align(Alignment.BottomStart).fillMaxWidth()
        .background(Color.Black.copy(alpha = 0.52f))
        .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
      Column {
        Text(batch.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Open batch", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
      }
    }
  }
}

private data class FolderCrumb(val folderId: String, val title: String)

@Composable
fun BatchScreen(
  vm: MainViewModel,
  batchId: String,
  title: String,
  onBack: () -> Unit,
  onOpen: (ContentItem) -> Unit,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  // The batch (course) id never changes while drilling into folders; only the
  // folder id moves. The backend expects content=<batchId>&folder=<folderId>.
  var trail by remember { mutableStateOf(listOf(FolderCrumb("0", title))) }
  var items by remember { mutableStateOf<List<ContentItem>>(emptyList()) }
  var loading by remember { mutableStateOf(true) }
  var error by remember { mutableStateOf<String?>(null) }
  var query by rememberSaveable { mutableStateOf("") }
  val current = trail.last()

  LaunchedEffect(current.folderId) {
    loading = true
    error = null
    val result = runCatching { Graph.api.content(batchId, current.folderId) }
    result.onSuccess { items = it }.onFailure { error = it.message ?: "Could not load this batch" }
    loading = false
  }

  val visible = remember(items, query) {
    val q = query.trim().lowercase()
    if (q.isBlank()) items else items.filter { it.title.lowercase().contains(q) }
  }

  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButtonBack {
        if (trail.size > 1) trail = trail.dropLast(1) else onBack()
      }
      Column(Modifier.weight(1f)) {
        Text(current.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trail.size > 1) {
          Text(trail.dropLast(1).joinToString(" / ") { it.title }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1)
        }
      }
      ui.profile?.let { Pill(if (it.hasPremium) "Premium" else "${it.xp} XP") }
    }

    OutlinedTextField(
      value = query, onValueChange = { query = it.take(40) },
      placeholder = { Text("Search lessons") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
      shape = RoundedCornerShape(16.dp),
    )

    when {
      loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { RingLoader() }
      error != null -> EmptyState("⚠️", "Couldn't load this batch", error ?: "")
      visible.isEmpty() -> EmptyState("🗂️", "Nothing here yet", "New lessons will show up automatically.")
      else -> LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        itemsIndexed(visible) { index, item ->
          ContentRow(item, Modifier.enterFade(index * 40)) {
            if (item.isFolder) trail = trail + FolderCrumb(item.entityId, item.title)
            else onOpen(item)
          }
        }
      }
    }
  }
}

@Composable
private fun IconButtonBack(onClick: () -> Unit) {
  Box(
    Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
  }
}

@Composable
private fun ContentRow(item: ContentItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
  GlassCard(modifier.fillMaxWidth(), padding = 12.dp, onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(13.dp))
          .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
      ) {
        val icon = when {
          item.isFolder -> Icons.Rounded.Folder
          item.isLive -> Icons.Rounded.Sensors
          item.isPdf -> Icons.Rounded.Description
          else -> Icons.Rounded.PlayCircle
        }
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
      }
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(item.title, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            when {
              item.isFolder -> "Folder"
              item.isLive -> "Live now"
              item.isPdf -> "PDF notes"
              else -> "Video lesson"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp,
          )
          if (item.durationSeconds > 0) {
            Text(
              "  ·  " + formatDuration(item.durationSeconds.toLong()),
              color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp,
            )
          }
        }
      }
      if (item.isLive) {
        val t = rememberInfiniteTransition(label = "live-dot")
        val alpha by t.animateFloat(
          0.35f, 1f,
          infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Reverse),
          label = "live-alpha",
        )
        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error.copy(alpha = alpha)))
      } else if (item.isFolder) {
        Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}
