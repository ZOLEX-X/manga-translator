package io.github.zolexx.rawi.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import io.github.zolexx.rawi.R
import io.github.zolexx.rawi.Rawi
import io.github.zolexx.rawi.data.MangaRef

/**
 * The home-screen widget: up to three series to go on reading, and how many chapters in the
 * library are unread. Redrawn when Rawi goes to the background and after each library check.
 */
class RawiWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context))
    }

    companion object {
        private const val EXTRA_SOURCE = "widget_source"
        private const val EXTRA_URL = "widget_url"
        private const val EXTRA_TITLE = "widget_title"
        private const val EXTRA_THUMB = "widget_thumb"
        private val ROWS = listOf(
            Triple(R.id.row1, R.id.row1_title, R.id.row1_detail),
            Triple(R.id.row2, R.id.row2_title, R.id.row2_detail),
            Triple(R.id.row3, R.id.row3_title, R.id.row3_detail),
        )

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RawiWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context))
        }

        /** The series a widget tap asked for, to open with the place kept; null for other intents. */
        fun seriesFrom(intent: Intent?): MangaRef? {
            val url = intent?.getStringExtra(EXTRA_URL) ?: return null
            return MangaRef(intent.getLongExtra(EXTRA_SOURCE, 0), url, intent.getStringExtra(EXTRA_TITLE).orEmpty(), intent.getStringExtra(EXTRA_THUMB))
        }

        private fun views(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_rawi)
            val app = Intent(context, MainActivity::class.java)
            views.setOnClickPendingIntent(R.id.header, PendingIntent.getActivity(context, 0, app, PendingIntent.FLAG_IMMUTABLE))
            val library = Rawi.library
            // A locked Rawi shows nothing on the home screen; series in hidden lists never do.
            val locked = Rawi.settings.appLock.get()
            val reading = if (locked) emptyList() else library.history().filter { !library.isHidden(it.manga) }.take(ROWS.size)
            ROWS.forEachIndexed { i, (row, title, detail) ->
                val entry = reading.getOrNull(i)
                views.setViewVisibility(row, if (entry == null) View.GONE else View.VISIBLE)
                if (entry == null) return@forEachIndexed
                views.setTextViewText(title, entry.manga.title)
                views.setTextViewText(detail, "${entry.progress.chapterName} · page ${entry.progress.page + 1}")
                val open = Intent(context, MainActivity::class.java)
                    .setAction("rawi.widget.${entry.manga.key.hashCode()}")
                    .putExtra(EXTRA_SOURCE, entry.manga.sourceId)
                    .putExtra(EXTRA_URL, entry.manga.url)
                    .putExtra(EXTRA_TITLE, entry.manga.title)
                    .putExtra(EXTRA_THUMB, entry.manga.thumbnailUrl)
                views.setOnClickPendingIntent(row, PendingIntent.getActivity(context, i + 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            views.setTextViewText(
                R.id.empty,
                when {
                    locked -> "Rawi is locked. Tap to open."
                    reading.isEmpty() -> "Series you read show here."
                    else -> ""
                },
            )
            views.setViewVisibility(R.id.empty, if (locked || reading.isEmpty()) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.empty, PendingIntent.getActivity(context, 0, app, PendingIntent.FLAG_IMMUTABLE))
            val unread = if (locked) 0 else library.saved.filter { !library.isHidden(it) }.sumOf { library.unread(it) ?: 0 }
            views.setViewVisibility(R.id.unread, if (unread > 0) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.unread, "$unread unread chapter${if (unread == 1) "" else "s"} in your library")
            views.setOnClickPendingIntent(R.id.unread, PendingIntent.getActivity(context, 0, app, PendingIntent.FLAG_IMMUTABLE))
            return views
        }
    }
}
