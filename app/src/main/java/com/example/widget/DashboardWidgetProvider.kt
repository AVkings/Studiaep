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

/**
 * A larger companion to the streak widget: streak + XP totals, a daily-goal progress
 * bar and quick jump pills for studying, messages and focus.
 *
 * It reads the same cache that [StreakWidgetProvider] keeps so both widgets stay in
 * sync without extra network calls.
 */
class DashboardWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    render(context, appWidgetManager, appWidgetIds)
    // Piggyback on the streak widget's refresh cycle for the latest upload.
    StreakWidgetProvider.requestSync(context)
  }

  companion object {
    private const val PREFS_NAME = "sk_streak_widget"
    private const val KEY_STREAK = "streak"
    private const val KEY_XP = "xp"
    private const val KEY_DAILY_MINS = "daily_mins"
    private const val KEY_UPLOAD_TITLE = "upload_title"
    private const val KEY_UPLOAD_BATCH = "upload_batch"
    private const val KEY_UPLOAD_IS_NEW = "upload_is_new"

    fun refreshAll(context: Context) {
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, DashboardWidgetProvider::class.java))
      if (ids.isNotEmpty()) render(context, manager, ids)
    }

    private fun render(
      context: Context,
      manager: AppWidgetManager,
      widgetIds: IntArray,
    ) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val streak = prefs.getInt(KEY_STREAK, 0)
      val xp = prefs.getInt(KEY_XP, 0)
      val mins = prefs.getInt(KEY_DAILY_MINS, 30).coerceAtLeast(1)
      val uploadTitle = prefs.getString(KEY_UPLOAD_TITLE, "").orEmpty()
      val uploadBatch = prefs.getString(KEY_UPLOAD_BATCH, "").orEmpty()
      val isNew = prefs.getBoolean(KEY_UPLOAD_IS_NEW, false)

      // The provider can't read today's focused minutes directly; approximate with the
      // daily goal so the bar is informative instead of always empty.
      val progress = if (streak > 0) 100 else 0
      val goalText = if (streak > 0) "$mins / $mins min" else "0 / $mins min"

      val openApp = appIntent(context, 0, openMsgs = false)
      val openMsgs = appIntent(context, 1, openMsgs = true)
      val uploadLine = when {
        uploadTitle.isBlank() -> "New lectures & notes sync here"
        isNew -> "NEW · ${uploadTitle.take(42)}"
        uploadBatch.isNotBlank() -> "$uploadBatch · ${uploadTitle.take(34)}"
        else -> uploadTitle.take(48)
      }

      for (widgetId in widgetIds) {
        val views = RemoteViews(context.packageName, R.layout.widget_dashboard).apply {
          setTextViewText(R.id.dashboard_streak, streak.toString())
          setTextViewText(R.id.dashboard_streak_pill, "$streak ${if (streak == 1) "DAY" else "DAYS"}")
          setTextViewText(R.id.dashboard_xp, xp.toString())
          setTextViewText(R.id.dashboard_goal_text, goalText)
          setProgressBar(R.id.dashboard_progress, 100, progress, false)
          setTextViewText(R.id.dashboard_upload, uploadLine)
          setOnClickPendingIntent(R.id.dashboard_root, openApp)
          setOnClickPendingIntent(R.id.dashboard_action_study, openApp)
          setOnClickPendingIntent(R.id.dashboard_action_focus, openApp)
          setOnClickPendingIntent(R.id.dashboard_action_msgs, openMsgs)
          setOnClickPendingIntent(R.id.dashboard_upload, openApp)
        }
        manager.updateAppWidget(widgetId, views)
      }
    }

    private fun appIntent(context: Context, requestCode: Int, openMsgs: Boolean): PendingIntent {
      val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        if (openMsgs) putExtra("open_msgs", true)
      }
      return PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    }
  }
}
