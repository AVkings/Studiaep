package com.studikitez.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studikitez.app.data.UserProfile
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.GlassCard
import com.studikitez.app.ui.components.enterFade

@Composable
fun SuspendedScreen(vm: MainViewModel, profile: UserProfile?) {
  StatusScreen(
    vm = vm, profile = profile,
    icon = Icons.Rounded.Warning,
    kicker = "ACCOUNT PAUSED",
    title = "We paused your account",
    body = (profile?.suspensionReason).orEmpty().ifBlank { "A security rule was triggered on this device." },
    permanent = false,
  )
}

@Composable
fun BannedScreen(vm: MainViewModel, profile: UserProfile?) {
  StatusScreen(
    vm = vm, profile = profile,
    icon = Icons.Rounded.Block,
    kicker = "ACCOUNT BANNED",
    title = "You are banned",
    body = (profile?.banReason).orEmpty().ifBlank { "Three strikes were reached. The account is permanently banned." },
    permanent = true,
  )
}

@Composable
private fun StatusScreen(
  vm: MainViewModel,
  profile: UserProfile?,
  icon: ImageVector,
  kicker: String,
  title: String,
  body: String,
  permanent: Boolean,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  var appeal by remember { mutableStateOf("") }
  val pending = profile?.appealStatus == "pending"
  val iconEntrance = remember { Animatable(0.4f) }
  LaunchedEffect(Unit) {
    iconEntrance.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
  }
  val iconScale = iconEntrance.value

  Column(
    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
      .verticalScroll(rememberScrollState()).padding(26.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Spacer(Modifier.height(38.dp))
    Box(
      Modifier.size(96.dp).clip(CircleShape)
        .background(MaterialTheme.colorScheme.error)
        .graphicsLayer { scaleX = iconScale; scaleY = iconScale },
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(46.dp))
    }
    Spacer(Modifier.height(22.dp))
    Text(kicker, modifier = Modifier.enterFade(80), color = MaterialTheme.colorScheme.error, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
    Text(
      title,
      modifier = Modifier.enterFade(140).padding(top = 6.dp),
      style = MaterialTheme.typography.displayLarge, fontSize = 34.sp, textAlign = TextAlign.Center,
    )
    Text(body, modifier = Modifier.enterFade(200).padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))
    Row(Modifier.enterFade(260), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Meta("${profile?.strikes ?: 0} / 3 strikes")
      Meta(if (permanent) "Permanent" else "Suspended")
      Meta("Appeal ${profile?.appealStatus?.ifBlank { "not sent" } ?: "not sent"}")
    }
    Spacer(Modifier.height(24.dp))

    if (pending) {
      GlassCard(Modifier.fillMaxWidth().enterFade(320)) {
        Text("Appeal received", style = MaterialTheme.typography.titleMedium)
        Text(
          "The team has your appeal. Replies appear in Messages and your account is restored automatically if it is accepted.",
          color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
      }
    } else {
      GlassCard(Modifier.fillMaxWidth().enterFade(320)) {
        Text("Appeal this decision", style = MaterialTheme.typography.titleMedium)
        Text(
          "Explain what happened. A human reviews every appeal. Keep it short and honest.",
          color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(top = 4.dp),
        )
        OutlinedTextField(
          value = appeal, onValueChange = { appeal = it.take(1500) },
          placeholder = { Text("What happened?") },
          minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
          shape = RoundedCornerShape(16.dp),
        )
        Button(
          onClick = { vm.submitAppeal(appeal) },
          enabled = !ui.busy && appeal.trim().length >= 10,
          modifier = Modifier.fillMaxWidth().height(50.dp).padding(top = 12.dp),
          shape = RoundedCornerShape(16.dp),
        ) {
          if (ui.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
          else Text("Send appeal", fontWeight = FontWeight.Bold)
        }
      }
    }
    ui.error?.let {
      Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp), textAlign = TextAlign.Center)
    }
    TextButton(onClick = { vm.signOut() }, modifier = Modifier.padding(top = 8.dp)) {
      Text("Sign out", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(24.dp))
    Text(
      if (permanent) "Ban appeals are reviewed once every 24 hours." else "Suspensions are usually resolved within a day.",
      color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), fontSize = 11.sp,
    )
  }
}

@Composable
private fun Meta(text: String) {
  Text(
    text,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 5.dp),
    fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
fun LockedScreen(vm: MainViewModel, profile: UserProfile?) {
  Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
    Column(Modifier.padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      val lockEntrance = remember { Animatable(0.5f) }
      LaunchedEffect(Unit) {
        lockEntrance.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
      }
      val iconScale = lockEntrance.value
      Icon(
        Icons.Rounded.Lock, contentDescription = null,
        modifier = Modifier.size(52.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
        tint = MaterialTheme.colorScheme.primary,
      )
      Spacer(Modifier.height(16.dp))
      Text("App locked by the studio", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
      Text(
        (profile?.lockReason).orEmpty().ifBlank { "An administrator temporarily locked this account. Contact support to unlock it." },
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
      )
      Spacer(Modifier.height(22.dp))
      Button(onClick = { vm.refreshProfile() }, shape = RoundedCornerShape(16.dp)) { Text("Check again") }
      TextButton(onClick = { vm.signOut() }) { Text("Sign out") }
    }
  }
}

@Composable
fun AnnouncementScreen(title: String, body: String, emoji: String = "📣", onClose: () -> Unit) {
  Box(
    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(28.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(emoji, modifier = Modifier.enterFade(0), fontSize = 54.sp)
      Spacer(Modifier.height(14.dp))
      Text(title, modifier = Modifier.enterFade(90), style = MaterialTheme.typography.displayLarge, fontSize = 34.sp, textAlign = TextAlign.Center)
      Text(body, modifier = Modifier.enterFade(160).padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
      Spacer(Modifier.height(26.dp))
      Button(onClick = onClose, modifier = Modifier.enterFade(240).fillMaxWidth().height(52.dp), shape = RoundedCornerShape(18.dp)) {
        Text("Got it", fontWeight = FontWeight.Bold)
      }
    }
  }
}
