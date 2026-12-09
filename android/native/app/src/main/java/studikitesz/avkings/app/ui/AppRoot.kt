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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.BuildConfig
import studikitesz.avkings.app.feature.call.CallActivity
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private data class RequiredUpdate(
    val versionName: String,
    val versionCode: Int,
    val url: String,
    val notes: String,
)

private enum class Phase { Splash, Auth, Onboarding, Main, Blocked }

private const val TOUR_VERSION = 2

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    val usbOn by container.prefs.usbFlag.collectAsState()
    val securityAlert by container.securityAlert.collectAsState()

    var phase by remember { mutableStateOf(Phase.Splash) }
    var user by remember { mutableStateOf<User?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var showUsb by remember { mutableStateOf(false) }
    var showTour by remember { mutableStateOf(false) }
    var showTelegram by remember { mutableStateOf(false) }
    var requiredUpdate by remember { mutableStateOf<RequiredUpdate?>(null) }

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

    // A live heartbeat keeps the admin "active now" list correct.
    LaunchedEffect(phase, user?.uid) {
        if (phase != Phase.Main || user == null) return@LaunchedEffect
        while (true) {
            runCatching { container.api.presence() }
            delay(60_000)
        }
    }

    // A published higher version blocks the app until the user updates.
    LaunchedEffect(phase) {
        if (phase != Phase.Main) return@LaunchedEffect
        runCatching {
            val snap = FirebaseFirestore.getInstance()
                .collection("app")
                .orderBy("versionCode", Query.Direction.DESCENDING)
                .limit(1)
                .get()
                .await()
            val doc = snap.documents.firstOrNull() ?: return@runCatching null
            val data = doc.data ?: return@runCatching null
            val code = (data["versionCode"] as? Number)?.toInt() ?: 0
            if (code <= BuildConfig.VERSION_CODE) return@runCatching null
            RequiredUpdate(
                versionName = (data["version"] as? String).orEmpty().ifBlank { "v$code" },
                versionCode = code,
                url = (data["url"] as? String).orEmpty(),
                notes = (data["notes"] as? String).orEmpty(),
            )
        }.onSuccess { requiredUpdate = it }
    }

    // First main screen: explain every new feature, then invite to Telegram.
    LaunchedEffect(phase, user?.uid) {
        if (phase == Phase.Main && !container.prefs.tourSeen(TOUR_VERSION)) {
            showTour = true
        }
    }

    // A screenshot was attempted. Show the strike count; a ban locks the app.
    LaunchedEffect(securityAlert) {
        val alert = securityAlert ?: return@LaunchedEffect
        if (alert.banned) {
            val next = user?.copy(banned = true, strikes = alert.strikes)
            user = next
            phase = Phase.Blocked
        } else {
            scope.launch { loadUser()?.let { user = it } }
        }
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

        if (phase == Phase.Main) {
            val uid = user?.uid.orEmpty()
            ForceLockWatcher(uid = uid)
            IncomingCallWatcher(uid = uid)
        }

        if (requiredUpdate != null) {
            val update = requiredUpdate!!
            AlertDialog(
                onDismissRequest = { /* Compulsory: the app stays blocked. */ },
                confirmButton = {
                    TextButton(onClick = {
                        if (update.url.isNotBlank()) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(update.url))
                                )
                            }
                        }
                    }) { Text("Update now") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        if (update.url.isNotBlank()) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(update.url))
                                )
                            }
                        }
                    }) { Text("Download") }
                },
                title = { Text("Update required") },
                text = {
                    Column {
                        Text(
                            "A new version ${update.versionName} is available. You must update the app to continue.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Studio.colors.ink,
                        )
                        if (update.notes.isNotBlank()) {
                            Spacer(Modifier.height(Spacing.x2))
                            Text(
                                update.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = Studio.colors.muted,
                            )
                        }
                        Spacer(Modifier.height(Spacing.x2))
                        Text(
                            "Installed version: ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Studio.colors.muted,
                        )
                    }
                },
                containerColor = Studio.colors.surface,
                titleContentColor = Studio.colors.ink,
                textContentColor = Studio.colors.ink,
            )
        }

        if (showTour && requiredUpdate == null) {
            FeatureTourDialog {
                container.prefs.markTourSeen(TOUR_VERSION)
                showTour = false
                if (!container.prefs.telegramAsked()) {
                    showTelegram = true
                }
            }
        }

        if (showTelegram) {
            TelegramJoinDialog {
                container.prefs.markTelegramAsked()
                showTelegram = false
            }
        }

        if (securityAlert != null) {
            val alert = securityAlert!!
            AlertDialog(
                onDismissRequest = { container.securityAlert.value = null },
                confirmButton = {
                    TextButton(onClick = { container.securityAlert.value = null }) { Text("OK") }
                },
                title = { Text(if (alert.banned) "Screenshot blocked" else "Screenshot blocked") },
                text = {
                    Text(
                        if (alert.banned) {
                            "This was strike ${alert.strikes} of 3. Your account is now banned."
                        } else {
                            "A screenshot attempt was recorded. This is strike ${alert.strikes} of 3. " +
                                "At 3 strikes the account is banned."
                        }
                    )
                },
                containerColor = Studio.colors.surface,
                titleContentColor = Studio.colors.ink,
                textContentColor = Studio.colors.ink,
            )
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

/** Watches calls addressed to this user and opens the call screen. */
@Composable
private fun IncomingCallWatcher(uid: String) {
    if (uid.isBlank()) return
    val context = LocalContext.current
    val handled = remember { mutableSetOf<String>() }

    DisposableEffect(uid) {
        val db = FirebaseFirestore.getInstance()

        fun tryOpen(id: String, data: Map<String, Any>) {
            if (id in handled) return
            val state = (data["state"] as? String).orEmpty()
            if (state != "ringing") return
            val createdAt = (data["createdAt"] as? Number)?.toLong() ?: 0L
            if (createdAt > 0 && System.currentTimeMillis() - createdAt > 60_000) return
            val from = (data["from"] as? String).orEmpty()
            if (from.isBlank() || from == uid) return
            val peers = (data["toUids"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?.filter { it.isNotBlank() && it != uid }
                .orEmpty()
            handled.add(id)
            runCatching {
                context.startActivity(
                    CallActivity.intent(
                        context = context,
                        callId = id,
                        peerUid = from,
                        peerName = (data["fromName"] as? String).orEmpty()
                            .ifBlank { (data["title"] as? String).orEmpty() }
                            .ifBlank { "Incoming call" },
                        video = data["video"] != false,
                        incoming = true,
                        peers = peers,
                        threadId = (data["threadId"] as? String).orEmpty(),
                    )
                )
            }
        }

        val direct: ListenerRegistration = db.collection("calls")
            .whereEqualTo("to", uid)
            .limit(10)
            .addSnapshotListener { snap, _ ->
                snap?.documents?.forEach { doc ->
                    tryOpen(doc.id, doc.data.orEmpty())
                }
            }
        val group: ListenerRegistration = db.collection("calls")
            .whereArrayContains("toUids", uid)
            .limit(10)
            .addSnapshotListener { snap, _ ->
                snap?.documents?.forEach { doc ->
                    tryOpen(doc.id, doc.data.orEmpty())
                }
            }
        onDispose {
            direct.remove()
            group.remove()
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
        if ((user?.strikes ?: 0) > 0) {
            Spacer(Modifier.height(Spacing.x2))
            Text(
                "Strikes: ${user?.strikes} of 3",
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink,
            )
        }
        Spacer(Modifier.height(Spacing.x6))
        PrimaryButton("Sign out", modifier = Modifier.fillMaxWidth(), onClick = onSignOut)
    }
}
