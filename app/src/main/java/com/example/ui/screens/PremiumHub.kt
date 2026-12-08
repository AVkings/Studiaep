package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.LAUNCHER_ICONS
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.theme.ACCENTS
import com.example.ui.theme.APP_THEMES
import com.example.ui.theme.appThemeStyle

private val PREMIUM_PERKS = listOf(
    "Unlock 3D Pop, Manga, Anime & Spotlight motion styles",
    "Pick a premium launcher icon for the app drawer",
    "Animated name effects & profile tags",
    "Priority live chat with the StudiKitEZ team",
    "Early access to new widgets, viewers & features",
)

@Composable
fun PremiumHubDialog(
  themeStyle: String,
  themeAccent: String,
  appIcon: String,
  premium: Boolean,
  onSelectTheme: (String) -> Unit,
  onSelectAccent: (String) -> Unit,
  onSelectIcon: (String) -> Unit,
  onDismiss: () -> Unit,
  onUpgrade: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var hint by remember { mutableStateOf<String?>(null) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth(0.94f)
        .padding(vertical = 24.dp),
    ) {
      TactileCard(selected = true) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text("Premium Studio", style = MaterialTheme.typography.titleLarge)
              Text(
                if (premium) "Everything is unlocked" else "Make StudiKitEZ truly yours",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
              )
            }
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Close premium studio")
          }
        }

        Column(
          modifier = Modifier
            .height(520.dp)
            .verticalScroll(rememberScrollState()),
        ) {
          Spacer(modifier = Modifier.height(10.dp))
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(18.dp))
              .background(scheme.primaryContainer)
              .border(1.5.dp, scheme.primary, RoundedCornerShape(18.dp))
              .padding(14.dp),
          ) {
            Column {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  if (premium) Icons.Default.CheckCircle else Icons.Default.Star,
                  contentDescription = null,
                  tint = scheme.onPrimaryContainer,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (premium) "YOU'VE UNLOCKED EVERYTHING" else "PREMIUM PERKS",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color = scheme.onPrimaryContainer,
                )
              }
              Spacer(modifier = Modifier.height(8.dp))
              PREMIUM_PERKS.forEach { perk ->
                Row(
                  modifier = Modifier.padding(vertical = 3.dp),
                  verticalAlignment = Alignment.Top,
                ) {
                  Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(15.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(perk, style = MaterialTheme.typography.bodySmall, color = scheme.onPrimaryContainer)
                }
              }
              if (!premium) {
                Spacer(modifier = Modifier.height(10.dp))
                TactileButton(
                  onClick = onUpgrade,
                  modifier = Modifier.fillMaxWidth().testTag("premium_upgrade_button"),
                ) {
                  Text("Unlock Premium", style = MaterialTheme.typography.labelLarge)
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))
          SectionHeader("APP THEME", "Each skin changes corners, depth & colour.")
          Spacer(modifier = Modifier.height(8.dp))
          APP_THEMES.forEach { style ->
            val locked = style.premium && !premium
            val selected = themeStyle == style.id
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) scheme.primaryContainer else Color.Transparent)
                .border(
                  width = if (selected) 1.5.dp else 1.dp,
                  color = if (selected) scheme.primary else scheme.outline,
                  shape = RoundedCornerShape(14.dp),
                )
                .clickable {
                  if (locked) {
                    hint = "“${style.name}” is a premium theme."
                  } else {
                    hint = null
                    onSelectTheme(style.id)
                  }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(style.glyph, style = MaterialTheme.typography.titleMedium)
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  style.name,
                  style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  ),
                )
                Text(style.tagline, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
              }
              if (locked) {
                Icon(Icons.Default.Lock, contentDescription = "Premium", modifier = Modifier.size(16.dp))
              } else if (selected) {
                Icon(Icons.Default.CheckCircle, contentDescription = "Selected", modifier = Modifier.size(18.dp))
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))
          SectionHeader("INK SHADE", "Monochrome shades only — the brand stays black & white.")
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ACCENTS.forEach { accent ->
              val selected = themeAccent == accent.id
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                  modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(accent.light)
                    .border(
                      width = if (selected) 3.dp else 1.dp,
                      color = if (selected) scheme.onSurface else scheme.outline,
                      shape = CircleShape,
                    )
                    .clickable {
                      hint = null
                      onSelectAccent(accent.id)
                    },
                  contentAlignment = Alignment.Center,
                ) {
                  if (selected) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(18.dp))
                  }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(accent.name, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))
          SectionHeader("LAUNCHER ICON", "Changes the icon in your app drawer. It applies when you leave the app.")
          Spacer(modifier = Modifier.height(8.dp))
          LAUNCHER_ICONS.forEach { icon ->
            val locked = icon.premium && !premium
            val selected = appIcon.ifBlank { "none" } == icon.id
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) scheme.primaryContainer else Color.Transparent)
                .border(
                  width = if (selected) 1.5.dp else 1.dp,
                  color = if (selected) scheme.primary else scheme.outline,
                  shape = RoundedCornerShape(14.dp),
                )
                .clickable {
                  if (locked) {
                    hint = "“${icon.name}” launcher icon is premium."
                  } else {
                    hint = null
                    onSelectIcon(icon.id)
                  }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(icon.name, style = MaterialTheme.typography.titleSmall)
                Text(icon.description, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
              }
              if (locked) {
                Icon(Icons.Default.Lock, contentDescription = "Premium", modifier = Modifier.size(16.dp))
              } else if (selected) {
                Icon(Icons.Default.CheckCircle, contentDescription = "Selected", modifier = Modifier.size(18.dp))
              }
            }
          }

          hint?.let {
            Spacer(modifier = Modifier.height(10.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = scheme.error)
            Text(
              "Premium unlocks it instantly. Tap Unlock Premium above.",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
          }

          Spacer(modifier = Modifier.height(18.dp))
          Text("LIVE PREVIEW", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
          Spacer(modifier = Modifier.height(8.dp))
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(appThemeStyle(themeStyle).corner))
              .background(scheme.surfaceVariant)
              .border(2.dp, scheme.outline, RoundedCornerShape(appThemeStyle(themeStyle).corner))
              .padding(14.dp),
          ) {
            Column {
              Text(
                "Ready for today's lesson?",
                style = MaterialTheme.typography.titleMedium,
              )
              Spacer(modifier = Modifier.height(10.dp))
              TactileButton(onClick = { }, height = 42.dp, modifier = Modifier.fillMaxWidth()) {
                Text("Continue learning", style = MaterialTheme.typography.labelLarge)
              }
            }
          }
          Spacer(modifier = Modifier.height(20.dp))
        }
      }
    }
  }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
  val scheme = MaterialTheme.colorScheme
  Column {
    Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
  }
}

/**
 * One-time welcome for premium members, shown after sign-in so they immediately
 * discover everything their subscription unlocked.
 */
@Composable
fun PremiumWelcomeDialog(onDismiss: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Dialog(onDismissRequest = onDismiss) {
    TactileCard(selected = true) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Column {
          Text("Welcome to Premium", style = MaterialTheme.typography.titleLarge)
          Text(
            "Your account has every StudiKitEZ feature unlocked.",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
      Spacer(modifier = Modifier.height(14.dp))
      PREMIUM_PERKS.forEach { perk ->
        Row(
          modifier = Modifier.padding(vertical = 4.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(perk, style = MaterialTheme.typography.bodyMedium)
        }
      }
      Spacer(modifier = Modifier.height(16.dp))
      TactileButton(
        onClick = onDismiss,
        modifier = Modifier.fillMaxWidth().testTag("premium_welcome_dismiss"),
      ) {
        Text("Let's go", style = MaterialTheme.typography.labelLarge)
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        "Open Profile → Premium Studio anytime to change your theme, accent and launcher icon.",
        style = MaterialTheme.typography.labelSmall,
        color = scheme.onSurfaceVariant,
      )
    }
  }
}
