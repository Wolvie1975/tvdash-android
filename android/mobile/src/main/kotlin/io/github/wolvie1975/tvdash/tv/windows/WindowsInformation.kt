package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.widget.WidgetTileRules
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val tempYellow = Color(0xFFFFD27A)

@Composable
internal fun WindowsInformationPage(
    focusedKey: String,
    onFocusKey: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val alerts by InfoStore.alerts.collectAsStateWithLifecycle()
    val leaf by InfoStore.leaf.collectAsStateWithLifecycle()
    val alarmOn by InfoStore.alarmOn.collectAsStateWithLifecycle()
    val busy by InfoStore.busy.collectAsStateWithLifecycle()
    val error by InfoStore.error.collectAsStateWithLifecycle()
    var showAlertDetail by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (weather == null && !busy) InfoStore.refresh()
    }

    val charging = leaf?.charging == true
    val chartWidthDp = if (charging) 1236.dp else 1680.dp
    val hoursCount = if (charging) 9 else 12

    Box(Modifier.fillMaxSize()) {
        // Left / main content column
        Column(Modifier.width(chartWidthDp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // Advisory banner (if any)
            val topAlert = alerts.firstOrNull()
            if (topAlert != null) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x44F09609))
                        .winInteractive("info:alert", onFocus = { onFocusKey("info:alert") }, onClick = { showAlertDetail = !showAlertDetail })
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    WinText("⚠ ${topAlert.event}: ${topAlert.headline}", size = 20, color = Color(0xFFFFD27A), weight = FontWeight.SemiBold)
                    if (showAlertDetail && topAlert.description.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        WinText(topAlert.description, size = 18, color = Win.Sub, maxLines = 4)
                    }
                }
            }

            // Headline
            val w = weather
            val headlineSize = if (charging) 54 else 62
            if (w != null) {
                val lowText = w.low?.let { "Low ${it.roundToInt()}° tonight" } ?: "Current ${w.temperature.roundToInt()}°"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    val iconRes = WeatherIcons.drawableOrNull(w.glyph)
                    if (iconRes != null) {
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = w.condition,
                            modifier = Modifier.size(if (charging) 62.dp else 72.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        WinText("${w.temperature.roundToInt()}° and ${w.condition.lowercase()}", size = headlineSize, weight = FontWeight.SemiBold, letterSpacingSp = -1.5f)
                        val line2 = if (charging && leaf != null) {
                            "$lowText  ·  Leaf ${leaf!!.targetPct}% by ${InfoStore.formatStopTime(leaf!!.stopAtEpochSecs)}"
                        } else {
                            "$lowText  ·  High ${w.high?.roundToInt() ?: w.temperature.roundToInt()}°"
                        }
                        WinText(line2, size = 28, color = Win.Sub)
                    }
                }
            } else {
                WinText(if (busy) "Loading weather…" else error ?: "Weather unavailable", size = headlineSize, weight = FontWeight.SemiBold)
                WinTabButton("Refresh", active = false, focused = focusedKey == "info:refresh",
                    onFocus = { onFocusKey("info:refresh") }) { scope.launch { InfoStore.refresh() } }
            }

            // Chart area (temp line #FFD27A, rain bars #5B9DFF, dotted now line)
            val hours = w?.hourly?.take(hoursCount).orEmpty()
            if (hours.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().height(420.dp).winGlass(18).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val minTemp = (hours.minOfOrNull { it.temp } ?: 0.0) - 3.0
                    val maxTemp = (hours.maxOfOrNull { it.temp } ?: 100.0) + 3.0
                    val range = (maxTemp - minTemp).coerceAtLeast(1.0)

                    Canvas(Modifier.fillMaxWidth().weight(1f)) {
                        val stepX = size.width / hours.size.toFloat()
                        // Dotted "now" line at first hour
                        drawLine(
                            color = Color(0x66FFFFFF),
                            start = Offset(stepX * 0.5f, 0f),
                            end = Offset(stepX * 0.5f, size.height),
                            strokeWidth = 3f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                        )
                        // Rain bars
                        hours.forEachIndexed { idx, hr ->
                            if (hr.precipPct > 0u) {
                                val h = size.height * (hr.precipPct.toFloat() / 100f) * 0.7f
                                drawRect(
                                    color = Win.Focus.copy(alpha = 0.35f),
                                    topLeft = Offset(idx * stepX + stepX * 0.25f, size.height - h),
                                    size = Size(stepX * 0.5f, h)
                                )
                            }
                        }
                        // Temperature line (7 px)
                        val tempPath = Path()
                        hours.forEachIndexed { idx, hr ->
                            val x = idx * stepX + stepX * 0.5f
                            val y = size.height - ((hr.temp - minTemp) / range).toFloat() * (size.height * 0.8f) - size.height * 0.1f
                            if (idx == 0) tempPath.moveTo(x, y) else tempPath.lineTo(x, y)
                        }
                        drawPath(tempPath, color = tempYellow, style = Stroke(width = 7f, cap = StrokeCap.Round))
                    }

                    // Hourly labels row
                    Row(Modifier.fillMaxWidth()) {
                        hours.forEachIndexed { idx, hr ->
                            val k = "hr:$idx"
                            Column(
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .winFocusRing(focusedKey == k, radiusDp = 8)
                                    .winInteractive(k, onFocus = { onFocusKey(k) }, onClick = {})
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                WinText(hr.hourLabel, size = 18, color = Win.Muted)
                                WeatherIcons.drawableOrNull(hr.glyph)?.let { iconRes ->
                                    Image(
                                        painter = painterResource(iconRes),
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                WinText("${hr.temp.roundToInt()}°", size = 20, color = tempYellow, weight = FontWeight.SemiBold)
                                WinText("${hr.precipPct}%", size = 16, color = Win.Focus)
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(420.dp))
            }

            // Bottom 5-day strip (134 high)
            val days = w?.daily?.take(5).orEmpty()
            if (days.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().height(134.dp).winGlass(18).padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    days.forEach { d ->
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                WinText(InfoStore.formatDayName(d.dateIso), size = 20, color = Win.Sub, weight = FontWeight.SemiBold)
                                WeatherIcons.drawableOrNull(d.glyph)?.let { iconRes ->
                                    Image(
                                        painter = painterResource(iconRes),
                                        contentDescription = null,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                                WinText("${d.high.roundToInt()}°", size = 32, weight = FontWeight.Bold)
                                WinText("${d.low.roundToInt()}°", size = 24, color = Win.Muted)
                            }
                            WinText("${d.precipPct}% rain", size = 18, color = Win.Focus)
                        }
                    }
                }
            }
        }

        // Leaf window (x 1264, y 0, 416 x 742) when charging
        val l = leaf
        if (l != null && l.charging) {
            Column(
                Modifier.align(Alignment.TopEnd)
                    .width(416.dp)
                    .height(742.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Win.Window)
            ) {
                Row(
                    Modifier.fillMaxWidth().height(52.dp).background(Win.Good.copy(alpha = 0.2f)).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WinText("Leaf · charging", size = 22, color = Win.Good, weight = FontWeight.SemiBold)
                }
                Column(
                    Modifier.fillMaxSize().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    val estimatedPct = WidgetTileRules.estimateLeafPct(
                        startPct = l.startPct.toInt(),
                        targetPct = l.targetPct.toInt(),
                        totalMinutes = l.minutesLeft,
                        stopAtEpochSecs = l.stopAtEpochSecs,
                        nowEpochSecs = System.currentTimeMillis() / 1000L
                    )
                    val frac = (estimatedPct.toFloat() / l.targetPct.coerceAtLeast(1u).toFloat()).coerceIn(0f, 1f)
                    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round)
                            val pad = 8.dp.toPx()
                            val sz = Size(size.width - pad * 2, size.height - pad * 2)
                            drawArc(Win.Track, 0f, 360f, false, Offset(pad, pad), sz, style = stroke)
                            drawArc(Win.Good, -90f, 360f * frac, false, Offset(pad, pad), sz, style = stroke)
                        }
                        WinText("$estimatedPct%", size = 66, weight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WinText("${l.targetPct}% by ${InfoStore.formatStopTime(l.stopAtEpochSecs)}", size = 32, weight = FontWeight.Bold)
                        WinText("${l.minutesLeft} min left · ${l.bandLabel}", size = 20, color = Win.Muted)
                    }
                    Box(
                        Modifier.fillMaxWidth()
                            .height(72.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (alarmOn) Win.Good else Win.Button)
                            .winFocusRing(focusedKey == "info:alarm", radiusDp = 12)
                            .winInteractive(
                                key = "info:alarm",
                                onFocus = { onFocusKey("info:alarm") },
                                onClick = { InfoStore.toggleAlarm(context) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        WinText(
                            if (alarmOn) "Alarm on" else "Alarm off",
                            size = 24,
                            color = if (alarmOn) Win.ButtonMainText else Win.Text,
                            weight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
