package studikitesz.avkings.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.ui.AppRoot
import studikitesz.avkings.app.ui.theme.StudioTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var captureCallback: Any? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or not, the app still runs; calls fall back to heads-up */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Paid lessons, chats and profile screens must not appear in screenshots.
        // This flag is app-wide for this activity's life: nothing may clear it
        // (the player used to clear it on dispose, unprotecting every screen).
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        requestNotificationPermission()
        askCallPermissionOnce()
        registerPushToken()
        readDeepLink(intent)
        setContent {
            val theme by studi.prefs.themeId.collectAsState()
            val serverThemes by studi.prefs.serverThemes.collectAsState()
            val pack by studi.prefs.premiumPack.collectAsState()
            StudioTheme(themeId = theme, serverThemes = serverThemes, pack = pack) {
                AppRoot()
            }
        }
        registerCaptureWatch()
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onDestroy() {
        val callback = captureCallback as? android.app.Activity.ScreenCaptureCallback
        if (Build.VERSION.SDK_INT >= 34 && callback != null) {
            runCatching { unregisterScreenCaptureCallback(callback) }
        }
        super.onDestroy()
    }

    /**
     * Android 13+ needs POST_NOTIFICATIONS granted at runtime or incoming
     * call notifications are silently dropped. Ask once per cold start.
     */
    /** Ask once for full-screen incoming call UI on Android 14+. */
    private fun askCallPermissionOnce() {
        if (Build.VERSION.SDK_INT < 34) return
        val prefs = getSharedPreferences("sk_ui", MODE_PRIVATE)
        if (prefs.getBoolean("fullscreen_asked", false)) return
        prefs.edit().putBoolean("fullscreen_asked", true).apply()
        Channels.ensureCallPermission(this)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /**
     * onNewToken only fires when FCM rotates a token — usually *before*
     * sign-in, when there is no session to register it under. Re-register
     * the current token on every cold start once signed in, or call pushes
     * have nowhere to go.
     */
    private fun registerPushToken() {
        if (studi.sessions.read() == null) return
        runCatching {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                .addOnCompleteListener { task ->
                    val token = task.result ?: return@addOnCompleteListener
                    lifecycleScope.launch {
                        runCatching { studi.api.registerDevice(token) }
                    }
                }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readDeepLink(intent)
    }

    /** studikitesz://auth?code=...&state=... */
    private fun readDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "studikitesz" || data.host != "auth") return
        val code = data.getQueryParameter("code").orEmpty()
        if (code.isBlank()) return
        studi.authLink.value = AuthLink(code, data.getQueryParameter("state").orEmpty())
    }

    /**
     * Android 14 reports screenshot attempts even when FLAG_SECURE hides the
     * picture. That report becomes one strike. Three strikes ban the account on
     * the server. Older versions cannot detect an attempt; FLAG_SECURE stops
     * the capture itself.
     */
    private fun registerCaptureWatch() {
        if (Build.VERSION.SDK_INT < 34) return
        val callback = object : android.app.Activity.ScreenCaptureCallback {
            override fun onScreenCaptured() {
                reportScreenshot()
            }
        }
        captureCallback = callback
        runCatching { registerScreenCaptureCallback(mainExecutor, callback) }
    }

    private fun reportScreenshot() {
        lifecycleScope.launch {
            val result = runCatching { studi.api.securityEvent("screenshot", "android_capture") }.getOrNull()
            val strikes = result?.optInt("strikes", 0) ?: 0
            val banned = result?.optBoolean("banned", false) ?: false
            studi.securityAlert.value = SecurityAlert(
                strikes = strikes,
                banned = banned,
                reason = result?.optString("reason").orEmpty().ifBlank { "Screenshot attempt" },
            )
        }
    }

    /** Called by the player's "Widget" button. */
    fun enterFloatingPlayer() {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
            )
        }
    }

    companion object {
        /** Kept for callers that need the channel id without the push service. */
        fun generalChannel(): String = Channels.GENERAL
    }
}
