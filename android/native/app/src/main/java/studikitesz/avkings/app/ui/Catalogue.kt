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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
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
import androidx.compose.runtime.setValue
import org.json.JSONObject
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.model.Lesson
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space
import java.net.URL

@Composable
fun LearnScreen(user: User?) {
    val c = Mono.colors
    var segment by remember { mutableStateOf("nexttoppers") }
    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Spacer(Modifier.height(Space.x4))
            Text(
                "Learn",
                style = MaterialTheme.typography.headlineLarge,
                color = c.ink,
                modifier = Modifier.padding(horizontal = Space.x5),
            )
            Spacer(Modifier.height(Space.x3))
            PillTabs(
                options = listOf("nexttoppers" to "NextToppers", "pw" to "PW"),
                selected = segment,
                onSelect = { segment = it },
                modifier = Modifier.padding(horizontal = Space.x5),
            )
            Spacer(Modifier.height(Space.x2))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (segment == "pw") PwScreen(embedded = true) else CatalogueScreen(user = user, embedded = true)
            }
        }
    }
}

@Composable
fun CatalogueScreen(user: User?, embedded: Boolean = false) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }

    var batches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Batch?>(null) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        error = null
        runCatching { Batch.list(container.api.batches()) }
            .onSuccess { batches = it }
            .onFailure { error = it.message ?: "Could not load batches." }
        loading = false
    }

    val batch = selected
    if (batch != null) {
        CourseDetailScreen(batch = batch, onBack = { selected = null })
        return
    }

    val body: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (embedded) Modifier else Modifier.statusBarsPadding()),
        ) {
            if (!embedded) {
                Spacer(Modifier.height(Space.x4))
                Text(
                    "Catalogue",
                    style = MaterialTheme.typography.headlineLarge,
                    color = c.ink,
                    modifier = Modifier.padding(horizontal = Space.x5),
                )
                Spacer(Modifier.height(Space.x4))
            } else {
                Spacer(Modifier.height(Space.x2))
            }
            Box(Modifier.padding(horizontal = Space.x5)) {
                MonoField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search batches",
                    trailing = { Icon(Icons.Rounded.Search, contentDescription = null, tint = c.muted, modifier = Modifier.size(18.dp)) },
                )
            }
            Spacer(Modifier.height(Space.x2))
            when {
                loading -> LoadingBox("Loading batches...")
                error != null -> Column(Modifier.padding(Space.x5)) { ErrorNote(error.orEmpty()) }
                batches.isEmpty() -> EmptyState("No batches", "No batches are available right now.")
                else -> {
                    val mine = user?.batches.orEmpty().toSet()
                    val filtered = batches.filter { query.isBlank() || it.title.contains(query.trim(), true) }
                    val enrolled = filtered.filter { it.id in mine }
                    val others = filtered.filter { it.id !in mine }
                    if (filtered.isEmpty()) {
                        EmptyState("No matches", "Try a different search.")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = Space.x5, end = Space.x5, bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(Space.x3),
                        ) {
                            if (enrolled.isNotEmpty()) {
                                item(key = "h-enrolled") { SectionLabel("Your enrolled courses") }
                                items(enrolled, key = { "en_${it.id}" }) { item ->
                                    BatchCard(
                                        batch = item,
                                        inMine = true,
                                        onClick = { selected = item },
                                    )
                                }
                            }
                            if (others.isNotEmpty()) {
                                item(key = "h-all") { SectionLabel(if (enrolled.isEmpty()) "All courses" else "Other courses") }
                                items(others, key = { "all_${it.id}" }) { item ->
                                    BatchCard(
                                        batch = item,
                                        inMine = false,
                                        onClick = { selected = item },
                                    )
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
private fun BatchCard(batch: Batch, inMine: Boolean, onClick: () -> Unit) {
    val c = Mono.colors
    MonoCard(onClick = onClick, padding = PaddingValues(Space.x4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(R.small))
                    .background(c.alt)
                    .border(1.dp, c.line, RoundedCornerShape(R.small)),
                contentAlignment = Alignment.Center,
            ) {
                if (batch.thumbnail.isNotBlank()) {
                    AsyncImage(
                        model = batch.thumbnail,
                        contentDescription = batch.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        initials(batch.title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = c.ink,
                    )
                }
            }
            Spacer(Modifier.width(Space.x3))
            Column(Modifier.weight(1f)) {
                Text(
                    batch.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = c.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    if (inMine) MonoTag("Enrolled", filled = true) else MonoTag(if (batch.old) "Archive" else "Batch")
                    if (batch.old && inMine) MonoTag("Archive")
                }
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

@Composable
private fun CourseDetailScreen(batch: Batch, onBack: () -> Unit) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }

    var folder by remember { mutableStateOf("0") }
    var trail by remember { mutableStateOf(listOf(batch.title)) }
    var lessons by remember { mutableStateOf<List<Lesson>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf<Lesson?>(null) }
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("contents") }
    var overview by remember { mutableStateOf<JSONObject?>(null) }
    var overviewLoading by remember { mutableStateOf(true) }

    LaunchedEffect(batch.id) {
        overviewLoading = true
        runCatching { container.api.overview(batch.id) }
            .onSuccess { overview = it }
        overviewLoading = false
    }

    BackHandler(enabled = folder != "0" && tab == "contents") {
        folder = "0"
        trail = listOf(batch.title)
    }

    LaunchedEffect(folder) {
        loading = true
        error = null
        val providerFolder = if (folder.all { it.isDigit() }) folder else null
        val provider = if (providerFolder != null) {
            runCatching { Lesson.list(container.api.content(batch.id, providerFolder)) }
                .getOrElse {
                    error = it.message ?: "Could not load lessons."
                    emptyList()
                }
        } else emptyList()
        val custom = runCatching { Lesson.customList(container.api.customContent(batch.id, folder)) }
            .getOrDefault(emptyList())
        lessons = custom + provider
        loading = false
    }

    val active = playing
    if (active != null) {
        LessonPlayScreen(
            batchId = batch.id,
            lesson = active,
            onBack = { playing = null },
        )
        return
    }

    MonoBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Space.x5, vertical = Space.x3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = {
                        if (folder == "0") onBack() else {
                            folder = "0"
                            trail = listOf(batch.title)
                        }
                    },
                )
                Spacer(Modifier.width(Space.x3))
                Column(Modifier.weight(1f)) {
                    Text(
                        trail.lastOrNull().orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (folder == "0") "All lessons" else trail.dropLast(1).joinToString(" / "),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CourseTabs(tab = tab, onSelect = { tab = it })
            if (tab == "timetable") {
                TimetablePane(overview, overviewLoading)
            }
            if (tab == "live") {
                LivePane(lessons.filter { it.isLive }, loading, error) { playing = it }
            }
            if (tab == "contents") {
            Box(Modifier.padding(horizontal = Space.x5)) {
                MonoField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search lessons, PDFs",
                    trailing = { Icon(Icons.Rounded.Search, contentDescription = null, tint = c.muted, modifier = Modifier.size(18.dp)) },
                )
            }
            when {
                loading -> LoadingBox("Loading lessons...")
                lessons.isEmpty() -> EmptyState(
                    if (error != null) "Could not load lessons" else "Nothing here yet",
                    error.orEmpty(),
                )
                else -> {
                    val visible = lessons.filter { query.isBlank() || it.title.contains(query.trim(), true) }
                    if (visible.isEmpty()) {
                        EmptyState("No matches", "Try a different search.")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = Space.x5, end = Space.x5, top = Space.x2, bottom = 28.dp),
                        ) {
                            item(key = "h-lessons") { SectionLabel("Lessons & notes") }
                            items(visible, key = { "${it.custom}_${it.id}" }) { lesson ->
                                LessonRow(lesson) {
                                    if (lesson.isFolder) {
                                        folder = lesson.id
                                        trail = trail + lesson.title
                                        query = ""
                                    } else {
                                        playing = lesson
                                    }
                                }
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

@Composable
private fun LessonRow(lesson: Lesson, onClick: () -> Unit) {
    val c = Mono.colors
    val icon = when {
        lesson.isFolder -> Icons.Rounded.Folder
        lesson.fileType == 1 -> Icons.Rounded.PictureAsPdf
        lesson.isLive -> Icons.Rounded.PlayCircleOutline
        else -> Icons.Rounded.PlayCircleOutline
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Space.x3))
        Column(Modifier.weight(1f)) {
            Text(
                lesson.title,
                style = MaterialTheme.typography.titleMedium,
                color = c.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                lesson.subtitle.ifBlank {
                    when {
                        lesson.isFolder -> "Folder"
                        lesson.fileType == 1 -> "PDF notes"
                        lesson.isLive -> "Live now"
                        else -> "Video lesson"
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Space.x2))
        if (lesson.fileType == 1 && !lesson.isFolder) {
            MonoTag("PDF")
        } else if (lesson.isLive) {
            MonoTag("Live", filled = true, danger = true)
        } else {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.muted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun LessonPlayScreen(batchId: String, lesson: Lesson, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    var url by remember { mutableStateOf<String?>(null) }
    var fileType by remember { mutableStateOf(lesson.fileType) }
    var title by remember { mutableStateOf(lesson.title) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lesson.id) {
        loading = true
        error = null
        runCatching {
            if (lesson.url.isNotBlank()) {
                url = lesson.url
                fileType = if (lesson.fileType == 1) 1 else 2
            } else {
                val json = container.api.play(batchId, lesson.id, lesson.vdcId, lesson.title)
                url = json.optString("file_url")
                fileType = json.optInt("file_type", 2)
                title = json.optString("title").ifBlank { lesson.title }
            }
        }.onFailure { error = it.message ?: "Could not open this lesson." }
        loading = false
    }

    val resolved = url
    if (!loading && error == null && !resolved.isNullOrBlank()) {
        val isPdf = fileType == 1 || resolved.contains(".pdf", true)
        if (!isPdf) {
            LaunchedEffect(lesson.id) {
                container.prefs.setLastLesson(title, lesson.subtitle.ifBlank { "Video lesson" })
            }
        }
        if (isPdf) {
            PdfViewerScreen(
                title = title,
                load = { downloadPdfBytes(container.api, resolved, batchId, lesson.id) },
                onBack = onBack,
            )
        } else {
            VideoPlayerScreen(url = resolved, title = title, onBack = onBack)
        }
        return
    }

    MonoBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            MonoTopBar(title = title, subtitle = "Lesson", onBack = onBack)
            when {
                loading -> LoadingBox("Opening lesson...")
                else -> Column(Modifier.padding(Space.x5)) {
                    ErrorNote(error ?: "This lesson has no playable file yet.")
                }
            }
        }
    }
}

suspend fun downloadPdfBytes(api: Api, url: String, courseId: String, contentId: String): ByteArray =
    withContext(Dispatchers.IO) {
        if (url.startsWith(api.apiBase)) {
            api.rawBytes(url)
        } else if (url.startsWith("http", true)) {
            URL(url).openStream().use { it.readBytes() }
        } else {
            java.io.File(url.removePrefix("file://")).readBytes()
        }
    }
