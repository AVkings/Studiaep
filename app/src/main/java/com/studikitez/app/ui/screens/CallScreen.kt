package com.studikitez.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studikitez.app.calls.CallManager
import com.studikitez.app.calls.CallParticipant
import com.studikitez.app.data.CallInvite
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.Avatar
import kotlinx.coroutines.delay

@Composable
fun CallScreen(vm: MainViewModel, invite: CallInvite, onFinished: () -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val uid = ui.session.uid
  val selfName = ui.profile?.displayName ?: ui.session.name

  if (uid.isBlank()) {
    EndCard(title = "Session ended", subtitle = "Sign in again to make calls.", onDone = onFinished)
    return
  }

  val needed = remember(invite.video) {
    buildList {
      add(Manifest.permission.RECORD_AUDIO)
      if (invite.video) add(Manifest.permission.CAMERA)
    }
  }
  fun granted(): Boolean = needed.all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
  }
  var permissions by remember { mutableStateOf(granted()) }
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
    permissions = result.values.all { it }
  }

  val manager = remember(invite.callId, uid) {
    CallManager(context, invite, uid, selfName, invite.video)
  }
  val state by manager.state.collectAsStateWithLifecycle()

  LaunchedEffect(permissions) {
    if (permissions) manager.start()
  }
  DisposableEffect(manager) {
    onDispose { runCatching { manager.close() } }
  }

  if (!permissions) {
    Box(Modifier.fillMaxSize().background(Color(0xFF08080B)), contentAlignment = Alignment.Center) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
        Avatar(name = invite.fromName.ifBlank { "Call" }, size = 84.dp)
        Spacer(Modifier.height(18.dp))
        Text("Microphone access is needed", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(
          "Calls need your microphone${if (invite.video) " and camera" else ""} to connect. Nothing is recorded.",
          color = Color.White.copy(alpha = 0.65f), textAlign = TextAlign.Center, fontSize = 12.5.sp,
          modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(20.dp))
        androidx.compose.material3.Button(
          onClick = { launcher.launch(needed.toTypedArray()) },
          shape = RoundedCornerShape(16.dp),
        ) { Text("Allow and join", fontWeight = FontWeight.Bold) }
        TextButton(onClick = onFinished) { Text("Not now", color = Color.White.copy(alpha = 0.6f)) }
      }
    }
    return
  }

  val showIncoming = invite.incoming && state.status == "ringing" && state.startedAt == 0L

  Box(Modifier.fillMaxSize().background(Color(0xFF050507))) {
    when {
      state.status == "ended" -> EndCard(
        title = "Call ended",
        subtitle = "The room is closed.",
        onDone = onFinished,
      )
      showIncoming -> IncomingCard(
        name = invite.fromName.ifBlank { "Learner" },
        video = invite.video,
        onAccept = { manager.accept() },
        onDecline = {
          manager.decline()
          onFinished()
        },
      )
      else -> CallBody(
        video = invite.video,
        state = state,
        title = if (invite.incoming) invite.fromName else state.participants.firstOrNull()?.name ?: invite.fromName,
        muted = state.muted,
        cameraOn = state.cameraOn,
        speaker = state.speaker,
        onMute = { manager.toggleMute() },
        onCamera = { manager.toggleCamera() },
        onSpeaker = { manager.toggleSpeaker() },
        onSwitch = { manager.switchCamera() },
        onEnd = {
          manager.end()
          onFinished()
        },
      )
    }
  }
}

@Composable
private fun CallBody(
  video: Boolean,
  state: com.studikitez.app.calls.CallState,
  title: String,
  muted: Boolean,
  cameraOn: Boolean,
  speaker: Boolean,
  onMute: () -> Unit,
  onCamera: () -> Unit,
  onSpeaker: () -> Unit,
  onSwitch: () -> Unit,
  onEnd: () -> Unit,
) {
  val now by produceState(System.currentTimeMillis(), state.startedAt) {
    while (true) {
      value = System.currentTimeMillis()
      delay(1000)
    }
  }
  val elapsed = if (state.startedAt > 0) ((now - state.startedAt) / 1000).coerceAtLeast(0) else 0L
  val timer = String.format(java.util.Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60)

  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(
          title.ifBlank { "Call" },
          color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp,
          maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
          when {
            state.startedAt > 0 -> "$timer · ${state.participants.size + 1} in the room"
            state.status == "ringing" -> "Ringing…"
            else -> "Connecting…"
          },
          color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp,
        )
      }
      if (state.participants.size + 1 > 2) {
        Text(
          "${state.participants.size + 1} people",
          color = Color.White.copy(alpha = 0.7f),
          fontSize = 10.5.sp,
          modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        )
      }
    }

    Box(Modifier.weight(1f).fillMaxWidth()) {
      val remote = state.participants.filter { it.renderer != null }
      if (video && remote.isNotEmpty()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
          remote.chunked(if (remote.size > 1) 2 else 1).forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              row.forEach { participant ->
                RemoteTile(participant, Modifier.weight(1f).fillMaxSize())
              }
              if (row.size == 1 && remote.size > 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
          }
        }
      } else {
        Column(
          Modifier.fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          val names = state.participants.joinToString(", ") { it.name }
          Avatar(name = title.ifBlank { "S" }, size = 118.dp)
          Spacer(Modifier.height(16.dp))
          Text(title.ifBlank { "Call" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
          if (names.isNotBlank()) {
            Text(names, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
          }
          Spacer(Modifier.height(8.dp))
          Text(
            if (state.startedAt > 0) timer else "Waiting for the other person…",
            color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp,
          )
        }
      }

      if (video && cameraOn) {
        state.local?.let { renderer ->
          Box(
            Modifier.align(Alignment.TopEnd).padding(14.dp).size(width = 104.dp, height = 148.dp)
              .clip(RoundedCornerShape(18.dp)).background(Color.Black)
          ) {
            AndroidView(factory = { renderer }, modifier = Modifier.fillMaxSize())
          }
        }
      }

      if (state.error != null) {
        Box(Modifier.align(Alignment.BottomCenter).padding(14.dp)) {
          Text(
            state.error ?: "",
            color = Color.White, fontSize = 11.sp,
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xCCB3261E)).padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }
    }

    Row(
      Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CallButton(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, if (muted) "Unmute" else "Mute", active = muted, onClick = onMute)
      if (video) CallButton(if (cameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff, "Camera", active = !cameraOn, onClick = onCamera)
      CallButton(if (speaker) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff, "Speaker", active = speaker, onClick = onSpeaker)
      if (video) CallButton(Icons.Rounded.Cameraswitch, "Flip", onClick = onSwitch)
      CallButton(Icons.Rounded.CallEnd, "End", danger = true, onClick = onEnd)
    }
  }
}

@Composable
private fun RemoteTile(participant: CallParticipant, modifier: Modifier = Modifier) {
  Box(modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF111118))) {
    participant.renderer?.let { renderer ->
      AndroidView(factory = { renderer }, modifier = Modifier.fillMaxSize())
    }
    Text(
      participant.name,
      color = Color.White, fontSize = 10.5.sp,
      modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
        .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.45f))
        .padding(horizontal = 7.dp, vertical = 3.dp),
    )
  }
}

@Composable
private fun CallButton(
  icon: ImageVector,
  label: String,
  active: Boolean = false,
  danger: Boolean = false,
  onClick: () -> Unit,
) {
  val bg = when {
    danger -> Color(0xFFE23B45)
    active -> Color.White
    else -> Color.White.copy(alpha = 0.12f)
  }
  val fg = when {
    danger -> Color.White
    active -> Color(0xFF0B0B0F)
    else -> Color.White
  }
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
      Modifier.size(52.dp).clip(CircleShape).background(bg).clickable(onClick = onClick),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(22.dp))
    }
    Text(label, color = Color.White.copy(alpha = 0.55f), fontSize = 9.sp, modifier = Modifier.padding(top = 5.dp))
  }
}

@Composable
private fun IncomingCard(name: String, video: Boolean, onAccept: () -> Unit, onDecline: () -> Unit) {
  Box(
    Modifier.fillMaxSize().background(
      Brush.verticalGradient(listOf(Color(0xFF0B0B14), Color(0xFF15142A), Color(0xFF0B0B10)))
    )
  ) {
    Column(
      Modifier.fillMaxSize().padding(30.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Avatar(name = name, size = 116.dp)
      Spacer(Modifier.height(20.dp))
      Text(name.ifBlank { "Learner" }, color = Color.White, fontWeight = FontWeight.Black, fontSize = 28.sp, textAlign = TextAlign.Center)
      Text(
        if (video) "Incoming video call" else "Incoming voice call",
        color = Color(0xFF8B93FF), fontSize = 12.sp, letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 6.dp),
      )
      Spacer(Modifier.height(52.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(44.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Box(
            Modifier.size(66.dp).clip(CircleShape).background(Color(0xFFE23B45)).clickable(onClick = onDecline),
            contentAlignment = Alignment.Center,
          ) { Icon(Icons.Rounded.CallEnd, contentDescription = "Decline", tint = Color.White, modifier = Modifier.size(28.dp)) }
          Text("Decline", color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Box(
            Modifier.size(66.dp).clip(CircleShape).background(Color(0xFF2BB673)).clickable(onClick = onAccept),
            contentAlignment = Alignment.Center,
          ) { Icon(Icons.Rounded.Call, contentDescription = "Accept", tint = Color.White, modifier = Modifier.size(28.dp)) }
          Text("Accept", color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        }
      }
    }
  }
}

@Composable
private fun EndCard(title: String, subtitle: String, onDone: () -> Unit) {
  Box(Modifier.fillMaxSize().background(Color(0xFF060608)), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
      Text(subtitle, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
      Spacer(Modifier.height(18.dp))
      androidx.compose.material3.Button(onClick = onDone, shape = RoundedCornerShape(16.dp)) { Text("Done") }
    }
  }
}
