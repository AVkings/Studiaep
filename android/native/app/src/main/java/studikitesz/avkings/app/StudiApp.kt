package studikitesz.avkings.app

import android.app.Application
import android.content.Context
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.Prefs
import studikitesz.avkings.app.core.SessionStore
import studikitesz.avkings.app.feature.call.PeerConnectionFactoryHolder
import studikitesz.avkings.app.feature.push.Channels
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow

/** Deep link payload from /app-auth. */
data class AuthLink(val code: String, val state: String)

/** Small floating video shown after the player is closed. */
data class MiniVideo(val url: String, val title: String, val position: Long, val playing: Boolean)

class Container(context: Context) {
    val prefs = Prefs(context)
    val sessions = SessionStore(context)
    val api = Api(sessions, prefs)

    val authLink = MutableStateFlow<AuthLink?>(null)
    /** Notification tap route ("chat", "notifications", ...). */
    val pendingRoute = MutableStateFlow<String?>(null)
    /** True while the video player or PDF viewer is open (hides the floating nav). */
    val playerActive = MutableStateFlow(false)
    /** Mini player state; non-null while a lesson keeps playing in the small bar. */
    val miniVideo = MutableStateFlow<MiniVideo?>(null)
    var sharedPlayer: ExoPlayer? = null
    var sharedUrl: String = ""

    fun releaseSharedPlayer() {
        runCatching { sharedPlayer?.release() }
        sharedPlayer = null
        sharedUrl = ""
    }
}

class StudiApp : Application() {
    lateinit var container: Container
        private set

    override fun onCreate() {
        super.onCreate()
        container = Container(this)
        Channels.create(this)
        PeerConnectionFactoryHolder.init(this)
    }
}

val Context.studi: Container
    get() = (applicationContext as StudiApp).container
