package io.github.wolvie1975.tvdash.widget

import android.app.AlarmManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.format.DateFormat
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.data.StreamingApp
import io.github.wolvie1975.tvdash.data.StreamingApps
import io.github.wolvie1975.tvdash.data.TileCounts
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Fills the floating, material and glass widgets. They share their view ids (`sw_`) and what each part
 * says ([WidgetTileRules]); a part that a layout doesn't have is skipped by Android.
 */
internal class StyledWidget(private val context: Context, private val style: WidgetStyle, widthDp: Int) {
    private val widthDp = widthDp.takeIf { it > 0 } ?: 360
    private val density = context.resources.displayMetrics.density
    private val snap = TvdashWidgetStore.load(context)
    private val nowMs = System.currentTimeMillis()

    // Read once: every size shows the same pictures.
    private val art = if (snap.signedIn && style != WidgetStyle.GLASS) WidgetArt.wide(context, 0.7f) else null
    private val poster = if (snap.signedIn && style == WidgetStyle.GLASS) WidgetArt.poster(context) else null
    private val wave = if (style == WidgetStyle.MATERIAL) drawWave(snap.upNextProgress) else null
    private val apps = StreamingApps.ordered(context).take(APP_SLOTS.size).map { it to drawIcon(it) }

    fun build(): RemoteViews = RemoteViews(
        style.sizes.associate { SizeF(widthDp.coerceAtMost(250).toFloat(), it.minHeightDp.toFloat()) to build(it) }
    )

    fun build(size: WidgetSize): RemoteViews {
        val views = RemoteViews(context.packageName, style.layout)
        bindClock(views)
        bindWeather(views)
        bindUpNext(views)
        bindNotices(views)
        bindCount(
            views, R.id.sw_games, R.id.sw_games_number, R.id.sw_games_label, R.id.sw_games_icon,
            WidgetTileRules.resolveSports(snap, nowMs, TileCounts.todayIso())
        )
        bindCount(
            views, R.id.sw_library, R.id.sw_library_number, R.id.sw_library_label, R.id.sw_library_icon,
            WidgetTileRules.resolveLibrary(snap, nowMs)
        )
        views.setOnClickPendingIntent(R.id.sw_games, TvdashWidgetProvider.openIntent(context, 5, "sports"))
        views.setOnClickPendingIntent(R.id.sw_library, TvdashWidgetProvider.openIntent(context, 3, "library"))
        bindApps(views)

        if (style == WidgetStyle.GLASS) {
            views.show(R.id.sw_alarm, size.alarm)
            views.show(R.id.sw_games, size.counts)
            views.show(R.id.sw_library, size.counts)
        } else {
            views.show(R.id.sw_counts_row, size.counts)
        }
        views.show(R.id.sw_apps_row, size.apps)
        return views
    }

    private fun bindClock(views: RemoteViews) {
        val next = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock
        val showIcon = widthDp >= WidgetTileRules.ALARM_ICON_MIN_WIDGET_WIDTH_DP || style != WidgetStyle.MATERIAL
        val alarm = WidgetTileRules.resolveAlarm(
            triggerAtMs = next?.triggerTime,
            nowMs = nowMs,
            zone = ZoneId.systemDefault(),
            locale = Locale.getDefault(),
            is24Hour = DateFormat.is24HourFormat(context),
            showIcon = showIcon
        )
        if (style == WidgetStyle.GLASS) {
            // One line: "9:30 alarm" and, at the end, "Saturday AM".
            views.setTextViewText(R.id.sw_alarm_number, alarm.number?.let { "$it alarm" } ?: alarm.label)
            TvdashWidgetProvider.bindDetail(views, R.id.sw_alarm_label, alarm.label.takeIf { alarm.number != null })
        } else {
            TvdashWidgetProvider.bindTile(views, R.id.sw_alarm_number, R.id.sw_alarm_label, alarm)
            views.show(R.id.sw_alarm_icon, showIcon)
        }
        TvdashWidgetProvider.bindAlarmTaps(context, views, R.id.sw_clock, R.id.sw_alarm, next)
    }

    private fun bindWeather(views: RemoteViews) {
        val info = WidgetTileRules.resolveInfo(snap, nowMs, widthDp)
        TvdashWidgetProvider.bindTile(views, R.id.sw_weather_number, R.id.sw_weather_label, info)
        val icon = info.iconGlyph?.let(WeatherIcons::drawableOrNull)
        // The material card is narrow beside its clock.
        val fits = style != WidgetStyle.MATERIAL || widthDp >= WidgetTileRules.ALARM_ICON_MIN_WIDGET_WIDTH_DP
        views.show(R.id.sw_weather_icon, icon != null && fits)
        if (icon != null) views.setImageViewResource(R.id.sw_weather_icon, icon)
        views.setOnClickPendingIntent(R.id.sw_weather, TvdashWidgetProvider.openIntent(context, 2, "info"))
    }

    private fun bindUpNext(views: RemoteViews) {
        val signedOut = !snap.signedIn && snap.upNextTitle.isBlank()
        views.setTextViewText(
            R.id.sw_title, if (signedOut) "Open tvdash to sign in" else snap.upNextTitle.ifBlank { "tvdash" }
        )
        views.setTextViewText(
            R.id.sw_meta, if (signedOut) "Plex disconnected" else snap.upNextMeta.ifBlank { "Tap to resume" }
        )
        art?.let { views.setImageViewBitmap(R.id.sw_art, it) }
        poster?.let { views.setImageViewBitmap(R.id.sw_poster, it) }

        val started = snap.signedIn && snap.upNextProgress > 0
        views.show(R.id.sw_progress, started)
        views.setProgressBar(R.id.sw_progress, 100, snap.upNextProgress, false)
        views.show(R.id.sw_wave, started && wave != null)
        wave?.let { views.setImageViewBitmap(R.id.sw_wave, it) }

        views.setOnClickPendingIntent(R.id.sw_hero, TvdashWidgetProvider.openIntent(context, 1, "start"))
        views.show(R.id.sw_play, snap.signedIn && snap.upNextId.isNotEmpty())
        views.setOnClickPendingIntent(R.id.sw_play, TvdashWidgetProvider.openIntent(context, 7, "play", snap.upNextId))
    }

    private fun bindNotices(views: RemoteViews) {
        val allowed = TvdashWidgetProvider.noticesAllowed(context)
        val notices = NoticeWatcher.counts.value
        bindNotice(
            views, WidgetTileRules.resolveTexts(notices, allowed),
            R.id.sw_texts, R.id.sw_texts_dot, R.id.sw_texts_icon, R.id.sw_texts_label, R.id.sw_texts_detail
        )
        bindNotice(
            views, WidgetTileRules.resolveCalls(notices, allowed),
            R.id.sw_calls, R.id.sw_calls_dot, R.id.sw_calls_icon, R.id.sw_calls_label, R.id.sw_calls_detail
        )
        TvdashWidgetProvider.bindNoticeTaps(context, views, R.id.sw_texts, R.id.sw_calls, allowed)
    }

    private fun bindNotice(
        views: RemoteViews,
        notice: WidgetTileContent,
        box: Int,
        dot: Int,
        icon: Int,
        label: Int,
        detail: Int
    ) {
        views.setTextViewText(label, listOfNotNull(notice.number, notice.label).joinToString(" "))
        TvdashWidgetProvider.bindDetail(views, detail, notice.detail)
        if (notice.detail != null) views.setInt(label, "setMaxLines", 1)
        // The layouts are drawn for nothing waiting. Something waiting stands out.
        if (notice.number == null) return
        when (style) {
            WidgetStyle.FLOATING -> views.setInt(box, "setBackgroundResource", R.drawable.widget_pill_on)
            WidgetStyle.MATERIAL -> {
                views.setInt(box, "setBackgroundResource", R.drawable.widget_mat_notice_on)
                views.setInt(dot, "setBackgroundResource", R.drawable.widget_dot_container)
                views.setColor(icon, "setColorFilter", R.color.widget_on_primary_container)
                views.setColor(label, "setTextColor", R.color.widget_on_primary)
                views.setColor(detail, "setTextColor", R.color.widget_on_primary)
            }
            WidgetStyle.GLASS -> {
                views.setInt(dot, "setBackgroundResource", R.drawable.widget_dot_on)
                views.setColor(icon, "setColorFilter", R.color.widget_on_primary)
            }
        }
    }

    private fun bindCount(views: RemoteViews, box: Int, number: Int, label: Int, icon: Int, tile: WidgetTileContent) {
        TvdashWidgetProvider.bindTile(views, number, label, tile)
        // In the glass list the number takes the icon's place.
        views.show(icon, tile.number == null)
        views.setContentDescription(box, listOfNotNull(tile.number, tile.label).joinToString(" "))
    }

    private fun bindApps(views: RemoteViews) {
        APP_SLOTS.forEachIndexed { i, (box, icon, name) ->
            val (app, picture) = apps.getOrNull(i) ?: return@forEachIndexed views.setViewVisibility(box, View.INVISIBLE)
            views.setImageViewBitmap(icon, picture)
            views.setTextViewText(name, app.name)
            views.setOnClickPendingIntent(box, TvdashWidgetProvider.appTap(context, app, i))
        }
    }

    /** The app's own icon in the phone's icon shape. Without the app: its logo in a circle. */
    private fun drawIcon(app: StreamingApp): Bitmap {
        val size = (58 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val own = runCatching { context.packageManager.getApplicationIcon(app.packageName) }.getOrNull()
        if (own != null) {
            own.setBounds(0, 0, size, size)
            own.draw(canvas)
            return bitmap
        }
        val half = size / 2f
        canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = app.bgColor.toArgb() })
        app.logoRes?.let(context::getDrawable)?.let { logo ->
            val scale = minOf(size * 0.66f / logo.intrinsicWidth, size * 0.56f / logo.intrinsicHeight)
            val w = (logo.intrinsicWidth * scale / 2).toInt()
            val h = (logo.intrinsicHeight * scale / 2).toInt()
            logo.setBounds(size / 2 - w, size / 2 - h, size / 2 + w, size / 2 + h)
            logo.draw(canvas)
        }
        return bitmap
    }

    /** Material's wavy progress line: a wave for what's watched, then a straight line for the rest. */
    private fun drawWave(progress: Int): Bitmap {
        val w = (widthDp - 116).coerceAtLeast(80) * density
        val h = 16 * density
        val bitmap = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4 * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = context.getColor(android.R.color.system_primary_container_light)
        }
        val edge = 2 * density
        val line = RectF(edge, 0f, w - edge, h)
        val end = line.left + line.width() * progress.coerceIn(0, 100) / 100f
        val path = Path().apply { moveTo(line.left, h / 2) }
        var x = line.left
        while (x < end) {
            x = minOf(x + density, end)
            path.lineTo(x, h / 2 + 3.5f * density * sin((x - line.left) / (24 * density) * 2 * PI).toFloat())
        }
        canvas.drawPath(path, paint)
        val rest = end + 8 * density
        if (rest < line.right) {
            paint.color = 0x66FFFFFF
            canvas.drawLine(rest, h / 2, line.right, h / 2, paint)
        }
        return bitmap
    }

    private fun RemoteViews.show(id: Int, visible: Boolean) =
        setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)

    private companion object {
        val APP_SLOTS = listOf(
            Triple(R.id.sw_app_1, R.id.sw_app_1_icon, R.id.sw_app_1_name),
            Triple(R.id.sw_app_2, R.id.sw_app_2_icon, R.id.sw_app_2_name),
            Triple(R.id.sw_app_3, R.id.sw_app_3_icon, R.id.sw_app_3_name)
        )
    }
}
