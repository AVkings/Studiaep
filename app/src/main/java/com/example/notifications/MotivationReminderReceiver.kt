package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

object MotivationReminderScheduler {
  private const val REQUEST_CODE = 41903
  private const val INTERVAL_MILLIS = 4 * 60 * 60 * 1000L
  private const val PREFERENCES = "motivation_reminder"
  private const val ENABLED = "enabled"

  fun schedule(context: Context) {
    context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putBoolean(ENABLED, true).apply()
    if (!NotificationHelper.hasPermission(context)) return
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
    val pendingIntent = reminderIntent(context)
    alarmManager.setInexactRepeating(
      AlarmManager.ELAPSED_REALTIME_WAKEUP,
      SystemClock.elapsedRealtime() + INTERVAL_MILLIS,
      INTERVAL_MILLIS,
      pendingIntent,
    )
  }

  fun cancel(context: Context) {
    context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putBoolean(ENABLED, false).apply()
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
    alarmManager.cancel(reminderIntent(context))
  }

  fun isEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(ENABLED, false)

  private fun reminderIntent(context: Context): PendingIntent =
    PendingIntent.getBroadcast(
      context,
      REQUEST_CODE,
      Intent(context, MotivationReminderReceiver::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class MotivationReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
      if (MotivationReminderScheduler.isEnabled(context)) MotivationReminderScheduler.schedule(context)
    } else if (MotivationReminderScheduler.isEnabled(context)) {
      NotificationHelper.showMotivationReminder(context)
    }
  }
}
