package studikitesz.avkings.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import kotlinx.coroutines.launch

private enum class Phase { Splash, Auth, Onboarding, Main, Blocked }

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val usbOn by container.prefs.usbFlag.collectAsState()

    var phase by remember { mutableStateOf(Phase.Splash) }
    var user by remember { mutableStateOf<User?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var showUsb by remember { mutableStateOf(false) }

    suspend fun loadUser(): User? {
        val response = runCatching { container.api.me() }
        val json = response.getOrNull() ?: return null
        return User.from(json.optJSONObject("user") ?: json)
    }

    fun route(next: User?) {
        user = next
        phase = when {
            next == null -> Phase.Auth
            next.banned -> Phase.Blocked
            !next.onboardingDone -> Phase.Onboarding
            else -> Phase.Main
        }
    }

    fun bootstrapSignedIn() {
        scope.launch {
            val loaded = loadUser()
            route(loaded)
            if (loaded != null) runCatching { container.api.presence() }
        }
    }

    // Deep link from /app-auth.
    LaunchedEffect(Unit) {
        container.authLink.collect { link ->
            if (link == null) return@collect
            val expected = container.sessions.pendingState()
            if (expected.isNotBlank() && link.state.isNotBlank() && link.state != expected) {
                message = "Sign-in could not be verified. Please try again."
                container.authLink.value = null
                return@collect
            }
            scope.launch {
                try {
                    container.api.exchangeGoogleCode(link.code)
                    container.sessions.clearPendingState()
                    bootstrapSignedIn()
                } catch (t: Throwable) {
                    message = t.message ?: "Sign-in failed. Please try again."
                } finally {
                    container.authLink.value = null
                }
            }
        }
    }

    LaunchedEffect(usbOn, phase) {
        showUsb = usbOn && phase == Phase.Main
    }

    Box(Modifier.fillMaxSize().background(Studio.colors.background)) {
        AnimatedContent(
            targetState = phase,
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
            label = "phase",
        ) { current ->
            when (current) {
                Phase.Splash -> SplashScreen {
                    if (container.sessions.read() == null) {
                        phase = Phase.Auth
                    } else {
                        bootstrapSignedIn()
                    }
                }

                Phase.Auth -> AuthScreen(
                    api = container.api,
                    sessions = container.sessions,
                    onSignedIn = { bootstrapSignedIn() },
                )

                Phase.Onboarding -> OnboardingScreen(
                    api = container.api,
                    prefill = container.sessions.read(),
                    onDone = { bootstrapSignedIn() },
                )

                Phase.Main -> MainShell(
                    user = user,
                    onRefresh = { bootstrapSignedIn() },
                )

                Phase.Blocked -> BlockedScreen(
                    user = user,
                    onSignOut = {
                        container.sessions.clear()
                        container.prefs.setOnboardingDone(false)
                        route(null)
                    },
                )
            }
        }

        if (message != null) {
            AlertDialog(
                onDismissRequest = { message = null },
                confirmButton = {
                    TextButton(onClick = { message = null }) { Text("OK") }
                },
                title = { Text("Notice") },
                text = { Text(message.orEmpty()) },
                containerColor = Studio.colors.surface,
                titleContentColor = Studio.colors.ink,
                textContentColor = Studio.colors.ink,
            )
        }

        if (showUsb) {
            AlertDialog(
                onDismissRequest = { showUsb = false },
                confirmButton = {
                    TextButton(onClick = {
                        showUsb = false
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                        }
                    }) { Text("Open settings") }
                },
                dismissButton = {
                    TextButton(onClick = { showUsb = false }) { Text("Later") }
                },
                title = { Text("USB debugging is on") },
                text = {
                    Text(
                        "Turn off USB debugging to keep your account and content safe. " +
                            "This was reported to the team."
                    )
                },
                containerColor = Studio.colors.surface,
                titleContentColor = Studio.colors.ink,
                textContentColor = Studio.colors.ink,
            )
        }
    }
}

@Composable
private fun BlockedScreen(user: User?, onSignOut: () -> Unit) {
    val colors = Studio.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(Spacing.x6),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("S", style = MaterialTheme.typography.displayLarge, color = colors.ink)
        Spacer(Modifier.height(Spacing.x4))
        Text(
            if (user?.banned == true) "Account banned" else "Account on hold",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(Spacing.x2))
        Text(
            if (user?.banned == true) {
                "Three security strikes were recorded. You can send an appeal from the website."
            } else {
                "A security strike was recorded. Open the website to appeal or contact support."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.x6))
        PrimaryButton("Sign out", modifier = Modifier.fillMaxWidth(), onClick = onSignOut)
    }
}
