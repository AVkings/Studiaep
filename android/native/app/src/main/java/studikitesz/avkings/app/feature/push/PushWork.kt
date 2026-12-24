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
        // Sallie check-in: one gentle notification a day (skipped when signed out).
        val checkIn = PeriodicWorkRequestBuilder<SallieCheckInWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork("sk_sallie_checkin", ExistingPeriodicWorkPolicy.KEEP, checkIn)
    }
}

/** Sallie reaches out once a day with a short study nudge. */
class SallieCheckInWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val container = runCatching { context.studi }.getOrNull() ?: return@withContext Result.success()
        val session = runCatching { container.sessions.read() }.getOrNull() ?: return@withContext Result.success()
        val name = session.displayName.trim().ifBlank { "there" }
        val lines = listOf(
            "Hey $name, Sallie here. A 10 minute revision now beats an hour later. Ready?",
            "Hi $name! Pick one topic and do 5 questions — I can make the quiz for you.",
            "Sallie checking in, $name. Try explaining one concept out loud; if it feels hard, ask me.",
            "Small steps win, $name. Open your notes for 5 minutes and I will help from there.",
        )
        val text = lines[(System.currentTimeMillis() / 86_400_000L).mod(lines.size).toInt()]
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 33 ||
                applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0
            ) {
                val intent = android.content.Intent(context, studikitesz.avkings.app.MainActivity::class.java).apply {
                    flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("route", "ai")
                }
                val pending = android.app.PendingIntent.getActivity(
                    context, 991, intent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                )
                val notification = androidx.core.app.NotificationCompat.Builder(context, Channels.MESSAGES)
                    .setSmallIcon(studikitesz.avkings.app.R.drawable.ic_stat_s)
                    .setContentTitle("Sallie · StudiKitEZ")
                    .setContentText(text)
                    .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(pending)
                    .build()
                androidx.core.app.NotificationManagerCompat.from(context).notify(4242, notification)
            }
        }
        Result.success()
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
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).build())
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

    /** Schedule a reminder at an exact wall-clock time (epoch millis). */
    fun scheduleAt(context: Context, atMillis: Long, title: String, body: String) {
        val minutes = ((atMillis - System.currentTimeMillis()) / 60000L).toInt()
        schedule(context, minutes.coerceAtLeast(1), title, body)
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
            val notification = androidx.core.app.NotificationCompat.Builder(applicationContext, Channels.REMINDERS)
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
