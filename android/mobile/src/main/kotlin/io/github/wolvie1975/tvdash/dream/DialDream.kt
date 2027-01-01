package io.github.wolvie1975.tvdash.dream

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

internal data class DialRow(val label: String, val value: String, val color: Color)
/** Hours on a 12-hour face. An arc runs clockwise from [from] for [hours]. */
internal data class DialArc(val from: Float, val hours: Float, val color: Color, val inner: Boolean)
internal data class DialDot(val at: Float, val color: Color)
internal data class DialPlan(val rows: List<DialRow>, val arcs: List<DialArc>, val dots: List<DialDot>)

internal object DialRules {
    val Leaf = Color(0xFF57D08A)
    val Game = Color(0xFFFFB547)
    val Rain = Color(0xFF4AA8FF)
    val Alarm = Color(0xFFFF7A6B)
    val Plain = Color(0xFFA8A8A8)

    fun hourOnFace(at: ZonedDateTime): Float = at.hour % 12 + at.minute / 60f

    private fun hoursFrom(a: ZonedDateTime, b: ZonedDateTime): Float = Duration.between(a, b).toMinutes() / 60f

    fun plan(s: DreamState): DialPlan {
        val rows = mutableListOf<DialRow>()
        val arcs = mutableListOf<DialArc>()
        val dots = mutableListOf<DialDot>()
        // The face only has room for the next 12 hours. Anything later would sit on the wrong day.
        val edge = s.now.plusHours(12)
        val fits = { at: ZonedDateTime -> at.isAfter(s.now) && at.isBefore(edge) }

        s.leaf?.let {
            if (it.done) rows += DialRow("Leaf ${it.pct}%", "Done", Leaf)
            else {
                rows += DialRow("Leaf ${it.pct}%", "${it.targetPct}% at ${DreamRules.time(it.stopAt, s.is24h, true)}", Leaf)
                arcs += DialArc(hourOnFace(s.now), hoursFrom(s.now, minOf(it.stopAt, edge)).coerceAtMost(11.7f), Leaf, inner = false)
            }
        }
        s.liveGame?.let {
            rows += DialRow("${it.awayName} ${it.awayScore}, ${it.homeName} ${it.homeScore}", it.headerText.ifBlank { "Live" }, Game)
        }
        val next = s.nextGame
        val nextAt = s.nextGameAt
        if (next != null && nextAt != null) {
            if (s.liveGame == null) rows += DialRow(DreamRules.gameNames(next), DreamRules.time(nextAt, s.is24h, true), Game)
            if (s.liveGame == null && fits(nextAt)) dots += DialDot(hourOnFace(nextAt), Game)
        }
        s.wet?.let {
            rows += DialRow(it.label.replaceFirstChar(Char::uppercase), wetTimes(it, s.now, s.is24h), Rain)
            val from = maxOf(it.start, s.now)
            val to = minOf(it.end ?: edge, edge)
            arcs += DialArc(hourOnFace(from), hoursFrom(from, to).coerceAtMost(11.7f), Rain, inner = true)
        }
        s.alarmAt?.let {
            val time = DreamRules.time(it, s.is24h, true)
            val days = java.time.temporal.ChronoUnit.DAYS.between(s.now.toLocalDate(), it.toLocalDate())
            val day = it.format(DateTimeFormatter.ofPattern(if (days >= 7) "MMM d" else "EEE", Locale.US))
            rows += DialRow("Alarm", if (fits(it)) time else "$day $time", Alarm)
            if (fits(it)) dots += DialDot(hourOnFace(it), Alarm)
        }
        DreamRules.noticeLine(s.texts, s.missedCalls)?.let { rows += DialRow(it, "", Plain) }
        return DialPlan(rows, arcs, dots)
    }

    /** "3 to 5 AM", "11 PM to 2 AM", "until 5 AM", "from 3 AM". */
    fun wetTimes(wet: WetSpell, now: ZonedDateTime, is24h: Boolean): String {
        val end = wet.end
        val a = DreamRules.hour(wet.start, is24h)
        val b = end?.let { DreamRules.hour(it, is24h) }
        return when {
            !wet.start.isAfter(now) -> if (b != null) "Until $b" else "All day"
            b == null -> "From $a"
            !is24h && a.takeLast(2) == b.takeLast(2) && Duration.between(wet.start, end).toHours() < 12 -> "${a.dropLast(3)} to $b"
            else -> "$a to $b"
        }
    }
}

@Composable
internal fun DialDream(state: DreamState) {
    val sway by rememberInfiniteTransition(label = "sway").animateFloat(
        -1f, 1f, infiniteRepeatable(tween(60_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway"
    )
    DialScreen(state) { sway }
}

@Composable
internal fun DialScreen(state: DreamState, sway: () -> Float) {
    val plan = DialRules.plan(state)
    val glow = if (state.night) .5f else 1f
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        if (maxWidth > maxHeight) {
            val face = min(maxHeight - 36.dp, maxWidth * .5f)
            Row(
                Modifier.fillMaxSize().padding(horizontal = 40.dp).graphicsLayer {
                    translationX = sway() * 16.dp.toPx()
                    translationY = sway() * 8.dp.toPx()
                },
                horizontalArrangement = Arrangement.spacedBy(44.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialFace(state, plan, face, glow)
                if (plan.rows.isNotEmpty()) DialRows(plan, glow, Modifier.weight(1f))
            }
        } else {
            val face = min(maxWidth - 20.dp, maxHeight * .5f)
            Column(
                Modifier.fillMaxSize().graphicsLayer { translationY = sway() * 30.dp.toPx() },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DialFace(state, plan, face, glow)
                DialRows(plan, glow, Modifier.padding(start = 36.dp, end = 36.dp, top = 30.dp).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DialRows(plan: DialPlan, glow: Float, modifier: Modifier) {
    Column(modifier) {
        plan.rows.forEach { row ->
            Row(Modifier.padding(vertical = 7.dp).graphicsLayer { alpha = glow }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DreamText(row.label, 21f, row.color, Modifier.weight(1f))
                DreamText(row.value, 21f, Color(0xFFD8D8D8))
            }
        }
    }
}

@Composable
private fun DialFace(state: DreamState, plan: DialPlan, size: Dp, glow: Float) {
    val measurer = rememberTextMeasurer()
    val k = size.value / 400f
    val small = TextStyle(color = Color(0xFF8A8A8A), fontSize = fixedSp(17 * k), fontFamily = DreamType.Outfit)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val u = this.size.width / 400f
            fun at(hour: Float, r: Float): Offset {
                val a = Math.toRadians(hour * 30.0 - 90.0)
                return center + Offset((cos(a) * r * u).toFloat(), (sin(a) * r * u).toFloat())
            }
            for (i in 0 until 60) {
                val hour = i % 5 == 0
                drawLine(Color(if (hour) 0xFF8A8A8A else 0xFF3A3A3A), at(i / 5f, 192f), at(i / 5f, if (hour) 180f else 186f), 2f * u)
            }
            for (h in 1..12) {
                val t = measurer.measure("$h", small)
                drawText(t, topLeft = at(h.toFloat(), 122f) - Offset(t.size.width / 2f, t.size.height / 2f))
            }
            plan.arcs.forEach {
                val r = (if (it.inner) 146f else 164f) * u
                drawArc(it.color, it.from * 30f - 90f, it.hours * 30f, false, center - Offset(r, r), Size(r * 2, r * 2),
                    alpha = glow, style = Stroke(11f * u, cap = StrokeCap.Round))
            }
            plan.dots.forEach {
                val p = at(it.at, 164f)
                drawCircle(Color.Black, 12f * u, p)
                drawCircle(it.color, 8.5f * u, p, alpha = glow)
            }
            val now = DialRules.hourOnFace(state.now)
            drawLine(if (state.night) Color(0xFFA89F94) else Color.White, at(now, 198f), at(now, 152f), 5f * u, StrokeCap.Round)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DreamText(DreamRules.time(state.now, state.is24h), 78 * k, if (state.night) Color(0xFFA89F94) else Color.White, weight = 300)
            val day = state.now.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))
            DreamText(listOfNotNull(day, state.temp?.let { "$it°" }).joinToString(" · "), 17 * k, DialRules.Plain)
        }
    }
}
