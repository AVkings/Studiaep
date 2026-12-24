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
            val usb = runCatching { GuardState.usbDebuggingEnabled(context) }.getOrDefault(false)
            if (usb) {
                container.prefs.setUsbFlag(true)
                runCatching { container.api.securityEvent("usb_debug", "ADB_ENABLED=1") }
            } else {
                container.prefs.setUsbFlag(false)
            }
        }
        Result.success()
    }
}

object GuardState {
    fun usbDebuggingEnabled(context: Context): Boolean = try {
        android.provider.Settings.Global.getInt(
            context.contentResolver,
            android.provider.Settings.Global.ADB_ENABLED,
            0,
        ) == 1
    } catch (t: Throwable) {
        false
    }
}
