package io.github.wolvie1975.tvdash.saver

import androidx.compose.ui.graphics.Color
import io.github.wolvie1975.tvdash.bridge.HourForecast
import io.github.wolvie1975.tvdash.bridge.ScoreboardGameInfo
import io.github.wolvie1975.tvdash.dream.DreamRules
import io.github.wolvie1975.tvdash.dream.DreamState
import java.text.Normalizer
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** A title for the board. [detail] is the time left, or what kind of title it is. */
internal data class FlipTitle(val title: String, val detail: String)

internal data class FlipRow(val lead: String, val what: String, val detail: String, val color: Color)

/** One flap: its place in the layout, in design units, and the letter it shows. */
internal data class FlipSlot(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val char: Char,
    val color: Color,
    /** How long after the others it starts to turn. */
    val delayMs: Int = 0,
    /** How long one letter takes to fall. */
    val flapMs: Int = 85
)

/** What the flip board says, and where each letter goes (UI spec 5.11). */
internal object FlipRules {
    val Ink = Color(0xFFF2EFE6)
    private val Game = Color(0xFFFFD45E)
    private val Leaf = Color(0xFF6FE0A0)
    private val Title = Color(0xFFFFB36B)
    private val Weather = Color(0xFF7CC4FF)
    private val Alarm = Color(0xFFFF9A8C)

    const val ROWS = 7
    private const val LEAD = 5
    private const val WHAT = 16
    private const val DETAIL = 7

    // ---- Words

    /** Capitals that fit in [width] flaps. Accents are dropped, and a long text is cut after a whole word if it can be. */
    fun fit(text: String, width: Int): String {
        val plain = Normalizer.normalize(text, Normalizer.Form.NFD)
            .filterNot { it.isSurrogate() || Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
            .replace('’', '\'').replace('–', '-').replace('—', '-')
            .uppercase(Locale.US).replace(Regex("\\s+"), " ").trim()
        if (plain.length <= width) return plain
        val cut = plain.take(width)
        val space = cut.lastIndexOf(' ')
        return (if (plain[width] != ' ' && space >= width / 2) cut.take(space) else cut).trimEnd(' ', ':', '-', ',')
    }

    /** Both teams on one row. When they don't fit, the longer name gives way first. */
    fun teams(away: String, home: String, between: String = " "): String {
        if (away.isBlank()) return fit(home, WHAT)
        val a = fit(away, 99)
        val b = fit(home, 99)
        if (a.length + b.length + between.length <= WHAT) return a + between + b
        if (between != " ") return teams(away, home)
        val half = (WHAT - 1) / 2
        val short = fit(a, maxOf(half, WHAT - 1 - b.length))
        return "$short ${fit(b, WHAT - 1 - short.length)}"
    }

    fun timeLeft(durationMs: Long, resumeMs: Long): String {
        val mins = (durationMs - resumeMs).coerceAtLeast(0L) / 60_000L
        return if (mins >= 60) "${mins / 60}H ${mins % 60}M" else "${mins}M"
    }

    private fun clock(at: ZonedDateTime, is24h: Boolean) = DreamRules.time(at, is24h)

    // ---- Pages

    /** The pages the board turns between, one a minute. Never empty, but a page can have fewer than [ROWS] rows. */
    fun pages(s: DreamState, resume: List<FlipTitle>, newest: FlipTitle?, hours: List<Pair<ZonedDateTime, HourForecast>>): List<List<FlipRow>> =
        listOf(tonight(s, resume.firstOrNull()), later(s, resume, newest, hours))
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(emptyList()) }

    fun page(pages: List<List<FlipRow>>, now: ZonedDateTime): List<FlipRow> =
        pages[((now.toEpochSecond() / 60L) % pages.size).toInt()]

    private fun tonight(s: DreamState, next: FlipTitle?): List<FlipRow> {
        val timed = mutableListOf<Pair<ZonedDateTime, FlipRow>>()
        liveGame(s)?.let { g ->
            val score = if (g.awayScore.isBlank() || g.homeScore.isBlank()) "LIVE" else "${g.awayScore}-${g.homeScore}"
            timed += s.now to FlipRow("NOW", teams(g.awayName, g.homeName), score, Game)
        }
        val game = s.nextGame
        val gameAt = s.nextGameAt
        if (game != null && gameAt != null) {
            timed += gameAt to FlipRow(clock(gameAt, s.is24h), teams(game.awayName, game.homeName, " AT "), game.leagueLabel, Game)
        }
        s.leaf?.let {
            val at = if (it.done) s.now else it.stopAt
            timed += at to FlipRow(if (it.done) "NOW" else clock(at, s.is24h), "LEAF CHARGED", "${it.targetPct}%", Leaf)
        }
        s.wet?.let { wet ->
            val started = !wet.start.isAfter(s.now)
            val until = wet.end?.format(DateTimeFormatter.ofPattern(if (s.is24h) "'TO' H" else "'TO' ha", Locale.US))
            timed += maxOf(wet.start, s.now) to
                FlipRow(if (started) "NOW" else clock(wet.start, s.is24h), wet.label, until ?: "${wet.startTemp}°", Weather)
        }
        s.alarmAt?.let {
            val far = ChronoUnit.DAYS.between(s.now.toLocalDate(), it.toLocalDate()) >= 7
            timed += it to FlipRow(clock(it, s.is24h), "ALARM", it.format(DateTimeFormatter.ofPattern(if (far) "MMM d" else "EEE", Locale.US)), Alarm)
        }
        return timed.sortedBy { it.first.toInstant() }.map { it.second } + listOfNotNull(next?.let(::upNext), phone(s))
    }

    private fun later(s: DreamState, resume: List<FlipTitle>, newest: FlipTitle?, hours: List<Pair<ZonedDateTime, HourForecast>>): List<FlipRow> {
        val weather = hours.filterIndexed { i, _ -> i % 3 == 0 }.take(4).map { (at, hour) ->
            FlipRow(DreamRules.hour(at, s.is24h), DreamRules.sky(hour.glyph), "${hour.temp.roundToInt()}°", Weather)
        }
        val titles = listOfNotNull(newest?.let { FlipRow("NEW", it.title, it.detail, Title) }, resume.getOrNull(1)?.let(::upNext))
        val rows = weather + titles
        return if (rows.isEmpty()) rows else rows + listOfNotNull(phone(s))
    }

    /** With more than one game on, each gets a turn of the page. */
    private fun liveGame(s: DreamState): ScoreboardGameInfo? =
        s.liveGames.takeIf { it.isNotEmpty() }?.let { it[((s.now.toEpochSecond() / 120L) % it.size).toInt()] }

    private fun upNext(t: FlipTitle) = FlipRow("NEXT", t.title, t.detail, Title)

    /** Counts only, never a name: this is on the TV for the whole room. */
    private fun phone(s: DreamState): FlipRow? {
        val texts = s.texts.takeIf { it > 0 }?.let { if (it == 1) "1 TEXT" else "$it TEXTS" }
        val calls = s.missedCalls.takeIf { it > 0 }
        return when {
            texts != null -> FlipRow("PHONE", texts, calls?.let { if (it == 1) "1 CALL" else "$it CALLS" }.orEmpty(), Ink)
            calls != null -> FlipRow("PHONE", if (calls == 1) "1 MISSED CALL" else "$calls MISSED CALLS", "", Ink)
            else -> null
        }
    }

    // ---- Layout

    /** The TV's board, in a 1440 x 810 space. Always the same flaps, so only letters change. */
    fun board(rows: List<FlipRow>): List<FlipSlot> = (0 until ROWS).flatMap { r ->
        val row = rows.getOrNull(r)
        val line = fit(row?.lead.orEmpty(), LEAD).padEnd(LEAD) +
            fit(row?.what.orEmpty(), WHAT).padEnd(WHAT) +
            fit(row?.detail.orEmpty(), DETAIL).padEnd(DETAIL)
        line.mapIndexed { c, char ->
            val gaps = (if (c >= LEAD) 18 else 0) + (if (c >= LEAD + WHAT) 18 else 0)
            val inWhat = c in LEAD until LEAD + WHAT
            FlipSlot(
                x = 73f + c * 45 + gaps, y = 55f + r * 102, w = 42f, h = 88f,
                char = char, color = if (inWhat || row == null) Ink else row.color, delayMs = r * 160 + c * 35
            )
        }
    }

    /** The phone's clock, in a 640 x 296 space. */
    fun clockFace(now: ZonedDateTime, is24h: Boolean): List<FlipSlot> {
        val digits = now.format(DateTimeFormatter.ofPattern(if (is24h) "HHmm" else "hmm", Locale.US)).padStart(4)
        val xs = listOf(44f, 176f, 340f, 472f)
        return digits.mapIndexed { i, c -> FlipSlot(xs[i], 30f, 124f, 182f, c, Ink, flapMs = 360) }
    }

    // ---- Movement

    private const val DRUM = "AEHKMNRSTUX2468"

    /** The letters a flap passes on its way from [a] to [b]. The same flap always passes the same ones. Numbers go straight across, as on a clock. */
    fun turn(a: FlipSlot, b: FlipSlot, index: Int): List<Char> {
        val number = { c: Char -> c.isDigit() || c == ' ' }
        if (a.char == b.char || (number(a.char) && number(b.char))) return listOf(a.char, b.char)
        return listOf(a.char, DRUM[index * 7 % DRUM.length], DRUM[(index * 11 + 4) % DRUM.length], b.char)
    }

    fun changes(a: FlipSlot, b: FlipSlot): Boolean = a.char != b.char || (a.char != ' ' && a.color != b.color)

    /** Where the whole picture sits this minute, in design units, so nothing stays in one place all night. */
    fun nudge(now: ZonedDateTime): Pair<Float, Float> {
        val i = ((now.toEpochSecond() / 60L) % nudges.size).toInt()
        return nudges[i]
    }
    private val nudges = listOf(0f to 0f, 5f to 4f, 10f to 8f, 14f to 3f, 9f to -4f, 3f to -9f, -4f to -12f, -10f to -7f, -14f to 0f, -9f to 6f, -4f to 11f, 2f to 7f)
}
