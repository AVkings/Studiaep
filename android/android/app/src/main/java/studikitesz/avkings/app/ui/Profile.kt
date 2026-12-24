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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.core.Themes
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.SectionHeader
import studikitesz.avkings.app.ui.components.StudioCard
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(user: User?, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val themeId by container.prefs.themeId.collectAsState()
    var showThemes by remember { mutableStateOf(false) }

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
        Spacer(Modifier.height(Spacing.x4))

        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarBubble(user = user, size = 72.dp)
            Column(Modifier.padding(start = Spacing.x4)) {
                Text(
                    user?.name?.ifBlank { "Learner" } ?: "Learner",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.ink,
                )
                Text(
                    ("@" + (user?.username ?: "")).ifBlank { user?.email.orEmpty() },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                if (user?.premium == true || user?.isAdmin == true) {
                    Spacer(Modifier.height(Spacing.x1))
                    Pill(text = if (user?.isAdmin == true) "Admin" else "Premium", selected = true)
                }
            }
        }

        Spacer(Modifier.height(Spacing.x4))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.x2)) {
            StatTile("XP", (user?.xp ?: 0).toString(), Modifier.weight(1f))
            StatTile("Streak", "${user?.streak ?: 0}d", Modifier.weight(1f))
            StatTile("Batches", (user?.batches?.size ?: 0).toString(), Modifier.weight(1f))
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
                Text(
                    "13 monochrome themes. The interface stays black and white.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(Spacing.x3))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                    verticalArrangement = Arrangement.spacedBy(Spacing.x2),
                ) {
                    Themes.all.forEach { theme ->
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
        SectionHeader(title = "Premium packs", trailing = if (user?.premium == true) "Unlocked" else "Locked")
        Spacer(Modifier.height(Spacing.x2))
        StudioCard(Modifier.fillMaxWidth()) {
            Text(
                "Art packs change your profile banner, avatar frame, name effect and app icon. " +
                    "The main screens stay monochrome.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(Spacing.x3))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                listOf("3D", "Anime", "Manga", "Pixar", "Avengers").forEach { pack ->
                    Pill(
                        text = if (user?.premium == true) pack else "$pack · premium",
                        selected = false,
                        onClick = {},
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.x4))
        SectionHeader(title = "Account")
        Spacer(Modifier.height(Spacing.x2))
        StudioCard(Modifier.fillMaxWidth()) {
            InfoRow("Strikes", "${user?.strikes ?: 0} of 3")
            InfoRow("Sign-in", user?.email?.ifBlank { user?.mobile.orEmpty() } ?: "—")
            InfoRow("Role", user?.role?.replaceFirstChar { it.uppercase() } ?: "Learner")
            if (user?.isAdmin == true) {
                InfoRow("Admin panel", "Open on the website")
            }
            InfoRow("Downloads", "Manage in the player")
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
