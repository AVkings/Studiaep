package studikitesz.avkings.app.ui

import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.SessionStore
import studikitesz.avkings.app.ui.components.GhostButton
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.motion.Motion
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step { Choose, Phone, Otp }

@Composable
fun AuthScreen(
    api: Api,
    sessions: SessionStore,
    onSignedIn: () -> Unit,
) {
    val colors = Studio.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(Step.Choose) }
    var mobile by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resendIn by remember { mutableStateOf(0) }

    LaunchedEffect(resendIn) {
        if (resendIn > 0) {
            delay(1000)
            resendIn -= 1
        }
    }

    fun startGoogle() {
        scope.launch {
            busy = true
            error = null
            try {
                val state = buildString {
                    repeat(24) { append("0123456789abcdef"[(0..15).random()]) }
                }
                sessions.setPendingState(state)
                val redirect = Uri.encode("studikitesz://auth")
                val url = Uri.parse(
                    "${api.siteBase}/app-auth?app=studikitesz&redirect=$redirect&state=$state"
                )
                try {
                    CustomTabsIntent.Builder()
                        .setShowTitle(true)
                        .setUrlBarHidingEnabled(true)
                        .build()
                        .launchUrl(context, url)
                } catch (t: Throwable) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, url))
                }
            } catch (t: Throwable) {
                error = t.message ?: "Could not open the browser."
            } finally {
                busy = false
            }
        }
    }

    fun sendOtp() {
        val digits = mobile.filter { it.isDigit() }.takeLast(10)
        if (!Regex("^[6-9]\\d{9}$").matches(digits)) {
            error = "Enter a valid 10-digit number."
            return
        }
        scope.launch {
            busy = true
            error = null
            try {
                api.sendOtp(digits)
                step = Step.Otp
                resendIn = 30
            } catch (t: Throwable) {
                error = t.message ?: "Could not send the code."
            } finally {
                busy = false
            }
        }
    }

    fun verify() {
        val digits = mobile.filter { it.isDigit() }.takeLast(10)
        val code = otp.filter { it.isDigit() }
        if (code.length < 4) {
            error = "Enter the code from the SMS."
            return
        }
        scope.launch {
            busy = true
            error = null
            try {
                api.verifyOtp(digits, code)
                onSignedIn()
            } catch (t: Throwable) {
                error = t.message ?: "Could not verify the code."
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
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.x6),
    ) {
        Spacer(Modifier.height(Spacing.x12))
        Text(
            "S",
            fontSize = 72.sp,
            lineHeight = 76.sp,
            fontWeight = FontWeight.Bold,
            color = colors.ink,
        )
        Spacer(Modifier.height(Spacing.x3))
        Text(
            "StudiKitEZ",
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink,
        )
        Text(
            "Your batches, lectures and people. One calm place.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
            modifier = Modifier.padding(top = Spacing.x2),
        )

        Spacer(Modifier.height(Spacing.x12))

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                (slideInHorizontally(Motion.springSpec()) { it / 3 } + fadeIn())
                    .togetherWith(slideOutHorizontally(Motion.springSpec()) { -it / 3 } + fadeOut())
            },
            label = "authStep",
        ) { current ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.x3)) {
                when (current) {
                    Step.Choose -> {
                        PrimaryButton(
                            label = if (busy) "Opening…" else "Continue with Google",
                            enabled = !busy,
                            onClick = { startGoogle() },
                        )
                        GhostButton(
                            label = "Use phone number",
                            onClick = {
                                error = null
                                step = Step.Phone
                            },
                        )
                    }

                    Step.Phone -> {
                        StudioField(
                            value = mobile,
                            onValueChange = { mobile = it.filter { c -> c.isDigit() }.take(10) },
                            placeholder = "Phone number",
                            prefix = "+91",
                            keyboard = KeyboardType.Phone,
                        )
                        PrimaryButton(
                            label = if (busy) "Sending…" else "Send code",
                            enabled = !busy,
                            onClick = { sendOtp() },
                        )
                        Text(
                            "Back",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.muted,
                            modifier = Modifier
                                .bounceClick {
                                    step = Step.Choose
                                    error = null
                                }
                                .padding(vertical = Spacing.x2),
                        )
                    }

                    Step.Otp -> {
                        Text(
                            "Code sent to +91 $mobile",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        StudioField(
                            value = otp,
                            onValueChange = { otp = it.filter { c -> c.isDigit() }.take(6) },
                            placeholder = "6-digit code",
                            keyboard = KeyboardType.NumberPassword,
                        )
                        PrimaryButton(
                            label = if (busy) "Checking…" else "Verify and sign in",
                            enabled = !busy,
                            onClick = { verify() },
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                if (resendIn > 0) "Resend in ${resendIn}s" else "Resend code",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (resendIn > 0) colors.muted else colors.ink,
                                modifier = if (resendIn == 0) {
                                    Modifier.bounceClick { sendOtp() }.padding(vertical = Spacing.x2)
                                } else {
                                    Modifier.padding(vertical = Spacing.x2)
                                },
                            )
                            Text(
                                "Change number",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.muted,
                                modifier = Modifier
                                    .bounceClick {
                                        step = Step.Phone
                                        otp = ""
                                        error = null
                                    }
                                    .padding(vertical = Spacing.x2),
                            )
                        }
                    }
                }
            }
        }

        if (error != null) {
            Spacer(Modifier.height(Spacing.x3))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radii.button))
                    .background(colors.surface)
                    .padding(Spacing.x3),
            ) {
                Text(
                    error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink,
                )
            }
        }

        Spacer(Modifier.height(Spacing.x8))
        Text(
            "By continuing you agree to the StudiKitEZ terms. Screens of paid content are protected.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
            textAlign = TextAlign.Start,
        )
        Spacer(Modifier.height(Spacing.x6))
    }
}

@Composable
fun StudioField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    prefix: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    val colors = Studio.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.button))
            .background(colors.surface)
            .padding(horizontal = Spacing.x4, vertical = Spacing.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (prefix != null) {
            Text(
                prefix,
                style = MaterialTheme.typography.titleMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(0.dp))
        }
        Box(Modifier.weight(1f).padding(start = if (prefix != null) Spacing.x2 else 0.dp)) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.muted,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(colors.ink),
                keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
