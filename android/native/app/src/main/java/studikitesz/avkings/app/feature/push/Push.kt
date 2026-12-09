package studikitesz.avkings.app.feature.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import studikitesz.avkings.app.MainActivity
import studikitesz.avkings.app.R
import studikitesz.avkings.app.feature.call.CallActivity
import studikitesz.avkings.app.studi
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Channels match the ids the backend already sends: general, calls, super. */
object Channels {
    const val GENERAL = "general"
    const val CALLS = "calls"
    const val SUPER = "super"
    const val LEARNING = "learning"

    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(GENERAL, context.getString(R.string.channel_general), NotificationManager.IMPORTANCE_DEFAULT)
        )
        manager.createNotificationChannel(
            NotificationChannel(LEARNING, context.getString(R.string.channel_learning), NotificationManager.IMPORTANCE_DEFAULT)
        )
        manager.createNotificationChannel(
            NotificationChannel(CALLS, context.getString(R.string.channel_calls), NotificationManager.IMPORTANCE_HIGH)
        )
        manager.createNotificationChannel(
            NotificationChannel(SUPER, context.getString(R.string.channel_super), NotificationManager.IMPORTANCE_HIGH)
        )
    }
}

class PushService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        val context = applicationContext
        context.getSharedPreferences("sk_ui", Context.MODE_PRIVATE)
            .edit().putString("fcm_token", token).apply()
        val session = context.studi.sessions.read() ?: return
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { context.studi.api.registerDevice(token) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val type = data["type"].orEmpty()
        val title = message.notification?.title ?: data["title"] ?: "StudiKitEZ"
        val body = message.notification?.body ?: data["body"].orEmpty()

        when {
            type == "call" || data["call"] == "true" -> notifyCall(title, body, data)
            type == "super" || data["super"] == "true" -> notifySuper(title, body, data)
            else -> notifyStandard(title, body, data)
        }
    }

    private fun notifyStandard(title: String, body: String, data: Map<String, String>) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            data["route"]?.let { putExtra("route", it) }
        }
        post(
            title = title,
            body = body,
            channel = Channels.GENERAL,
            pending = PendingIntent.getActivity(
                this, System.currentTimeMillis().toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
            fullScreen = false,
        )
    }

    private fun notifySuper(title: String, body: String, data: Map<String, String>) {
        val intent = Intent(this, SuperNotificationActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("title", title)
            putExtra("body", body)
            putExtra("route", data["route"].orEmpty())
        }
        val pending = PendingIntent.getActivity(
            this, 44, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        post(title, body, Channels.SUPER, pending, fullScreen = true)
    }

    private fun notifyCall(title: String, body: String, data: Map<String, String>) {
        val callId = data["callId"].orEmpty()
        if (callId.isBlank()) return
        val intent = CallActivity.intent(
            context = this,
            callId = callId,
            peerUid = data["from"].orEmpty(),
            peerName = title,
            video = data["video"] != "false",
            incoming = true,
        )
        val pending = PendingIntent.getActivity(
            this, 45, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        post(title, body.ifBlank { "Incoming call" }, Channels.CALLS, pending, fullScreen = true)
    }

    private fun post(
        title: String,
        body: String,
        channel: String,
        pending: PendingIntent,
        fullScreen: Boolean,
    ) {
        val builder = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_s)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
        if (fullScreen) {
            builder.setFullScreenIntent(pending, true)
            builder.setCategory(NotificationCompat.CATEGORY_CALL)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0
        ) {
            NotificationManagerCompat.from(this).notify(System.currentTimeMillis().toInt(), builder.build())
        }
    }
}
