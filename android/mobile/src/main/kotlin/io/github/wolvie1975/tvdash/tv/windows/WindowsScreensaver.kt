package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.InfoStore
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

private val swapEasing = CubicBezierEasing(0.6f, 0f, 0.2f, 1f)
private val ssDateFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

/**
 * TV idle screensaver: windows trade places every 5 minutes (spec 5.11).
 * Lives inside TvActivity / TvPresentation rather than Android DreamService.
 */
@Composable
internal fun WindowsScreensaverOverlay(
    upNext: ContinueItem?,
    onDismiss: () -> Unit
) {
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val leaf by InfoStore.leaf.collectAsStateWithLifecycle()

    var now by remember { mutableStateOf(LocalTime.now()) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var sideB by remember { mutableStateOf(false) }
    var driftPhase by remember { mutableFloatStateOf(0f) }
    var armMouse by remember { mutableStateOf(false) }

    // Ignore mouse jitter during the first second after opening (spec 5.11).
    LaunchedEffect(Unit) {
        delay(1_000)
        armMouse = true
    }

    // Clock tick + slow continuous drift (up to 14 px).
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            today = LocalDate.now()
            driftPhase += 0.08f
            delay(1_000)
        }
    }

    // Swap sides every 5 minutes.
    LaunchedEffect(Unit) {
        while (true) {
            delay(5 * 60_000L)
            sideB = !sideB
        }
    }

    val fmt = remember(settings.timeFormat24h) {
        DateTimeFormatter.ofPattern(if (settings.timeFormat24h) "HH:mm" else "h:mm", Locale.US)
    }
    val amPmFmt = remember { DateTimeFormatter.ofPattern("a", Locale.US) }
    val isNight = settings.dimAtNight && (now.hour >= 22 || now.hour < 6)
    val contentAlpha = if (isNight) 0.6f else 1f

    val driftX = (sin(driftPhase.toDouble()) * 14.0).toFloat()
    val driftY = (sin(driftPhase.toDouble() * 0.7) * 10.0).toFloat()

    // Large window moves first, small ones follow 300 ms apart.
    val largeT by animateFloatAsState(if (sideB) 1f else 0f, tween(1800, 0, swapEasing), label = "ssLarge")
    val s1T by animateFloatAsState(if (sideB) 1f else 0f, tween(1800, 300, swapEasing), label = "ssS1")
    val s2T by animateFloatAsState(if (sideB) 1f else 0f, tween(1800, 600, swapEasing), label = "ssS2")
    val s3T by animateFloatAsState(if (sideB) 1f else 0f, tween(1800, 900, swapEasing), label = "ssS3")
    val s4T by animateFloatAsState(if (sideB) 1f else 0f, tween(1800, 1200, swapEasing), label = "ssS4")

    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(Color(0xFF070B16))
            .pointerInput(armMouse) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (armMouse && ev.changes.any { it.pressed || it.position != it.previousPosition }) {
                            onDismiss()
                        }
                    }
                }
            }
    ) {
        val sx = maxWidth.value / 1920f
        val sy = maxHeight.value / 1080f

        Box(Modifier.fillMaxSize().alpha(contentAlpha)) {
            // Small 1: Leaf (or tonight's low when not charging)
            SsWindow(
                title = if (leaf?.charging == true) "Leaf" else "Tonight",
                tint = if (leaf?.charging == true) Color(0xFF7EE0B0) else Color(0xFF2DD4BF),
                x = lerp(1010f, 90f, s1T) + driftX * 0.6f,
                y = lerp(190f, 190f, s1T) + driftY * 0.6f,
                w = 400f, h = 320f, sx = sx, sy = sy
            ) {
                if (leaf?.charging == true) {
                    val l = leaf!!
                    WinText("${l.startPct}%", size = 96, weight = FontWeight.Bold)
                    WinText("by ${InfoStore.formatStopTime(l.stopAtEpochSecs)}", size = 22, color = Win.Sub)
                } else {
                    val low = weather?.low?.roundToInt()
                    WinText(if (low != null) "${low}°" else "--°", size = 96, weight = FontWeight.Bold)
                    WinText("tonight's low", size = 22, color = Win.Sub)
                }
            }

            // Small 2: Weather
            SsWindow(
                title = "Weather",
                tint = Color(0xFF2DD4BF),
                x = lerp(1430f, 510f, s2T) + driftX * 0.8f,
                y = lerp(190f, 190f, s2T) - driftY * 0.5f,
                w = 400f, h = 320f, sx = sx, sy = sy
            ) {
                val w = weather
                WinText(if (w != null) "${w.temperature.roundToInt()}°" else "--°", size = 96, weight = FontWeight.Bold)
                WinText(w?.condition ?: "Loading weather…", size = 22, color = Win.Sub, maxLines = 1)
            }

            // Small 3: Tomorrow / Sports placeholder
            SsWindow(
                title = "Tomorrow",
                tint = Color(0xFFF59E0B),
                x = lerp(1010f, 90f, s3T) - driftX * 0.5f,
                y = lerp(540f, 540f, s3T) + driftY * 0.7f,
                w = 400f, h = 320f, sx = sx, sy = sy
            ) {
                val tm = weather?.daily?.getOrNull(1)
                if (tm != null) {
                    WinText("${tm.high.roundToInt()}°", size = 84, weight = FontWeight.Bold)
                    WinText("Low ${tm.low.roundToInt()}° · ${tm.precipPct}% precip", size = 20, color = Win.Sub, maxLines = 2)
                } else {
                    WinText("No games", size = 40, weight = FontWeight.SemiBold)
                    WinText("Sports feed ready in Settings", size = 18, color = Win.Sub)
                }
            }

            // Small 4: Up next
            SsWindow(
                title = "Up next",
                tint = Color(0xFFFBBF24),
                x = lerp(1430f, 510f, s4T) - driftX * 0.7f,
                y = lerp(540f, 540f, s4T) - driftY * 0.6f,
                w = 400f, h = 320f, sx = sx, sy = sy
            ) {
                if (upNext != null) {
                    WinText(upNext.title, size = 34, weight = FontWeight.Bold, maxLines = 2)
                    val left = formatTvDurationLeft(upNext.durationMs?.toLong(), upNext.resumeMs.toLong())
                    if (left.isNotBlank()) WinText(left, size = 20, color = Win.Sub)
                    val dur = upNext.durationMs?.toLong() ?: 0L
                    if (dur > 0L) {
                        val p = (upNext.resumeMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0x44FFFFFF))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(Color(0xFFFBBF24)))
                        }
                    }
                } else {
                    WinText("All caught up", size = 36, weight = FontWeight.SemiBold)
                }
            }

            // Large window passes in front (drawn last).
            SsWindow(
                title = today.format(ssDateFmt),
                tint = Color(0xFF5B9DFF),
                x = lerp(90f, 970f, largeT) + driftX,
                y = lerp(200f, 240f, largeT) + driftY,
                w = 860f, h = 650f, sx = sx, sy = sy
            ) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    WinText(now.format(fmt), size = 200, weight = FontWeight.Light, letterSpacingSp = -4f)
                    if (!settings.timeFormat24h) {
                        WinText(now.format(amPmFmt), size = 44, color = Win.Sub, weight = FontWeight.Medium)
                    }
                }
                val wLine = InfoStore.shortWeatherText()
                if (wLine.isNotBlank()) {
                    WinText(wLine, size = 32, color = Win.Sub)
                }
            }
        }
    }
}

@Composable
private fun SsWindow(
    title: String,
    tint: Color,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    sx: Float,
    sy: Float,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.offset(x = (x * sx).dp, y = (y * sy).dp)
            .size(width = (w * sx).dp, height = (h * sy).dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF131A2C))
    ) {
        Row(
            Modifier.fillMaxWidth()
                .height((42 * sy).dp)
                .background(tint.copy(alpha = 0.22f))
                .padding(horizontal = (18 * sx).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size((12 * sx).dp).background(tint, RoundedCornerShape(3.dp)))
            WinText(title, size = (20 * sy).toInt().coerceAtLeast(12), weight = FontWeight.SemiBold, maxLines = 1)
        }
        Column(
            Modifier.fillMaxSize().padding((24 * sx).dp),
            verticalArrangement = Arrangement.Center,
            content = content
        )
    }
}
