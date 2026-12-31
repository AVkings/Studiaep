package studikitesz.avkings.app.feature.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import studikitesz.avkings.app.MainActivity
import studikitesz.avkings.app.R
import studikitesz.avkings.app.feature.call.CallActivity
import studikitesz.avkings.app.studi

/** Notification channels. Every notification kind gets its own importance. */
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
                NotificationChannel(id, name, importance).apply { this.description = description },
            )
        }
        simple(GENERAL, context.getString(R.string.channel_general), NotificationManager.IMPORTANCE_HIGH, "General updates")
        simple(LEARNING, context.getString(R.string.channel_learning), NotificationManager.IMPORTANCE_DEFAULT, "New lectures, notes and tests")
        simple(MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH, "Direct messages and groups")
        simple(REMINDERS, "Study reminders", NotificationManager.IMPORTANCE_HIGH, "Reminders")
        simple(ANNOUNCEMENTS, "Announcements", NotificationManager.IMPORTANCE_HIGH, "Admin announcements and notices")
        simple(UPDATES, "App updates", NotificationManager.IMPORTANCE_LOW, "New app versions and maintenance")
        if (manager.getNotificationChannel(SUPER) == null) {
            manager.createNotificationChannel(
                NotificationChannel(SUPER, context.getString(R.string.channel_super), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Critical alerts"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
                },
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
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(calls)
        }
    }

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

    fun canUseFullScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return runCatching {
            context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true
        }.getOrDefault(true)
    }

    fun callNotificationId(callId: String): Int = callId.hashCode().let { if (it == 0) 1 else it }

    fun cancelCall(context: Context, callId: String) {
        if (callId.isBlank()) return
        runCatching { NotificationManagerCompat.from(context).cancel(callNotificationId(callId)) }
    }

    /** Ring the phone with a full-screen incoming call notification. Used by
     *  FCM pushes and by the in-app call watcher, so a call also rings when
     *  the app is alive in the background. */
    fun showIncomingCall(
        context: Context,
        callId: String,
        fromUid: String,
        callerName: String,
        video: Boolean,
        threadId: String = "",
        group: Boolean = false,
    ) {
        if (callId.isBlank()) return
        val name = callerName.ifBlank { "Someone" }
        fun callIntent(autoAccept: Boolean, decline: Boolean): Intent =
            CallActivity.intent(
                context = context,
                callId = callId,
                peerUid = fromUid,
                peerName = name,
                video = video,
                incoming = true,
                threadId = threadId,
                autoAccept = autoAccept,
                decline = decline,
            )

        val baseId = callNotificationId(callId)
        val openPending = PendingIntent.getActivity(
            context, baseId, callIntent(false, false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val acceptPending = PendingIntent.getActivity(
            context, baseId + 1, callIntent(true, false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val declinePending = PendingIntent.getActivity(
            context, baseId + 2, callIntent(false, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = when {
            group && video -> "Incoming group video call"
            group -> "Incoming group voice call"
            video -> "Incoming video call"
            else -> "Incoming voice call"
        }
        val builder = NotificationCompat.Builder(context, CALLS)
            .setSmallIcon(R.drawable.ic_stat_s)
            .setContentTitle(name)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setShowWhen(true)
            .setTimeoutAfter(65_000L)
            .setContentIntent(openPending)
            .setFullScreenIntent(openPending, true)
            .addAction(0, "Decline", declinePending)
            .addAction(0, "Accept", acceptPending)
            .addExtras(Bundle().apply {
                putBoolean("android.call", true)
                putInt("android.callType", if (video) 1 else 0)
            })
        if (group) builder.setSubText("Group call")

        if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0) {
            runCatching {
                NotificationManagerCompat.from(context).notify(baseId, builder.build())
            }
        }
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            val screen = pm?.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "studi:incoming_call",
            )
            screen?.acquire(6000L)
        }
    }

    /** Local Sallie nudge. Fires every 3 hours from the app. */
    fun notifySallie(context: Context, text: String) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("route", "sallie")
        }
        val pending = PendingIntent.getActivity(
            context,
            7301,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_s)
            .setContentTitle("Sallie")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
        runCatching { NotificationManagerCompat.from(context).notify(7301, builder.build()) }
    }
}

class PushService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        val context = applicationContext
        context.studi.prefs.fcmToken = token
        if (context.studi.sessions.read() == null) return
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
            type == "call" || data["call"] == "true" || data["kind"] == "call" || callId.isNotBlank() ->
                notifyCall(title, body, data)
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
        val pending = PendingIntent.getActivity(
            this,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0) return
        val builder = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_s)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .addExtras(Bundle().apply {
                putBoolean("android.tickerText", true)
                data["route"]?.let { putString("route", it) }
            })
        runCatching {
            NotificationManagerCompat.from(this).notify(System.currentTimeMillis().toInt(), builder.build())
        }
    }

    private fun notifyCall(title: String, body: String, data: Map<String, String>) {
        val callId = data["callId"].orEmpty()
        if (callId.isBlank()) return
        val callerName = data["fromName"]?.takeIf { it.isNotBlank() }
            ?: title.takeIf { it.isNotBlank() && it != "StudiKitEZ" }
            ?: "Someone"
        Channels.showIncomingCall(
            context = this,
            callId = callId,
            fromUid = data["from"].orEmpty(),
            callerName = callerName,
            video = data["video"] != "false",
            threadId = data["threadId"].orEmpty(),
            group = data["group"] == "true",
        )
    }
}
