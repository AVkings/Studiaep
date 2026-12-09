package studikitesz.avkings.app.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class DownloadItem(
    val id: String,
    val title: String,
    val file: String,
    val isPdf: Boolean,
    val bytes: Long,
    val at: Long,
)

/**
 * Resources saved inside the app's private folder. The Android file picker and
 * other apps cannot see them, so a download stays an in-app resource.
 */
object Downloads {

    private const val INDEX = "downloads.json"

    private fun dir(context: Context): File =
        File(context.filesDir, "resources").apply { mkdirs() }

    private fun index(context: Context): File = File(context.filesDir, INDEX)

    fun list(context: Context): List<DownloadItem> {
        val raw = runCatching { index(context).readText() }.getOrNull() ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<DownloadItem>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val file = File(item.optString("file"))
            if (!file.exists()) continue
            out.add(
                DownloadItem(
                    id = item.optString("id"),
                    title = item.optString("title"),
                    file = file.absolutePath,
                    isPdf = item.optBoolean("pdf", false),
                    bytes = item.optLong("bytes", file.length()),
                    at = item.optLong("at", 0L),
                )
            )
        }
        return out.sortedByDescending { it.at }
    }

    fun find(context: Context, id: String): DownloadItem? =
        list(context).firstOrNull { it.id == id }

    /** Downloads a resource into app storage. Returns null when it fails. */
    suspend fun save(
        context: Context,
        id: String,
        title: String,
        url: String,
        isPdf: Boolean,
    ): DownloadItem? = withContext(Dispatchers.IO) {
        runCatching {
            val safe = id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(60)
            val extension = if (isPdf) "pdf" else url.substringBefore('?').substringAfterLast('.', "mp4").take(5)
            val target = File(dir(context), "${safe}_${System.currentTimeMillis()}.$extension")
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "StudiKitEZ/27 (Android)")
            }
            connection.inputStream.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            val item = DownloadItem(
                id = id,
                title = title.ifBlank { "Resource" },
                file = target.absolutePath,
                isPdf = isPdf,
                bytes = target.length(),
                at = System.currentTimeMillis(),
            )
            val items = list(context).filterNot { it.id == id } + item
            val array = JSONArray()
            items.forEach { entry ->
                array.put(
                    JSONObject()
                        .put("id", entry.id)
                        .put("title", entry.title)
                        .put("file", entry.file)
                        .put("pdf", entry.isPdf)
                        .put("bytes", entry.bytes)
                        .put("at", entry.at)
                )
            }
            index(context).writeText(array.toString())
            item
        }.getOrNull()
    }

    fun remove(context: Context, id: String) {
        val items = list(context)
        items.firstOrNull { it.id == id }?.let { runCatching { File(it.file).delete() } }
        val kept = items.filterNot { it.id == id }
        val array = JSONArray()
        kept.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("title", entry.title)
                    .put("file", entry.file)
                    .put("pdf", entry.isPdf)
                    .put("bytes", entry.bytes)
                    .put("at", entry.at)
            )
        }
        runCatching { index(context).writeText(array.toString()) }
    }
}
