package com.studikitez.app.security

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import com.studikitez.app.data.ApiClient
import com.studikitez.app.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

data class SecurityAlert(val message: String, val graceSeconds: Int = 0, val kind: String = "usb")

/**
 * Anti-screenshot + anti-USB-debugging guard.
 *
 * FLAG_SECURE is always set by MainActivity so the OS itself blocks any screen
 * capture (the screenshot comes out black). This class adds the appraisal layer:
 * if the learner tries to capture the screen anyway we report it to the server,
 * which increments the authoritative strike counter, and USB debugging triggers
 * a 60-second blocking warning before a strike is recorded.
 */
class SecurityGuard(
  private val context: Context,
  private val api: ApiClient,
  private val store: SessionStore,
) {
  private var usbJob: Job? = null
  private var observer: ContentObserver? = null
  private var lastShotAt = 0L

  fun startUsbMonitor(
    scope: CoroutineScope,
    graceSeconds: Int,
    onWarning: (SecurityAlert) -> Unit,
    onClear: () -> Unit,
    onStrike: suspend (JSONObject) -> Unit,
  ) {
    usbJob?.cancel()
    usbJob = scope.launch {
      var warnedAt = 0L
      var reported = false
      while (isActive) {
        val enabled = runCatching {
          Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1 ||
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        if (enabled) {
          if (warnedAt == 0L) {
            warnedAt = SystemClock.elapsedRealtime()
            reported = false
            onWarning(SecurityAlert("USB debugging is on. Turn it off within $graceSeconds seconds or a strike will be recorded.", graceSeconds))
          } else if (!reported && (SystemClock.elapsedRealtime() - warnedAt) / 1000 >= graceSeconds) {
            reported = true
            val session = store.current()
            if (session.signedIn) {
              val result = runCatching { api.securityEvent(session, "usb_debug", "ADB enabled while the app was open") }.getOrNull()
              if (result != null) onStrike(result)
            }
          }
        } else if (warnedAt != 0L) {
          warnedAt = 0L
          reported = false
          onClear()
        }
        delay(5000)
      }
    }
  }

  fun startScreenshotWatcher(scope: CoroutineScope, onStrike: suspend (JSONObject) -> Unit) {
    if (observer != null) return
    val content = object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
        if (uri == null) return
        val now = System.currentTimeMillis()
        if (now - lastShotAt < 6000) return
        val name = runCatching {
          context.contentResolver.query(uri, arrayOf(MediaStore.Images.Media.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
          }
        }.getOrNull().orEmpty()
        val looksLikeShot = name.contains("screenshot", true) || name.contains("screen_shot", true)
        if (!looksLikeShot) return
        lastShotAt = now
        scope.launch {
          val session = store.current()
          if (!session.signedIn) return@launch
          val result = runCatching { api.securityEvent(session, "screenshot", "Screen capture: $name") }.getOrNull()
          if (result != null) onStrike(result)
        }
      }
    }
    observer = content
    runCatching {
      context.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, content)
    }
  }

  fun stop() {
    usbJob?.cancel()
    usbJob = null
    observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }
    observer = null
  }
}
