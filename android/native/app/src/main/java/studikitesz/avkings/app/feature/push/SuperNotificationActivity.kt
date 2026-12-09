package studikitesz.avkings.app.feature.push

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.components.PrimaryButton
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.ui.theme.StudioTheme

/** Full-screen critical alert. The backend sends these data-only and high priority. */
class SuperNotificationActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val title = intent.getStringExtra("title").orEmpty().ifBlank { "StudiKitEZ" }
        val body = intent.getStringExtra("body").orEmpty()
        setContent {
            val theme by studi.prefs.themeId.collectAsState()
            val serverThemes by studi.prefs.serverThemes.collectAsState()
            val pack by studi.prefs.premiumPack.collectAsState()
            StudioTheme(theme, serverThemes = serverThemes, pack = pack) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(Spacing.x6)
                        .statusBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing.x4),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "S",
                            style = MaterialTheme.typography.displayLarge,
                            fontWeight = FontWeight.Bold,
                            color = Studio.colors.ink,
                        )
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Studio.colors.ink,
                        )
                        if (body.isNotBlank()) {
                            Text(
                                body,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Studio.colors.muted,
                            )
                        }
                        PrimaryButton("Close") { finish() }
                    }
                }
            }
        }
    }
}
