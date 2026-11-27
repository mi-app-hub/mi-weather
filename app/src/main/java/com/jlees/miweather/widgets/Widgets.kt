// The home-screen widget (RemoteViews only): Today, your first place's weather now and the next hours. It draws from the
// saved forecast, refreshed by the app while it's open and by the background check while it's not (live/Background);
// the refresh button asks for a check now. Tapping it opens the app at that place.
package com.jlees.miweather.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.jlees.miweather.MainActivity
import com.jlees.miweather.R
import com.jlees.miweather.live.Background
import com.jlees.miweather.live.Notify
import com.jlees.miweather.ui.common.SymbolRes
import com.jlees.miweather.weather.*
import java.util.concurrent.Executors

class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = Widgets.updateAll(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) = Widgets.updateAll(ctx)
    // the first widget placed, or the last removed: the background check starts or stops with them
    override fun onEnabled(ctx: Context) { Widgets.placedChanged(ctx); Background.checkSoon(ctx) }
    override fun onDisabled(ctx: Context) = Widgets.placedChanged(ctx)
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Widgets.REFRESH) { Background.checkSoon(ctx); return }
        super.onReceive(ctx, intent)
    }
}

object Widgets {
    const val REFRESH = "com.jlees.miweather.WIDGET_REFRESH"
    private val worker = Executors.newSingleThreadExecutor()

    /** Whether a widget is on the home screen; worked out once and kept until one is added or removed. */
    @Volatile private var placed: Boolean? = null
    fun anyPlaced(ctx: Context): Boolean = placed ?: AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java)).isNotEmpty().also { placed = it }

    fun placedChanged(ctx: Context) {
        val app = ctx.applicationContext
        placed = null
        worker.execute { runCatching { WeatherData.get(app).let { Background.schedule(app, it.settings, it.places.places) } } }
    }

    /** Redraws every widget (off the main thread; safe to call as often as data changes; nothing when none are placed). */
    fun updateAll(ctx: Context) {
        val app = ctx.applicationContext
        if (placed == false) return
        worker.execute { runCatching { if (anyPlaced(app)) draw(app) } }
    }

    private fun draw(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java))
        val d = WeatherData.get(ctx)
        val s = d.settings
        val u = s.units()
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        val p = d.places.places.firstOrNull()
        val f = p?.let { d.data.forecasts[it.id] }
        val now = System.currentTimeMillis()
        for (id in ids) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_today)
            v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(ctx, 0, Intent(ctx, TodayWidget::class.java).setAction(REFRESH), PendingIntent.FLAG_IMMUTABLE))
            v.removeAllViews(R.id.hours)
            if (p == null || f == null) {
                v.setTextViewText(R.id.place, p?.name ?: "mi. Weather")
                v.setTextViewText(R.id.updated, "")
                v.setViewVisibility(R.id.empty, View.VISIBLE)
                v.setTextViewText(R.id.empty, if (p == null) "No Places Yet" else "Loading…")
                v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            } else {
                val c = f.current
                val day = f.days[todayIndex(f, now / 1000)]
                v.setViewVisibility(R.id.empty, View.GONE)
                v.setTextViewText(R.id.place, p.name)
                v.setTextViewText(R.id.updated, updatedAgo(f.fetchedAt, now).removePrefix("Updated "))
                v.setTextViewText(R.id.temp, u.t(c.temp))
                SymbolRes[condition(c.code).symbol(c.isDay)]?.let { v.setImageViewResource(R.id.sky, it) }
                v.setTextViewText(R.id.cond, condition(c.code).label)
                v.setTextViewText(R.id.range, "H ${u.t(day.hi)} L ${u.t(day.lo)} · Feels ${u.t(c.feels)}")
                // as many hours as fit the widget's width (about 56dp each)
                val w = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 300)
                upcoming(f, now / 1000).drop(1).take(((w - 22) / 56).coerceIn(3, 8)).forEach { h ->
                    val r = RemoteViews(ctx.packageName, R.layout.widget_hour)
                    r.setTextViewText(R.id.time, hourLabel(h.time, f.zone, h24))
                    SymbolRes[condition(h.code).symbol(h.isDay)]?.let { r.setImageViewResource(R.id.sky, it) }
                    r.setTextViewText(R.id.temp, u.t(h.temp))
                    v.addView(R.id.hours, r)
                }
                v.setOnClickPendingIntent(R.id.root, Notify.openPlace(ctx, p))
            }
            mgr.updateAppWidget(id, v)
        }
    }
}
