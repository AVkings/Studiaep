package studikitesz.avkings.app.feature.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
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
        val calls = NotificationChannel(
            CALLS,
            context.getString(R.string.channel_calls),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Incoming calls"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(calls)
        manager.createNotificationChannel(
            NotificationChannel(SUPER, context.getString(R.string.channel_super), NotificationManager.IMPORTANCE_HIGH)
        )
    }

    /** One stable notification id per call, so it can be cancelled reliably. */
    fun callNotificationId(callId: String): Int = callId.hashCode().let { if (it == 0) 1 else it }

    fun cancelCall(context: Context, callId: String) {
        if (callId.isBlank()) return
        runCatching {
            NotificationManagerCompat.from(context).cancel(callNotificationId(callId))
        }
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
        val title = message.notification?.title ?: data["title"] ?: data["fromName"] ?: "StudiKitEZ"
        val body = message.notification?.body ?: data["body"].orEmpty()
        val callId = data["callId"].orEmpty()

        when {
            type == "call_cancelled" || type == "call_ended" || data["action"] == "cancel_call" ->
                Channels.cancelCall(this, callId)
            // A call push is recognised by any of the fields the backend sends,
            // not just one exact key — a missing flag must never silently
            // downgrade an incoming call to a plain notification.
            type == "call" || data["call"] == "true" || callId.isNotBlank() ->
                notifyCall(title, body, data)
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
            this, (title + body).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        post(title, body, Channels.SUPER, pending, fullScreen = true)
    }

    private fun notifyCall(title: String, body: String, data: Map<String, String>) {
        val callId = data["callId"].orEmpty()
        if (callId.isBlank()) return
        val callerName = data["fromName"]?.takeIf { it.isNotBlank() }
            ?: title.takeIf { it.isNotBlank() && it != "StudiKitEZ" }
            ?: "Someone"
        val video = data["video"] != "false"
        val threadId = data["threadId"].orEmpty()

        fun callIntent(autoAccept: Boolean, decline: Boolean): Intent =
            CallActivity.intent(
                context = this,
                callId = callId,
                peerUid = data["from"].orEmpty(),
                peerName = callerName,
                video = video,
                incoming = true,
                threadId = threadId,
                autoAccept = autoAccept,
                decline = decline,
            )

        val openIntent = callIntent(autoAccept = false, decline = false)
        val openPending = PendingIntent.getActivity(
            this, Channels.callNotificationId(callId), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val acceptPending = PendingIntent.getActivity(
            this, Channels.callNotificationId(callId) + 1, callIntent(autoAccept = true, decline = false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val declinePending = PendingIntent.getActivity(
            this, Channels.callNotificationId(callId) + 2, callIntent(autoAccept = false, decline = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, Channels.CALLS)
            .setSmallIcon(R.drawable.ic_stat_s)
            .setContentTitle(callerName)
            .setContentText(body.ifBlank { if (video) "Incoming video call" else "Incoming voice call" })
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setContentIntent(openPending)
            .addAction(0, "Decline", declinePending)
            .addAction(0, "Accept", acceptPending)

        // Android 14+ only honours full-screen intents for calling apps the
        // user has granted them to; elsewhere the HIGH channel shows a
        // heads-up instead, which still surfaces over other apps.
        val manager = getSystemService(NotificationManager::class.java)
        val canFullScreen = Build.VERSION.SDK_INT < 34 || manager?.canUseFullScreenIntent() == true
        if (canFullScreen) builder.setFullScreenIntent(openPending, true)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0
        ) {
            runCatching {
                NotificationManagerCompat.from(this)
                    .notify(Channels.callNotificationId(callId), builder.build())
            }
        }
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
            val manager = getSystemService(NotificationManager::class.java)
            val canFullScreen = Build.VERSION.SDK_INT < 34 || manager?.canUseFullScreenIntent() == true
            if (canFullScreen) builder.setFullScreenIntent(pending, true)
            builder.setCategory(NotificationCompat.CATEGORY_CALL)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0
        ) {
            NotificationManagerCompat.from(this).notify(System.currentTimeMillis().toInt(), builder.build())
        }
    }
}
