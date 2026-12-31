package studikitesz.avkings.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.Space

@Composable
fun ProfileScreen(
    user: User?,
    onSignOut: () -> Unit,
    onRefreshUser: () -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val theme by container.prefs.theme.collectAsState()
    val name = user?.name.orEmpty().ifBlank { "Learner" }

    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.x5),
        ) {
            Spacer(Modifier.height(Space.x4))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("You", style = MaterialTheme.typography.headlineLarge, color = c.ink, modifier = Modifier.weight(1f))
                BrandMark(size = 22.dp, color = c.muted)
            }
            Spacer(Modifier.height(Space.x4))

            MonoCard(filled = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoAvatar(name = name, photo = user?.photo.orEmpty(), size = 56.dp)
                    Spacer(Modifier.width(Space.x4))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, color = c.ink)
                        val sub = listOfNotNull(
                            user?.mobile?.takeIf { it.isNotBlank() }?.let { "+91 $it" },
                            user?.email?.takeIf { it.isNotBlank() },
                        ).joinToString("\n")
                        if (sub.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                        if (user?.isAdmin == true) {
                            Spacer(Modifier.height(Space.x2))
                            MonoTag("Admin", filled = true)
                        }
                    }
                }
            }

            Spacer(Modifier.height(Space.x5))
            SectionLabel("Appearance")
            PillTabs(
                options = listOf(
                    "system" to "System",
                    "light" to "Light",
                    "dark" to "Dark",
                ),
                selected = theme,
                onSelect = { container.prefs.setTheme(it) },
            )

            Spacer(Modifier.height(Space.x5))
            Hairline()
            Spacer(Modifier.height(Space.x5))

            MonoButton(
                text = "Sign out",
                icon = Icons.AutoMirrored.Rounded.Logout,
                onClick = onSignOut,
                secondary = true,
            )

            Spacer(Modifier.height(Space.x5))
            Text(
                "Studi Kitesz · studikitesz.pages.dev",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
