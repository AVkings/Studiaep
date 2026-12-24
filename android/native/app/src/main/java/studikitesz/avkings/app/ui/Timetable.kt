package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.motion.ShimmerCard
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import org.json.JSONObject

/**
 * Batch time table — mirrors the website's "Time Table" tab
 * (frontend/content.html): images from the course overview plus any
 * schedule text, with a pinch-zoom viewer for the timetable shots.
 */
@Composable
fun TimetableScreen(batch: Batch, onBack: () -> Unit) {
    val colors = Studio.colors
    val timetableContext = LocalContext.current
    val container = remember { timetableContext.studi }

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("Time Table") }
    var courseTitle by remember { mutableStateOf(batch.title) }
    var dates by remember { mutableStateOf("") }
    var images by remember { mutableStateOf<List<String>>(emptyList()) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var zoomUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(batch.id, reload) {
        loading = true
        error = null
        runCatching { container.api.overview(batch.id) }
            .onSuccess { root ->
                val course: JSONObject = root.optJSONObject("course") ?: JSONObject()
                courseTitle = course.optString("title").ifBlank { batch.title }
                val start = course.optString("start_date")
                val end = course.optString("end_date")
                dates = listOfNotNull(
                    start.takeIf { it.isNotBlank() }?.let { "Starts $it" },
                    end.takeIf { it.isNotBlank() }?.let { "Ends $it" },
                ).joinToString(" · ")

                val tt: JSONObject = root.optJSONObject("timetable") ?: JSONObject()
                title = tt.optString("title").ifBlank { "Time Table" }
                val description = tt.optString("description")
                val found = mutableListOf<String>()
                Regex("""<img\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .findAll(description).forEach { match ->
                        val url = match.groupValues.getOrNull(1).orEmpty().trim()
                        if (url.startsWith("http", true) && url !in found) found.add(url)
                    }
                val arr = tt.optJSONArray("images")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val url = arr.optString(i).trim()
                        if (url.startsWith("http", true) && url !in found) found.add(url)
                    }
                }
                images = found
                lines = description
                    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("</(p|div|li|tr|h[1-6])>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&#39;", "'")
                    .replace("&quot;", "\"")
                    .lineSequence()
                    .map { it.replace(Regex("\\s+"), " ").trim() }
                    .filter { it.isNotBlank() }
                    .take(120)
                    .toList()
            }
            .onFailure { error = it.message ?: "Could not load the time table." }
        loading = false
    }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.x4, vertical = Spacing.x3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Back",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                    modifier = Modifier.bounceClick { onBack() }.padding(end = Spacing.x4),
                )
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                    Text(
                        courseTitle.ifBlank { batch.title },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                }
                Pill(text = "Refresh", onClick = { reload++ })
            }

            when {
                loading -> Column(Modifier.padding(Spacing.x4)) {
                    ShimmerCard(height = 180.dp)
                    Spacer(Modifier.height(Spacing.x3))
                    ShimmerCard(height = 120.dp)
                }

                error != null -> Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(Spacing.x4)
                        .clip(RoundedCornerShape(Radii.card))
                        .background(colors.surface)
                        .padding(Spacing.x4),
                ) {
                    Text("Time table unavailable", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                    Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.muted, modifier = Modifier.padding(top = Spacing.x1))
                    Spacer(Modifier.height(Spacing.x2))
                    Pill(text = "Try again", selected = true, onClick = { reload++ })
                }

                images.isEmpty() && lines.isEmpty() -> Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(Spacing.x4)
                        .clip(RoundedCornerShape(Radii.card))
                        .background(colors.surface)
                        .padding(Spacing.x4),
                ) {
                    Text("Time Table", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    Text(
                        "The timetable will appear here once the batch schedule is published.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                        modifier = Modifier.padding(top = Spacing.x1),
                    )
                }

                else -> {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.x4),
                    ) {
                        if (dates.isNotBlank()) {
                            Text(
                                dates,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.muted,
                                modifier = Modifier.padding(bottom = Spacing.x2),
                            )
                        }
                        if (images.isNotEmpty()) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((280 * ((images.size + 1) / 2)).dp),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
                                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
                                userScrollEnabled = false,
                            ) {
                                items(images) { url ->
                                    Box(
                                        Modifier
                                            .height(260.dp)
                                            .clip(RoundedCornerShape(Radii.card))
                                            .background(colors.surface)
                                            .bounceClick { zoomUrl = url },
                                    ) {
                                        AsyncImage(
                                            model = url,
                                            contentDescription = "Timetable",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(8.dp)
                                                .clip(RoundedCornerShape(Radii.pill))
                                                .background(Color.Black.copy(alpha = 0.55f))
                                                .padding(horizontal = 12.dp, vertical = 5.dp),
                                        ) {
                                            Text("Tap to view", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(Spacing.x3))
                        }
                        if (lines.isNotEmpty()) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(Radii.card))
                                    .background(colors.surface)
                                    .padding(Spacing.x4),
                            ) {
                                Text("Schedule details", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                                lines.forEach { line ->
                                    Text(
                                        line,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.ink,
                                        modifier = Modifier.padding(top = Spacing.x1),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(Spacing.x6))
                    }
                }
            }
        }

        val zoomed = zoomUrl
        if (zoomed != null) {
            var scale by remember(zoomed) { mutableStateOf(1f) }
            var offsetX by remember(zoomed) { mutableStateOf(0f) }
            var offsetY by remember(zoomed) { mutableStateOf(0f) }
            val transform = rememberTransformableState { scaleChange, panChange, _ ->
                scale = (scale * scaleChange).coerceIn(1f, 5f)
                if (scale > 1f) {
                    offsetX += panChange.x
                    offsetY += panChange.y
                } else {
                    offsetX = 0f
                    offsetY = 0f
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .statusBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = zoomed,
                    contentDescription = "Timetable full screen",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        }
                        .transformable(transform),
                )
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(Spacing.x4),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Pill(text = "Close", selected = false, onClick = {
                        zoomUrl = null
                    })
                    Text(
                        "Pinch to zoom · drag to pan",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                    )
                    Pill(text = "${(scale * 100).toInt()}%", onClick = {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    })
                }
            }
        }
    }
}
