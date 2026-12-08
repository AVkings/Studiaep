package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.BuildConfig
import com.example.data.AppVersionInfo
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.util.TelegramLauncher
import com.example.util.UpdateInstaller
import kotlinx.coroutines.launch

@Composable
fun ReportIssueDialog(
  prefillSubject: String,
  busy: Boolean,
  onSubmit: (subject: String, message: String) -> Unit,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var subject by remember(prefillSubject) { mutableStateOf(prefillSubject) }
  var message by remember { mutableStateOf("") }

  Dialog(onDismissRequest = onDismiss) {
    TactileCard(selected = true) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.BugReport, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Report an Issue", style = MaterialTheme.typography.titleLarge)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Close report dialog")
        }
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        "Send a bug report, broken lecture notice, or feedback directly to the StudiKitEZ team.",
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(12.dp))
      OutlinedTextField(
        value = subject,
        onValueChange = { subject = it },
        label = { Text("Subject (optional)") },
        placeholder = { Text("Video playback / Missing PDF / UI bug") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("report_subject_input"),
        shape = RoundedCornerShape(14.dp),
      )
      Spacer(modifier = Modifier.height(10.dp))
      OutlinedTextField(
        value = message,
        onValueChange = { message = it },
        label = { Text("Describe what happened") },
        placeholder = { Text("Batch name, lecture title, and details…") },
        minLines = 3,
        maxLines = 5,
        modifier = Modifier.fillMaxWidth().testTag("report_message_input"),
        shape = RoundedCornerShape(14.dp),
      )
      Spacer(modifier = Modifier.height(14.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TactileButton(
          onClick = onDismiss,
          primary = false,
          enabled = !busy,
          modifier = Modifier.weight(1f),
        ) {
          Text("Cancel", style = MaterialTheme.typography.labelLarge)
        }
        TactileButton(
          onClick = { onSubmit(subject, message) },
          enabled = message.trim().length >= 4 && !busy,
          modifier = Modifier.weight(1f).testTag("report_submit_button"),
        ) {
          Text(if (busy) "Sending…" else "Submit", style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}

@Composable
fun AppUpdateDialog(
  update: AppVersionInfo,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var installing by remember { mutableStateOf(false) }
  val safeUrl = update.url.trim().takeIf {
    it.startsWith("https://") || it.startsWith("http://")
  } ?: "https://studikitesz.pages.dev"

  // Compulsory update: cannot be dismissed.
  Dialog(onDismissRequest = { }) {
    TactileCard(selected = true) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.SystemUpdate, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Update Required", style = MaterialTheme.typography.titleLarge)
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      val sizeTag = update.size.takeIf { it.isNotBlank() }?.let { " · ${it}MB" }.orEmpty()
      Text(
        text = "Current: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})\nAvailable: v${update.version.ifBlank { "${update.versionCode}" }} (Build ${update.versionCode})$sizeTag",
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
      )
      if (update.notes.isNotBlank()) {
        Spacer(modifier = Modifier.height(10.dp))
        Text("What's new:", style = MaterialTheme.typography.labelLarge)
        Spacer(modifier = Modifier.height(4.dp))
        Text(update.notes, style = MaterialTheme.typography.bodyMedium)
      }
      Spacer(modifier = Modifier.height(16.dp))
      TactileButton(
        onClick = {
          if (installing) return@TactileButton
          installing = true
          scope.launch {
            UpdateInstaller.downloadAndInstall(context, safeUrl)
              .onSuccess {
                installing = false
                Toast.makeText(context, "Opening installer — tap Update to keep your data.", Toast.LENGTH_LONG).show()
              }
              .onFailure { error ->
                installing = false
                Toast.makeText(
                  context,
                  error.message ?: "Update download failed. Opening the download page.",
                  Toast.LENGTH_LONG,
                ).show()
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))) }
              }
          }
        },
        enabled = !installing,
        modifier = Modifier.fillMaxWidth().testTag("update_download_button"),
      ) {
        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (installing) "Downloading update…" else "Download & Install", style = MaterialTheme.typography.labelLarge)
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        "Updates install over the app — your streak, downloads and login stay intact. Never uninstall.",
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun TelegramPromptDialog(
  onVerifyWithBot: () -> Unit,
  onSnooze: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current

  Dialog(onDismissRequest = onSnooze) {
    TactileCard(selected = true) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Send, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Join Telegram", style = MaterialTheme.typography.titleLarge)
          }
          IconButton(onClick = onSnooze, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Close Telegram prompt")
          }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          "Join @studikitesz for live batch alerts, free notes drops, and verify your account with @Studikitesbot for instant updates.",
          style = MaterialTheme.typography.bodyMedium,
          color = scheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(14.dp))
        TactileButton(
          onClick = onVerifyWithBot,
          modifier = Modifier.fillMaxWidth().testTag("tg_verify_bot_button"),
        ) {
          Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Verify with @Studikitesbot", style = MaterialTheme.typography.labelLarge)
        }
        Spacer(modifier = Modifier.height(8.dp))
        TactileButton(
          onClick = {
            val openedInApp = TelegramLauncher.openTelegramUrl(context, "https://t.me/studikitesz")
            if (!openedInApp) {
              Toast.makeText(context, "Telegram app not installed — opening in browser", Toast.LENGTH_SHORT).show()
            }
          },
          primary = false,
          modifier = Modifier.fillMaxWidth().testTag("tg_join_channel_button"),
        ) {
          Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Join @studikitesz Group", style = MaterialTheme.typography.labelLarge)
        }
        Spacer(modifier = Modifier.height(8.dp))
        TactileButton(
          onClick = onSnooze,
          primary = false,
          height = 44.dp,
          modifier = Modifier.fillMaxWidth().testTag("tg_not_now_button"),
        ) {
          Text("Not now", style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}

@Composable
fun LeaderboardSettingsDialog(
  initialHidden: Boolean,
  busy: Boolean,
  onSave: (hidden: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var hidden by remember(initialHidden) { mutableStateOf(initialHidden) }

  Dialog(onDismissRequest = onDismiss) {
    TactileCard(selected = true) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Leaderboard, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Leaderboard Privacy", style = MaterialTheme.typography.titleLarge)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Close leaderboard settings")
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        "Choose whether your profile appears on the global XP board. Your display name is managed in Profile.",
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(12.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Hide my name (Opt out)", style = MaterialTheme.typography.titleSmall)
          Text(
            if (hidden) "Hidden from public leaderboard" else "Visible on public leaderboard",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = hidden,
          onCheckedChange = { hidden = it },
          enabled = !busy,
          modifier = Modifier.testTag("lb_opt_out_switch"),
          colors = SwitchDefaults.colors(
            checkedThumbColor = scheme.onPrimary,
            checkedTrackColor = scheme.primary,
          ),
        )
      }
      Spacer(modifier = Modifier.height(16.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TactileButton(
          onClick = onDismiss,
          primary = false,
          enabled = !busy,
          modifier = Modifier.weight(1f),
        ) {
          Text("Cancel", style = MaterialTheme.typography.labelLarge)
        }
        TactileButton(
          onClick = { onSave(hidden) },
          enabled = !busy,
          modifier = Modifier.weight(1f).testTag("lb_save_button"),
        ) {
          Text(if (busy) "Saving…" else "Save", style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}
