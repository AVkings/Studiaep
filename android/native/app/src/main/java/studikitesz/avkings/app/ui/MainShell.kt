package studikitesz.avkings.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.motion.Motion
import studikitesz.avkings.app.ui.theme.Studio

private data class Tab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Home", Icons.Filled.Home),
    Tab("Explore", Icons.Filled.Explore),
    Tab("Chat", Icons.Filled.ChatBubble),
    Tab("Feed", Icons.Filled.Public),
    Tab("You", Icons.Filled.Person),
)

@Composable
fun MainShell(user: User?, onRefresh: () -> Unit) {
    val colors = Studio.colors
    var index by remember { mutableStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Box(Modifier.weight(1f)) {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    val forward = targetState > initialState
                    val shift = if (forward) 1 else -1
                    (slideInHorizontally(Motion.springSpec()) { shift * it / 6 } + fadeIn(tween(180)))
                        .togetherWith(
                            slideOutHorizontally(tween(140)) { -shift * it / 8 } + fadeOut(tween(140))
                        )
                },
                label = "tab",
            ) { tab ->
                when (tab) {
                    0 -> DashboardScreen(user = user, onRefresh = onRefresh, onOpenExplore = { index = 1 })
                    1 -> ExploreScreen(user = user)
                    2 -> MessagesScreen(user = user)
                    3 -> CommunityScreen(user = user)
                    else -> ProfileScreen(user = user, onSignOut = onRefresh)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.background)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, tab ->
                val active = i == index
                val lift = remember { Animatable(0f) }
                LaunchedEffect(active) {
                    lift.animateTo(if (active) 1f else 0f, Motion.springSpec())
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .bounceClick(scaleTo = 0.9f) { index = i }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.offset(y = (-4 * lift.value).dp)) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (active) colors.ink else colors.muted,
                            modifier = Modifier.height(24.dp),
                        )
                    }
                    Box(Modifier.height(2.dp))
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) colors.ink else colors.muted,
                    )
                }
            }
        }
    }
}
