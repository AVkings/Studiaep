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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.ApiError
import studikitesz.avkings.app.model.PwAttachment
import studikitesz.avkings.app.model.PwBatch
import studikitesz.avkings.app.model.PwItem
import studikitesz.avkings.app.model.PwSubject
import studikitesz.avkings.app.model.PwTopic
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

@Composable
fun PwScreen(embedded: Boolean = false) {
    val context = LocalContext.current
    val container = remember { context.studi }
    var checked by remember { mutableStateOf(false) }
    var loggedIn by remember { mutableStateOf(false) }
    var userName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { container.api.pwSession() }.onSuccess { json ->
            loggedIn = json.optBoolean("loggedIn", false)
            userName = json.optJSONObject("user")?.optString("name").orEmpty()
        }
        checked = true
    }

    if (!checked) {
        LoadingBox("Checking PW session...")
    } else if (!loggedIn) {
        PwLoginScreen(
            api = container.api,
            onLoggedIn = {
                loggedIn = true
                userName = it
            },
            embedded = embedded,
        )
    } else {
        PwBrowser(
            api = container.api,
            userName = userName,
            onLogout = {
                loggedIn = false
                userName = ""
            },
            embedded = embedded,
        )
    }
}

@Composable
private fun PwLoginScreen(api: Api, onLoggedIn: (String) -> Unit, embedded: Boolean = false) {
    val c = Mono.colors
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resendIn by remember { mutableStateOf(0) }

    LaunchedEffect(resendIn) {
        if (resendIn > 0) {
            delay(1000)
            resendIn -= 1
        }
    }

    fun send() {
        val digits = phone.filter { it.isDigit() }.takeLast(10)
        if (!Regex("^[6-9]\\d{9}$").matches(digits)) {
            error = "Enter a valid 10-digit PW mobile number."
            return
        }
        scope.launch {
            busy = true
            error = null
            try {
                api.pwSendOtp(digits)
                sent = true
                otp = ""
                resendIn = 30
            } catch (t: Throwable) {
                error = t.message ?: "Could not send PW OTP."
            } finally {
                busy = false
            }
        }
    }

    fun verify() {
        val digits = phone.filter { it.isDigit() }.takeLast(10)
        val code = otp.filter { it.isDigit() }
        if (code.length < 4) {
            error = "Enter the OTP from your PW SMS."
            return
        }
        scope.launch {
            busy = true
            error = null
            try {
                val json = api.pwVerifyOtp(digits, code)
                val name = json.optJSONObject("user")?.optString("name").orEmpty()
                onLoggedIn(name)
            } catch (t: Throwable) {
                error = t.message ?: "Could not verify PW OTP."
            } finally {
                busy = false
            }
        }
    }

    val body: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (embedded) Modifier else Modifier.statusBarsPadding())
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.x5),
        ) {
            Spacer(Modifier.height(if (embedded) Space.x2 else Space.x4))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PW Batches", style = MaterialTheme.typography.headlineLarge, color = c.ink, modifier = Modifier.weight(1f))
                MonoTag("OTP Login")
            }
            Spacer(Modifier.height(Space.x1))
            Text("Physics Wallah", style = MaterialTheme.typography.bodySmall, color = c.muted)

            Spacer(Modifier.height(36.dp))
            Text(
                if (sent) "Enter the code" else "PW OTP Login",
                style = MaterialTheme.typography.headlineMedium,
                color = c.ink,
            )
            Spacer(Modifier.height(Space.x2))
            Text(
                if (sent) "Enter the 6-digit OTP sent to +91 ${phone.filter { it.isDigit() }} to open your batches."
                else "Sign in with your Physics Wallah phone number to browse batches, chapters, lectures and notes.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
            )
            Spacer(Modifier.height(Space.x5))

            if (!sent) {
                Text("Mobile number", style = MaterialTheme.typography.labelMedium, color = c.muted)
                Spacer(Modifier.height(Space.x2))
                MonoField(
                    value = phone,
                    onValueChange = { phone = it.filter { ch -> ch.isDigit() }.take(10) },
                    placeholder = "PW mobile number",
                    prefix = "+91",
                    keyboard = KeyboardType.Phone,
                )
                Spacer(Modifier.height(Space.x3))
                MonoButton(text = "Send PW OTP", busy = busy, onClick = { send() })
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Verification code", style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.weight(1f))
                    Text(
                        if (resendIn > 0) "0:${resendIn.toString().padStart(2, '0')}" else "Resend",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (resendIn > 0) c.muted else c.ink,
                        modifier = if (resendIn == 0) Modifier.clickable { send() } else Modifier,
                    )
                }
                Spacer(Modifier.height(Space.x3))
                OtpBoxes(value = otp, onValueChange = { otp = it })
                Spacer(Modifier.height(Space.x3))
                MonoButton(text = "Verify PW session", busy = busy, onClick = { verify() })
                Spacer(Modifier.height(Space.x2))
                Text(
                    "Change number",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.muted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(R.pill))
                        .clickable {
                            sent = false
                            otp = ""
                            error = null
                        }
                        .padding(vertical = 6.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }

            if (error != null) {
                Spacer(Modifier.height(Space.x4))
                ErrorNote(error.orEmpty())
            }
        }
    }
    if (embedded) body() else MonoBackground { body() }
}

private data class PwNav(
    val batchId: String = "",
    val batchTitle: String = "",
    val subjectId: String = "",
    val subjectTitle: String = "",
    val topicId: String = "",
    val topicTitle: String = "",
)

@Composable
private fun PwBrowser(api: Api, userName: String, onLogout: () -> Unit, embedded: Boolean = false) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()

    var nav by remember { mutableStateOf(PwNav()) }
    var batches by remember { mutableStateOf<List<PwBatch>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var subjects by remember { mutableStateOf<List<PwSubject>>(emptyList()) }
    var topics by remember { mutableStateOf<List<PwTopic>>(emptyList()) }
    var items by remember { mutableStateOf<List<PwItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Media states
    var videoUrl by remember { mutableStateOf<String?>(null) }
    var videoTitle by remember { mutableStateOf("") }
    var pdfTitle by remember { mutableStateOf<String?>(null) }
    var pdfLoader by remember { mutableStateOf<(suspend () -> ByteArray)?>(null) }
    var resolving by remember { mutableStateOf<String?>(null) }

    fun handleAuth(t: Throwable) {
        if (t is ApiError && (t.status == 401 || t.message?.contains("sign in", true) == true)) {
            container.prefs.pwSession = ""
            onLogout()
        } else {
            error = t.message ?: "Something went wrong."
        }
    }

    fun loadBatches(reset: Boolean = false) {
        scope.launch {
            loading = true
            error = null
            val nextPage = if (reset) 1 else page + 1
            runCatching { api.pwBatches(nextPage, query.trim(), reset) }
                .onSuccess { json ->
                    val list = PwBatch.list(json)
                    batches = if (reset) list else batches + list
                    page = nextPage
                    hasMore = json.optBoolean("hasMore", false)
                }
                .onFailure { handleAuth(it) }
            loading = false
        }
    }

    LaunchedEffect(Unit) { loadBatches(true) }

    fun loadSubjects() {
        scope.launch {
            loading = true
            error = null
            runCatching { api.pwBatch(nav.batchId, "subjects") }
                .onSuccess { subjects = PwSubject.list(it) }
                .onFailure { handleAuth(it) }
            loading = false
        }
    }

    fun loadTopics() {
        scope.launch {
            loading = true
            error = null
            runCatching { api.pwSubject(nav.batchId, nav.subjectId, 1) }
                .onSuccess { topics = PwTopic.list(it) }
                .onFailure { handleAuth(it) }
            loading = false
        }
    }

    fun loadItems() {
        scope.launch {
            loading = true
            error = null
            runCatching { api.pwTopic(nav.batchId, nav.subjectId, nav.topicId) }
                .onSuccess { items = PwItem.list(it) }
                .onFailure { handleAuth(it) }
            loading = false
        }
    }

    fun openVideo(item: PwItem) {
        if (resolving != null) return
        resolving = item.id
        scope.launch {
            error = null
            runCatching {
                api.pwVideo(
                    JSONObject()
                        .put("batchId", nav.batchId)
                        .put("subjectId", nav.subjectId)
                        .put("topicId", nav.topicId)
                        .put("contentId", item.id)
                        .put("videoId", item.videoId)
                        .put("title", item.title),
                )
            }.onSuccess { json ->
                val url = json.optString("url")
                if (url.isBlank()) {
                    error = "No playable video link was returned."
                } else {
                    videoTitle = json.optString("title").ifBlank { item.title }
                    videoUrl = url
                    container.prefs.setLastLesson(videoTitle, listOfNotNull(nav.topicTitle.takeIf { it.isNotBlank() }, "PW lecture").joinToString(" · "))
                }
            }.onFailure { handleAuth(it) }
            resolving = null
        }
    }

    fun openPdf(item: PwItem, attachment: PwAttachment?) {
        if (resolving != null) return
        resolving = item.id
        scope.launch {
            error = null
            runCatching {
                api.pwPdfInfo(
                    nav.batchId,
                    nav.subjectId,
                    item.id,
                    attachment?.name ?: item.title,
                    attachment?.url.orEmpty(),
                )
            }.onSuccess { info ->
                val url = info.optString("url")
                if (url.isBlank()) {
                    error = "This PDF has no file."
                } else {
                    val finalTitle = info.optString("title").ifBlank { attachment?.name ?: item.title }
                    pdfTitle = finalTitle
                    pdfLoader = {
                        suspendPdfBytes(api, nav.batchId, nav.subjectId, item.id, finalTitle, attachment?.url.orEmpty())
                    }
                }
            }.onFailure { handleAuth(it) }
            resolving = null
        }
    }

    // ---- Media overlays
    val currentVideo = videoUrl
    if (currentVideo != null) {
        VideoPlayerScreen(url = currentVideo, title = videoTitle, onBack = { videoUrl = null })
        return
    }
    val currentPdfTitle = pdfTitle
    val currentPdfLoader = pdfLoader
    if (currentPdfTitle != null && currentPdfLoader != null) {
        PdfViewerScreen(
            title = currentPdfTitle,
            load = currentPdfLoader,
            onBack = {
                pdfTitle = null
                pdfLoader = null
            },
        )
        return
    }

    // ---- Navigation
    BackHandler(enabled = nav.batchId.isNotBlank()) {
        nav = when {
            nav.topicId.isNotBlank() -> nav.copy(topicId = "", topicTitle = "")
            nav.subjectId.isNotBlank() -> nav.copy(subjectId = "", subjectTitle = "", topicId = "", topicTitle = "")
            else -> PwNav()
        }
        error = null
    }

    LaunchedEffect(nav) {
        when {
            nav.batchId.isBlank() -> loadBatches(true)
            nav.subjectId.isBlank() -> loadSubjects()
            nav.topicId.isBlank() -> loadTopics()
            else -> loadItems()
        }
    }

    val body: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (embedded) Modifier else Modifier.statusBarsPadding()),
        ) {
            if (nav.batchId.isBlank()) {
                Spacer(Modifier.height(if (embedded) Space.x2 else Space.x4))
                Row(
                    modifier = Modifier.padding(horizontal = Space.x5),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("PW Batches", style = MaterialTheme.typography.headlineLarge, color = c.ink)
                        Text(
                            if (userName.isNotBlank()) "Signed in as $userName" else "Physics Wallah",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        "Log out",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.ink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(R.pill))
                            .border(1.dp, c.line, RoundedCornerShape(R.pill))
                            .clickable {
                                scope.launch {
                                    runCatching { api.pwLogout() }
                                    onLogout()
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                Spacer(Modifier.height(Space.x4))
                Box(Modifier.padding(horizontal = Space.x5)) {
                    MonoField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Search PW batches",
                        trailing = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Search",
                                tint = c.muted,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable { loadBatches(true) },
                            )
                        },
                    )
                }
            } else {
                val title = when {
                    nav.topicId.isNotBlank() -> nav.topicTitle
                    nav.subjectId.isNotBlank() -> nav.subjectTitle
                    else -> nav.batchTitle
                }
                val subtitle = when {
                    nav.topicId.isNotBlank() -> "${nav.subjectTitle} · ${nav.batchTitle}"
                    nav.subjectId.isNotBlank() -> nav.batchTitle
                    else -> "Choose a subject"
                }
                Row(
                    modifier = Modifier.padding(horizontal = Space.x5, vertical = Space.x3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIcon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        onClick = {
                            nav = when {
                                nav.topicId.isNotBlank() -> nav.copy(topicId = "", topicTitle = "")
                                nav.subjectId.isNotBlank() -> nav.copy(subjectId = "", subjectTitle = "", topicId = "", topicTitle = "")
                                else -> PwNav()
                            }
                            error = null
                        },
                    )
                    Spacer(Modifier.width(Space.x3))
                    Column(Modifier.weight(1f)) {
                        Text(
                            title.ifBlank { "PW Batch" },
                            style = MaterialTheme.typography.headlineSmall,
                            color = c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (error != null) {
                Column(Modifier.padding(horizontal = Space.x5, vertical = Space.x2)) {
                    ErrorNote(error.orEmpty())
                }
            }

            val listLoading = loading && (
                nav.batchId.isBlank() && batches.isEmpty() ||
                    nav.batchId.isNotBlank() && nav.subjectId.isBlank() && subjects.isEmpty() ||
                    nav.subjectId.isNotBlank() && nav.topicId.isBlank() && topics.isEmpty() ||
                    nav.topicId.isNotBlank() && items.isEmpty()
                )

            when {
                listLoading -> LoadingBox("Loading...")

                nav.batchId.isBlank() -> {
                    if (batches.isEmpty() && !loading) {
                        EmptyState("No PW batches", "Try a different search.")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = Space.x5, vertical = Space.x2),
                            verticalArrangement = Arrangement.spacedBy(Space.x3),
                        ) {
                            item(key = "h-batches") { SectionLabel("Active batches") }
                            items(batches, key = { it.id }) { b ->
                                MonoCard(
                                    onClick = {
                                        nav = PwNav(batchId = b.id, batchTitle = b.title)
                                        subjects = emptyList()
                                        error = null
                                    },
                                    padding = PaddingValues(Space.x4),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        MonoTag("Active")
                                        Spacer(Modifier.weight(1f))
                                        Text(
                                            b.language.ifBlank { b.byName }.ifBlank { "PW" },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = c.muted,
                                            maxLines = 1,
                                        )
                                    }
                                    Spacer(Modifier.height(Space.x3))
                                    Text(
                                        b.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = c.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = listOfNotNull(
                                        b.byName.takeIf { it.isNotBlank() },
                                        b.language.takeIf { it.isNotBlank() && it != b.byName },
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(sub, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1)
                                    }
                                }
                            }
                            if (hasMore) {
                                item(key = "more") {
                                    MonoButton(
                                        text = if (loading) "Loading..." else "Load more batches",
                                        secondary = true,
                                        enabled = !loading,
                                        onClick = { loadBatches(false) },
                                    )
                                    Spacer(Modifier.height(Space.x4))
                                }
                            }
                        }
                    }
                }

                else -> {
                    when {
                        nav.subjectId.isBlank() -> {
                            if (subjects.isEmpty() && !loading) {
                                EmptyState("No subjects", "This batch has no subjects yet.")
                            } else {
                                // Subjects in a normal vertical list, one row per line.
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = Space.x5, end = Space.x5, top = Space.x2, bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(Space.x3),
                                ) {
                                    item(key = "h-subjects") { SectionLabel("Subjects") }
                                    itemsIndexed(subjects, key = { _, s -> s.id }) { _, s ->
                                        MonoCard(
                                            onClick = {
                                                nav = nav.copy(subjectId = s.id, subjectTitle = s.title, topicId = "", topicTitle = "")
                                                topics = emptyList()
                                                items = emptyList()
                                                error = null
                                            },
                                            padding = PaddingValues(Space.x4),
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        s.title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = c.ink,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    val sub = listOfNotNull(
                                                        s.lectureCount.takeIf { it > 0 }?.let { "$it lectures" },
                                                        s.tagCount.takeIf { it > 0 }?.let { "$it chapters" },
                                                    ).joinToString(" · ").ifBlank { "Open subject" }
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(sub, style = MaterialTheme.typography.bodySmall, color = c.muted)
                                                }
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = c.muted,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        nav.topicId.isBlank() -> {
                            if (topics.isEmpty() && !loading) {
                                EmptyState("No chapters", "This subject has no chapters yet.")
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = Space.x5, end = Space.x5, top = Space.x2, bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(Space.x2),
                                ) {
                                    items(topics, key = { it.id }) { t ->
                                        MonoCard(
                                            onClick = {
                                                nav = nav.copy(topicId = t.id, topicTitle = t.title)
                                                items = emptyList()
                                                error = null
                                            },
                                            padding = PaddingValues(Space.x4),
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        t.title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = c.ink,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    val sub = listOfNotNull(
                                                        t.videos.takeIf { it > 0 }?.let { "$it lectures" },
                                                        t.notes.takeIf { it > 0 }?.let { "$it notes" },
                                                        t.exercises.takeIf { it > 0 }?.let { "$it exercises" },
                                                    ).joinToString(" · ").ifBlank { "Open chapter" }
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(sub, style = MaterialTheme.typography.bodySmall, color = c.muted)
                                                }
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = c.muted,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            if (items.isEmpty() && !loading) {
                                EmptyState("Empty chapter", "No notes or lectures here yet.")
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = Space.x5, end = Space.x5, top = Space.x2, bottom = 28.dp),
                                ) {
                                    item(key = "h-items") { SectionLabel("Lectures & DPP") }
                                    items(items, key = { it.id }) { item ->
                                        when {
                                            item.isVideo -> {
                                                PwRow(
                                                    title = item.title,
                                                    subtitle = buildString {
                                                        if (resolving == item.id) append("Opening... ")
                                                        item.date.takeIf { it.isNotBlank() }?.let { append(it) }
                                                        if (isEmpty()) append("Watch lecture")
                                                    },
                                                    icon = Icons.Rounded.PlayCircleOutline,
                                                    tag = "Video",
                                                    onClick = { openVideo(item) },
                                                )
                                                Hairline()
                                            }
                                            item.isPdf || item.attachments.isNotEmpty() -> {
                                                val atts = item.attachments.ifEmpty {
                                                    listOf(PwAttachment(id = item.id, name = item.title, url = ""))
                                                }
                                                atts.forEachIndexed { index, att ->
                                                    PwRow(
                                                        title = att.name.ifBlank { item.title },
                                                        subtitle = if (resolving == item.id) "Opening..." else (item.date.ifBlank { "PDF notes" }),
                                                        icon = Icons.Rounded.PictureAsPdf,
                                                        tag = "PDF",
                                                        onClick = { openPdf(item, att) },
                                                    )
                                                    if (index != atts.lastIndex) Hairline()
                                                }
                                                Hairline()
                                            }
                                            else -> {
                                                PwRow(
                                                    title = item.title,
                                                    subtitle = if (item.kind == "exercise") {
                                                        if (item.questions > 0) "${item.questions} questions" else "Exercise"
                                                    } else "File",
                                                    icon = Icons.Rounded.PlayCircleOutline,
                                                    tag = if (item.kind == "exercise") "DPP" else "File",
                                                    onClick = null,
                                                )
                                                Hairline()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (embedded) body() else MonoBackground { body() }
}

@Composable
private fun PwRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: (() -> Unit)?,
) {
    val c = Mono.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Space.x3))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = c.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Space.x2))
        MonoTag(tag)
    }
}

private suspend fun suspendPdfBytes(
    api: Api,
    batchId: String,
    subjectId: String,
    pdfId: String,
    title: String,
    url: String,
): ByteArray = api.pwPdfBytes(batchId, subjectId, pdfId, title, url)
