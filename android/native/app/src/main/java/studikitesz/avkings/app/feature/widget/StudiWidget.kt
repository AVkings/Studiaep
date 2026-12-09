package studikitesz.avkings.app.feature.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import studikitesz.avkings.app.MainActivity
import studikitesz.avkings.app.R

/** Home-screen widget: learner name, XP and streak from the widget snapshot. */
class StudiWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id -> manager.updateAppWidget(id, views(context)) }
    }

    companion object {
        fun views(context: Context): RemoteViews {
            val prefs = context.applicationContext.getSharedPreferences("sk_ui", Context.MODE_PRIVATE)
            val name = prefs.getString("widget_name", "StudiKitEZ").orEmpty().ifBlank { "StudiKitEZ" }
            val xp = prefs.getInt("widget_xp", 0)
            val streak = prefs.getInt("widget_streak", 0)
            val views = RemoteViews(context.packageName, R.layout.widget_studi)
            views.setTextViewText(R.id.widget_name, name)
            views.setTextViewText(R.id.widget_xp, "$xp XP")
            views.setTextViewText(R.id.widget_streak, "$streak day streak")
            val open = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context, 71, open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }

        /** Pushes the latest snapshot to every placed widget instance. */
        fun refresh(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, StudiWidget::class.java),
                )
                if (ids.isNotEmpty()) {
                    val update = Intent(context, StudiWidget::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(update)
                }
            }
        }

        /** Asks the launcher to pin the widget (supported launchers only). */
        fun requestPin(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 26) return false
            return runCatching {
                AppWidgetManager.getInstance(context).requestPinAppWidget(
                    ComponentName(context, StudiWidget::class.java),
                    null,
                    null,
                )
            }.getOrDefault(false)
        }
    }
}
