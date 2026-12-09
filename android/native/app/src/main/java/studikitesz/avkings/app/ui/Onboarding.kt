package studikitesz.avkings.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.Session
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.motion.Motion
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    api: Api,
    prefill: Session?,
    onDone: () -> Unit,
) {
    val colors = Studio.colors
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf(prefill?.displayName.orEmpty()) }
    var email by remember { mutableStateOf(prefill?.email.orEmpty()) }
    var contact by remember { mutableStateOf(prefill?.mobile.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var batches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    val chosen = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        runCatching {
            val root = api.batches()
            batches = Batch.list(root)
        }
    }

    fun finish() {
        if (name.trim().length < 2) {
            error = "Enter your name."
            step = 0
            return
        }
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$").matches(email.trim())) {
            error = "Enter a valid email."
            step = 0
            return
        }
        if (!Regex("^[6-9]\\d{9}$").matches(contact.filter { it.isDigit() }.takeLast(10))) {
            error = "Enter a valid contact number."
            step = 0
            return
        }
        if (chosen.isEmpty()) {
            error = "Choose at least one batch."
            step = 1
            return
        }
        scope.launch {
            busy = true
            error = null
            try {
                api.onboarding(
                    name = name.trim(),
                    email = email.trim(),
                    contactMobile = contact.filter { it.isDigit() }.takeLast(10),
                    batches = chosen.toList(),
                )
                onDone()
            } catch (t: Throwable) {
                error = t.message ?: "Could not save your details."
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.x6),
    ) {
        Spacer(Modifier.height(Spacing.x8))
        Text("Set up", style = MaterialTheme.typography.labelMedium, color = colors.muted)
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                (slideInHorizontally(Motion.springSpec()) { it / 3 } + fadeIn())
                    .togetherWith(slideOutHorizontally(Motion.springSpec()) { -it / 3 } + fadeOut())
            },
            label = "obStep",
        ) { current ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.x3)) {
                when (current) {
                    0 -> {
                        Text(
                            "Who are you?",
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.ink,
                        )
                        Text(
                            "This is the name your teachers and friends will see.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        StudioField(name, { name = it }, "Display name")
                        StudioField(email, { email = it }, "Email", keyboard = KeyboardType.Email)
                        StudioField(
                            value = contact,
                            onValueChange = { contact = it.filter { c -> c.isDigit() }.take(10) },
                            placeholder = "Contact number",
                            prefix = "+91",
                            keyboard = KeyboardType.Phone,
                        )
                    }

                    1 -> {
                        Text(
                            "Pick your batches",
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.ink,
                        )
                        Text(
                            "You can add more later from your profile.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(Spacing.x2))
                        if (batches.isEmpty()) {
                            Text(
                                "Loading the catalogue…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
                            ) {
                                batches.forEach { batch ->
                                    Pill(
                                        text = batch.title,
                                        selected = chosen.contains(batch.id),
                                        onClick = {
                                            if (chosen.contains(batch.id)) chosen.remove(batch.id)
                                            else chosen.add(batch.id)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Text(
                            "You are ready",
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.ink,
                        )
                        Text(
                            "${chosen.size} batch${if (chosen.size == 1) "" else "es"} selected. " +
                                "You can change your picture later.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        Box(
                            Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .background(colors.surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                name.trim().take(1).uppercase().ifBlank { "S" },
                                fontSize = 36.sp,
                                color = colors.ink,
                            )
                        }
                    }
                }
            }
        }

        if (error != null) {
            Spacer(Modifier.height(Spacing.x3))
            Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.ink)
        }

        Spacer(Modifier.height(Spacing.x6))
        PrimaryButton(
            label = when {
                busy -> "Saving…"
                step < 2 -> "Continue"
                else -> "Enter StudiKitEZ"
            },
            enabled = !busy,
            onClick = {
                when (step) {
                    0 -> {
                        if (name.trim().length < 2) error = "Enter your name." else {
                            error = null
                            step = 1
                        }
                    }

                    1 -> {
                        if (chosen.isEmpty()) error = "Choose at least one batch." else {
                            error = null
                            step = 2
                        }
                    }

                    else -> finish()
                }
            },
        )

        Spacer(Modifier.height(Spacing.x6))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(3) { index ->
                Box(
                    Modifier
                        .padding(horizontal = 4.dp)
                        .size(if (index == step) 18.dp else 6.dp, 6.dp)
                        .clip(CircleShape)
                        .background(if (index <= step) colors.ink else colors.divider),
                )
            }
        }
        Spacer(Modifier.height(Spacing.x6))
    }
}
