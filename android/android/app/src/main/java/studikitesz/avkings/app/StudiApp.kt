package studikitesz.avkings.app

import android.app.Application
import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import studikitesz.avkings.app.core.Api
import studikitesz.avkings.app.core.SessionStore
import studikitesz.avkings.app.core.UiPrefs
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.feature.push.PushWork
import kotlinx.coroutines.flow.MutableStateFlow

/** Deep link payload from /app-auth. */
data class AuthLink(val code: String, val state: String)

class Container(context: Context) {
    val prefs = UiPrefs(context)
    val sessions = SessionStore(context)
    val api = Api(sessions)

    val authLink = MutableStateFlow<AuthLink?>(null)
    val banner = MutableStateFlow<String?>(null)
}

class StudiApp : Application() {

    lateinit var container: Container
        private set

    override fun onCreate() {
        super.onCreate()
        container = Container(this)
        startFirebase()
        Channels.create(this)
        PushWork.schedule(this)
    }

    /**
     * The backend project (studiki) is registered for the old package id, so the
     * google-services plugin cannot be used. These values are public Firebase
     * identifiers, kept in code so Firestore and FCM still work.
     */
    private fun startFirebase() {
        if (FirebaseApp.getApps(this).isNotEmpty()) return
        try {
            val options = FirebaseOptions.Builder()
                .setApplicationId("1:730581787323:android:4e8362b57d2ae75814bf9e")
                .setApiKey("AIzaSyC-rmgPoS5L6JwNDdn_PNjVy_ZRxJkbsEE")
                .setProjectId("studiki")
                .setGcmSenderId("730581787323")
                .setStorageBucket("studiki.firebasestorage.app")
                .build()
            FirebaseApp.initializeApp(this, options)
        } catch (t: Throwable) {
            Log.w("StudiKitEZ", "Firebase start failed: ${t.message}")
        }
    }
}

val Context.studi: Container
    get() = (applicationContext as StudiApp).container
