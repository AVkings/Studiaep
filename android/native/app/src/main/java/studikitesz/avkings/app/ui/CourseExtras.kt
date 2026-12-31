package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import org.json.JSONObject
import studikitesz.avkings.app.model.Lesson
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

/** Three big tabs at the top of a course: Timetable, Contents, Live classes. */
@Composable
fun CourseTabs(tab: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.x5, vertical = Space.x2),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        CourseTab("timetable", "Timetable", Icons.Rounded.EventNote, tab, onSelect, Modifier.weight(1f))
        CourseTab("contents", "Contents", Icons.Rounded.FolderOpen, tab, onSelect, Modifier.weight(1f))
        CourseTab("live", "Live classes", Icons.Rounded.LiveTv, tab, onSelect, Modifier.weight(1f))
    }
}

@Composable
private fun CourseTab(
    key: String,
    label: String,
    icon: ImageVector,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Mono.colors
    val active = key == selected
    val shape = RoundedCornerShape(R.card)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (active) c.ink else c.surface)
            .border(1.dp, if (active) c.ink else c.line, shape)
            .pressScale { onSelect(key) }
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) c.onInk else c.ink,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) c.onInk else c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun stripHtml(html: String): String =
    html.replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|div|li|tr|h[1-6])>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n\\s*\\n+"), "\n\n")
        .trim()

private fun imageUrls(html: String): List<String> {
    val out = mutableListOf<String>()
    Regex("(?i)<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']").findAll(html).forEach { m ->
        val url = m.groupValues.getOrNull(1).orEmpty()
        if (url.startsWith("https://") && url !in out) out.add(url)
    }
    return out
}

/** Timetable tab: schedule text and timetable images from the course overview. */
@Composable
fun TimetablePane(overview: JSONObject?, loading: Boolean) {
    val c = Mono.colors
    if (loading) {
        LoadingBox("Loading timetable...")
        return
    }
    val timetable = overview?.optJSONObject("timetable") ?: JSONObject()
    val description = timetable.optString("description")
    val text = stripHtml(description)
    val images = mutableListOf<String>()
    timetable.optJSONArray("images")?.let { arr ->
        for (i in 0 until arr.length()) {
            val u = arr.optString(i)
            if (u.startsWith("https://") && u !in images) images.add(u)
        }
    }
    images.addAll(imageUrls(description).filter { it !in images })
    if (text.isBlank() && images.isEmpty()) {
        EmptyState("No timetable yet", "The batch timetable will appear here when it is published.")
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.x5),
        verticalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        if (text.isNotBlank()) {
            Appear {
                MonoCard(padding = PaddingValues(Space.x4)) {
                    Text(
                        timetable.optString("title").ifBlank { "Timetable" },
                        style = MaterialTheme.typography.titleMedium,
                        color = c.ink,
                    )
                    Spacer(Modifier.height(Space.x2))
                    Text(
                        text.take(6000),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.ink,
                    )
                }
            }
        }
        images.forEach { url ->
            Appear {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(R.card))
                        .border(1.dp, c.line, RoundedCornerShape(R.card))
                        .background(Color.White),
                ) {
                    AsyncImage(
                        model = url,
                        contentDescription = "Timetable",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f),
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

/** Live classes tab: lessons marked live in this batch. */
@Composable
fun LivePane(live: List<Lesson>, loading: Boolean, error: String?, onOpen: (Lesson) -> Unit) {
    val c = Mono.colors
    if (loading) {
        LoadingBox("Loading live classes...")
        return
    }
    if (live.isEmpty()) {
        EmptyState(
            "No live class right now",
            error?.takeIf { it.isNotBlank() } ?: "Live classes appear here when a teacher starts one.",
        )
        return
    }
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Space.x5, end = Space.x5, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        items(live.size, key = { "${live[it].custom}_${live[it].id}" }) { index ->
            val lesson = live[index]
            val pulse = rememberBreath(1200, 0.4f, 1f)
            Appear {
                MonoCard(onClick = { onOpen(lesson) }, padding = PaddingValues(Space.x4)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulsingDot(color = c.badge, size = 8.dp)
                        Spacer(Modifier.size(Space.x2))
                        Text(
                            "LIVE NOW",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = c.badge,
                        )
                    }
                    Spacer(Modifier.height(Space.x2))
                    Text(
                        lesson.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = c.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(Space.x1))
                    Text(
                        lesson.subtitle.ifBlank { "Tap to join the live class" },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(Space.x2))
                    ProgressLine(0.15f + 0.85f * pulse)
                }
            }
        }
    }
}
