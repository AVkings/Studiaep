package studikitesz.avkings.app.ui

import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInBrowser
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.SessionStore
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

@Composable
fun AuthScreen(
    api: Api,
    sessions: SessionStore,
    onSignedIn: () -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()

    var mobile by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var manualCode by remember { mutableStateOf("") }
    var showCode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resendIn by remember { mutableStateOf(0) }

    LaunchedEffect(resendIn) {
        if (resendIn > 0) {
            delay(1000)
            resendIn -= 1
        }
    }

    fun openSite() {
        busy = true
        error = null
        try {
            val state = buildString { repeat(24) { append("0123456789abcdef"[(0..15).random()]) } }
            sessions.setPendingState(state)
            val redirect = Uri.encode("studikitesz://auth")
            val url = Uri.parse("${api.siteBase}/app-auth?app=studikitesz&redirect=$redirect&state=$state")
            runCatching {
                CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .setUrlBarHidingEnabled(true)
                    .build()
                    .launchUrl(context, url)
            }.onFailure {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                    .onFailure { error = "Could not open the browser." }
            }
        } finally {
            busy = false
        }
    }

    fun redeem(code: String) {
        val clean = code.trim()
        if (clean.length < 8) {
            error = "Paste the full code from the website."
            return
        }
        scope.launch {
            busy = true
            error = null
            try {
                api.exchangeCode(clean)
                sessions.clearPendingState()
                onSignedIn()
            } catch (t: Throwable) {
                error = t.message ?: "Sign-in failed. Try again."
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
                otpSent = true
                otp = ""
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

    // A studikitesz://auth deep link can arrive while this screen is open.
    LaunchedEffect(Unit) {
        container.authLink.collect { link ->
            if (link == null) return@collect
            val expected = sessions.pendingState()
            if (expected.isNotBlank() && link.state.isNotBlank() && link.state != expected) {
                error = "Sign-in could not be verified. Please try again."
                container.authLink.value = null
                return@collect
            }
            redeem(link.code)
            container.authLink.value = null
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
            Text("Welcome back", style = MaterialTheme.typography.headlineLarge, color = c.ink)
            Spacer(Modifier.height(Space.x2))
            Text(
                "Sign in to access your enrolled batches, handwritten notes and mentor chats.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
            )

            Spacer(Modifier.height(Space.x6))
            MonoButton(
                text = "Open Studi Kitesz",
                icon = Icons.Rounded.OpenInBrowser,
                busy = busy,
                onClick = { openSite() },
            )
            Spacer(Modifier.height(Space.x2))
            Text(
                "Continues securely in your default browser",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Space.x4))
            Text(
                if (showCode) "Hide manual code" else "I have a code from the website",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(R.pill))
                    .clickable { showCode = !showCode }
                    .padding(vertical = 4.dp),
                textAlign = TextAlign.Center,
            )
            if (showCode) {
                Spacer(Modifier.height(Space.x2))
                MonoField(
                    value = manualCode,
                    onValueChange = { manualCode = it.take(160) },
                    placeholder = "Paste authorization code",
                )
                Spacer(Modifier.height(Space.x2))
                MonoButton(
                    text = "Sign in with code",
                    busy = busy,
                    enabled = manualCode.trim().length >= 8,
                    onClick = { redeem(manualCode) },
                    secondary = true,
                )
            }

            Spacer(Modifier.height(Space.x5))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hairline(Modifier.weight(1f))
                Text(
                    "  OR PHONE + OTP  ",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.muted,
                )
                Hairline(Modifier.weight(1f))
            }
            Spacer(Modifier.height(Space.x5))

            MonoCard(padding = androidx.compose.foundation.layout.PaddingValues(Space.x4)) {
                Text("Mobile number", style = MaterialTheme.typography.labelMedium, color = c.muted)
                Spacer(Modifier.height(Space.x2))
                MonoField(
                    value = mobile,
                    onValueChange = { mobile = it.filter { ch -> ch.isDigit() }.take(10) },
                    placeholder = "98112 40918",
                    prefix = "+91",
                    keyboard = KeyboardType.Phone,
                )
                if (!otpSent) {
                    Spacer(Modifier.height(Space.x3))
                    MonoButton(text = "Send 6-digit OTP", busy = busy, onClick = { sendOtp() }, secondary = true)
                } else {
                    Spacer(Modifier.height(Space.x4))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Enter verification code",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.muted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (resendIn > 0) "0:${resendIn.toString().padStart(2, '0')}" else "Resend",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (resendIn > 0) c.muted else c.ink,
                            modifier = if (resendIn == 0) {
                                Modifier
                                    .clip(RoundedCornerShape(R.pill))
                                    .clickable { sendOtp() }
                            } else Modifier,
                        )
                    }
                    Spacer(Modifier.height(Space.x3))
                    OtpBoxes(value = otp, onValueChange = { otp = it })
                    Spacer(Modifier.height(Space.x3))
                    MonoButton(text = "Verify & continue", busy = busy, onClick = { verify() })
                    Spacer(Modifier.height(Space.x2))
                    Text(
                        "Change number",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.muted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(R.pill))
                            .clickable {
                                otpSent = false
                                otp = ""
                                error = null
                            }
                            .padding(vertical = 4.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (error != null) {
                Spacer(Modifier.height(Space.x4))
                ErrorNote(error.orEmpty())
            }

            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(Space.x6))
            Text(
                "By continuing you agree to the Studi Kitesz Terms & Privacy.",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Space.x4))
        }
    }
}
