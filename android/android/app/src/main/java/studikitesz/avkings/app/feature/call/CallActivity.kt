package studikitesz.avkings.app.feature.call

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aistudio.studikitez.kxzqvm.studi
import com.aistudio.studikitez.kxzqvm.ui.components.bounceClick
import com.aistudio.studikitez.kxzqvm.ui.theme.Spacing
import com.aistudio.studikitez.kxzqvm.ui.theme.Studio
import com.aistudio.studikitez.kxzqvm.ui.theme.StudioTheme
import kotlinx.coroutines.delay

/**
 * Voice/video call surface. The media engine and the Firestore signalling are
 * wired in the next step; this screen owns the lifecycle, timer and controls.
 */
class CallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val peer = intent.getStringExtra("peer").orEmpty()
        val video = intent.getBooleanExtra("video", true)
        val theme by studi.prefs.themeId.collectAsState()

        setContent {
            StudioTheme(theme) {
                CallSurface(
                    peer = peer.ifBlank { "Conversation" },
                    video = video,
                    onEnd = { finish() },
                )
            }
        }
    }
}

@Composable
private fun CallSurface(peer: String, video: Boolean, onEnd: () -> Unit) {
    val colors = Studio.colors
    var seconds by remember { mutableStateOf(0) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            seconds += 1
        }
    }

    val pulse = rememberInfiniteTransition(label = "call")
    val ring by pulse.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "ring",
    )

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(Spacing.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Spacing.x8))
        Text(
            if (video) "Video call" else "Voice call",
            style = MaterialTheme.typography.labelMedium,
            color = colors.muted,
        )
        Spacer(Modifier.height(Spacing.x2))
        Text(peer, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
        Text(
            format(seconds),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )

        Spacer(Modifier.height(Spacing.x8))
        Box(
            Modifier
                .size(180.dp)
                .graphicsLayer { scaleX = ring; scaleY = ring }
                .clip(CircleShape)
                .background(colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                peer.take(1).uppercase(),
                style = MaterialTheme.typography.displayMedium,
                color = colors.ink,
            )
        }

        Spacer(Modifier.weight(1f))
        Text(
            "Secure peer-to-peer media starts when the other side answers.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.x4))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            CallButton(if (muted) "Unmute" else "Mute") { muted = !muted }
            CallButton(if (speaker) "Speaker off" else "Speaker") { speaker = !speaker }
            CallButton("End", filled = true, onEnd)
        }
    }
}

@Composable
private fun CallButton(label: String, filled: Boolean = false, onClick: () -> Unit) {
    val colors = Studio.colors
    Box(
        Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(if (filled) colors.ink else colors.surface)
            .bounceClick(scaleTo = 0.92f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (filled) colors.inverse else colors.ink,
            textAlign = TextAlign.Center,
        )
    }
}

private fun format(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}
