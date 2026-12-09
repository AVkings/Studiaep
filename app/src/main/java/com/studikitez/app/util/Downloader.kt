package com.studikitez.app.util

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import java.io.File

object Downloader {
  fun enqueue(context: Context, url: String, title: String) {
    if (!url.startsWith("http")) return
    val name = safeName(title) + "." + extension(url)
    val request = DownloadManager.Request(Uri.parse(url)).apply {
      setTitle(title.ifBlank { "StudiKitEZ download" })
      setDescription("Downloaded from StudiKitEZ")
      setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
      setAllowedOverMetered(true)
      setAllowedOverRoaming(true)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
      } else {
        setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
      }
    }
    runCatching { context.getSystemService(DownloadManager::class.java)?.enqueue(request) }
  }

  fun cacheFile(context: Context, url: String, key: String): File {
    val dir = File(context.cacheDir, "viewer").apply { mkdirs() }
    val ext = extension(url).ifBlank { "bin" }
    return File(dir, safeName(key).take(60) + "." + ext)
  }

  private fun extension(url: String): String {
    val path = url.substringBefore('?').substringBefore('#')
    val ext = path.substringAfterLast('.', "")
    return if (ext.length in 1..5) ext.lowercase() else ""
  }

  private fun safeName(raw: String): String =
    raw.trim().replace(Regex("[^A-Za-z0-9 _.-]"), "").replace(Regex("\\s+"), " ").take(64).ifBlank { "studikitez" }
}
