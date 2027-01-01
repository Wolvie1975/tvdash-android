package io.github.wolvie1975.tvdash.dream

import io.github.wolvie1975.tvdash.bridge.DayForecast
import io.github.wolvie1975.tvdash.bridge.HourForecast
import io.github.wolvie1975.tvdash.bridge.LeafChargeInfo
import io.github.wolvie1975.tvdash.bridge.ScoreboardGameInfo
import io.github.wolvie1975.tvdash.data.TileDisplay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** A picture from the library: something to resume, or something new. */
internal data class DreamArt(
    val path: String,
    val title: String,
    val line: String,
    /** Watched so far, 0 to 1. Null when it hasn't been started. */
    val progress: Float? = null
)

internal data class LeafNow(val pct: Int, val targetPct: Int, val stopAt: ZonedDateTime, val done: Boolean)

/** Rain, snow or a storm in the hourly forecast. [end] is null when it lasts past the forecast. */
internal data class WetSpell(
    val label: String,
    val glyph: String,
    val start: ZonedDateTime,
    val end: ZonedDateTime?,
    val startTemp: Int
)

/** Everything the three screen savers can show. Missing pieces are null or empty and get left out. */
internal data class DreamState(
    val now: ZonedDateTime,
    val is24h: Boolean = false,
    val temp: Int? = null,
    val weatherGlyph: String? = null,
    val weatherLabel: String = "",
    val wet: WetSpell? = null,
    val lowNext12h: Int? = null,
    val tomorrow: DayForecast? = null,
    val leaf: LeafNow? = null,
    val sports: TileDisplay? = null,
    val liveGame: ScoreboardGameInfo? = null,
    val liveGames: List<ScoreboardGameInfo> = listOfNotNull(liveGame),
    val nextGame: ScoreboardGameInfo? = null,
    val nextGameAt: ZonedDateTime? = null,
    // Counts only. These can show over the lock screen, so there is no name here at all.
    val texts: Int = 0,
    val missedCalls: Int = 0,
    val alarmAt: ZonedDateTime? = null,
    val newInLibrary: String? = null,
    val resume: List<DreamArt> = emptyList(),
    val recent: List<DreamArt> = emptyList(),
    val night: Boolean = DreamRules.isNight(now.toLocalTime())
)

internal object DreamRules {
    private val wetGlyphs = mapOf(
        "drizzle" to "drizzle", "rain" to "rain", "sleet" to "freezing rain", "snow" to "snow", "storm" to "storms"
    )
    /** The scoreboard writes start times as "9:30 P.M. CT". */
    private val startTime = Regex("""(\d{1,2}):(\d{2}) ([AP])\.M\. CT""")
    private val scoreboardZone: ZoneId = ZoneId.of("America/Chicago")

    /** 10 PM to 6 AM. */
    fun isNight(time: LocalTime): Boolean = time.hour >= 22 || time.hour < 6

    fun time(at: ZonedDateTime, is24h: Boolean, period: Boolean = false): String = at.format(
        DateTimeFormatter.ofPattern(if (is24h) "H:mm" else if (period) "h:mm a" else "h:mm", Locale.US)
    )

    /** "3 AM", or "3:00" on a 24-hour clock. */
    fun hour(at: ZonedDateTime, is24h: Boolean): String =
        at.format(DateTimeFormatter.ofPattern(if (is24h) "H:mm" else "h a", Locale.US))

    fun leaf(info: LeafChargeInfo?, now: ZonedDateTime, estimate: (LeafChargeInfo, Long) -> Int): LeafNow? {
        if (info == null || !info.charging || info.stopAtEpochSecs <= 0L) return null
        val stop = Instant.ofEpochSecond(info.stopAtEpochSecs).atZone(now.zone)
        return LeafNow(
            pct = estimate(info, now.toEpochSecond()),
            targetPct = info.targetPct.toInt(),
            stopAt = stop,
            done = !stop.isAfter(now)
        )
    }

    fun gameStart(game: ScoreboardGameInfo, day: LocalDate, zone: ZoneId): ZonedDateTime? {
        val (h, m, half) = startTime.find(game.headerText)?.destructured ?: return null
        val hour = h.toInt() % 12 + if (half == "P") 12 else 0
        return day.atTime(hour, m.toInt()).atZone(scoreboardZone).withZoneSameInstant(zone)
    }

    /** The next game that hasn't started, out of today's. */
    fun nextGame(games: List<ScoreboardGameInfo>, now: ZonedDateTime): Pair<ScoreboardGameInfo, ZonedDateTime>? {
        val day = now.withZoneSameInstant(scoreboardZone).toLocalDate()
        return games.filter { it.status == "upcoming" }
            .mapNotNull { g -> gameStart(g, day, now.zone)?.let { g to it } }
            .filter { it.second.isAfter(now) }
            .minByOrNull { it.second.toInstant() }
    }

    /**
     * When each forecast hour starts. The forecast can be half an hour old, so its first hour may be the
     * previous one: go back from now to the hour it names. [place] is the forecast's own time zone.
     */
    private fun firstHour(hourly: List<HourForecast>, now: ZonedDateTime, place: ZoneId): ZonedDateTime? {
        val parts = hourly.firstOrNull()?.hourLabel?.split(' ') ?: return null
        val h = parts[0].toIntOrNull() ?: return null
        val hour = h % 12 + if (parts.getOrNull(1) == "PM") 12 else 0
        val here = now.withZoneSameInstant(place).truncatedTo(ChronoUnit.HOURS)
        return here.minusHours(((here.hour - hour + 24) % 24).toLong())
    }

    fun wetSpell(hourly: List<HourForecast>, now: ZonedDateTime, place: ZoneId): WetSpell? {
        val first = firstHour(hourly, now, place) ?: return null
        val at = { i: Int -> first.plusHours(i.toLong()).withZoneSameInstant(now.zone) }
        val from = hourly.indices.firstOrNull { hourly[it].glyph in wetGlyphs && at(it + 1).isAfter(now) } ?: return null
        if (!at(from).isBefore(now.plusHours(12))) return null
        val dry = (from until hourly.size).firstOrNull { hourly[it].glyph !in wetGlyphs }
        return WetSpell(
            label = wetGlyphs.getValue(hourly[from].glyph),
            glyph = hourly[from].glyph,
            start = at(from),
            end = dry?.let(at),
            startTemp = hourly[from].temp.roundToInt()
        )
    }

    /** The forecast's hours that haven't started yet, with when each one starts. */
    fun hoursAhead(hourly: List<HourForecast>, now: ZonedDateTime, place: ZoneId): List<Pair<ZonedDateTime, HourForecast>> {
        val first = firstHour(hourly, now, place) ?: return emptyList()
        return hourly.mapIndexed { i, h -> first.plusHours(i.toLong()).withZoneSameInstant(now.zone) to h }
            .filter { it.first.isAfter(now) }
    }

    /** The sky in a word or two, from the forecast's icon name. */
    fun sky(glyph: String): String = when {
        glyph.startsWith("clear") -> "clear"
        glyph.startsWith("partly") -> "partly cloudy"
        glyph == "fog" -> "fog"
        else -> wetGlyphs[glyph] ?: "cloudy"
    }

    fun lowNext12h(hourly: List<HourForecast>, now: ZonedDateTime, place: ZoneId): Int? {
        val first = firstHour(hourly, now, place) ?: return null
        return hourly.filterIndexed { i, _ ->
            val at = first.plusHours(i.toLong())
            at.isAfter(now.minusHours(1)) && at.isBefore(now.plusHours(12))
        }.minOfOrNull { it.temp }?.roundToInt()
    }

    fun timeLeft(durationMs: Long, resumeMs: Long): String {
        val mins = (durationMs - resumeMs).coerceAtLeast(0L) / 60_000L
        return if (mins >= 60) "${mins / 60} h ${mins % 60} m left" else "$mins min left"
    }

    /** "3 texts, 1 missed call". Null when there is nothing waiting. */
    fun noticeLine(texts: Int, missed: Int): String? = listOfNotNull(
        texts.takeIf { it > 0 }?.let { if (it == 1) "1 text" else "$it texts" },
        missed.takeIf { it > 0 }?.let { if (it == 1) "1 missed call" else "$it missed calls" }
    ).joinToString(", ").ifEmpty { null }

    fun gameNames(game: ScoreboardGameInfo): String =
        if (game.awayName.isBlank()) game.homeName else "${game.awayName} at ${game.homeName}"
}
