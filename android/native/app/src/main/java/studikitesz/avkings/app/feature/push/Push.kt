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

/** Notification channels. Ids match what the backend sends so every
 *  notification kind gets its own sound, vibration and priority. */
object Channels {
    const val GENERAL = "general"
    const val CALLS = "calls"
    const val SUPER = "super"
    const val LEARNING = "learning"
    const val REMINDERS = "reminders"
    const val MESSAGES = "messages"
    const val ANNOUNCEMENTS = "announcements"
    const val UPDATES = "updates"

    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        fun simple(id: String, name: String, importance: Int, description: String) {
            if (manager.getNotificationChannel(id) != null) return
            manager.createNotificationChannel(
                NotificationChannel(id, name, importance).apply { this.description = description }
            )
        }
        simple(GENERAL, context.getString(R.string.channel_general), NotificationManager.IMPORTANCE_DEFAULT, "General updates")
        simple(LEARNING, context.getString(R.string.channel_learning), NotificationManager.IMPORTANCE_DEFAULT, "New lectures, notes and tests")
        simple(MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH, "Direct messages, groups and Sallie mentions")
        simple(REMINDERS, "Study reminders", NotificationManager.IMPORTANCE_HIGH, "Reminders from Sallie")
        simple(ANNOUNCEMENTS, "Announcements", NotificationManager.IMPORTANCE_DEFAULT, "Site and batch announcements")
        simple(UPDATES, "App updates", NotificationManager.IMPORTANCE_LOW, "New app versions and maintenance")
        if (manager.getNotificationChannel(SUPER) == null) {
            manager.createNotificationChannel(
                NotificationChannel(SUPER, context.getString(R.string.channel_super), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Critical alerts"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
                }
            )
        }
        if (manager.getNotificationChannel(CALLS) == null) {
            val calls = NotificationChannel(
                CALLS,
                context.getString(R.string.channel_calls),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Incoming voice and video calls"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 700, 400, 700, 400, 700)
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
        }
    }

    /** Map a backend notification kind/type to a channel id. */
    fun channelFor(kind: String?): String = when ((kind ?: "").lowercase()) {
        "call", "calls", "incoming_call" -> CALLS
        "super", "critical", "urgent", "alert" -> SUPER
        "reminder", "reminders", "study_reminder" -> REMINDERS
        "message", "chat", "dm", "group", "mention", "sallie" -> MESSAGES
        "lecture", "video", "pdf", "test", "quiz", "course", "learning", "content", "notes", "flashcards" -> LEARNING
        "announcement", "notice", "broadcast", "offer" -> ANNOUNCEMENTS
        "update", "app_update", "maintenance", "release" -> UPDATES
        else -> GENERAL
    }

    /** Android 14+ needs the full-screen-intent permission for call screens. */
    fun ensureCallPermission(context: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager?.canUseFullScreenIntent() == true) return
            val intent = Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT").apply {
                data = android.net.Uri.parse("package:" + context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun canUseFullScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return runCatching {
            context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true
        }.getOrDefault(true)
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
        val kind = data["kind"] ?: data["type"]
        val channel = Channels.channelFor(kind)
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            data["route"]?.let { putExtra("route", it) }
        }
        post(
            title = title,
            body = body,
            channel = channel,
            pending = PendingIntent.getActivity(
                this, System.currentTimeMillis().toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
            fullScreen = channel == Channels.SUPER,
            data = data,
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
        post(title, body, Channels.SUPER, pending, fullScreen = true, data = data, extra = true)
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

        val group = data["group"] == "true"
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
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setTimeoutAfter(65_000L)
            .setContentIntent(openPending)
            .setFullScreenIntent(openPending, true)
            .addAction(0, "Decline", declinePending)
            .addAction(0, "Accept", acceptPending)
            .addExtras(android.os.Bundle().apply {
                putBoolean("android.call", true)
                putInt("android.callType", if (video) 1 else 0)
            })
        if (group) builder.setSubText("Group call")

        // Always attach the full-screen intent. On Android 14+ the system
        // ignores it unless the user allowed it; in that case the HIGH
        // channel still shows a heads-up with ringtone and vibration.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0
        ) {
            runCatching {
                NotificationManagerCompat.from(this)
                    .notify(Channels.callNotificationId(callId), builder.build())
            }
        }
        // Wake the screen so the incoming call is visible like a phone call.
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            val screen = pm?.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "studi:incoming_call",
            )
            screen?.acquire(6000L)
        }
    }

    private fun post(
        title: String,
        body: String,
        channel: String,
        pending: PendingIntent,
        fullScreen: Boolean,
        data: Map<String, String> = emptyMap(),
        extra: Boolean = false,
    ) {
        val builder = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_s)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .addExtras(android.os.Bundle().apply {
                putBoolean("android.tickerText", true)
                data["route"]?.let { putString("route", it) }
            })
        if (fullScreen) {
            builder.setFullScreenIntent(pending, true)
            builder.setCategory(NotificationCompat.CATEGORY_CALL)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0
        ) {
            val id = if (extra) (title + body).hashCode() else System.currentTimeMillis().toInt()
            NotificationManagerCompat.from(this).notify(id, builder.build())
        }
    }
}
