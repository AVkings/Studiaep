package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

class StreakWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val streak = prefs.getInt(KEY_STREAK, 0)
    val xp = prefs.getInt(KEY_XP, 0)
    val mins = prefs.getInt(KEY_DAILY_MINS, 30)
    for (widgetId in appWidgetIds) {
      updateWidget(context, appWidgetManager, widgetId, streak, xp, mins)
    }
  }

  companion object {
    private const val PREFS_NAME = "sk_streak_widget"
    private const val KEY_STREAK = "streak"
    private const val KEY_XP = "xp"
    private const val KEY_DAILY_MINS = "daily_mins"

    fun saveAndRefresh(context: Context, streak: Int, xp: Int, dailyMinutes: Int) {
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt(KEY_STREAK, streak)
        .putInt(KEY_XP, xp)
        .putInt(KEY_DAILY_MINS, dailyMinutes)
        .apply()

      val manager = AppWidgetManager.getInstance(context)
      val component = ComponentName(context, StreakWidgetProvider::class.java)
      val ids = manager.getAppWidgetIds(component)
      for (id in ids) {
        updateWidget(context, manager, id, streak, xp, dailyMinutes)
      }
    }

    private fun updateWidget(
      context: Context,
      manager: AppWidgetManager,
      widgetId: Int,
      streak: Int,
      xp: Int,
      dailyMinutes: Int,
    ) {
      val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
      val pending = PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      val views = RemoteViews(context.packageName, R.layout.widget_streak).apply {
        setTextViewText(R.id.widget_streak_number, streak.toString())
        setTextViewText(R.id.widget_streak_label, if (streak == 1) "day streak" else "days streak")
        setTextViewText(R.id.widget_xp_pill, "$xp XP")
        setTextViewText(R.id.widget_goal_label, "${dailyMinutes}m daily goal")
        setOnClickPendingIntent(R.id.widget_root, pending)
      }
      manager.updateAppWidget(widgetId, views)
    }
  }
}
