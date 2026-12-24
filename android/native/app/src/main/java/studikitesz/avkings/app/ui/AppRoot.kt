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
import studikitesz.avkings.app.ui.components.bounceClick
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
import studikitesz.avkings.app.core.Themes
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
    val sha256: String = "",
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
    var updateProgress by remember { mutableStateOf(-1f) }
    var updateReady by remember { mutableStateOf(false) }

    suspend fun loadUser(): User? {
        val response = runCatching { container.api.me() }
        val json = response.getOrNull() ?: return null
        return User.from(json.optJSONObject("user") ?: json)
    }

    fun route(next: User?) {
        user = next
        phase = when {
            next == null -> Phase.Auth
            // A strike suspends immediately; 3 strikes ban. Both land on the
            // blocked screen, which offers the appeal form in-app.
            next.banned || next.suspended -> Phase.Blocked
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

    // Keep the launcher icon in sync with the chosen appearance pack.
    LaunchedEffect(user?.uid) {
        val uid = user?.uid ?: return@LaunchedEffect
        if (uid.isNotBlank()) {
            studikitesz.avkings.app.core.IconSwitcher.apply(context, container.prefs.premiumPack.value)
        }
    }

    // Broadcast pushes go to FCM topics ("all", "batch_<id>") — subscribe
    // this device or admin "all users" sends reach nobody.
    LaunchedEffect(phase, user?.uid) {
        if (phase != Phase.Main) return@LaunchedEffect
        val current = user ?: return@LaunchedEffect
        runCatching {
            val messaging = com.google.firebase.messaging.FirebaseMessaging.getInstance()
            messaging.subscribeToTopic("all")
            current.batches.forEach { batchId ->
                val topic = "batch_" + batchId.replace(Regex("[^A-Za-z0-9_.~-]"), "_")
                messaging.subscribeToTopic(topic)
            }
        }
    }

    // Admin-published themes arrive without an APK update.
    LaunchedEffect(phase) {
        if (phase != Phase.Main) return@LaunchedEffect
        runCatching { container.api.design() }
            .onSuccess { container.prefs.setServerThemes(Themes.fromServer(it)) }
    }

    // A live heartbeat keeps the admin "active now" list correct.
    LaunchedEffect(phase, user?.uid) {
        if (phase != Phase.Main || user == null) return@LaunchedEffect
        while (true) {
            runCatching { container.api.presence() }
            delay(60_000)
        }
    }

    // Update flow: a newer version is offered on every entry to Main and can be
    // dismissed while the user keeps using the app. Its download may finish in
    // the background; the moment it is complete + verified the update becomes
    // compulsory — the app locks on the install prompt (persisted via
    // Updates.pending, so restarts cannot dodge it) until it is installed.
    LaunchedEffect(phase) {
        if (phase != Phase.Main) return@LaunchedEffect
        runCatching {
            studikitesz.avkings.app.core.Updates.pending(context)?.let { pend ->
                return@runCatching RequiredUpdate(
                    versionName = pend.versionName,
                    versionCode = pend.versionCode,
                    url = pend.url,
                    notes = pend.notes,
                    sha256 = pend.sha256,
                )
            }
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
                sha256 = (data["sha256"] as? String).orEmpty(),
            )
        }.onSuccess { found ->
            requiredUpdate = found
            if (found == null) {
                // Fall back to the latest GitHub Release: publishing a
                // release there is all it takes to offer an update.
                studikitesz.avkings.app.core.Updates.checkGitHub()?.let { latest ->
                    requiredUpdate = RequiredUpdate(
                        versionName = latest.versionName,
                        versionCode = latest.versionCode,
                        url = latest.url,
                        notes = latest.notes,
                        sha256 = latest.sha256,
                    )
                }
            }
        }
    }

    LaunchedEffect(requiredUpdate?.versionCode) {
        updateProgress = -1f
        updateReady = false
        // A completed+verified download (this session or a previous one)
        // restores the locked, must-install state for this version.
        val shown = requiredUpdate
        if (shown != null) {
            val pend = studikitesz.avkings.app.core.Updates.pending(context)
            if (pend != null && pend.versionCode == shown.versionCode) updateReady = true
        }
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
                    onRefresh = { bootstrapSignedIn() },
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
            val downloading = updateProgress >= 0f && !updateReady
            // Locked only after the download is complete + verified. Before
            // that the prompt can be dismissed and content stays usable.
            val locked = updateReady
            AlertDialog(
                onDismissRequest = { if (!locked) requiredUpdate = null },
                confirmButton = {
                    TextButton(
                        enabled = !downloading && update.url.isNotBlank(),
                        onClick = {
                            if (updateReady) {
                                runCatching {
                                    studikitesz.avkings.app.core.Updates.install(
                                        context,
                                        studikitesz.avkings.app.core.Updates.apkFile(context),
                                    )
                                }.onFailure {
                                    message = "Could not open the installer. Allow installs for this app in system settings."
                                }
                            } else {
                                updateProgress = 0f
                                scope.launch {
                                    val file = studikitesz.avkings.app.core.Updates.apkFile(context)
                                    val ok = studikitesz.avkings.app.core.Updates.download(update.url, file) { fraction ->
                                        updateProgress = fraction
                                    }
                                    if (ok && studikitesz.avkings.app.core.Updates.verify(file, update.sha256)) {
                                        // Download complete: from here the update is
                                        // compulsory. Persist it and lock the app on
                                        // this prompt (even if it was dismissed).
                                        studikitesz.avkings.app.core.Updates.savePending(
                                            context,
                                            update.versionName,
                                            update.versionCode,
                                            update.url,
                                            update.notes,
                                            update.sha256,
                                        )
                                        updateReady = true
                                        requiredUpdate = update
                                    } else {
                                        updateProgress = -1f
                                        message = "Update download failed. Check your connection and try again."
                                    }
                                }
                            }
                        },
                    ) {
                        Text(
                            when {
                                updateReady -> "Install update"
                                downloading && updateProgress >= 0f -> "Downloading ${(updateProgress * 100).toInt()}%"
                                downloading -> "Downloading…"
                                else -> "Download update"
                            },
                        )
                    }
                },
                dismissButton = {
                    if (!locked) {
                        TextButton(onClick = { requiredUpdate = null }) { Text("Later") }
                    }
                },
                title = { Text(if (locked) "Update required" else "Update available") },
                text = {
                    Column {
                        Text(
                            "Version ${update.versionName} is available." +
                                if (locked) " The download is complete. Install the update to keep using StudiKitEZ — content stays locked until you do."
                                else " Download it inside the app. You can keep using StudiKitEZ until the download finishes — after that, installing becomes required.",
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
                        if (downloading) {
                            Spacer(Modifier.height(Spacing.x3))
                            if (updateProgress >= 0f) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { updateProgress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                androidx.compose.material3.LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        if (updateReady) {
                            Spacer(Modifier.height(Spacing.x2))
                            Text(
                                "Downloaded. Tap Install and confirm once in the system installer.",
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
                // Only users who have not verified Telegram (server-side
                // flag on their profile) ever see the popup, and then at
                // most once a week.
                val uid = user?.uid.orEmpty()
                if (user != null && !user!!.telegramVerified && container.prefs.telegramNagDue(uid)) {
                    showTelegram = true
                }
            }
        }

        if (showTelegram) {
            TelegramJoinDialog(onVerified = { bootstrapSignedIn() }) {
                container.prefs.markTelegramShown(user?.uid.orEmpty())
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
private fun BlockedScreen(user: User?, onRefresh: () -> Unit, onSignOut: () -> Unit) {
    val colors = Studio.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val banned = user?.banned == true
    val status = user?.appealStatus.orEmpty()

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
            if (banned) "Account banned" else "Account on hold",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(Spacing.x2))
        Text(
            if (banned) {
                "${user?.strikes ?: 3} security strikes were recorded, so this account is banned. " +
                    "You can appeal below — an admin reviews every appeal."
            } else {
                "A security strike was recorded and this account is on hold. " +
                    "You can appeal below — an admin reviews every appeal."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.x3))
        Text(
            "Strikes: ${user?.strikes ?: 0} of 3",
            style = MaterialTheme.typography.labelMedium,
            color = colors.ink,
        )
        when {
            sent || status == "pending" -> {
                Spacer(Modifier.height(Spacing.x4))
                Text(
                    "Appeal received — it's waiting for an admin review. " +
                        "Tap “Check appeal status” after they reply.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                )
            }
            status == "rejected" -> {
                Spacer(Modifier.height(Spacing.x4))
                Text(
                    "Your last appeal was declined. You may appeal again below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Spacing.x3))
                AppealForm(message, { message = it }, busy, error) {
                    busy = true; error = ""
                    scope.launch {
                        runCatching { container.api.appeal(message.trim()) }
                            .onSuccess { sent = true }
                            .onFailure { error = it.message ?: "Could not send the appeal." }
                        busy = false
                    }
                }
            }
            else -> {
                Spacer(Modifier.height(Spacing.x4))
                AppealForm(message, { message = it }, busy, error) {
                    busy = true; error = ""
                    scope.launch {
                        runCatching { container.api.appeal(message.trim()) }
                            .onSuccess { sent = true }
                            .onFailure { error = it.message ?: "Could not send the appeal." }
                        busy = false
                    }
                }
            }
        }
        if (error.isNotBlank() && !sent) {
            Spacer(Modifier.height(Spacing.x2))
            Text(error, style = MaterialTheme.typography.bodySmall, color = colors.muted, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(Spacing.x4))
        PrimaryButton("Check appeal status", modifier = Modifier.fillMaxWidth(), onClick = onRefresh)
        Spacer(Modifier.height(Spacing.x2))
        Text(
            "Sign out",
            style = MaterialTheme.typography.labelMedium,
            color = colors.muted,
            modifier = Modifier.bounceClick { onSignOut() }.padding(Spacing.x2),
        )
    }
}

@Composable
private fun AppealForm(
    value: String,
    onValueChange: (String) -> Unit,
    busy: Boolean,
    error: String,
    onSubmit: () -> Unit,
) {
    val colors = Studio.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Appeal your ban",
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(Spacing.x2))
        StudioField(
            value = value,
            onValueChange = { onValueChange(it.take(1500)) },
            placeholder = "Explain what happened (at least 10 characters)",
        )
        Spacer(Modifier.height(Spacing.x3))
        PrimaryButton(
            if (busy) "Sending…" else "Send appeal",
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && value.trim().length >= 10,
            onClick = onSubmit,
        )
    }
}
