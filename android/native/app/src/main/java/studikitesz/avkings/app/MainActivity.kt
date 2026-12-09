package studikitesz.avkings.app

import android.app.PictureInPictureParams
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.ui.AppRoot
import studikitesz.avkings.app.ui.theme.StudioTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var captureCallback: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Paid lessons, chats and profile screens must not appear in screenshots.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        readDeepLink(intent)
        setContent {
            val theme by studi.prefs.themeId.collectAsState()
            StudioTheme(themeId = theme) {
                AppRoot()
            }
        }
        registerCaptureWatch()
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
