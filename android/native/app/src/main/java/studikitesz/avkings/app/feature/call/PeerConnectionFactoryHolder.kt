package studikitesz.avkings.app.feature.call

import android.content.Context
import org.webrtc.PeerConnectionFactory

/** Holds the single, process-wide WebRTC PeerConnectionFactory.
 *
 * Initialised once in [StudiApp.onCreate] so that calls never race to
 * initialise the native WebRTC library on the caller thread (a common crash
 * source when two calls overlap or the activity is recreated mid-call).
 */
object PeerConnectionFactoryHolder {
    @Volatile private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            initialized = true
        } catch (t: Throwable) {
            // WebRTC init is best-effort: calls fall back gracefully.
            initialized = false
        }
    }
}
