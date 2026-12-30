package app.peak

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews

class PeakWidget : AppWidgetProvider() {
  override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = push(context)

  companion object {
    fun push(c: Context) {
      val (label, k) = units[c.getSharedPreferences("s", 0).getInt("unit", 0)]
      val v = RemoteViews(c.packageName, R.layout.widget)
      v.setTextViewText(R.id.speed, "%.0f %s".format(Tracker.fix.speed * k, label))
      v.setTextViewText(R.id.alt, "%.0f m".format(Tracker.fix.alt))
      v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
      AppWidgetManager.getInstance(c).updateAppWidget(ComponentName(c, PeakWidget::class.java), v)
    }
  }
}
