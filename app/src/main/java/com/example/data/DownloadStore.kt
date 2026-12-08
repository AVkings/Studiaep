package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Offline media vault. Everything is stored inside app-private internal storage
 * (`filesDir/downloads`), so downloaded PDFs and lectures are only reachable from
 * inside StudiKitEZ — never from a generic gallery or file manager.
 */
data class DownloadedMedia(
  val id: String,
  val title: String,
  val path: String,
  val type: String, // "pdf" | "video"
  val sizeBytes: Long = 0L,
  val savedAt: Long = 0L,
) {
  val isPdf: Boolean get() = type == "pdf"
}

object DownloadStore {
  private const val INDEX_FILE = "index.json"

  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS)
    .build()

  private fun dir(context: Context): File =
    File(context.filesDir, "downloads").apply { if (!exists()) mkdirs() }

  private fun indexFile(context: Context) = File(dir(context), INDEX_FILE)

  fun list(context: Context): List<DownloadedMedia> {
    val file = indexFile(context)
    if (!file.exists()) return emptyList()
    return runCatching {
      val arr = JSONArray(file.readText())
      buildList {
        for (i in 0 until arr.length()) {
          val o = arr.optJSONObject(i) ?: continue
          val path = o.optString("path")
          if (path.isBlank() || !File(path).exists()) continue
          add(
            DownloadedMedia(
              id = o.optString("id"),
              title = o.optString("title"),
              path = path,
              type = o.optString("type", "video"),
              sizeBytes = o.optLong("size"),
              savedAt = o.optLong("at"),
            )
          )
        }
      }.sortedByDescending { it.savedAt }
    }.getOrDefault(emptyList())
  }

  suspend fun save(context: Context, url: String, title: String, type: String): DownloadedMedia =
    withContext(Dispatchers.IO) {
      if (!url.startsWith("https://") && !url.startsWith("http://")) {
        throw IllegalArgumentException("This link can't be downloaded")
      }
      val lower = url.lowercase()
      if (lower.contains(".m3u8")) {
        throw IllegalArgumentException("Live HLS streams can't be saved. Pick an MP4 quality.")
      }
      val isPdf = type == "pdf" || lower.contains(".pdf")
      val ext = when {
        isPdf -> ".pdf"
        else -> {
          val guess = url.substringBefore('?').substringAfterLast('.', "").lowercase()
          if (guess in listOf("mp4", "mkv", "webm", "m4v")) ".$guess" else ".mp4"
        }
      }
      val safeTitle = title.ifBlank { "StudiKitEZ file" }
        .replace(Regex("[^A-Za-z0-9 _.-]"), "")
        .trim()
        .ifBlank { "download" }
        .take(48)
      val stamp = System.currentTimeMillis()
      val fileName = "${safeTitle}_${stamp}${ext}"
      val target = File(dir(context), fileName)

      val request = Request.Builder().url(url).build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IllegalStateException("Download failed (${response.code})")
        val body = response.body ?: throw IllegalStateException("Empty download")
        target.outputStream().use { out -> body.byteStream().copyTo(out) }
      }
      if (!target.exists() || target.length() <= 0L) throw IllegalStateException("Downloaded file was empty")

      val item = DownloadedMedia(
        id = "${stamp}_${url.hashCode()}",
        title = safeTitle,
        path = target.absolutePath,
        type = if (isPdf) "pdf" else "video",
        sizeBytes = target.length(),
        savedAt = stamp,
      )
      writeIndex(context, list(context).filterNot { it.path == target.absolutePath } + item)
      item
    }

  fun delete(context: Context, item: DownloadedMedia) {
    runCatching { File(item.path).delete() }
    writeIndex(context, list(context).filterNot { it.id == item.id })
  }

  fun readBytes(item: DownloadedMedia): ByteArray = File(item.path).readBytes()

  private fun writeIndex(context: Context, items: List<DownloadedMedia>) {
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject().apply {
          put("id", item.id)
          put("title", item.title)
          put("path", item.path)
          put("type", item.type)
          put("size", item.sizeBytes)
          put("at", item.savedAt)
        }
      )
    }
    val file = indexFile(context)
    val tmp = File(file.parentFile, "$INDEX_FILE.tmp")
    tmp.writeText(arr.toString())
    if (file.exists()) file.delete()
    tmp.renameTo(file)
  }
}
