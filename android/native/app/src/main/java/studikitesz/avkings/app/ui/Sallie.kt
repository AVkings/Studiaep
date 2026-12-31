package studikitesz.avkings.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.launch
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

private data class SallieMsg(val mine: Boolean, val text: String)

/** Sallie AI study companion chat. Uses /api/ai/chat (doubt / explain / quiz / notes). */
@Composable
fun SallieScreen(userName: String, onBack: (() -> Unit)? = null) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var messages by remember {
        mutableStateOf(
            listOf(
                SallieMsg(
                    mine = false,
                    text = "Hi ${userName.ifBlank { "there" }}! I'm Sallie. Ask me any doubt, or pick Explain / Quiz / Notes below.",
                ),
            ),
        )
    }
    var draft by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("doubt") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = onBack != null) { onBack?.invoke() }

    LaunchedEffect(messages.size, busy) {
        if (messages.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(messages.lastIndex + if (busy) 1 else 0) }
        }
    }

    fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty() || busy) return
        draft = ""
        error = null
        val history = messages.takeLast(6).map { if (it.mine) "user" to it.text else "assistant" to it.text }
        messages = messages + SallieMsg(mine = true, text = prompt)
        busy = true
        scope.launch {
            runCatching { container.api.aiChat(prompt, mode, history) }
                .onSuccess { json ->
                    val reply = json.optString("reply").trim()
                    messages = messages + SallieMsg(mine = false, text = reply.ifBlank { "I could not answer that one. Try asking in another way." })
                }
                .onFailure {
                    error = it.message ?: "Sallie is not reachable right now."
                }
            busy = false
        }
    }

    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Space.x5, vertical = Space.x3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
                    Spacer(Modifier.width(Space.x3))
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sallie", style = MaterialTheme.typography.headlineSmall, color = c.ink)
                        Spacer(Modifier.width(Space.x2))
                        PulsingDot(size = 6.dp)
                    }
                    Text(
                        when (mode) {
                            "explain" -> "Explain mode · simple steps"
                            "quiz" -> "Quiz mode · test yourself"
                            "notes" -> "Notes mode · exam notes"
                            else -> "Your AI study companion"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted,
                    )
                }
                Aura(glow = c.ink, modifier = Modifier.size(44.dp), intensity = 0.9f) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(R.pill))
                            .background(c.ink),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.onInk, modifier = Modifier.size(17.dp))
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = Space.x4, vertical = Space.x2),
                verticalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                itemsIndexed(messages) { _, msg ->
                    Appear(rise = 10.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (msg.mine) Arrangement.End else Arrangement.Start,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .clip(RoundedCornerShape(R.card))
                                    .background(if (msg.mine) c.ink else c.alt)
                                    .border(1.dp, if (msg.mine) Color.Transparent else c.line, RoundedCornerShape(R.card))
                                    .padding(horizontal = Space.x3, vertical = Space.x2),
                            ) {
                                Text(
                                    msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (msg.mine) c.onInk else c.ink,
                                )
                            }
                        }
                    }
                }
                if (busy) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(R.card))
                                    .background(c.alt)
                                    .padding(horizontal = Space.x3, vertical = Space.x2),
                            ) {
                                TypingDots(color = c.muted)
                            }
                        }
                    }
                }
                if (error != null) {
                    item { ErrorNote(error.orEmpty()) }
                }
            }

            // Quick mode chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.x4, vertical = Space.x1),
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                listOf("doubt" to "Doubt", "explain" to "Explain", "quiz" to "Quiz", "notes" to "Notes").forEach { (key, label) ->
                    val active = mode == key
                    val shape = RoundedCornerShape(R.pill)
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) c.onInk else c.ink,
                        modifier = Modifier
                            .clip(shape)
                            .background(if (active) c.ink else c.surface)
                            .border(1.dp, if (active) c.ink else c.line, shape)
                            .pressScale { mode = key }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.x4, vertical = Space.x2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoField(
                    value = draft,
                    onValueChange = { draft = it.take(2000) },
                    placeholder = "Ask Sallie anything",
                    singleLine = false,
                    minLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Space.x2))
                val canSend = draft.isNotBlank() && !busy
                Aura(glow = c.ink, modifier = Modifier.size(52.dp), intensity = if (canSend) 1f else 0.25f) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(R.pill))
                            .background(if (canSend) c.ink else c.alt)
                            .pressScale(enabled = canSend) { send(draft) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (canSend) c.onInk else c.muted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
