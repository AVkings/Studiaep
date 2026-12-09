package com.studikitez.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studikitez.app.data.NameEffect
import com.studikitez.app.data.ThemeSpec
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.Avatar
import com.studikitez.app.ui.components.EmptyState
import com.studikitez.app.ui.components.GlassCard
import com.studikitez.app.ui.components.Pill
import com.studikitez.app.ui.components.SectionTitle
import com.studikitez.app.ui.components.enterFade
import com.studikitez.app.ui.components.relativeTime
import com.studikitez.app.ui.theme.EffectText
import com.studikitez.app.ui.theme.ThemeCatalog

@Composable
fun ProfileScreen(
  vm: MainViewModel,
  onAppearance: () -> Unit,
  onPremium: () -> Unit,
  onNotifications: () -> Unit,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val profile = ui.profile
  val context = LocalContext.current

  AuroraBackground {
    LazyColumn(
      Modifier.fillMaxSize(),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(Modifier.enterFade(0), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text("You", style = MaterialTheme.typography.displayLarge, fontSize = 38.sp)
            Text("Your identity across app and website.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp)
          }
          if (ui.unread > 0) {
            Box(
              Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onNotifications),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Notifications, contentDescription = "Notifications", modifier = Modifier.size(20.dp))
            }
          }
        }
      }

      item {
        GlassCard(Modifier.fillMaxWidth().enterFade(50)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(
              name = profile?.displayName ?: ui.session.name,
              photo = profile?.photo ?: ui.session.photo,
              size = 62.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
              EffectText(
                text = profile?.displayName ?: ui.session.name.ifBlank { "Learner" },
                effectId = if (profile?.hasPremium == true) profile.profileEffect else "none",
                design = ui.design,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 21.sp),
              )
              Text(
                profile?.email?.takeIf { it.isNotBlank() }
                  ?: profile?.mobile?.takeIf { it.isNotBlank() }?.let { "+91 $it" }
                  ?: ui.session.email.ifBlank { if (ui.session.mobile.isNotBlank()) "+91 ${ui.session.mobile}" else "" },
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
              )
              Spacer(Modifier.height(6.dp))
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (profile?.hasPremium == true) Pill("Premium", filled = true)
                if (profile?.isStaff == true) Pill("Studio")
                Pill("${profile?.strikes ?: 0}/3 strikes")
              }
            }
          }
          Spacer(Modifier.height(16.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("${profile?.xp ?: 0}", "XP", Modifier.weight(1f))
            Stat("${profile?.streak ?: 0}", "Streak", Modifier.weight(1f))
            Stat("${profile?.batches?.size ?: 0}", "Batches", Modifier.weight(1f))
          }
        }
      }

      item {
        GlassCard(Modifier.fillMaxWidth().enterFade(100), onClick = onAppearance) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
              Text("Theme studio", style = MaterialTheme.typography.titleMedium)
              Text("Themes, name effects and app icons", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            Pill("Open", filled = true)
          }
          Spacer(Modifier.height(12.dp))
          Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeCatalog.themes(ui.design).take(13).forEach { theme ->
              ThemeSwatch(theme, selected = theme.id == ui.themeId) { vm.setTheme(theme.id) }
            }
          }
        }
      }

      item {
        GlassCard(Modifier.fillMaxWidth().enterFade(150), onClick = onPremium) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
              Text(if (profile?.hasPremium == true) "Premium active" else "Premium", style = MaterialTheme.typography.titleMedium)
              Text(
                if (profile?.hasPremium == true) "All effects, frames and badges unlocked"
                else "Name effects, frames, badges and icon packs",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
              )
            }
            Pill(if (profile?.hasPremium == true) "Active" else "Explore", filled = profile?.hasPremium == true)
          }
        }
      }

      item {
        GlassCard(
          Modifier.fillMaxWidth().enterFade(200), padding = 14.dp,
          onClick = { vm.toast("Open the Messages tab to reach the studio team") },
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text("Studio support", style = MaterialTheme.typography.titleMedium, fontSize = 14.sp, modifier = Modifier.weight(1f))
          }
        }
      }

      item {
        GlassCard(Modifier.fillMaxWidth().enterFade(250), padding = 14.dp, onClick = {
          runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/studikitesz")))
          }
        }) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Send, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
              Text("Telegram community", style = MaterialTheme.typography.titleMedium, fontSize = 14.sp)
              Text("Announcements and study groups", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp)
            }
          }
        }
      }

      item {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center) {
          TextButton(onClick = { vm.signOut() }) {
            Text("Sign out", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
          }
        }
      }

      item {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
          Text("StudiKitEZ · v${com.studikitez.app.data.ApiClient.VERSION}", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), fontSize = 10.sp)
          Text(
            "One account, synced with the website.",
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), fontSize = 9.5.sp,
          )
        }
      }
      item { Spacer(Modifier.height(20.dp)) }
    }
  }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
  Box(
    modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
      .padding(vertical = 10.dp, horizontal = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(value, fontWeight = FontWeight.Black, fontSize = 17.sp)
      Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)
    }
  }
}

@Composable
fun ThemeSwatch(theme: ThemeSpec, selected: Boolean, onClick: () -> Unit) {
  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
    Box(
      Modifier.size(42.dp).clip(CircleShape)
        .background(Color(theme.bg))
        .border(2.dp, Color(theme.accent), CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(theme.accent), modifier = Modifier.size(17.dp))
    }
    Text(theme.name, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp), maxLines = 1)
  }
}

private data class BuiltInIcon(val id: String, val name: String, val note: String)

@Composable
fun ThemeStudioScreen(vm: MainViewModel, onBack: () -> Unit, onPremium: () -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val profile = ui.profile
  val premium = profile?.hasPremium == true
  val themes = ThemeCatalog.themes(ui.design)
  val effects = ThemeCatalog.effects(ui.design)
  val icons = listOf(
    BuiltInIcon("default", "Ink", "Classic black"),
    BuiltInIcon("gold", "Gold", "Warm studio gold"),
    BuiltInIcon("ice", "Ice", "Cool glacier blue"),
    BuiltInIcon("rose", "Rose", "Soft rose quartz"),
  )

  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
      Column(Modifier.weight(1f)) {
        Text("Theme studio", style = MaterialTheme.typography.titleLarge)
        Text("Make ${ui.theme.name} yours", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp)
      }
      if (!premium) Pill("Premium effects", onClick = onPremium)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
      Spacer(Modifier.height(8.dp))
      GlassCard(Modifier.fillMaxWidth().enterFade(0)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Avatar(name = profile?.displayName ?: ui.session.name, photo = profile?.photo ?: ui.session.photo, size = 46.dp)
          Spacer(Modifier.width(12.dp))
          Column(Modifier.weight(1f)) {
            EffectText(
              text = profile?.displayName ?: ui.session.name.ifBlank { "Your name" },
              effectId = if (premium) profile?.profileEffect ?: "none" else "none",
              design = ui.design,
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              "This is how you appear in messages and community.",
              color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp,
            )
          }
          if (premium) Icon(Icons.Rounded.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
      }

      Spacer(Modifier.height(18.dp))
      SectionTitle("Themes", "${themes.size} available", null)
      Spacer(Modifier.height(10.dp))
      val columns = 3
      themes.chunked(columns).forEachIndexed { rowIndex, row ->
        Row(Modifier.fillMaxWidth().enterFade(rowIndex * 50), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          row.forEach { theme ->
            val on = theme.id == ui.themeId
            GlassCard(
              Modifier.weight(1f),
              padding = 10.dp,
              onClick = { vm.setTheme(theme.id) },
            ) {
              Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp))
                  .background(Color(theme.bg))
                  .border(1.5.dp, Color(theme.accent), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.BottomStart,
              ) {
                if (on) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(theme.accent), modifier = Modifier.padding(6.dp).size(16.dp))
              }
              Text(theme.name, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            }
          }
          repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(10.dp))
      }

      Spacer(Modifier.height(8.dp))
      SectionTitle("Name effects", if (premium) "Tap to preview" else "Premium", if (!premium) onPremium else null)
      Spacer(Modifier.height(10.dp))
      effects.chunked(2).forEachIndexed { rowIndex, row ->
        Row(Modifier.fillMaxWidth().enterFade(rowIndex * 50), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          row.forEach { effect ->
            EffectTile(
              effect = effect,
              active = (profile?.profileEffect ?: "none") == effect.id,
              locked = !premium && effect.id != "none",
              design = ui.design,
              modifier = Modifier.weight(1f),
              onClick = { vm.setNameEffect(effect.id) },
            )
          }
          if (row.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
      }

      Spacer(Modifier.height(8.dp))
      SectionTitle("App icon", "Launcher", null)
      Spacer(Modifier.height(10.dp))
      icons.chunked(2).forEachIndexed { rowIndex, row ->
        Row(Modifier.fillMaxWidth().enterFade(rowIndex * 50), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          row.forEach { icon ->
            GlassCard(
              Modifier.weight(1f), padding = 12.dp,
              onClick = { vm.changeIconPack(icon.id) },
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                  Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Text("S", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                  Text(icon.name, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                  Text(icon.note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp, maxLines = 1)
                }
              }
            }
          }
          if (row.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
      }

      Spacer(Modifier.height(8.dp))
      GlassCard(Modifier.fillMaxWidth().enterFade(120)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Spacer(Modifier.width(10.dp))
          Column(Modifier.weight(1f)) {
            Text("Saved automatically", style = MaterialTheme.typography.titleMedium, fontSize = 13.sp)
            Text(
              "Your theme and icon follow your account. The studio can add new themes from the website and they appear here.",
              color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp,
            )
          }
        }
      }
      Spacer(Modifier.height(30.dp))
    }
  }
}

@Composable
private fun EffectTile(
  effect: NameEffect,
  active: Boolean,
  locked: Boolean,
  design: com.studikitez.app.data.DesignCatalog?,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  GlassCard(modifier, padding = 12.dp, onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      EffectText(
        text = effect.name,
        effectId = effect.id,
        design = design,
        style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
        modifier = Modifier.weight(1f),
      )
      if (locked) Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
      else if (active) Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
    }
    Text(
      when (effect.animation) {
        "pulse" -> "Glow pulse"
        "shimmer" -> "Soft shine"
        else -> "Classic"
      },
      color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp, modifier = Modifier.padding(top = 3.dp),
    )
  }
}

@Composable
fun PremiumScreen(vm: MainViewModel, onBack: () -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val profile = ui.profile
  val context = LocalContext.current
  val perks = listOf(
    Triple("✨", "Animated name effects", "Shine, glow and colour names everywhere."),
    Triple("🖼️", "Frames and badges", "Stand out on the leaderboard and in community posts."),
    Triple("🎨", "Icon packs", "Change the launcher icon to match your theme."),
    Triple("📣", "Priority support", "Your studio messages are answered first."),
  )

  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
      Text("Premium", style = MaterialTheme.typography.titleLarge)
    }
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(Modifier.height(16.dp))
      Box(
        Modifier.size(88.dp).clip(CircleShape)
          .background(MaterialTheme.colorScheme.primary)
          .enterFade(0),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(40.dp))
      }
      Spacer(Modifier.height(18.dp))
      Text(
        if (profile?.hasPremium == true) "You're Premium" else "Stand out, quietly",
        modifier = Modifier.enterFade(70),
        style = MaterialTheme.typography.displayLarge, fontSize = 34.sp, textAlign = TextAlign.Center,
      )
      Text(
        if (profile?.hasPremium == true) "Everything below is already active on your account."
        else "Premium is included with studio memberships. Ask the team to activate it for your account.",
        modifier = Modifier.enterFade(130).padding(top = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(24.dp))

      perks.forEachIndexed { index, (emoji, title, body) ->
        GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp).enterFade(index * 60)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 22.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
              Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp)
              Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
          }
        }
      }

      Spacer(Modifier.height(14.dp))
      Button(
        onClick = {
          runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/studikitesz"))) }
        },
        modifier = Modifier.enterFade(280).fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(18.dp),
      ) {
        Text(
          if (profile?.hasPremium == true) "Open the studio channel" else "Request Premium on Telegram",
          fontWeight = FontWeight.Bold,
        )
      }
      Text(
        "Premium never changes your study data. It only changes how you look.",
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp),
      )
      Spacer(Modifier.height(30.dp))
    }
  }
}

@Composable
fun NotificationsScreen(vm: MainViewModel, onBack: () -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()

  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
      Column(Modifier.weight(1f)) {
        Text("Notifications", style = MaterialTheme.typography.titleLarge)
        Text(
          if (ui.unread > 0) "${ui.unread} unread" else "You're all caught up",
          color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp,
        )
      }
      if (ui.unread > 0) {
        TextButton(onClick = { vm.markNotificationsRead() }) { Text("Mark all read") }
      }
    }

    if (ui.notifications.isEmpty()) {
      EmptyState("🔔", "Nothing yet", "New lessons, messages and studio announcements appear here even when the app is closed.")
    } else {
      LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        itemsIndexed(ui.notifications) { index, item ->
          GlassCard(
            Modifier.fillMaxWidth().enterFade(index * 35),
            padding = 14.dp,
            onClick = { vm.markNotificationsRead(item.id) },
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                Modifier.size(40.dp).clip(CircleShape).background(
                  if (item.superNotification) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                  else MaterialTheme.colorScheme.surfaceVariant
                ),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  when {
                    item.kind.contains("live") -> "🔴"
                    item.kind.contains("message") || item.kind.contains("dm") -> "💬"
                    item.kind.contains("community") || item.kind.contains("post") -> "🌱"
                    item.superNotification -> "📣"
                    else -> "🔔"
                  },
                  fontSize = 17.sp,
                )
              }
              Spacer(Modifier.width(12.dp))
              Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text(
                    item.title, style = MaterialTheme.typography.titleMedium, fontSize = 13.5.sp,
                    fontWeight = if (item.read) FontWeight.SemiBold else FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false),
                  )
                  if (!item.read) {
                    val t = rememberInfiniteTransition(label = "unread-${item.id}")
                    val alpha by t.animateFloat(
                      0.4f, 1f,
                      infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
                      label = "dot",
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = alpha)))
                  }
                }
                Text(
                  item.body, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.5.sp,
                  maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Text(
                  relativeTime(item.at),
                  color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 9.5.sp,
                  modifier = Modifier.padding(top = 3.dp),
                )
              }
            }
          }
        }
        item { Spacer(Modifier.height(24.dp)) }
      }
    }
  }
}
