package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.StudiKitApiClient
import com.example.data.ProfileEffectPreset
import com.example.data.UserProfile
import com.example.data.UserSession
import com.example.notifications.NotificationHelper
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.components.PremiumNameText
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfileScreen(
  session: UserSession,
  profile: UserProfile?,
  isGuest: Boolean,
  darkMode: Boolean,
  hasUpdate: Boolean,
  profileEffects: List<ProfileEffectPreset>,
  onToggleDarkMode: (Boolean) -> Unit,
  onEditOnboarding: () -> Unit,
  onOpenLogin: () -> Unit,
  onSignOut: () -> Unit,
  onOpenReportIssue: () -> Unit,
  onOpenTelegram: () -> Unit,
  onRequestNotifications: () -> Unit,
  onCheckUpdates: () -> Unit,
  onOpenLeaderboardSettings: () -> Unit,
  onSaveDisplayName: (String) -> Unit,
  onSaveProfileStyle: (String, String) -> Unit,
  themeStyle: String = "",
  themeAccent: String = "",
  appIcon: String = "",
  onSelectTheme: (String) -> Unit = {},
  onSelectAccent: (String) -> Unit = {},
  onSelectIcon: (String) -> Unit = {},
  onOpenDownloads: () -> Unit = {},
  onOpenSupportChat: () -> Unit = {},
  onOpenFreeScreens: () -> Unit = {},
  freeScreenCount: Int = 0,
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  var showPremiumHub by remember { mutableStateOf(false) }
  val premium = profile?.hasPremiumAccess() == true

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Text("Profile", style = MaterialTheme.typography.headlineMedium)

    if (isGuest) {
      TactileCard(selected = true) {
        Text("Guest Preview Mode", style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          "Sign in with Mobile OTP or Google to save your progress, streaks, XP, and enrolled batches across web and Android.",
          style = MaterialTheme.typography.bodyMedium,
          color = scheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(14.dp))
        TactileButton(
          onClick = onOpenLogin,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_signin_button"),
        ) {
          Text("Sign In / Create Account", style = MaterialTheme.typography.labelLarge)
        }
      }
    } else {
      val displayName = profile?.displayName?.ifBlank { session.displayName } ?: session.displayName
      val initial = displayName.replace(Regex("^\\+91\\s*"), "").firstOrNull()?.uppercaseChar()?.toString() ?: "S"
      var showNameEditor by remember { mutableStateOf(false) }
      var nameDraft by remember(displayName) { mutableStateOf(displayName) }
      var selectedEffect by remember(profile?.profileEffect) { mutableStateOf(profile?.profileEffect ?: "none") }
      var selectedNameColor by remember(profile?.nameColor) { mutableStateOf(profile?.nameColor.orEmpty()) }

      TactileCard(selected = true) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .size(56.dp)
              .clip(CircleShape)
              .background(scheme.primary)
              .border(2.dp, scheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = initial,
              style = MaterialTheme.typography.headlineMedium,
              color = scheme.onPrimary,
            )
          }
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            PremiumNameText(
              text = displayName,
              profileEffect = profile?.profileEffect ?: "none",
              nameColor = profile?.nameColor.orEmpty(),
              premiumActive = profile?.hasPremiumAccess() == true,
              effects = profileEffects,
              fallback = scheme.onSurface,
              style = MaterialTheme.typography.titleLarge,
            )
            val sub = session.email.ifBlank {
              session.mobile.takeIf { it.isNotBlank() }?.let { "+91 $it" } ?: session.uid
            }
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "${session.provider.uppercase()} · ${(profile?.onboarding?.goal ?: "board").uppercase()}",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = scheme.onSurfaceVariant,
            )
            if (profile?.hasPremiumAccess() == true) {
              val expiry = profile.subscriptionExpiresAt
              val expiryText = if (expiry > 0L) {
                " · Active through " + SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(expiry))
              } else ""
              Text(
                text = (profile.premiumPlan.ifBlank { "Premium member" }) + expiryText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFFC5A24A),
              )
            }
          }
        }
      }
      if (profile?.hasPremiumAccess() == true) {
        TactileCard {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Premium appearance", style = MaterialTheme.typography.titleMedium)
            Text(
              "Choose an effect for your name across the app.",
              style = MaterialTheme.typography.bodySmall,
              color = scheme.onSurfaceVariant,
            )
            PremiumNameText(
              text = displayName,
              profileEffect = selectedEffect,
              nameColor = selectedNameColor,
              premiumActive = true,
              effects = profileEffects,
              fallback = scheme.onSurface,
              style = MaterialTheme.typography.titleLarge,
            )
            val effectOptions = listOf(
              "none" to "Classic",
              "gold" to "Gold",
              "ice" to "Ice",
              "rose" to "Rose",
            ) + profileEffects.map { it.id to it.name }
            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              effectOptions.distinctBy { it.first }.forEach { (id, label) ->
                TextButton(onClick = { selectedEffect = id }) {
                  Text(if (selectedEffect == id) "$label · Selected" else label)
                }
              }
            }
            Text("Optional name colour", style = MaterialTheme.typography.labelLarge)
            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              listOf(
                "" to "Effect",
                "#000000" to "Black",
                "#3659A7" to "Blue",
                "#2D6A4F" to "Green",
                "#8D3A58" to "Rose",
              ).forEach { (value, label) ->
                TextButton(onClick = { selectedNameColor = value }) {
                  Text(if (selectedNameColor == value) "$label · Selected" else label)
                }
              }
            }
            TactileButton(
              onClick = { onSaveProfileStyle(selectedEffect, selectedNameColor) },
              modifier = Modifier.fillMaxWidth().testTag("save_profile_style_button"),
            ) {
              Text("Save premium appearance", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
      TextButton(
        onClick = {
          nameDraft = displayName
          showNameEditor = true
        },
        modifier = Modifier.testTag("profile_change_name_button"),
      ) {
        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Change profile name")
      }
      if (showNameEditor) {
        AlertDialog(
          onDismissRequest = { showNameEditor = false },
          title = { Text("Change profile name") },
          text = {
            Column {
              OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it.take(40) },
                label = { Text("Display name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
              )
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                "Keep your name kind and respectful. Abusive names may lead to immediate suspension.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
              )
            }
          },
          confirmButton = {
            TextButton(
              enabled = nameDraft.trim().length >= 2,
              onClick = {
                onSaveDisplayName(nameDraft)
                showNameEditor = false
              },
            ) { Text("Save") }
          },
          dismissButton = { TextButton(onClick = { showNameEditor = false }) { Text("Cancel") } },
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        TactileCard(modifier = Modifier.weight(1f)) {
          Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.height(6.dp))
          Text("${profile?.gamification?.xp ?: 0}", style = MaterialTheme.typography.headlineSmall)
          Text("Total XP", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
        TactileCard(modifier = Modifier.weight(1f)) {
          Icon(Icons.Default.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.height(6.dp))
          Text("${profile?.gamification?.streakCurrent ?: 0}d", style = MaterialTheme.typography.headlineSmall)
          Text("Streak", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
      }

      TactileButton(
        onClick = onEditOnboarding,
        primary = false,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("edit_learning_plan_button"),
      ) {
        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Edit Batches & Learning Plan", style = MaterialTheme.typography.labelLarge)
      }

      TactileCard(
        onClick = onOpenLeaderboardSettings,
        modifier = Modifier.testTag("profile_leaderboard_card"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Default.Leaderboard, contentDescription = null)
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("Leaderboard visibility", style = MaterialTheme.typography.titleMedium)
            Text(
              if (profile?.leaderboardHidden == true) "Hidden from leaderboard (opted out)"
              else "Your profile is visible · Tap to opt out",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    TactileCard(
      onClick = { showPremiumHub = true },
      selected = premium,
      modifier = Modifier.testTag("profile_premium_studio_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.Palette, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Premium Studio", style = MaterialTheme.typography.titleMedium)
            if (!premium) {
              Spacer(modifier = Modifier.width(6.dp))
              Icon(Icons.Default.Lock, contentDescription = "Premium", modifier = Modifier.size(14.dp))
            }
          }
          Text(
            if (premium) "Themes, accent colours & app icons"
            else "Unlock 3D, Manga & Anime themes + app icons",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
      }
    }

    TactileCard(
      onClick = onOpenDownloads,
      modifier = Modifier.testTag("profile_downloads_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.Download, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("My Downloads", style = MaterialTheme.typography.titleMedium)
          Text(
            "Offline PDFs & lectures — private to StudiKitEZ",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
      }
    }

    TactileCard(
      onClick = onOpenSupportChat,
      modifier = Modifier.testTag("profile_live_chat_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.SupportAgent, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Live Chat & Feedback", style = MaterialTheme.typography.titleMedium)
          Text(
            "Chat with the team or send feedback instantly",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
      }
    }

    TactileCard(
      onClick = onOpenFreeScreens,
      selected = freeScreenCount > 0,
      modifier = Modifier.testTag("profile_free_screens_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Free Screens", style = MaterialTheme.typography.titleMedium)
          Text(
            if (freeScreenCount > 0) "$freeScreenCount live update${if (freeScreenCount == 1) "" else "s"} — no app update needed"
            else "Guides & mini-features, always up to date",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
      }
    }

    TactileCard(onClick = { onToggleDarkMode(!darkMode) }) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.DarkMode, contentDescription = null)
          Spacer(modifier = Modifier.width(12.dp))
          Column {
            Text("Inverted Black Theme", style = MaterialTheme.typography.titleMedium)
            Text(
              if (darkMode) "Black canvas · White ink" else "White canvas · Black ink",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
          }
        }
        Switch(
          checked = darkMode,
          onCheckedChange = onToggleDarkMode,
          modifier = Modifier.testTag("dark_mode_switch"),
          colors = SwitchDefaults.colors(
            checkedThumbColor = scheme.onPrimary,
            checkedTrackColor = scheme.primary,
          ),
        )
      }
    }

    TactileCard(
      onClick = onOpenTelegram,
      modifier = Modifier.testTag("profile_telegram_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.Send, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Telegram · @studikitesz", style = MaterialTheme.typography.titleMedium)
          Text(
            if (profile?.telegramVerified == true) "Verified via @Studikitesbot"
            else "Join group & tap to verify with @Studikitesbot",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
    }

    val notifAllowed = NotificationHelper.hasPermission(context)
    TactileCard(
      onClick = onRequestNotifications,
      modifier = Modifier.testTag("profile_notifications_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.Notifications, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Admin & Update Notifications", style = MaterialTheme.typography.titleMedium)
          Text(
            if (notifAllowed) "Enabled for admin alerts & updates" else "Tap to allow notification alerts",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
    }

    TactileCard(
      onClick = onOpenReportIssue,
      modifier = Modifier.testTag("profile_report_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.BugReport, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Report an Issue", style = MaterialTheme.typography.titleMedium)
          Text(
            "Report broken videos, missing PDFs, or app bugs",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
    }

    TactileCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.Widgets, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Home Screen Streak Widget", style = MaterialTheme.typography.titleMedium)
          Text(
            "Long-press your home screen -> Widgets -> StudiKitEZ Streak to pin your daily streak & XP.",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
    }

    var showQr by remember { mutableStateOf(false) }
    val uid = session.uid.ifBlank { profile?.uid.orEmpty() }
    val qrPayload = if (uid.isBlank()) "" else Uri.Builder()
      .scheme("https")
      .authority(Uri.parse(StudiKitApiClient.SITE_BASE).authority)
      .appendPath("profile.html")
      .appendQueryParameter("uid", uid)
      .build()
      .toString()
    TactileCard(onClick = { showQr = true }) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.QrCode, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column {
          Text("QR Share (Profile)", style = MaterialTheme.typography.titleMedium)
          Text(
            "Show your profile QR in-app",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
    }
    if (showQr) {
      AlertDialog(
        onDismissRequest = { showQr = false },
        title = { Text("Your Profile QR") },
        text = {
          Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(qrPayload.ifBlank { "Not signed in" }, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(8.dp))
            val bmp = generateQrBitmap(qrPayload)
            if (bmp != null) {
              Image(bitmap = bmp.asImageBitmap(), contentDescription = "QR", modifier = Modifier.size(220.dp))
            } else {
              Text("QR unavailable", color = scheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(8.dp))
            TactileButton(onClick = {
              val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
              cm.setPrimaryClip(android.content.ClipData.newPlainText("profile", qrPayload))
            }, modifier = Modifier.fillMaxWidth()) { Text("Copy profile link") }
          }
        },
        confirmButton = { TextButton(onClick = { showQr = false }) { Text("Close") } },
      )
    }
    TactileCard(
      onClick = {
        val options = GmsBarcodeScannerOptions.Builder()
          .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
          .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
          .addOnSuccessListener { barcode ->
            val raw = barcode.rawValue.orEmpty().trim()
            val uri = runCatching { Uri.parse(raw) }.getOrNull()
            val siteHost = Uri.parse(StudiKitApiClient.SITE_BASE).host
            val target = when {
              uri?.scheme == "https" && uri.host == siteHost && uri.path.orEmpty().startsWith("/profile") -> raw
              raw.matches(Regex("[A-Za-z0-9_-]{1,128}")) ->
                "${StudiKitApiClient.SITE_BASE}/profile.html?uid=${Uri.encode(raw)}"
              else -> null
            }
            if (target != null) {
              runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                .onFailure { Toast.makeText(context, "Could not open this profile", Toast.LENGTH_SHORT).show() }
            } else {
              Toast.makeText(context, "This QR code is not a StudiKitEZ profile", Toast.LENGTH_SHORT).show()
            }
          }
          .addOnCanceledListener { }
          .addOnFailureListener {
            Toast.makeText(context, "QR scanner unavailable. Update Google Play services and try again.", Toast.LENGTH_LONG).show()
          }
      },
      modifier = Modifier.testTag("profile_scan_qr_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.QrCode, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column {
          Text("Scan a profile QR", style = MaterialTheme.typography.titleMedium)
          Text("Uses the Google scanner; no camera permission required", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
      }
    }

    TactileCard(
      onClick = {
        runCatching {
          context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(StudiKitApiClient.SITE_BASE)))
        }
      },
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.OpenInBrowser, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column {
          Text("Open StudiKitEZ Web", style = MaterialTheme.typography.titleMedium)
          Text(
            "studikitesz.pages.dev",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
    }

    TactileCard(
      selected = hasUpdate,
      onClick = onCheckUpdates,
      modifier = Modifier.testTag("profile_version_card"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Default.SystemUpdate, contentDescription = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (hasUpdate) "New App Version Available" else "App Version v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.titleMedium,
          )
          Text(
            text = if (hasUpdate) "Tap to view update details & download" else "Build ${BuildConfig.VERSION_CODE} · Tap to check for updates",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }
    }

    if (!isGuest) {
      Spacer(modifier = Modifier.height(6.dp))
      TactileButton(
        onClick = onSignOut,
        primary = false,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("sign_out_button"),
      ) {
        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Sign Out", style = MaterialTheme.typography.labelLarge)
      }
    }

    if (showPremiumHub) {
      PremiumHubDialog(
        themeStyle = themeStyle,
        themeAccent = themeAccent,
        appIcon = appIcon,
        premium = premium,
        onSelectTheme = onSelectTheme,
        onSelectAccent = onSelectAccent,
        onSelectIcon = onSelectIcon,
        onDismiss = { showPremiumHub = false },
        onUpgrade = {
          showPremiumHub = false
          runCatching {
            context.startActivity(
              Intent(Intent.ACTION_VIEW, Uri.parse("${StudiKitApiClient.SITE_BASE}/premium"))
            )
          }.onFailure {
            Toast.makeText(context, "Open studikitesz.pages.dev to upgrade", Toast.LENGTH_SHORT).show()
          }
        },
      )
    }
  }
}


private fun generateQrBitmap(content: String): android.graphics.Bitmap? {
  if (content.isBlank()) return null
  return try {
    val hints = java.util.EnumMap<com.google.zxing.EncodeHintType, Any>(com.google.zxing.EncodeHintType::class.java)
    hints[com.google.zxing.EncodeHintType.MARGIN] = 1
    val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(content, com.google.zxing.BarcodeFormat.QR_CODE, 512, 512, hints)
    val w = matrix.width
    val h = matrix.height
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.RGB_565)
    for (x in 0 until w) for (y in 0 until h) {
      bmp.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
    bmp
  } catch (e: Exception) { null }
}
