package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

object TelegramLauncher {

  private val TELEGRAM_PACKAGES = listOf(
    "org.telegram.messenger",
    "org.telegram.messenger.web",
    "org.telegram.plus",
    "org.thunderdog.challegram",
    "tw.nekomimi.nekogram",
    "nekox.messenger",
  )

  fun findInstalledTelegramPackage(context: Context): String? {
    val pm = context.packageManager
    for (pkg in TELEGRAM_PACKAGES) {
      val installed = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageInfo(pkg, 0)
        }
      }.isSuccess
      if (installed) return pkg
    }
    return null
  }

  /**
   * Checks if a Telegram app package is installed and opens the URL directly in Telegram;
   * otherwise falls back to the browser. Returns true if launched directly in Telegram app.
   */
  fun openTelegramUrl(context: Context, rawUrl: String): Boolean {
    val url = rawUrl.trim()
    if (!url.startsWith("https://") && !url.startsWith("http://")) return false

    val installedPkg = findInstalledTelegramPackage(context)
    if (installedPkg != null) {
      val directUri = toTelegramDeepUri(url)
      val directIntent = Intent(Intent.ACTION_VIEW, directUri).apply {
        setPackage(installedPkg)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      if (runCatching { context.startActivity(directIntent) }.isSuccess) {
        return true
      }
      val webInAppIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        setPackage(installedPkg)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      if (runCatching { context.startActivity(webInAppIntent) }.isSuccess) {
        return true
      }
    }

    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(browserIntent) }
    return false
  }

  private fun toTelegramDeepUri(url: String): Uri {
    val parsed = Uri.parse(url)
    val host = parsed.host?.lowercase().orEmpty()
    if (host == "t.me" || host == "telegram.me") {
      val segments = parsed.pathSegments
      val domain = segments.firstOrNull().orEmpty()
      val startParam = parsed.getQueryParameter("start")
      if (domain.isNotBlank()) {
        val builder = Uri.parse("tg://resolve").buildUpon()
          .appendQueryParameter("domain", domain)
        if (!startParam.isNullOrBlank()) {
          builder.appendQueryParameter("start", startParam)
        }
        return builder.build()
      }
    }
    return parsed
  }
}
