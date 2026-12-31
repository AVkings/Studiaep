package studikitesz.avkings.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.ui.AppRoot
import studikitesz.avkings.app.ui.theme.MonoTheme
import studikitesz.avkings.app.ui.theme.LocalMonoColors

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Paid lessons, chats and profile screens must not appear in screenshots.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        requestNotificationPermission()
        askFullScreenPermissionOnce()
        readDeepLink(intent)
        readRoute(intent)
        setContent {
            val theme by studi.prefs.theme.collectAsState()
            MonoTheme(themeMode = theme) {
                val colors = LocalMonoColors.current
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                androidx.compose.runtime.SideEffect {
                    controller.isAppearanceLightStatusBars = !colors.isDark
                    controller.isAppearanceLightNavigationBars = !colors.isDark
                    window.decorView.setBackgroundColor(colors.bg.toArgb())
                }
                AppRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readDeepLink(intent)
        readRoute(intent)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    /** Android 14+ needs permission for the full-screen incoming call overlay. */
    private fun askFullScreenPermissionOnce() {
        if (Build.VERSION.SDK_INT < 34) return
        val prefs = getSharedPreferences("mono_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("fullscreen_asked", false)) return
        prefs.edit().putBoolean("fullscreen_asked", true).apply()
        if (Channels.canUseFullScreen(this)) return
        runCatching {
            val intent = Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT").apply {
                data = android.net.Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun readRoute(intent: Intent?) {
        val route = intent?.getStringExtra("route")?.trim().orEmpty()
        if (route.isNotBlank()) studi.pendingRoute.value = route
    }

    /** studikitesz://auth?code=...&state=... */
    private fun readDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "studikitesz" || data.host != "auth") return
        val code = data.getQueryParameter("code").orEmpty()
        if (code.isBlank()) return
        studi.authLink.value = AuthLink(code, data.getQueryParameter("state").orEmpty())
    }
}
