package io.github.wolvie1975.tvdash.saver

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.dream.DreamRules
import io.github.wolvie1975.tvdash.dream.rememberDreamState
import io.github.wolvie1975.tvdash.dream.rememberMinute
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val flipFont = FontFamily(Font(R.font.barlow_semi_condensed, FontWeight.SemiBold))

/**
 * Whether the TV's screensaver is on. The TV's screen turns it on and off, and the phone under it follows,
 * so the two always start and stop together.
 */
internal object TvScreensaver {
    var on by mutableStateOf(false)
}

/** The TV's half: a station board of the night ahead (UI spec 5.11). */
@Composable
internal fun FlipBoardSaver(resume: List<ContinueItem>, newest: LibraryItem?, onDismiss: () -> Unit) {
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val state = rememberDreamState(night = if (settings.dimAtNight) null else false)
    val showCounts = settings.tvNoticesMode != "Off"
    val slots = remember(state, weather, resume, newest, showCounts) {
        val titles = resume.take(2).map { item ->
            val length = item.durationMs?.toLong()?.takeIf { it > 0L }
            FlipTitle(item.title, length?.let { FlipRules.timeLeft(it, item.resumeMs.toLong()) }.orEmpty())
        }
        val fresh = newest?.let { FlipTitle(it.title, if (it.kind == "movie") "MOVIE" else "SERIES") }
        val hours = DreamRules.hoursAhead(weather?.hourly.orEmpty(), state.now, InfoStore.placeZone)
        val shown = if (showCounts) state else state.copy(texts = 0, missedCalls = 0)
        FlipRules.board(FlipRules.page(FlipRules.pages(shown, titles, fresh, hours), state.now))
    }

    // Ignore the mouse during the first second, so clicking Preview doesn't close it again.
    var mouseCounts by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_000)
        mouseCounts = true
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                    if (mouseCounts && event.changes.any { it.pressed || it.position != it.previousPosition }) onDismiss()
                }
            }
        }
    ) {
        FlipPanel(slots, 1440f, 810f, 58f, FlipRules.nudge(state.now), if (state.night) .6f else 1f, flipFont, Modifier.fillMaxSize())
    }
}

/** The phone's half: the clock under the board. A tap wakes both screens. */
@Composable
internal fun FlipClockSaver(onWake: () -> Unit) {
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val now = rememberMinute()
    val night = settings.dimAtNight && DreamRules.isNight(now.toLocalTime())
    val slots = remember(now, settings.timeFormat24h) { FlipRules.clockFace(now, settings.timeFormat24h) }
    val day = now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US))
    val temp = weather?.let { "${it.temperature.roundToInt()}°" }
    val spoken = listOfNotNull(DreamRules.time(now, settings.timeFormat24h, true), day, temp).joinToString(", ")
    val wake by rememberUpdatedState(onWake)

    BackHandler { wake() }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { wake() } }
            .semantics {
                contentDescription = spoken
                onClick("Wake both screens") { wake(); true }
            }
            .padding(8.dp)
    ) {
        val measurer = rememberTextMeasurer()
        FlipPanel(slots, 640f, 296f, 176f, FlipRules.nudge(now).let { it.first * .5f to it.second * .5f }, if (night) .6f else 1f, flipFont, Modifier.fillMaxSize()) { _, u ->
            for (y in listOf(88f, 138f)) drawRoundRect(FlipRules.Ink, Offset(312f * u, y * u), Size(16f * u, 16f * u), CornerRadius(8f * u))
            caption(measurer, day, 46f, u, atEnd = false)
            if (temp != null) caption(measurer, temp, 594f, u, atEnd = true)
        }
    }
}

private fun DrawScope.caption(measurer: androidx.compose.ui.text.TextMeasurer, text: String, x: Float, u: Float, atEnd: Boolean) {
    val t = measurer.measure(text, TextStyle(fontSize = (26f * u).toSp(), fontFamily = flipFont, fontWeight = FontWeight.SemiBold))
    drawText(t, Color(0xFFCFCAC0), Offset(x * u - if (atEnd) t.size.width.toFloat() else 0f, 232f * u))
}
