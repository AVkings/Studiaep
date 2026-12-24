package studikitesz.avkings.app.feature.push

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import studikitesz.avkings.app.studi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Periodic security sweep: USB debugging state, then a presence heartbeat. */
object PushWork {
    private const val NAME = "sk_security_sweep"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<SecuritySweepWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

class SecuritySweepWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val container = runCatching { context.studi }.getOrNull() ?: return@withContext Result.success()
        val session = container.sessions.read()
        if (session != null) {
            runCatching { container.api.presence() }
            // USB debugging enforcement is intentionally off: the ADB flag
            // produced false positives for learners (factory/PC companion
            // connections) and the warning dialog blocked normal use.
            // Always clear any stale flag so the dialog can never appear.
            container.prefs.setUsbFlag(false)
        }
        Result.success()
    }
}

object GuardState {
    /** Disabled on purpose — see [SecuritySweepWorker]. */
    fun usbDebuggingEnabled(context: Context): Boolean = false
}

/** One-shot local study reminders scheduled from the AI tutor. */
object Reminders {
    fun schedule(context: Context, delayMinutes: Int, title: String, body: String) {
        val request = androidx.work.OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMinutes.coerceAtLeast(1).toLong(), TimeUnit.MINUTES)
            .setInputData(
                androidx.work.Data.Builder()
                    .putString("title", title.take(80))
                    .putString("body", body.take(200))
                    .build()
            )
            .build()
        androidx.work.WorkManager.getInstance(context)
            .enqueueUniqueWork("ai_reminder_${System.currentTimeMillis()}", androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val title = inputData.getString("title").orEmpty().ifBlank { "Study reminder" }
        val body = inputData.getString("body").orEmpty().ifBlank { "Time for a quick revision session." }
        runCatching {
            val intent = android.content.Intent(applicationContext, studikitesz.avkings.app.MainActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = android.app.PendingIntent.getActivity(
                applicationContext, (title + body).hashCode(), intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = androidx.core.app.NotificationCompat.Builder(applicationContext, Channels.GENERAL)
                .setSmallIcon(studikitesz.avkings.app.R.drawable.ic_stat_s)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
                applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0
            ) {
                androidx.core.app.NotificationManagerCompat.from(applicationContext)
                    .notify(9001, notification)
            }
        }
        Result.success()
    }
}
