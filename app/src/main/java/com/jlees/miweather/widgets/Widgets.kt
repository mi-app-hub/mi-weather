// The home-screen widgets (RemoteViews only), each your first place's weather: Today (4x2: now and the next hours), Now
// (2x2: the temperature, sky, high and low) and Next Hours (wide: up to 12 hours, as many as fit). They draw from the
// saved forecast, refreshed by the app while it's open and by the background check while it's not (live/Background);
// the refresh button asks for a check now. Tapping one opens the app at that place.
package com.jlees.miweather.widgets

import com.jlees.miweather.ui.common.str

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

/** What every widget does; each kind only names itself (its layout is in [Widgets.draw]). */
abstract class WeatherWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = Widgets.updateAll(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) = Widgets.updateAll(ctx)
    // the first widget placed, or the last removed: the background check starts or stops with them
    // (the first placed is fetched for even with Background Updates off: it was just asked for, and said "Getting the
    // Weather" for good)
    override fun onEnabled(ctx: Context) { Widgets.placedChanged(ctx); Widgets.checkSoon(ctx, manual = true) }
    override fun onDisabled(ctx: Context) = Widgets.placedChanged(ctx)
    override fun onReceive(ctx: Context, intent: Intent) {
        // (redrawn at once too, so the tap shows something: the hours move on, and the time it was updated; the fetch,
        // within its 15 minutes, may have nothing new to ask for)
        if (intent.action == Widgets.REFRESH) { Widgets.updateAll(ctx); Widgets.checkSoon(ctx, manual = true); return }
        super.onReceive(ctx, intent)
    }
}

class TodayWidget : WeatherWidget()
class SmallWidget : WeatherWidget()
class HoursWidget : WeatherWidget()

object Widgets {
    const val REFRESH = "com.jlees.miweather.WIDGET_REFRESH"
    private val worker = Executors.newSingleThreadExecutor()

    /** Whether a widget is on the home screen; worked out once and kept until one is added or removed. */
    @Volatile private var placed: Boolean? = null
    fun anyPlaced(ctx: Context): Boolean = placed ?: KINDS.any { idsOf(ctx, it.first).isNotEmpty() }.also { placed = it }

    /** Each kind of widget and its layout. */
    private val KINDS = listOf(TodayWidget::class.java to R.layout.widget_today, SmallWidget::class.java to R.layout.widget_small, HoursWidget::class.java to R.layout.widget_hours)
    private fun idsOf(ctx: Context, cls: Class<*>) = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, cls))

    fun placedChanged(ctx: Context) {
        val app = ctx.applicationContext
        placed = null
        worker.execute { runCatching { WeatherData.get(app).let { Background.schedule(app, it.settings, it.places.places) } } }
    }

    /** [Background.checkSoon], waiting for Wi-Fi with Wi-Fi Only (its settings read off the main thread). */
    fun checkSoon(ctx: Context, manual: Boolean) {
        val app = ctx.applicationContext
        worker.execute { runCatching { Background.checkSoon(app, manual, WeatherData.get(app).settings.wifiOnly) } }
    }

    /** Redraws every widget (off the main thread; safe to call as often as data changes; nothing when none are placed). */
    fun updateAll(ctx: Context) {
        val app = ctx.applicationContext
        if (placed == false) return
        worker.execute { runCatching { if (anyPlaced(app)) draw(app) } }
    }

    private fun draw(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val d = WeatherData.get(ctx)
        val u = d.settings.units()
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        val p = d.places.places.firstOrNull()
        val f = p?.let { d.data.forecasts[it.id] }
        val now = System.currentTimeMillis()
        for ((cls, layout) in KINDS) for (id in idsOf(ctx, cls)) {
            // each layout has only its own views: setting one it lacks would break the whole widget
            val today = layout == R.layout.widget_today; val small = layout == R.layout.widget_small; val hours = layout == R.layout.widget_hours
            val v = RemoteViews(ctx.packageName, layout)
            if (!small) {
                v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(ctx, 0, Intent(ctx, TodayWidget::class.java).setAction(REFRESH), PendingIntent.FLAG_IMMUTABLE))
                v.removeAllViews(R.id.hours)
            }
            if (p == null || f == null) {
                v.setTextViewText(R.id.place, p?.name ?: str(R.string.mi_weather))
                if (!small) v.setTextViewText(R.id.updated, "")
                v.setViewVisibility(R.id.empty, View.VISIBLE)
                v.setTextViewText(R.id.empty, if (p == null) str(R.string.no_places_yet) else str(R.string.getting_the_weather))
                v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            } else {
                val c = f.current
                val day = f.days[todayIndex(f, now / 1000)]
                v.setViewVisibility(R.id.empty, View.GONE)
                v.setTextViewText(R.id.place, p.name)
                // (the time it was updated, not "5 min ago": a widget is only redrawn now and then, so that froze; with its day
                // when that wasn't today, or days-old weather read as this afternoon's)
                if (!small) v.setTextViewText(R.id.updated, momentLabel(f.fetchedAt / 1000, now / 1000, java.time.ZoneId.systemDefault(), h24))
                if (!hours) {
                    v.setTextViewText(R.id.temp, u.t(c.temp))
                    SymbolRes[condition(c.code).symbol(c.isDay)]?.let { v.setImageViewResource(R.id.sky, it) }
                    v.setTextViewText(R.id.cond, condition(c.code).label)
                    // (as the previews show it, the same in each: "H 78° · L 61°")
                    v.setTextViewText(R.id.range, if (small) str(R.string.h_x_l_x_dot, u.t(day.hi), u.t(day.lo)) else str(R.string.h_x_l_x_feels_x_2, u.t(day.hi), u.t(day.lo), u.t(c.feels)))
                }
                if (!small) {
                    // as many hours as fit the widget's width (about 56dp each in Today, 48 in Next Hours, up to 12): its
                    // portrait width, MIN_WIDTH (MAX_WIDTH is the landscape one, and crowded the hours in portrait)
                    val w = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
                    val n = if (today) ((w - 22) / 56).coerceIn(3, 8) else ((w - 16) / 48).coerceIn(4, 12)
                    upcoming(f, now / 1000).drop(1).take(n).forEach { h ->
                        val r = RemoteViews(ctx.packageName, R.layout.widget_hour)
                        r.setTextViewText(R.id.time, hourLabel(h.time, f.zone, h24))
                        SymbolRes[condition(h.code).symbol(h.isDay)]?.let { r.setImageViewResource(R.id.sky, it) }
                        // the hour's sky is only this picture, so TalkBack reads its name
                        r.setContentDescription(R.id.sky, condition(h.code).label)
                        r.setTextViewText(R.id.temp, u.t(h.temp))
                        v.addView(R.id.hours, r)
                    }
                }
                v.setOnClickPendingIntent(R.id.root, Notify.openPlace(ctx, p))
            }
            mgr.updateAppWidget(id, v)
        }
    }
}
