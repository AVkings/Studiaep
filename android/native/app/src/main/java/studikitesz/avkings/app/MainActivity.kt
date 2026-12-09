package studikitesz.avkings.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import studikitesz.avkings.app.ui.AppRoot
import studikitesz.avkings.app.ui.theme.StudioTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readDeepLink(intent)
        setContent {
            val theme by studi.prefs.themeId.collectAsState()
            StudioTheme(themeId = theme) {
                AppRoot()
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
}
