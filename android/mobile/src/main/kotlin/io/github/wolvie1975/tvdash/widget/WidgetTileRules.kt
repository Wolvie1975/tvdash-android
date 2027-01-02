package io.github.wolvie1975.tvdash.widget

import io.github.wolvie1975.tvdash.data.TileCounts
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.notices.NoticeCounts
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal data class WidgetTileContent(
    val number: String?,
    val label: String,
    val iconGlyph: String? = null,
    /** A second, lighter line under the label. */
    val detail: String? = null
)

internal object WidgetTileRules {
    const val LIVE_MAX_AGE_MS = 45L * 60L * 1000L
    const val LIBRARY_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    const val LEAF_MAX_AGE_MS = 45L * 60L * 1000L
    const val WEATHER_MAX_AGE_MS = 6L * 60L * 60L * 1000L

    /** Minimum widget width (dp) below which a long temperature (-12° / 100°) could crowd the icon. */
    const val ICON_MIN_WIDGET_WIDTH_DP = 260

    /** Widget height (dp) from which the tall layout has room for the clock and alarm row. */
    const val CLOCK_ROW_MIN_HEIGHT_DP = 470

    /** Widget height (dp) from which there's also room for texts and missed calls. */
    const val NOTICE_ROW_MIN_HEIGHT_DP = 600

    /** How much taller the resume picture is when the widget has that row. */
    const val RESUME_EXTRA_HEIGHT_DP = 40f

    /** Minimum widget width (dp) for the alarm's time and its icon to fit side by side. */
    const val ALARM_ICON_MIN_WIDGET_WIDTH_DP = 360

    /** Next alarm: "7:00" over "Friday AM". Further out than the weekday is clear: "Jan 9 AM". */
    fun resolveAlarm(
        triggerAtMs: Long?,
        nowMs: Long,
        zone: ZoneId,
        locale: Locale,
        is24Hour: Boolean,
        showIcon: Boolean
    ): WidgetTileContent {
        if (triggerAtMs == null || triggerAtMs <= nowMs) {
            return WidgetTileContent(number = null, label = "no alarm")
        }
        val at = Instant.ofEpochMilli(triggerAtMs).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val daysAway = ChronoUnit.DAYS.between(today, at.toLocalDate())
        val dayPattern = when {
            daysAway >= 7 -> "MMM d"
            showIcon -> "EEEE"
            else -> "EEE"
        }
        val labelPattern = if (is24Hour) dayPattern else "$dayPattern a"
        val label = at.format(DateTimeFormatter.ofPattern(labelPattern, locale))
        return WidgetTileContent(
            number = at.format(DateTimeFormatter.ofPattern(if (is24Hour) "H:mm" else "h:mm", locale)),
            // Without the icon, the words have to say what the time is.
            label = if (showIcon) label else "$label alarm"
        )
    }

    /** [allowed] is Android's notification access. With it, tvdash can still be waiting to be connected. */
    fun resolveTexts(notices: NoticeCounts, allowed: Boolean): WidgetTileContent = when {
        !allowed -> WidgetTileContent(number = null, label = "texts", detail = "tap to turn on")
        !notices.connected -> WidgetTileContent(number = null, label = "texts")
        notices.unreadTexts <= 0 -> WidgetTileContent(number = null, label = "no new texts")
        else -> WidgetTileContent(
            number = TileCounts.formatCount(notices.unreadTexts),
            label = if (notices.unreadTexts == 1) "text" else "texts",
            detail = listOfNotNull(notices.latestTextSender ?: "sender hidden", notices.latestTextTime)
                .joinToString(" · ")
        )
    }

    fun resolveCalls(notices: NoticeCounts, allowed: Boolean): WidgetTileContent = when {
        !allowed -> WidgetTileContent(number = null, label = "calls", detail = "tap to turn on")
        !notices.connected -> WidgetTileContent(number = null, label = "calls")
        notices.missedCalls <= 0 -> WidgetTileContent(number = null, label = "no missed calls")
        else -> WidgetTileContent(
            number = TileCounts.formatCount(notices.missedCalls),
            label = if (notices.missedCalls == 1) "missed call" else "missed calls",
            detail = listOfNotNull(notices.latestCaller, notices.latestCallTime).joinToString(" · ")
                .ifBlank { null }
        )
    }

    fun estimateLeafPct(
        startPct: Int,
        targetPct: Int,
        totalMinutes: Long,
        stopAtEpochSecs: Long,
        nowEpochSecs: Long
    ): Int {
        if (totalMinutes <= 0L || stopAtEpochSecs <= 0L || targetPct <= startPct) {
            return startPct.coerceIn(0, 100)
        }
        val secsLeft = (stopAtEpochSecs - nowEpochSecs).coerceAtLeast(0L)
        val totalSecs = totalMinutes * 60L
        val elapsedFraction = ((totalSecs - secsLeft).toDouble() / totalSecs.toDouble()).coerceIn(0.0, 1.0)
        return (startPct + ((targetPct - startPct) * elapsedFraction))
            .toInt()
            .coerceIn(startPct, targetPct)
    }

    fun resolveInfo(snap: WidgetSnapshot, nowMs: Long, minWidgetWidthDp: Int): WidgetTileContent {
        val leafFresh = snap.leafCharging &&
            snap.leafPct != null &&
            snap.leafFetchedAtMs > 0L &&
            (nowMs - snap.leafFetchedAtMs) in 0L..LEAF_MAX_AGE_MS
        if (leafFresh) {
            return WidgetTileContent(
                number = "${snap.leafPct}%",
                label = "Leaf charging",
                iconGlyph = null
            )
        }
        val weatherFresh = snap.weatherTemp != null &&
            snap.weatherFetchedAtMs > 0L &&
            (nowMs - snap.weatherFetchedAtMs) in 0L..WEATHER_MAX_AGE_MS
        if (weatherFresh) {
            val tempText = "${snap.weatherTemp}°"
            val label = snap.weatherLabel.ifBlank { WeatherIcons.shortLabel(snap.weatherGlyph) }
            val hideIcon = minWidgetWidthDp < ICON_MIN_WIDGET_WIDTH_DP && tempText.length >= 4
            return WidgetTileContent(
                number = tempText,
                label = label,
                iconGlyph = if (hideIcon) null else snap.weatherGlyph
            )
        }
        return WidgetTileContent(number = null, label = "weather", iconGlyph = null)
    }

    fun resolveSports(snap: WidgetSnapshot, nowMs: Long, currentDayIso: String): WidgetTileContent {
        if (snap.gamesFetchedAtMs <= 0L || snap.gamesDayIso != currentDayIso) {
            return WidgetTileContent(number = null, label = "sports")
        }
        val ageMs = (nowMs - snap.gamesFetchedAtMs).coerceAtLeast(0L)
        val liveCount = if (ageMs <= LIVE_MAX_AGE_MS) snap.liveGamesCount else 0
        return when {
            liveCount > 0 -> WidgetTileContent(
                number = TileCounts.formatCount(liveCount),
                label = "live now"
            )
            snap.todayGamesCount > 0 -> WidgetTileContent(
                number = TileCounts.formatCount(snap.todayGamesCount),
                label = if (snap.todayGamesCount == 1) "game today" else "games today"
            )
            else -> WidgetTileContent(number = null, label = "sports")
        }
    }

    fun resolveLibrary(snap: WidgetSnapshot, nowMs: Long): WidgetTileContent {
        val fresh = snap.libraryFetchedAtMs > 0L &&
            (nowMs - snap.libraryFetchedAtMs) in 0L..LIBRARY_MAX_AGE_MS
        val count = if (fresh) TileCounts.formatCount(snap.libraryNewCount) else null
        return if (count != null) {
            WidgetTileContent(number = count, label = "new in library")
        } else {
            WidgetTileContent(number = null, label = "library")
        }
    }
}
