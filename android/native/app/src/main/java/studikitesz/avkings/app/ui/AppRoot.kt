package studikitesz.avkings.app.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.ui.theme.R
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.provider.Settings
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import studikitesz.avkings.app.feature.call.CallActivity
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.Space

private enum class Phase { Splash, Auth, Onboarding, Main, Blocked }

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(Phase.Splash) }
    var user by remember { mutableStateOf<User?>(null) }
    var splashDone by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }

    // Force update: check Firebase "app" and GitHub releases. The app stays
    // locked on the update screen until the new version is installed.
    LaunchedEffect(Unit) {
        while (true) {
            update = UpdateGate.latest(context)
            delay(10 * 60_000L)
        }
    }

    LaunchedEffect(Unit) {
        delay(650)
        splashDone = true
    }

    suspend fun loadUser(): User? {
        val json = runCatching { container.api.me() }.getOrNull() ?: return null
        return User.from(json.optJSONObject("user") ?: json)
    }

    fun route(next: User?) {
        user = next
        phase = when {
            next == null -> Phase.Auth
            next.banned || next.suspended -> Phase.Blocked
            !next.onboardingDone -> Phase.Onboarding
            else -> Phase.Main
        }
    }

    fun bootstrap() {
        scope.launch {
            val loaded = loadUser()
            route(loaded)
            if (loaded != null) {
                runCatching { container.api.presence() }
                registerPush(context)
            }
        }
    }

    LaunchedEffect(splashDone) {
        if (!splashDone) return@LaunchedEffect
        if (container.sessions.read() == null) {
            phase = Phase.Auth
        } else {
            bootstrap()
        }
    }

    // Deep links that arrive outside the auth screen.
    LaunchedEffect(Unit) {
        container.authLink.collect { link ->
            if (link == null) return@collect
            if (phase == Phase.Auth) return@collect
            if (container.sessions.read() == null) {
                runCatching { container.api.exchangeCode(link.code) }
                    .onSuccess {
                        container.sessions.clearPendingState()
                        bootstrap()
                    }
            }
            container.authLink.value = null
        }
    }

    MonoBackground {
        val mustUpdate = update
        if (mustUpdate != null) {
            ForceUpdateScreen(mustUpdate)
        } else AnimatedContent(
            targetState = phase,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) },
            label = "phase",
        ) { current ->
            when (current) {
                Phase.Splash -> SplashScreen()
                Phase.Auth -> AuthScreen(
                    api = container.api,
                    sessions = container.sessions,
                    onSignedIn = { bootstrap() },
                )
                Phase.Onboarding -> OnboardingScreen(
                    api = container.api,
                    prefill = container.sessions.read(),
                    onDone = { bootstrap() },
                )
                Phase.Main -> {
                    val active = user
                    FirebaseAuthSync(active?.uid.orEmpty())
                    IncomingCallWatcher(active?.uid.orEmpty())
                    LaunchedEffect(active?.uid) {
                        if (active == null) return@LaunchedEffect
                        // Refresh profile on resume-ish interval (bans, premium).
                        while (true) {
                            delay(90_000)
                            runCatching { loadUser() }.getOrNull()?.let { fresh ->
                                if (fresh.banned || fresh.suspended) route(fresh) else user = fresh
                            }
                        }
                    }
                    // Sallie sends a study nudge every 3 hours while signed in.
                    LaunchedEffect(active?.uid) {
                        if (active == null) return@LaunchedEffect
                        val tips = listOf(
                            "Time for a quick doubt? Ask me anything.",
                            "3 hour reminder: revise one formula today.",
                            "Keep your streak alive. Open a lesson now.",
                            "Quiz yourself: explain today's topic in 3 lines.",
                        )
                        var n = 0
                        while (true) {
                            delay(3 * 60 * 60 * 1000L)
                            Channels.notifySallie(context, tips[n % tips.size])
                            n += 1
                        }
                    }
                    var adbAccepted by remember(active?.uid) { mutableStateOf(false) }
                    val adbOn = remember(active?.uid) {
                        runCatching {
                            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
                        }.getOrDefault(false)
                    }
                    var usbInfo by remember(active?.uid) { mutableStateOf<JSONObject?>(null) }
                    var usbChecked by remember(active?.uid) { mutableStateOf(false) }
                    LaunchedEffect(active?.uid, adbOn) {
                        val uid = active?.uid.orEmpty()
                        if (adbOn && active?.isAdmin != true && uid.isNotBlank()) {
                            val report = container.prefs.shouldReportUsb(uid)
                            if (report) runCatching { container.api.usbStrike() }.onSuccess { usbInfo = it }
                        }
                        usbChecked = true
                    }
                    // Admin force-block screen (forceMsgs/{uid}).
                    var forceLock by remember(active?.uid) { mutableStateOf<JSONObject?>(null) }
                    DisposableEffect(active?.uid) {
                        val uid = active?.uid.orEmpty()
                        if (uid.isBlank()) return@DisposableEffect onDispose {}
                        val reg = FirebaseFirestore.getInstance().collection("forceMsgs").document(uid)
                            .addSnapshotListener { snap, _ ->
                                val data = snap?.data
                                if (data == null) {
                                    forceLock = null
                                    return@addSnapshotListener
                                }
                                val expires = (data["expiresAt"] as? Number)?.toLong() ?: 0L
                                val alive = data["active"] != false && data["allowLeave"] != true &&
                                    (expires <= 0L || expires > System.currentTimeMillis())
                                forceLock = if (alive) JSONObject(data) else null
                            }
                        onDispose { reg.remove() }
                    }
                    Box(Modifier.fillMaxSize()) {
                        if (adbOn && active?.isAdmin != true && !adbAccepted) {
                            if (!usbChecked) {
                                LoadingBox("Checking device safety...")
                            } else {
                                UsbDebugWarning(
                                    strike = usbInfo,
                                    onContinue = {
                                        adbAccepted = true
                                        bootstrap()
                                    },
                                    onSignOut = {
                                        container.sessions.clear()
                                        container.prefs.pwSession = ""
                                        route(null)
                                    },
                                )
                            }
                        } else {
                            Shell(
                                user = active,
                                onSignOut = {
                                    container.sessions.clear()
                                    container.prefs.pwSession = ""
                                    route(null)
                                },
                                onRefreshUser = { bootstrap() },
                            )
                        }
                        val lock = forceLock
                        if (lock != null) {
                            ForceBlockScreen(lock) { action ->
                                if (action == "vote") bootstrap()
                            }
                        }
                    }
                }
                Phase.Blocked -> BlockedScreen(
                    user = user,
                    onRefresh = { bootstrap() },
                    onSignOut = {
                        container.sessions.clear()
                        route(null)
                    },
                )
            }
        }
    }

    // Presence heartbeat + topic subscriptions + token registration while signed in.
    LaunchedEffect(phase, user?.uid) {
        if (phase != Phase.Main || user == null) return@LaunchedEffect
        val current = user!!
        runCatching {
            val messaging = FirebaseMessaging.getInstance()
            messaging.subscribeToTopic("all")
            current.batches.forEach { batchId ->
                val topic = "batch_" + batchId.replace(Regex("[^A-Za-z0-9_.~-]"), "_")
                messaging.subscribeToTopic(topic)
            }
        }
        while (true) {
            runCatching { container.api.presence() }
            delay(60_000)
        }
    }
}

/** Shown when USB debugging is enabled on the phone, unless the user is an admin. */
@Composable
private fun UsbDebugWarning(strike: JSONObject?, onContinue: () -> Unit, onSignOut: () -> Unit) {
    val c = Mono.colors
    val banned = strike?.optBoolean("banned", false) == true
    val suspended = strike?.optBoolean("suspended", false) == true
    val strikes = strike?.optInt("strikes", 0) ?: 0
    val breath = rememberBreath(1800)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Space.x6),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Aura(glow = c.ink, intensity = 0.7f + 0.3f * breath, modifier = Modifier.size(70.dp)) {
            BrandMark(size = 28.dp, color = c.ink)
        }
        Spacer(Modifier.height(Space.x4))
        Text("USB debugging is on", style = MaterialTheme.typography.headlineLarge, color = c.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x3))
        Text(
            "This phone is connected to a computer with USB debugging. Your account and chats can be read from that computer. Turn USB debugging off in Developer options to stay safe.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.muted,
            textAlign = TextAlign.Center,
        )
        if (strikes > 0) {
            Spacer(Modifier.height(Space.x3))
            MonoTag(if (banned) "BANNED" else "SUSPENDED 24h", filled = true, danger = true)
            Spacer(Modifier.height(Space.x2))
            Text(
                if (banned) "This is strike $strikes of 3. The account is now banned."
                else "Strike $strikes of 3. The account is on hold for 24 hours. At 3 strikes it is banned.",
                style = MaterialTheme.typography.labelMedium,
                color = c.ink,
                textAlign = TextAlign.Center,
            )
        } else {
            Spacer(Modifier.height(Space.x3))
            Text(
                "Each time USB debugging is found, 1 strike is added and the account is suspended for 24 hours. 3 strikes = ban.",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(Space.x5))
        MonoButton(text = "Turn it off first (sign out)", onClick = onSignOut, secondary = true)
        Spacer(Modifier.height(Space.x2))
        MonoButton(text = if (suspended || banned) "See account status" else "I understand, continue", onClick = onContinue, aura = true)
    }
}

/** Full-screen lock sent by an admin through forceMsgs/{uid}. */
@Composable
private fun ForceBlockScreen(data: JSONObject, onAction: (String) -> Unit) {
    val c = Mono.colors
    val title = data.optString("title").ifBlank { "A message from Admin" }
    val text = data.optString("text").ifBlank { data.optString("body") }
    val from = data.optString("fromName").ifBlank { "Admin" }
    val breath = rememberBreath(2000)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(Space.x6),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Aura(glow = c.ink, intensity = 0.8f + 0.2f * breath, modifier = Modifier.size(76.dp)) {
                BrandMark(size = 30.dp, color = c.ink)
            }
            Spacer(Modifier.height(Space.x4))
            Text(title, style = MaterialTheme.typography.headlineLarge, color = c.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Space.x3))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(R.card))
                    .background(c.alt)
                    .padding(Space.x4),
            ) {
                Text(text, style = MaterialTheme.typography.bodyMedium, color = c.ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(Space.x3))
            Text("From $from", style = MaterialTheme.typography.labelMedium, color = c.muted)
            Spacer(Modifier.height(Space.x5))
            Text(
                "The admin will unlock this screen.",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SplashScreen() {
    val c = Mono.colors
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val breath = rememberBreath(1600)
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = 0.9f + 0.14f * breath
                scaleY = 0.9f + 0.14f * breath
            },
        ) {
            Aura(glow = c.ink, intensity = 0.6f + 0.4f * breath, modifier = Modifier.size(96.dp)) {
                BrandMark(size = 36.dp, color = c.ink)
            }
        }
        Spacer(Modifier.height(Space.x3))
        Text("Studi Kitesz", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = c.ink)
    }
}

@Composable
private fun BlockedScreen(user: User?, onRefresh: () -> Unit, onSignOut: () -> Unit) {
    val c = Mono.colors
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
            .padding(Space.x6),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandMark(size = 28.dp, color = c.ink)
        Spacer(Modifier.height(Space.x4))
        Text(
            if (banned) "Account banned" else "Account on hold",
            style = MaterialTheme.typography.headlineLarge,
            color = c.ink,
        )
        Spacer(Modifier.height(Space.x3))
        Text(
            if (banned) "This account is banned. You can appeal below — an admin reviews every appeal."
            else "This account is on hold. You can appeal below — an admin reviews every appeal.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Space.x3))
        Text("Strikes: ${user?.strikes ?: 0} of 3", style = MaterialTheme.typography.labelMedium, color = c.ink)
        val until = user?.suspendedUntil ?: 0L
        if (!banned && until > System.currentTimeMillis()) {
            val leftMin = ((until - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1)
            Spacer(Modifier.height(Space.x1))
            Text(
                "Hold ends in about ${(leftMin + 59) / 60} hour" + if ((leftMin + 59) / 60 == 1L) "" else "s" + ".",
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
            )
        }
        Spacer(Modifier.height(Space.x1))
        Text(if (banned) "3 strikes = ban." else "Each strike adds a hold. 3 strikes = ban.", style = MaterialTheme.typography.bodySmall, color = c.muted)

        if (sent || status == "pending") {
            Spacer(Modifier.height(Space.x5))
            Text(
                "Appeal received. It is waiting for an admin review.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
                textAlign = TextAlign.Center,
            )
        } else {
            Spacer(Modifier.height(Space.x5))
            MonoField(
                value = message,
                onValueChange = { message = it.take(1500) },
                placeholder = "Explain what happened (at least 10 characters)",
                singleLine = false,
                minLines = 3,
            )
            if (error.isNotBlank()) {
                Spacer(Modifier.height(Space.x2))
                ErrorNote(error)
            }
            Spacer(Modifier.height(Space.x3))
            MonoButton(
                text = if (busy) "Sending..." else "Send appeal",
                enabled = message.trim().length >= 10,
                busy = busy,
                onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        runCatching { container.api.appeal(message.trim()) }
                            .onSuccess { sent = true }
                            .onFailure { error = it.message ?: "Could not send the appeal." }
                        busy = false
                    }
                },
            )
        }
        Spacer(Modifier.height(Space.x4))
        MonoButton(text = "Check appeal status", onClick = onRefresh, secondary = true)
        Spacer(Modifier.height(Space.x2))
        MonoButton(text = "Sign out", onClick = onSignOut, secondary = true)
    }
}

/** Firestore rules require a real Firebase identity. Exchange the backend session once. */
@Composable
private fun FirebaseAuthSync(uid: String) {
    val context = LocalContext.current
    LaunchedEffect(uid) {
        if (uid.isBlank()) return@LaunchedEffect
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser?.uid == uid) return@LaunchedEffect
        runCatching {
            val token = context.studi.api.firebaseToken()
            if (token.isNotBlank()) auth.signInWithCustomToken(token).await()
        }
    }
}

private suspend fun registerPush(context: android.content.Context) {
    runCatching {
        val token = FirebaseMessaging.getInstance().token.await()
        if (token.isNotBlank()) {
            context.studi.prefs.fcmToken = token
            context.studi.api.registerDevice(token)
        }
    }
}

/** Watches calls addressed to this user and opens the call overlay. */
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
            val callerName = (data["fromName"] as? String).orEmpty()
                .ifBlank { (data["title"] as? String).orEmpty() }
                .ifBlank { "Incoming call" }
            val isVideo = data["video"] != false
            // Always ring with a full-screen call notification. Android blocks
            // activity starts from the background, so the notification is what
            // makes a backgrounded app ring. CallActivity cancels it on open.
            runCatching {
                Channels.showIncomingCall(
                    context = context,
                    callId = id,
                    fromUid = from,
                    callerName = callerName,
                    video = isVideo,
                    threadId = (data["threadId"] as? String).orEmpty(),
                    group = data["group"] == true,
                )
            }
            runCatching {
                context.startActivity(
                    CallActivity.intent(
                        context = context,
                        callId = id,
                        peerUid = from,
                        peerName = callerName,
                        video = isVideo,
                        incoming = true,
                        peers = peers,
                        threadId = (data["threadId"] as? String).orEmpty(),
                    ),
                )
            }
        }

        val direct: ListenerRegistration = db.collection("calls")
            .whereEqualTo("to", uid)
            .limit(10)
            .addSnapshotListener { snap, _ -> snap?.documents?.forEach { tryOpen(it.id, it.data.orEmpty()) } }
        val group: ListenerRegistration = db.collection("calls")
            .whereArrayContains("toUids", uid)
            .limit(10)
            .addSnapshotListener { snap, _ -> snap?.documents?.forEach { tryOpen(it.id, it.data.orEmpty()) } }
        onDispose {
            direct.remove()
            group.remove()
        }
    }
}
