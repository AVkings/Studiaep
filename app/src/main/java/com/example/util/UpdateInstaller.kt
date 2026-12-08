package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Downloads an update APK into app-private cache, checks it can genuinely replace
 * the installed build, then hands it to the system package installer through a
 * FileProvider URI — so the user keeps their data and never has to uninstall.
 */
object UpdateInstaller {

  private val client = OkHttpClient.Builder()
    .connectTimeout(25, TimeUnit.SECONDS)
    .readTimeout(180, TimeUnit.SECONDS)
    .build()

  suspend fun downloadAndInstall(context: Context, url: String): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      if (!url.startsWith("https://") && !url.startsWith("http://")) {
        throw IllegalArgumentException("Invalid update link")
      }
      val apk = File(context.cacheDir, "studikitez-update.apk")
      if (apk.exists()) apk.delete()

      val request = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.android.package-archive,*/*")
        .build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IllegalStateException("Update download failed (${response.code})")
        val body = response.body ?: throw IllegalStateException("Empty update download")
        apk.outputStream().use { out -> body.byteStream().copyTo(out) }
      }
      if (!apk.exists() || apk.length() < 1024L) throw IllegalStateException("Downloaded update looks incomplete")

      verifyReplaceable(context, apk)
      apk
    }.mapCatching { apk ->
      launchInstaller(context, apk)
    }
  }

  /**
   * Catches the two most common tap-to-update failures before the system installer
   * shows a scary dialog: wrong package / missing package info and a signing-key
   * mismatch ("app interferes with the package").
   */
  private fun verifyReplaceable(context: Context, apk: File) {
    val pm = context.packageManager
    val archive = pm.getPackageArchiveInfo(
      apk.absolutePath,
      PackageManager.GET_SIGNING_CERTIFICATES,
    ) ?: throw IllegalStateException(
      "This update file is not a valid StudiKitEZ build. Please try again from the update page.",
    )
    if (archive.packageName != context.packageName) {
      throw IllegalStateException("This update belongs to a different app and can't be installed.")
    }

    val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val installedSigners = installed.signingInfo?.apkContentsSigners.orEmpty()
      val archiveSigners = archive.signingInfo?.apkContentsSigners.orEmpty()
      if (installedSigners.isNotEmpty() && archiveSigners.isNotEmpty()) {
        val installedDigests = installedSigners.map { sha256(it.toByteArray()) }.toSet()
        val archiveDigests = archiveSigners.map { sha256(it.toByteArray()) }.toSet()
        if (installedDigests.intersect(archiveDigests).isEmpty()) {
          throw IllegalStateException(
            "This build was signed with a different key than your installed app, so Android blocks the " +
              "in-place update. Ask the team to publish the release-signed APK, or install the same build type once.",
          )
        }
      }
    }

    @Suppress("DEPRECATION")
    if (archive.versionCode < installed.versionCode) {
      throw IllegalStateException("The downloaded build is older than your current app.")
    }
  }

  private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  fun launchInstaller(context: Context, apk: File) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      !context.packageManager.canRequestPackageInstalls()
    ) {
      Toast.makeText(
        context,
        "Allow installs from StudiKitEZ once, then tap Update again.",
        Toast.LENGTH_LONG,
      ).show()
      runCatching {
        context.startActivity(
          Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
          ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
      }
      throw IllegalStateException("Install permission required")
    }

    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      apk,
    )

    // ACTION_INSTALL_PACKAGE is the legacy-but-most-compatible in-place updater on
    // several OEM skins that mishandle ACTION_VIEW for package archives.
    val legacy = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
      data = uri
      putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
      putExtra(Intent.EXTRA_RETURN_RESULT, false)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallback = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, "application/vnd.android.package-archive")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    val started = runCatching { context.startActivity(legacy); true }.getOrDefault(false)
    if (!started) {
      runCatching { context.startActivity(fallback) }.onFailure {
        throw IllegalStateException("No package installer found on this device.")
      }
    }
  }
}
