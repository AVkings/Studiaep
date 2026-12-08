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
import com.example.data.BatchItem
import com.example.data.LatestBatchUpload
import com.example.data.SessionStore
import com.example.data.StudiKitApiClient
import com.example.data.StudiKitRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class StreakWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    renderFromPrefs(context, appWidgetManager, appWidgetIds)

    val pendingResult = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val batchIdsRaw = prefs.getString(KEY_ENROLLED_IDS, "").orEmpty()
        val batchIds = batchIdsRaw.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (batchIds.isNotEmpty()) {
          val api = StudiKitApiClient()
          val repo = StudiKitRepository(api, SessionStore(context.applicationContext))
          val titlesJson = runCatching { JSONObject(prefs.getString(KEY_BATCH_TITLES, "{}").orEmpty()) }
            .getOrDefault(JSONObject())
          val catalog = batchIds.map { id ->
            BatchItem(id = id, title = titlesJson.optString(id, "Batch $id"), thumbnail = "")
          }
          val latest = repo.fetchLatestEnrolledUpload(batchIds, catalog)
          if (latest != null) {
            saveLatestUpload(context, latest)
            renderFromPrefs(context, appWidgetManager, appWidgetIds)
          }
        }
      } catch (_: Throwable) {
      } finally {
        pendingResult.finish()
      }
    }
  }

  companion object {
    private const val PREFS_NAME = "sk_streak_widget"
    private const val KEY_STREAK = "streak"
    private const val KEY_XP = "xp"
    private const val KEY_DAILY_MINS = "daily_mins"
    private const val KEY_ENROLLED_IDS = "enrolled_ids"
    private const val KEY_BATCH_TITLES = "batch_titles"
    private const val KEY_UPLOAD_TITLE = "upload_title"
    private const val KEY_UPLOAD_BATCH = "upload_batch"
    private const val KEY_UPLOAD_TYPE = "upload_type"
    private const val KEY_UPLOAD_ENTITY_ID = "upload_entity_id"
    private const val KEY_LAST_SEEN_ENTITY_ID = "last_seen_entity_id"
    private const val KEY_UPLOAD_IS_NEW = "upload_is_new"

    fun saveAndRefresh(
      context: Context,
      streak: Int,
      xp: Int,
      dailyMinutes: Int,
      enrolledIds: List<String> = emptyList(),
      batches: List<BatchItem> = emptyList(),
    ) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val editor = prefs.edit()
        .putInt(KEY_STREAK, streak)
        .putInt(KEY_XP, xp)
        .putInt(KEY_DAILY_MINS, dailyMinutes)

      if (enrolledIds.isNotEmpty()) {
        editor.putString(KEY_ENROLLED_IDS, enrolledIds.distinct().joinToString(","))
      }
      if (batches.isNotEmpty()) {
        val obj = JSONObject()
        batches.forEach { obj.put(it.id, it.title) }
        editor.putString(KEY_BATCH_TITLES, obj.toString())
      }
      editor.apply()

      refreshAll(context)
    }

    fun saveLatestUpload(context: Context, upload: LatestBatchUpload, markSeen: Boolean = false) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val prevId = prefs.getString(KEY_UPLOAD_ENTITY_ID, "").orEmpty()
      val prevSeen = prefs.getString(KEY_LAST_SEEN_ENTITY_ID, "").orEmpty()
      val isNewUpload = !markSeen && upload.entityId.isNotBlank() &&
        prevSeen.isNotBlank() && upload.entityId != prevSeen ||
        (!markSeen && prevId.isNotBlank() && upload.entityId != prevId)

      val editor = prefs.edit()
        .putString(KEY_UPLOAD_TITLE, upload.itemTitle)
        .putString(KEY_UPLOAD_BATCH, upload.batchTitle)
        .putString(KEY_UPLOAD_TYPE, upload.itemType)
        .putString(KEY_UPLOAD_ENTITY_ID, upload.entityId)
        .putBoolean(KEY_UPLOAD_IS_NEW, isNewUpload)
      if (markSeen || prevSeen.isBlank()) {
        editor.putString(KEY_LAST_SEEN_ENTITY_ID, upload.entityId)
      }
      editor.apply()
      refreshAll(context)
    }

    private fun refreshAll(context: Context) {
      val manager = AppWidgetManager.getInstance(context)
      val component = ComponentName(context, StreakWidgetProvider::class.java)
      val ids = manager.getAppWidgetIds(component)
      if (ids.isNotEmpty()) {
        renderFromPrefs(context, manager, ids)
      }
      // Keep the larger dashboard widget in sync with the same cached numbers.
      DashboardWidgetProvider.refreshAll(context)
    }

    /** Asks the system to run a full update (including a network refresh) for both widgets. */
    fun requestSync(context: Context) {
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, StreakWidgetProvider::class.java))
      if (ids.isEmpty()) return
      val intent = Intent(context, StreakWidgetProvider::class.java).apply {
        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
      }
      context.sendBroadcast(intent)
    }

    private fun renderFromPrefs(
      context: Context,
      manager: AppWidgetManager,
      widgetIds: IntArray,
    ) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val streak = prefs.getInt(KEY_STREAK, 0)
      val xp = prefs.getInt(KEY_XP, 0)
      val mins = prefs.getInt(KEY_DAILY_MINS, 30)
      val uploadTitle = prefs.getString(KEY_UPLOAD_TITLE, "").orEmpty()
      val uploadBatch = prefs.getString(KEY_UPLOAD_BATCH, "").orEmpty()
      val uploadType = prefs.getString(KEY_UPLOAD_TYPE, "video").orEmpty()
      val isNew = prefs.getBoolean(KEY_UPLOAD_IS_NEW, false)

      val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
      val pending = PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

      val badgeText = when {
        isNew && uploadType == "pdf" -> "NEW NOTE"
        isNew -> "NEW LECTURE"
        uploadType == "pdf" && uploadTitle.isNotBlank() -> "NOTES"
        uploadTitle.isNotBlank() -> "LECTURE"
        else -> "SYNC"
      }
      val batchSub = uploadBatch.ifBlank { "Enrolled course" }
      val titleDisplay = uploadTitle.ifBlank { "Open StudiKitEZ to check new lectures & notes" }

      for (widgetId in widgetIds) {
        val views = RemoteViews(context.packageName, R.layout.widget_streak).apply {
          setTextViewText(R.id.widget_streak_number, streak.toString())
          setTextViewText(R.id.widget_streak_label, if (streak == 1) "day streak" else "days streak")
          setTextViewText(R.id.widget_xp_pill, "$xp XP")
          setTextViewText(R.id.widget_goal_label, "${mins}m daily goal")
          setTextViewText(R.id.widget_upload_badge, badgeText)
          setTextViewText(R.id.widget_upload_batch, batchSub)
          setTextViewText(R.id.widget_upload_title, titleDisplay)
          setOnClickPendingIntent(R.id.widget_root, pending)
        }
        manager.updateAppWidget(widgetId, views)
      }
    }
  }
}
