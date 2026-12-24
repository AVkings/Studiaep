package studikitesz.avkings.app

import android.app.Application
import android.content.Context
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.SessionStore
import studikitesz.avkings.app.core.UiPrefs
import studikitesz.avkings.app.feature.call.PeerConnectionFactoryHolder
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.feature.push.PushWork
import kotlinx.coroutines.flow.MutableStateFlow

/** Deep link payload from /app-auth. */
data class AuthLink(val code: String, val state: String)

/** Result of a screen-capture attempt, reported by MainActivity. */
data class SecurityAlert(val strikes: Int, val banned: Boolean, val reason: String)

class Container(context: Context) {
    val prefs = UiPrefs(context)
    val sessions = SessionStore(context)
    val api = Api(sessions)

    val authLink = MutableStateFlow<AuthLink?>(null)
    val banner = MutableStateFlow<String?>(null)
    val securityAlert = MutableStateFlow<SecurityAlert?>(null)
}

class StudiApp : Application() {

    lateinit var container: Container
        private set

    override fun onCreate() {
        super.onCreate()
        container = Container(this)
        Channels.create(this)
        PeerConnectionFactoryHolder.init(this)
        PushWork.schedule(this)
    }
}

val Context.studi: Container
    get() = (applicationContext as StudiApp).container
