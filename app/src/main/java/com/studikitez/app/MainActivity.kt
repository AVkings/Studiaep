package com.studikitez.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.studikitez.app.push.Notifications
import com.studikitez.app.ui.AppRoot
import com.studikitez.app.ui.MainViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private val vm: MainViewModel by viewModels()
  private val deepRoute = mutableStateOf<String?>(null)

  private val notificationPermission =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

  override fun onCreate(savedInstanceState: Bundle?) {
    installSplashScreen()
    super.onCreate(savedInstanceState)
    // Screenshots are blocked by the OS for the whole app. The security layer
    // still reports attempts (which cannot actually capture pixels) so the
    // strike policy stays server-authoritative.
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    enableEdgeToEdge()
    // Edge-to-edge: the window must NOT resize for the keyboard. Compose
    // insets (imePadding / windowInsetsPadding) position content instead;
    // letting the window resize as well double-lifted chat inputs.
    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
    handleIntent(intent)

    setContent {
      AppRoot(
        vm = vm,
        onGoogle = { openGoogleAuth() },
        deepRoute = deepRoute.value,
        onConsumeRoute = { deepRoute.value = null },
      )
    }
    askForNotifications()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: Intent?) {
    if (intent == null) return
    val data: Uri? = intent.data
    if (data != null && data.scheme == "studikitesz" && data.host == "auth") {
      lifecycleScope.launch { vm.handleGoogle(data) }
      return
    }
    val route = intent.getStringExtra(Notifications.EXTRA_ROUTE).orEmpty()
    val callId = intent.getStringExtra(Notifications.EXTRA_CALL_ID).orEmpty()
    if (callId.isNotBlank()) {
      vm.setPendingCall(
        callId = callId,
        video = intent.getBooleanExtra(Notifications.EXTRA_CALL_VIDEO, false),
        from = intent.getStringExtra(Notifications.EXTRA_CALL_FROM).orEmpty(),
        name = intent.getStringExtra(Notifications.EXTRA_CALL_NAME).orEmpty(),
      )
    } else if (route.isNotBlank()) {
      deepRoute.value = route
    }
  }

  private fun openGoogleAuth() {
    lifecycleScope.launch {
      runCatching { Graph.auth.googleAuthUrl() }.onSuccess { uri ->
        runCatching {
          CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this@MainActivity, uri)
        }.onFailure {
          startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
      }
    }
  }

  private fun askForNotifications() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
      PackageManager.PERMISSION_GRANTED
    if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
  }
}
