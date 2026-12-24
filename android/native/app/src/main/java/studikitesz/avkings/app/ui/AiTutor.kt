package studikitesz.avkings.app.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.AiNote
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import kotlinx.coroutines.launch
import java.util.Locale

/** Speech-to-text intent shared by the AI tutor and chat composer. */
internal fun speechIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now…")
}

private data class AiMessage(val role: String, val text: String)

private val AI_MODES = listOf(
    "solver" to "Solver",
    "notes" to "Notes",
    "explain" to "Explain",
    "quiz" to "Quiz",
    "flashcards" to "Flashcards",
    "summarize" to "Summary",
    "call-summary" to "Call summary",
    "talker" to "Voice talker",
)

private fun aiPlaceholder(mode: String): String = when (mode) {
    "solver" -> "Type or speak a problem… e.g. Solve 2x² + 5x − 3 = 0"
    "notes" -> "Topic or paste text to turn into notes…"
    "call-summary" -> "Paste call notes or a transcript to summarise…"
    "summarize" -> "Lecture, PDF or chapter to summarise…"
    "talker" -> "Talk to your voice tutor…"
    else -> "Ask anything…"
}

/**
 * AI study companion: problem solver, notes generator, explainer, quiz,
 * flashcards, video/PDF/course summaries, call-transcript summaries and a
 * spoken voice tutor (speech-in + text-to-speech out). Replies can be saved
 * as notes on-device, and a personal reminder can be drafted + scheduled.
 */
@Composable
fun AiTutorScreen(
    onBack: () -> Unit,
    initialMode: String = "solver",
    initialPrompt: String = "",
    contextTitle: String = "",
    summaryKind: String = "",
    autoSend: Boolean = false,
) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var mode by remember { mutableStateOf(initialMode) }
    var draft by remember { mutableStateOf(initialPrompt) }
    var messages by remember { mutableStateOf<List<AiMessage>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var autoSpeak by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var reminderTitle by remember { mutableStateOf("") }
    var reminderBody by remember { mutableStateOf("") }
    var reminderBusy by remember { mutableStateOf(false) }
    val savedNotes by container.prefs.aiNotes.collectAsState()
    val tasks by container.prefs.tasks.collectAsState()

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale.getDefault()
        }
        tts = engine
        onDispose {
            engine.stop()
            engine.shutdown()
        }
    }
    fun speak(text: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            container.banner.value = "Voice output is not ready on this device yet."
            return
        }
        engine.speak(text.take(2500), TextToSpeech.QUEUE_FLUSH, null, "ai-${text.hashCode()}")
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (spoken.isNotBlank()) {
                draft = (draft + " " + spoken).trim().take(4000)
            }
        }
    }
    fun startListening() {
        runCatching { speechLauncher.launch(speechIntent()) }
            .onFailure { container.banner.value = "Voice input is not available on this device." }
    }

    fun sendAi(raw: String) {
        val text = raw.trim().ifBlank { contextTitle.trim() }
        if (text.isBlank() || busy) return
        draft = ""
        val history = messages.takeLast(6).map { it.role to it.text }
        messages = messages + AiMessage("user", text)
        busy = true
        val chosenMode = mode
        scope.launch {
            runCatching {
                when (chosenMode) {
                    "explain", "quiz" -> container.api.aiChat(
                        mode = chosenMode,
                        prompt = text,
                        contextTitle = contextTitle,
                        history = history,
                    )
                    "summarize" -> container.api.aiStudio(
                        action = "summarize",
                        title = contextTitle.ifBlank { text },
                        text = if (contextTitle.isBlank()) text else "",
                        kind = summaryKind.ifBlank { "video" },
                        contextTitle = contextTitle,
                    )
                    "call-summary" -> container.api.aiStudio(
                        action = "call-summary",
                        title = contextTitle,
                        text = text,
                        contextTitle = contextTitle,
                    )
                    "notes", "solver", "flashcards", "talker" -> container.api.aiStudio(
                        action = chosenMode,
                        title = contextTitle.ifBlank { text.take(120) },
                        text = text,
                        contextTitle = contextTitle,
                        history = history,
                    )
                    else -> container.api.aiChat(
                        mode = "doubt",
                        prompt = text,
                        contextTitle = contextTitle,
                        history = history,
                    )
                }
            }.onSuccess { json ->
                val reply = json.optString("reply").trim()
                if (reply.isBlank()) {
                    container.banner.value = "AI gave an empty answer. Try again."
                } else {
                    messages = messages + AiMessage("assistant", reply)
                    if (autoSpeak || chosenMode == "talker") speak(reply)
                }
            }.onFailure {
                container.banner.value = it.message ?: "AI is unavailable right now. Try again."
            }
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        if (autoSend && (initialPrompt.isNotBlank() || contextTitle.isNotBlank())) {
            sendAi(initialPrompt.ifBlank { contextTitle })
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun draftReminder() {
        if (reminderBusy) return
        reminderBusy = true
        val pending = tasks.filter { !it.done }.joinToString(", ") { it.title }.ifBlank { "no pending tasks listed" }
        val prompt = "Write one personal study reminder notification for me.\n" +
            "Pending tasks: $pending\nContext: ${contextTitle.ifBlank { "general study" }}\n" +
            "Reply with exactly two lines:\nTITLE: <short title>\nBODY: <one helpful sentence>"
        scope.launch {
            runCatching {
                container.api.aiChat(mode = "doubt", prompt = prompt, contextTitle = contextTitle)
            }.onSuccess { json ->
                val reply = json.optString("reply")
                reminderTitle = Regex("(?i)TITLE:\\s*(.+)").find(reply)?.groupValues?.get(1)?.trim()?.take(80).orEmpty()
                reminderBody = Regex("(?i)BODY:\\s*(.+)").find(reply)?.groupValues?.get(1)?.trim()?.take(200).orEmpty()
                if (reminderTitle.isBlank()) reminderTitle = "Study reminder"
                if (reminderBody.isBlank()) {
                    val first = reply.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    reminderBody = first.take(200).ifBlank { "Time for a quick revision session." }
                }
            }.onFailure {
                reminderTitle = "Study reminder"
                reminderBody = pending.take(160).ifBlank { "Time for a quick revision session." }
            }
            reminderBusy = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.x4, vertical = Spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Back",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier.bounceClick { onBack() }.padding(end = Spacing.x4),
            )
            Column(Modifier.weight(1f)) {
                Text("AI Tutor", style = MaterialTheme.typography.titleLarge, color = colors.ink)
                Text(
                    if (contextTitle.isNotBlank()) contextTitle.take(60) else "Solver · Notes · Summaries · Voice",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    maxLines = 1,
                )
            }
            Pill(
                text = if (showSaved) "Chat" else "Saved (${savedNotes.size})",
                selected = showSaved,
                onClick = { showSaved = !showSaved },
            )
            Spacer(Modifier.size(Spacing.x2))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (autoSpeak) colors.ink else colors.surface)
                    .bounceClick { autoSpeak = !autoSpeak },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (autoSpeak) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                    contentDescription = "Auto speak answers",
                    tint = if (autoSpeak) colors.inverse else colors.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (!showSaved) {
            LazyRow(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.x4),
                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                items(AI_MODES) { (value, label) ->
                    Pill(text = label, selected = mode == value, onClick = { mode = value })
                }
            }
            Spacer(Modifier.height(Spacing.x2))

            // Personal AI reminder composer.
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.x4)
                    .clip(RoundedCornerShape(Radii.card))
                    .background(colors.surface)
                    .padding(Spacing.x3),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Notifications, contentDescription = null, tint = colors.ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(Spacing.x2))
                    Text("Smart reminder", style = MaterialTheme.typography.titleSmall, color = colors.ink, modifier = Modifier.weight(1f))
                    Pill(
                        text = if (reminderBusy) "Drafting…" else "Draft with AI",
                        selected = false,
                        onClick = { draftReminder() },
                    )
                }
                if (reminderTitle.isNotBlank() || reminderBody.isNotBlank()) {
                    Text(reminderTitle, style = MaterialTheme.typography.titleSmall, color = colors.ink, modifier = Modifier.padding(top = Spacing.x2))
                    Text(reminderBody, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    Row(
                        Modifier.padding(top = Spacing.x2),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                    ) {
                        Pill(text = "In 30 min", onClick = {
                            studikitesz.avkings.app.feature.push.Reminders.schedule(context, 30, reminderTitle, reminderBody)
                            container.banner.value = "Reminder set for 30 minutes from now."
                        })
                        Pill(text = "In 1 hour", onClick = {
                            studikitesz.avkings.app.feature.push.Reminders.schedule(context, 60, reminderTitle, reminderBody)
                            container.banner.value = "Reminder set for 1 hour from now."
                        })
                        Pill(text = "Tonight", onClick = {
                            studikitesz.avkings.app.feature.push.Reminders.schedule(context, 6 * 60, reminderTitle, reminderBody)
                            container.banner.value = "Reminder set for later today."
                        })
                    }
                }
            }
            Spacer(Modifier.height(Spacing.x2))
        }

        if (showSaved) {
            SavedNotesList(
                notes = savedNotes,
                modifier = Modifier.weight(1f),
                onDelete = { container.prefs.deleteAiNote(it) },
                onSpeak = { speak(it) },
                onCopy = { clipboard.setText(AnnotatedString(it)) },
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x4),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                if (messages.isEmpty() && !busy) {
                    item {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radii.card))
                                .background(colors.surface)
                                .padding(Spacing.x4),
                        ) {
                            Text("Ask me anything", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                            Text(
                                "Solve a problem step by step, generate exam notes, summarise a lecture or PDF by title, turn call notes into action points, or talk out loud with the Voice talker mode.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                                modifier = Modifier.padding(top = Spacing.x1),
                            )
                        }
                    }
                }
                itemsIndexed(messages, key = { index, message -> "$index-${message.role}-${message.text.hashCode()}" }) { _, message ->
                    val mine = message.role == "user"
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                    ) {
                        Column(
                            Modifier
                                .widthIn(max = 320.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 16.dp,
                                        topEnd = 16.dp,
                                        bottomStart = if (mine) 16.dp else 4.dp,
                                        bottomEnd = if (mine) 4.dp else 16.dp,
                                    )
                                )
                                .background(if (mine) colors.ink else colors.surface)
                                .padding(Spacing.x3),
                        ) {
                            Text(
                                message.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (mine) colors.inverse else colors.ink,
                            )
                            if (!mine) {
                                Row(
                                    Modifier.padding(top = Spacing.x2),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.x3),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Filled.VolumeUp,
                                        contentDescription = "Listen",
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp).bounceClick { speak(message.text) },
                                    )
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = "Copy",
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp).bounceClick {
                                            clipboard.setText(AnnotatedString(message.text))
                                            container.banner.value = "Copied."
                                        },
                                    )
                                    if (mode != "talker") {
                                        Icon(
                                            Icons.Filled.Bookmark,
                                            contentDescription = "Save as note",
                                            tint = colors.ink,
                                            modifier = Modifier.size(18.dp).bounceClick {
                                                val title = message.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(80)
                                                    ?: "AI ${mode.replace("-", " ")}"
                                                container.prefs.saveAiNote(title, message.text, mode)
                                                container.banner.value = "Saved to your AI notes."
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (busy) {
                    item {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(Radii.pill))
                                .background(colors.surface)
                                .padding(horizontal = Spacing.x3, vertical = Spacing.x2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("AI is thinking…", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(Spacing.x3),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(6000) },
                    placeholder = { Text(aiPlaceholder(mode)) },
                    minLines = 1,
                    maxLines = 5,
                    shape = RoundedCornerShape(Radii.button),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.divider,
                        unfocusedBorderColor = colors.divider,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .padding(start = Spacing.x2)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .bounceClick { startListening() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = "Speak", tint = colors.ink, modifier = Modifier.size(22.dp))
                }
                Box(
                    Modifier
                        .padding(start = Spacing.x2)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (busy || draft.isBlank()) colors.divider else colors.ink)
                        .bounceClick(enabled = !busy && draft.isNotBlank()) { sendAi(draft) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Send,
                        contentDescription = "Send",
                        tint = if (busy || draft.isBlank()) colors.muted else colors.inverse,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedNotesList(
    notes: List<AiNote>,
    modifier: Modifier = Modifier,
    onDelete: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    val colors = Studio.colors
    if (notes.isEmpty()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(Spacing.x4)
                .clip(RoundedCornerShape(Radii.card))
                .background(colors.surface)
                .padding(Spacing.x4),
        ) {
            Text("No saved AI notes yet", style = MaterialTheme.typography.titleSmall, color = colors.ink)
            Text(
                "Tap the bookmark on any AI answer to keep it here for revision, even offline.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.padding(top = Spacing.x1),
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x4),
        verticalArrangement = Arrangement.spacedBy(Spacing.x2),
    ) {
        items(notes, key = { it.id }) { note ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radii.card))
                    .background(colors.surface)
                    .padding(Spacing.x3),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        note.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Pill(text = note.mode, selected = false)
                    Spacer(Modifier.size(Spacing.x2))
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete note",
                        tint = colors.muted,
                        modifier = Modifier.size(18.dp).bounceClick { onDelete(note.id) },
                    )
                }
                Text(
                    note.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink,
                    modifier = Modifier.padding(top = Spacing.x2),
                )
                Row(
                    Modifier.padding(top = Spacing.x2),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.x3),
                ) {
                    Icon(
                        Icons.Filled.VolumeUp,
                        contentDescription = "Listen",
                        tint = colors.muted,
                        modifier = Modifier.size(18.dp).bounceClick { onSpeak(note.body) },
                    )
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Copy",
                        tint = colors.muted,
                        modifier = Modifier.size(18.dp).bounceClick { onCopy(note.body) },
                    )
                }
            }
        }
    }
}
