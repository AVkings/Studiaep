package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import studikitesz.avkings.app.core.Themes
import studikitesz.avkings.app.model.NameEffect
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.EffectText
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.SectionHeader
import studikitesz.avkings.app.ui.components.StudioCard
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(user: User?, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val scope = rememberCoroutineScope()
    val themeId by container.prefs.themeId.collectAsState()
    val pack by container.prefs.premiumPack.collectAsState()
    var showThemes by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var effects by remember { mutableStateOf<List<NameEffect>>(emptyList()) }
    var showEffects by remember { mutableStateOf(false) }
    var showRanks by remember { mutableStateOf(false) }
    var showNotices by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var showRooms by remember { mutableStateOf(false) }
    var showTimetable by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { NameEffect.list(container.api.design()) }.onSuccess { effects = it }
    }

    if (showRanks) {
        LeaderboardScreen(user = user, onBack = { showRanks = false })
        return
    }
    if (showNotices) {
        NotificationsScreen(onBack = { showNotices = false })
        return
    }
    if (showDownloads) {
        DownloadsScreen(onBack = { showDownloads = false })
        return
    }
    if (showAi) {
        AiTutorScreen(onBack = { showAi = false })
        return
    }
    if (showRooms) {
        StudyRoomsScreen(user = user, onBack = { showRooms = false })
        return
    }
    if (showTimetable) {
        val batchId = user?.mainBatch?.takeIf { it.isNotBlank() }
            ?: user?.batches?.firstOrNull().orEmpty()
        if (batchId.isNotBlank()) {
            TimetableScreen(
                batch = studikitesz.avkings.app.model.Batch(id = batchId, title = "My batch", thumbnail = ""),
                onBack = { showTimetable = false },
            )
            return
        }
    }
    if (edit) {
        EditProfileDialog(
            user = user,
            onDismiss = { edit = false },
            onSaved = onSignOut,
        )
    }

    val premium = user?.premium == true || user?.isAdmin == true
    val activeEffect = effects.firstOrNull { it.id == user?.profileEffect }
    val nameColor = runCatching {
        if (activeEffect?.startColor?.startsWith("#") == true) Color(android.graphics.Color.parseColor(activeEffect.startColor)) else colors.ink
    }.getOrDefault(colors.ink)

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.x4),
    ) {
        Spacer(Modifier.height(Spacing.x3))
        Text("Profile", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
        Spacer(Modifier.height(Spacing.x3))

        if (pack == "manga") {
            MangaBanner(height = 84)
            Spacer(Modifier.height(Spacing.x3))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarBubble(user = user, size = 72.dp)
            Column(Modifier.padding(start = Spacing.x4).weight(1f)) {
                EffectText(
                    text = user?.name?.ifBlank { "Learner" } ?: "Learner",
                    effect = activeEffect,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    ("@" + (user?.username ?: "")).ifBlank { user?.email.orEmpty() },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                if (premium) {
                    Spacer(Modifier.height(Spacing.x1))
                    Pill(text = if (user?.isAdmin == true) "Admin" else "Premium", selected = true)
                }
            }
            Text(
                "Edit",
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink,
                modifier = Modifier.bounceClick { edit = true }.padding(Spacing.x2),
            )
        }

        if (!user?.bio.isNullOrBlank()) {
            Spacer(Modifier.height(Spacing.x2))
            Text(
                user?.bio.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }

        Spacer(Modifier.height(Spacing.x4))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.x2)) {
            StatTile("XP", (user?.xp ?: 0).toString(), Modifier.weight(1f))
            StatTile("Streak", "${user?.streak ?: 0}d", Modifier.weight(1f))
            StatTile("Strikes", "${user?.strikes ?: 0}/3", Modifier.weight(1f))
        }

        Spacer(Modifier.height(Spacing.x4))
        SectionHeader(
            title = "Appearance packs",
            trailing = if (premium) "All unlocked" else "3 free",
        )
        Spacer(Modifier.height(Spacing.x2))
        StudioCard(Modifier.fillMaxWidth()) {
            Text(
                "The first three packs are free. Manga, 3D, Bubble and Pixar need Premium. " +
                    "The main screens stay black and white.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(Spacing.x3))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                val packs = listOf(
                    "mono" to "Mono",
                    "paper" to "Paper",
                    "noir" to "Noir",
                    "manga" to "Manga",
                    "3d" to "3D",
                    "bubble" to "Bubble",
                    "pixar" to "Pixar",
                )
                packs.forEachIndexed { index, entry ->
                    val locked = index >= 3 && !premium
                    Pill(
                        text = entry.second + if (locked) " · premium" else "",
                        selected = pack == entry.first,
                        onClick = {
                            if (locked) {
                                container.banner.value = "This pack is for Premium members."
                            } else {
                                container.prefs.setPremiumPack(entry.first)
                                // Packs also swap the launcher icon.
                                studikitesz.avkings.app.core.IconSwitcher.apply(context, entry.first)
                            }
                        },
                    )
                }
            }
        }

        if (effects.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.x4))
            SectionHeader(
                title = "Name effects",
                trailing = if (showEffects) "Hide" else "Choose",
                onTrailing = { showEffects = !showEffects },
            )
            Spacer(Modifier.height(Spacing.x2))
            StudioCard(Modifier.fillMaxWidth()) {
                Text(
                    "The top 3 effects are free. The rest are for Premium members.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                if (showEffects) {
                    Spacer(Modifier.height(Spacing.x2))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                        verticalArrangement = Arrangement.spacedBy(Spacing.x2),
                    ) {
                        effects.forEachIndexed { index, effect ->
                            val locked = index >= 3 && !premium
                            val selected = user?.profileEffect == effect.id
                            val tint = runCatching {
                                Color(android.graphics.Color.parseColor(effect.startColor))
                            }.getOrDefault(colors.ink)
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(Radii.pill))
                                    .background(if (selected) colors.ink else colors.surface)
                                    .border(1.dp, colors.divider, RoundedCornerShape(Radii.pill))
                                    .bounceClick {
                                        if (locked) {
                                            container.banner.value = "This effect is for Premium members."
                                        } else {
                                            scope.launch {
                                                runCatching {
                                                    container.api.customize(
                                                        JSONObject().put("profileEffect", effect.id)
                                                    )
                                                }.onSuccess { onSignOut() }
                                                    .onFailure { container.banner.value = it.message ?: "Could not save." }
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
                                Text(
                                    "  ${effect.name}" + if (locked) " · premium" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) colors.inverse else colors.ink,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.x4))
        SectionHeader(
            title = "Appearance",
            trailing = if (showThemes) "Hide" else "Change",
            onTrailing = { showThemes = !showThemes },
        )
        Spacer(Modifier.height(Spacing.x2))
        if (showThemes) {
            StudioCard(Modifier.fillMaxWidth()) {
                val serverThemes by container.prefs.serverThemes.collectAsState()
                val allThemes = Themes.merged(serverThemes)
                Text(
                    "${allThemes.size} themes${if (serverThemes.isNotEmpty()) " — including new ones published by an admin" else ""}. The interface stays black and white.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(Spacing.x3))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                    verticalArrangement = Arrangement.spacedBy(Spacing.x2),
                ) {
                    allThemes.forEach { theme ->
                        val selected = theme.id == themeId
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(Radii.pill))
                                .background(if (selected) colors.ink else colors.surface)
                                .border(1.dp, colors.divider, RoundedCornerShape(Radii.pill))
                                .bounceClick(scaleTo = 0.94f) { container.prefs.setTheme(theme.id) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(theme.background))
                                    .border(1.dp, Color(theme.ink), CircleShape),
                            )
                            Text(
                                "  ${theme.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) colors.inverse else colors.ink,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.x4))
        SectionHeader(title = "Your account")
        Spacer(Modifier.height(Spacing.x2))
        StudioCard(Modifier.fillMaxWidth()) {
            LinkRow("Leaderboard", "See your rank") { showRanks = true }
            LinkRow("Notifications", "Admin and system messages") { showNotices = true }
            LinkRow("Downloads", "Saved inside the app") { showDownloads = true }
            LinkRow("AI Tutor", "Solver, notes, summaries and voice tutor") { showAi = true }
            LinkRow("Study Rooms", "Chat and focus with other learners") { showRooms = true }
            LinkRow("Time Table", "Schedule for your batch") { showTimetable = true }
            LinkRow("Join Telegram", "Get updates from the bot") { openTelegram(context) }
            LinkRow("Home screen widget", "Show XP and streak on your home screen") {
                val pinned = studikitesz.avkings.app.feature.widget.StudiWidget.requestPin(context)
                container.banner.value = if (pinned) {
                    "The widget pin request was sent to your launcher."
                } else {
                    "Long-press your home screen → Widgets → StudiKitEZ to add it."
                }
            }
            if (user?.isAdmin == true) {
                LinkRow("Admin panel", "Open on the website") {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("${container.api.siteBase}/admin.html"),
                            )
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.x2))
            InfoRow("Strikes", "${user?.strikes ?: 0} of 3")
            InfoRow("Sign-in", user?.email?.ifBlank { user?.mobile.orEmpty() } ?: "—")
            InfoRow("Role", user?.role?.replaceFirstChar { it.uppercase() } ?: "Learner")
            InfoRow("Downloads", "Only in the app")
        }

        Spacer(Modifier.height(Spacing.x4))
        StudioCard(Modifier.fillMaxWidth()) {
            Text(
                "Join the Telegram bot for lesson alerts, updates and support.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(Spacing.x2))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radii.button))
                    .background(colors.ink)
                    .bounceClick { openTelegram(context) }
                    .padding(vertical = Spacing.x3),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Open @Studikitesbot",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inverse,
                )
            }
        }

        Spacer(Modifier.height(Spacing.x4))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radii.button))
                .border(1.dp, colors.divider, RoundedCornerShape(Radii.button))
                .bounceClick {
                    container.sessions.clear()
                    container.prefs.setOnboardingDone(false)
                    onSignOut()
                }
                .padding(vertical = Spacing.x4),
            contentAlignment = Alignment.Center,
        ) {
            Text("Sign out", style = MaterialTheme.typography.titleSmall, color = colors.ink)
        }

        Spacer(Modifier.height(Spacing.x8))
    }
}

@Composable
private fun LinkRow(label: String, hint: String, onClick: () -> Unit) {
    val colors = Studio.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.button))
            .bounceClick(onClick = onClick)
            .padding(vertical = Spacing.x2, horizontal = Spacing.x1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = colors.ink)
            Text(hint, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Text("Open", style = MaterialTheme.typography.labelMedium, color = colors.muted)
    }
    Spacer(Modifier.height(Spacing.x1))
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = Studio.colors
    Column(
        modifier
            .clip(RoundedCornerShape(Radii.card))
            .background(colors.surface)
            .padding(Spacing.x3),
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Studio.colors.muted)
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall, color = Studio.colors.ink)
    }
}
