package com.studikitez.app.push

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
import com.studikitez.app.MainActivity
import com.studikitez.app.R

object Notifications {
  const val EXTRA_ROUTE = "sk_route"
  const val EXTRA_CALL_ID = "sk_call_id"
  const val EXTRA_CALL_VIDEO = "sk_call_video"
  const val EXTRA_CALL_FROM = "sk_call_from"
  const val EXTRA_CALL_NAME = "sk_call_name"

  private const val GENERAL = "general"
  private const val MESSAGES = "messages"
  private const val COMMUNITY = "community"
  private const val LIVE = "live"
  private const val SUPER = "super"
  private const val CALLS = "calls"

  fun channels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
    fun channel(id: String, name: String, importance: Int, soundUri: android.net.Uri? = sound, vibrate: Boolean = true) {
      val ch = NotificationChannel(id, name, importance).apply {
        enableVibration(vibrate)
        enableLights(true)
        if (soundUri != null) {
          setSound(soundUri, attrs)
        } else {
          setSound(null, null)
        }
      }
      nm.createNotificationChannel(ch)
    }
    channel(GENERAL, "General", NotificationManager.IMPORTANCE_DEFAULT)
    channel(MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH)
    channel(COMMUNITY, "Community", NotificationManager.IMPORTANCE_DEFAULT)
    channel(LIVE, "Live classes", NotificationManager.IMPORTANCE_HIGH)
    channel(SUPER, "Priority announcements", NotificationManager.IMPORTANCE_HIGH, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), true)
    channel(CALLS, "Calls", NotificationManager.IMPORTANCE_HIGH, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), true)
  }

  fun show(
    context: Context,
    title: String,
    body: String,
    route: String = "",
    type: String = "general",
    image: String = "",
    superNotification: Boolean = false,
    callId: String = "",
    callVideo: Boolean = false,
    callFrom: String = "",
  ) {
    val channel = when {
      type.startsWith("call") -> CALLS
      type == "message" || type == "dm" -> MESSAGES
      type == "community" || type == "post" -> COMMUNITY
      type == "live" -> LIVE
      superNotification || type == "super" -> SUPER
      else -> GENERAL
    }
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
      putExtra(EXTRA_ROUTE, route)
      if (callId.isNotBlank()) {
        putExtra(EXTRA_CALL_ID, callId)
        putExtra(EXTRA_CALL_VIDEO, callVideo)
        putExtra(EXTRA_CALL_FROM, callFrom)
        putExtra(EXTRA_CALL_NAME, title)
      }
    }
    val pending = PendingIntent.getActivity(
      context,
      (route + callId + title).hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val builder = NotificationCompat.Builder(context, channel)
      .setSmallIcon(R.drawable.ic_stat_studikitez)
      .setColor(0xFFD4A24C.toInt())
      .setContentTitle(title.ifBlank { "StudiKitEZ" })
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setAutoCancel(true)
      .setContentIntent(pending)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(if (callId.isNotBlank()) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_MESSAGE)
    if (callId.isNotBlank() || superNotification) {
      builder.setFullScreenIntent(pending, true)
      builder.setOngoing(callId.isNotBlank())
      if (callId.isNotBlank()) builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
    }
    val id = (callId.ifBlank { route.ifBlank { title } }).hashCode()
    runCatching {
      NotificationManagerCompat.from(context).notify(id, builder.build())
    }
  }
}
