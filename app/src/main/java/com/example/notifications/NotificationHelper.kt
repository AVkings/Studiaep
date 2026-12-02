package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NotificationHelper {

  const val CHANNEL_ADMIN = "studikitez_admin_notices"
  const val CHANNEL_UPDATES = "studikitez_app_updates"
  const val CHANNEL_MOTIVATION = "studikitez_motivation"

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val adminChannel = NotificationChannel(
      CHANNEL_ADMIN,
      "Admin Announcements & Messages",
      NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
      description = "Notifications sent by StudiKitEZ admins and inbox replies."
    }
    val updateChannel = NotificationChannel(
      CHANNEL_UPDATES,
      "App Updates",
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = "Alerts when a new StudiKitEZ Android version is available."
    }
    val motivationChannel = NotificationChannel(
      CHANNEL_MOTIVATION,
      "Study Reminders",
      NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
      description = "Periodic study reminders, based on your learning plan."
    }
    manager.createNotificationChannel(adminChannel)
    manager.createNotificationChannel(updateChannel)
    manager.createNotificationChannel(motivationChannel)
  }

  fun hasPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  fun showAdminNotice(context: Context, noticeId: String, title: String, body: String): Boolean {
    if (!hasPermission(context)) return false
    ensureChannels(context)
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pending = PendingIntent.getActivity(
      context,
      noticeId.hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_ADMIN)
      .setSmallIcon(R.drawable.ic_stat_studikitez)
      .setContentTitle(title.ifBlank { "StudiKitEZ Notice" })
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setAutoCancel(true)
      .setContentIntent(pending)
      .build()
    return try {
      NotificationManagerCompat.from(context).notify(noticeId.hashCode(), notification)
      true
    } catch (error: SecurityException) {
      Log.w("StudiKitEZ", "Notification permission was revoked before the alert could be shown", error)
      false
    }
  }

  fun showAppUpdateNotice(context: Context, versionName: String, notes: String) {
    if (!hasPermission(context)) return
    ensureChannels(context)
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pending = PendingIntent.getActivity(
      context,
      9001,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val text = if (notes.isNotBlank()) "v$versionName is available: $notes" else "StudiKitEZ v$versionName is now available."
    val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
      .setSmallIcon(R.drawable.ic_stat_studikitez)
      .setContentTitle("Update Available · v$versionName")
      .setContentText(text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text))
      .setAutoCancel(true)
      .setContentIntent(pending)
      .build()
    NotificationManagerCompat.from(context).notify(9001, notification)
  }

  fun showMotivationReminder(context: Context) {
    if (!hasPermission(context)) return
    ensureChannels(context)
    val messages = listOf(
      "A short, focused study session can move you forward.",
      "Keep your learning plan on track with one small step.",
      "Review one concept now; consistency builds progress.",
      "Take a few minutes to practise what you have learned.",
    )
    val message = messages[(System.currentTimeMillis() / 14_400_000L % messages.size).toInt()]
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pending = PendingIntent.getActivity(
      context,
      9002,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_MOTIVATION)
      .setSmallIcon(R.drawable.ic_stat_studikitez)
      .setContentTitle("Study reminder")
      .setContentText(message)
      .setAutoCancel(true)
      .setContentIntent(pending)
      .build()
    try {
      NotificationManagerCompat.from(context).notify(9002, notification)
    } catch (error: SecurityException) {
      Log.w("StudiKitEZ", "Notification permission was revoked before the reminder could be shown", error)
    }
  }
}
