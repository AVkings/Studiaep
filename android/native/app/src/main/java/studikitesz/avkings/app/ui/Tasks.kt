package studikitesz.avkings.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.components.EmptyState
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.components.StudioCard
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio

/**
 * Local study task list: plan work, tick it off, then run a focus session.
 * Stored on-device only (UiPrefs), works offline.
 */
@Composable
fun TasksScreen(onBack: () -> Unit, onFocus: () -> Unit) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val tasks by container.prefs.tasks.collectAsState()
    var draft by remember { mutableStateOf("") }

    BackHandler { onBack() }

    val pending = tasks.count { !it.done }
    val done = tasks.size - pending

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.x4, vertical = Spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Back",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier
                    .bounceClick { onBack() }
                    .padding(end = Spacing.x4),
            )
            Column(Modifier.weight(1f)) {
                Text("Study tasks", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                Text(
                    when {
                        tasks.isEmpty() -> "Plan today's study, then focus."
                        pending == 0 -> "All done — nice work."
                        else -> "$pending to do · $done done"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        }

        if (pending > 0) {
            Box(Modifier.padding(horizontal = Spacing.x4)) {
                PrimaryButton("Start focus timer", modifier = Modifier.fillMaxWidth()) { onFocus() }
            }
            Spacer(Modifier.height(Spacing.x3))
        }

        if (tasks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.x4)) {
                EmptyState(
                    title = "No tasks yet",
                    body = "Add things like “Physics ch. 4 revision” or “Mock test 2”, tick them off as you finish, then start a focus session.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.x4, end = Spacing.x4, bottom = Spacing.x4,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                items(tasks.filterNot { it.done }, key = { it.id }) { task ->
                    TaskRow(
                        title = task.title,
                        done = false,
                        onToggle = { container.prefs.toggleTask(task.id) },
                        onDelete = { container.prefs.deleteTask(task.id) },
                    )
                }
                if (done > 0) {
                    item {
                        Text(
                            "Done",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.muted,
                            modifier = Modifier.padding(top = Spacing.x3, bottom = Spacing.x1),
                        )
                    }
                    items(tasks.filter { it.done }, key = { it.id }) { task ->
                        TaskRow(
                            title = task.title,
                            done = true,
                            onToggle = { container.prefs.toggleTask(task.id) },
                            onDelete = { container.prefs.deleteTask(task.id) },
                        )
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(Spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                StudioField(
                    value = draft,
                    onValueChange = { draft = it.take(120) },
                    placeholder = "New task — e.g. Maths revision",
                    keyboard = androidx.compose.ui.text.input.KeyboardType.Text,
                )
            }
            Box(Modifier.padding(start = Spacing.x2)) {
                Pill(
                    text = "Add",
                    selected = draft.isNotBlank(),
                    onClick = {
                        container.prefs.addTask(draft)
                        draft = ""
                    },
                )
            }
        }
    }
}

@Composable
private fun TaskRow(title: String, done: Boolean, onToggle: () -> Unit, onDelete: () -> Unit) {
    val colors = Studio.colors
    StudioCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (done) colors.ink else colors.surface)
                    .border(1.5.dp, if (done) colors.ink else colors.muted, CircleShape)
                    .bounceClick { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                if (done) {
                    Text(
                        "✓",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.inverse,
                    )
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (done) colors.muted else colors.ink,
                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.x3, end = Spacing.x2)
                    .bounceClick { onToggle() },
            )
            Text(
                "Delete",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(Radii.button))
                    .bounceClick { onDelete() }
                    .padding(horizontal = Spacing.x2, vertical = Spacing.x1),
            )
        }
    }
}
