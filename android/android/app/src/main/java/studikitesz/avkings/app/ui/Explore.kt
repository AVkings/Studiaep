package studikitesz.avkings.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.motion.ShimmerCard
import studikitesz.avkings.app.ui.motion.StaggeredAppear
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi

private enum class Filter { All, New, Old }

@Composable
fun ExploreScreen(user: User?) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors

    var batches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter.All) }
    var open by remember { mutableStateOf<Batch?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        runCatching { Batch.list(container.api.batches()) }.onSuccess { batches = it }
        loading = false
    }

    val shown = batches.filter { batch ->
        val matchesQuery = query.isBlank() || batch.title.contains(query, ignoreCase = true)
        val matchesFilter = when (filter) {
            Filter.All -> true
            Filter.New -> !batch.old
            Filter.Old -> batch.old
        }
        matchesQuery && matchesFilter
    }

    if (open != null) {
        CourseDetailScreen(
            batch = open!!,
            onBack = { open = null },
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        Column(Modifier.padding(horizontal = Spacing.x4)) {
            Spacer(Modifier.height(Spacing.x3))
            Text("Explore", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
            Spacer(Modifier.height(Spacing.x3))
            StudioField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search batches",
            )
            Spacer(Modifier.height(Spacing.x3))
            androidx.compose.foundation.layout.Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                Filter.entries.forEach { value ->
                    Pill(
                        text = when (value) {
                            Filter.All -> "All"
                            Filter.New -> "New"
                            Filter.Old -> "Archive"
                        },
                        selected = filter == value,
                        onClick = { filter = value },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.x3))
        }

        if (loading) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x4),
                horizontalArrangement = Arrangement.spacedBy(Spacing.x3),
                verticalArrangement = Arrangement.spacedBy(Spacing.x3),
            ) {
                items(6) { ShimmerCard(height = 140.dp) }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x4),
                horizontalArrangement = Arrangement.spacedBy(Spacing.x3),
                verticalArrangement = Arrangement.spacedBy(Spacing.x3),
            ) {
                itemsIndexed(shown) { index, batch ->
                    StaggeredAppear(index) {
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(Radii.card))
                                .background(colors.surface)
                                .bounceClick { open = batch },
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(96.dp)
                                    .background(colors.divider),
                            ) {
                                if (batch.thumbnail.isNotBlank()) {
                                    AsyncImage(
                                        model = batch.thumbnail,
                                        contentDescription = batch.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Text(
                                batch.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.ink,
                                maxLines = 2,
                                modifier = Modifier.padding(Spacing.x3),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Folder browser for one batch. */
@Composable
fun CourseDetailScreen(batch: Batch, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors

    var folder by remember { mutableStateOf("0") }
    var trail by remember { mutableStateOf(listOf("Root")) }
    var lessons by remember { mutableStateOf<List<studikitesz.avkings.app.model.Lesson>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf<studikitesz.avkings.app.model.Lesson?>(null) }

    BackHandler(enabled = folder != "0") {
        folder = "0"
        trail = listOf("Root")
    }

    LaunchedEffect(folder) {
        loading = true
        error = null
        runCatching {
            studikitesz.avkings.app.model.Lesson.list(container.api.content(batch.id, folder))
        }.onSuccess { lessons = it }
            .onFailure { error = it.message ?: "Could not load lessons." }
        loading = false
    }

    if (playing != null) {
        LessonPlayerScreen(
            batchId = batch.id,
            lesson = playing!!,
            onBack = { playing = null },
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        Column(Modifier.padding(Spacing.x4)) {
            Text(
                "Back",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier
                    .bounceClick {
                        if (folder == "0") onBack() else {
                            folder = "0"
                            trail = listOf("Root")
                        }
                    }
                    .padding(bottom = Spacing.x2),
            )
            Text(batch.title, style = MaterialTheme.typography.headlineSmall, color = colors.ink)
            Text(
                trail.joinToString("  /  "),
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }

        when {
            loading -> Column(Modifier.padding(Spacing.x4)) {
                ShimmerCard(height = 56.dp)
                Spacer(Modifier.height(Spacing.x2))
                ShimmerCard(height = 56.dp)
            }

            error != null -> Text(
                error.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                modifier = Modifier.padding(Spacing.x4),
            )

            else -> androidx.compose.foundation.lazy.LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.x4,
                    end = Spacing.x4,
                    bottom = Spacing.x8,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                itemsIndexed(lessons) { index, lesson ->
                    StaggeredAppear(index) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radii.button))
                                .background(colors.surface)
                                .bounceClick {
                                    if (lesson.isFolder) {
                                        folder = lesson.id
                                        trail = trail + lesson.title
                                    } else {
                                        playing = lesson
                                    }
                                }
                                .padding(Spacing.x4),
                        ) {
                            Text(
                                lesson.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                            )
                            Text(
                                if (lesson.isFolder) "Folder" else "Open lesson",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.unusedScope() = Unit
