package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FreeScreenItem
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard

/**
 * Renders the remote "free screens" feed. Content and structure come from the
 * server, so new guides/campaigns can ship without an app update.
 */
@Composable
fun FreeScreensScreen(
  screens: List<FreeScreenItem>,
  loading: Boolean,
  error: String?,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onCta: (FreeScreenItem) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  BackHandler { onBack() }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("screens_back_button")) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("FREE SCREENS", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Text("Fresh from the team", style = MaterialTheme.typography.titleMedium)
      }
      IconButton(onClick = onRefresh, enabled = !loading) {
        Icon(Icons.Default.Refresh, contentDescription = "Refresh screens")
      }
    }

    when {
      loading && screens.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = scheme.primary)
        }
      }
      screens.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          TactileCard(selected = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.AutoAwesome, contentDescription = null)
              Spacer(modifier = Modifier.width(10.dp))
              Text("Nothing live right now", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              error ?: "New guides, mini-features and seasonal pages will appear here automatically.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            TactileButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
              Text("Check again", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
      else -> {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          item {
            Text(
              "${screens.size} live screen${if (screens.size == 1) "" else "s"} · updates without an app update",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
          }
          items(screens, key = { it.id }) { screen ->
            ScreenCard(screen = screen, onCta = onCta)
          }
        }
      }
    }
  }
}

@Composable
private fun ScreenCard(screen: FreeScreenItem, onCta: (FreeScreenItem) -> Unit) {
  val scheme = MaterialTheme.colorScheme
  var expanded by remember(screen.id) { mutableStateOf(true) }

  TactileCard(selected = screen.premium) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clickable { expanded = !expanded },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (screen.emoji.isNotBlank()) {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(scheme.primaryContainer)
            .border(1.5.dp, scheme.outline, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Text(screen.emoji, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.width(10.dp))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          screen.title,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
        if (screen.subtitle.isNotBlank()) {
          Text(
            screen.subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
      if (screen.badges.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          screen.badges.take(2).forEach { badge ->
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(100.dp))
                .background(scheme.primary)
                .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
              Text(
                badge.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onPrimary,
              )
            }
          }
        }
      }
    }

    AnimatedVisibility(visible = expanded) {
      Column {
        if (screen.body.isNotBlank()) {
          Spacer(modifier = Modifier.height(10.dp))
          Text(screen.body, style = MaterialTheme.typography.bodyMedium)
        }
        if (screen.bullets.isNotEmpty()) {
          Spacer(modifier = Modifier.height(8.dp))
          screen.bullets.forEach { bullet ->
            Row(
              modifier = Modifier.padding(vertical = 3.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(15.dp),
              )
              Spacer(modifier = Modifier.width(7.dp))
              Text(bullet, style = MaterialTheme.typography.bodyMedium)
            }
          }
        }
        if (screen.ctaLabel.isNotBlank()) {
          Spacer(modifier = Modifier.height(12.dp))
          TactileButton(
            onClick = { onCta(screen) },
            modifier = Modifier.fillMaxWidth().testTag("screen_cta_${screen.id}"),
          ) {
            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(screen.ctaLabel, style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}
