package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.Session
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

@Composable
fun OnboardingScreen(
    api: Api,
    prefill: Session?,
    onDone: () -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(prefill?.displayName.orEmpty()) }
    var email by remember { mutableStateOf(prefill?.email.orEmpty()) }
    var mobile by remember { mutableStateOf(prefill?.mobile.orEmpty()) }
    var batches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    val chosen = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { Batch.list(container.api.batches()) }.onSuccess { batches = it }
    }

    fun submit() {
        if (name.trim().length < 2) {
            error = "Enter your name."
            return
        }
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$").matches(email.trim())) {
            error = "Enter a valid email."
            return
        }
        val digits = mobile.filter { it.isDigit() }.takeLast(10)
        if (!Regex("^[6-9]\\d{9}$").matches(digits)) {
            error = "Enter a valid 10-digit contact number."
            return
        }
        if (chosen.isEmpty()) {
            error = "Choose at least one batch."
            return
        }
        scope.launch {
            busy = true
            error = null
            try {
                container.api.onboarding(name.trim(), email.trim(), digits, chosen.toList())
                onDone()
            } catch (t: Throwable) {
                error = t.message ?: "Could not save your profile."
            } finally {
                busy = false
            }
        }
    }

    MonoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.x5),
        ) {
            Spacer(Modifier.height(Space.x4))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(size = 20.dp)
                Spacer(Modifier.width(Space.x2))
                Text("Studi Kitesz", style = MaterialTheme.typography.titleMedium, color = c.ink)
            }
            Spacer(Modifier.height(36.dp))
            Text("Finish your profile", style = MaterialTheme.typography.headlineLarge, color = c.ink)
            Spacer(Modifier.height(Space.x2))
            Text(
                "Tell us who you are and which batches you study.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
            )
            Spacer(Modifier.height(Space.x6))

            Text("Your name", style = MaterialTheme.typography.labelMedium, color = c.muted)
            Spacer(Modifier.height(Space.x2))
            MonoField(value = name, onValueChange = { name = it.take(80) }, placeholder = "Full name")
            Spacer(Modifier.height(Space.x4))
            Text("Email", style = MaterialTheme.typography.labelMedium, color = c.muted)
            Spacer(Modifier.height(Space.x2))
            MonoField(
                value = email,
                onValueChange = { email = it.take(120) },
                placeholder = "you@example.com",
                keyboard = KeyboardType.Email,
            )
            Spacer(Modifier.height(Space.x4))
            Text("Contact number", style = MaterialTheme.typography.labelMedium, color = c.muted)
            Spacer(Modifier.height(Space.x2))
            MonoField(
                value = mobile,
                onValueChange = { mobile = it.filter { ch -> ch.isDigit() }.take(10) },
                placeholder = "98112 40918",
                prefix = "+91",
                keyboard = KeyboardType.Phone,
            )

            Spacer(Modifier.height(Space.x6))
            SectionLabel("Your batches")
            if (batches.isEmpty()) {
                Text("No batches loaded. You can pick them later.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    batches.forEach { batch ->
                        val active = chosen.contains(batch.id)
                        val shape = RoundedCornerShape(R.button)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(if (active) c.ink else c.surface)
                                .border(1.dp, if (active) c.ink else c.line, shape)
                                .clickable {
                                    if (active) chosen.remove(batch.id) else chosen.add(batch.id)
                                }
                                .padding(horizontal = Space.x4, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                batch.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (active) c.onInk else c.ink,
                                modifier = Modifier.weight(1f),
                            )
                            if (active) {
                                Text("Selected", style = MaterialTheme.typography.labelMedium, color = c.onInk)
                            }
                        }
                    }
                }
            }

            if (error != null) {
                Spacer(Modifier.height(Space.x4))
                ErrorNote(error.orEmpty())
            }
            Spacer(Modifier.height(Space.x5))
            MonoButton(text = "Continue", busy = busy, onClick = { submit() })
            Spacer(Modifier.height(Space.x6))
        }
    }
}
