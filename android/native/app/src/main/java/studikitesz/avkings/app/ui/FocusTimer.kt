package studikitesz.avkings.app.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.delay

/**
 * Study Focus timer (Pomodoro-style). Completing a session counts today
 * as an active streak day. The screen stays awake while timing.
 */
@Composable
fun FocusTimerScreen(onBack: () -> Unit) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val presets = listOf(15, 25, 45, 60)
    var preset by remember { mutableStateOf(25) }
    var remaining by remember { mutableStateOf(25 * 60) }
    var running by remember { mutableStateOf(false) }
    var cycles by remember { mutableStateOf(0) }

    BackHandler { onBack() }

    DisposableEffect(running) {
        val window = (context as? Activity)?.window
        if (running) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (running) window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(running, preset) {
        if (!running) return@LaunchedEffect
        while (remaining > 0) {
            delay(1000)
            remaining -= 1
        }
        running = false
        cycles += 1
        container.prefs.markActive(preset)
        container.banner.value = "Focus session complete. Today counts toward your streak."
        remaining = preset * 60
    }

    val total = preset * 60
    val fraction = if (total > 0) 1f - remaining.toFloat() / total else 0f

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.x4),
    ) {
        Spacer(Modifier.height(Spacing.x3))
        Text(
            "Back",
            style = MaterialTheme.typography.labelMedium,
            color = colors.muted,
            modifier = Modifier
                .bounceClick { onBack() }
                .padding(bottom = Spacing.x2),
        )
        Text("Focus", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
        Text(
            "One session, phone face-down, no switching tabs.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )
        Spacer(Modifier.height(Spacing.x6))

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.x2)) {
            presets.forEach { minutes ->
                Pill(
                    text = "$minutes min",
                    selected = preset == minutes,
                    onClick = {
                        preset = minutes
                        running = false
                        remaining = minutes * 60
                    },
                )
            }
        }

        Spacer(Modifier.height(Spacing.x8))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(240.dp)) {
                val stroke = 14.dp.toPx()
                drawArc(
                    color = colors.divider,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = colors.ink,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    formatClock(remaining),
                    style = MaterialTheme.typography.displayMedium,
                    color = colors.ink,
                )
                Text(
                    when {
                        running -> "Focusing…"
                        remaining == total -> "Ready"
                        else -> "Paused"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        }

        Spacer(Modifier.height(Spacing.x8))
        PrimaryButton(if (running) "Pause" else "Start focus", modifier = Modifier.fillMaxWidth()) {
            running = !running
        }
        Spacer(Modifier.height(Spacing.x2))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.x2)) {
            Pill(
                text = "Reset",
                selected = false,
                onClick = {
                    running = false
                    remaining = preset * 60
                },
            )
        }
        Spacer(Modifier.height(Spacing.x4))
        Text(
            if (cycles == 0) "Completed sessions today: 0" else "Completed sessions today: $cycles — keep going.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )
    }
}

private fun formatClock(totalSeconds: Int): String {
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "%d:%02d".format(m, s)
}
