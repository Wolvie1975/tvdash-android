package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.WeatherIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun InformationScreen(onBack: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val placeLabel by InfoStore.placeLabel.collectAsStateWithLifecycle()
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val alerts by InfoStore.alerts.collectAsStateWithLifecycle()
    val leaf by InfoStore.leaf.collectAsStateWithLifecycle()
    val alarmOn by InfoStore.alarmOn.collectAsStateWithLifecycle()
    val busy by InfoStore.busy.collectAsStateWithLifecycle()
    val error by InfoStore.error.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        if (weather == null && !busy) InfoStore.refresh()
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "information", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Metro.Margin),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            // Weather advisory
            alerts.firstOrNull()?.let { alert ->
                Column(Modifier.fillMaxWidth().background(Metro.Advisory).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MetroText(alert.event, size = 16, color = Color(0xFF1C1505), weight = FontWeight.SemiBold)
                    if (alert.headline.isNotBlank()) {
                        MetroText(alert.headline, size = 13, color = Color(0xFF1C1505), maxLines = 2)
                    }
                }
            }

            // Current weather tile
            val w = weather
            Column(Modifier.fillMaxWidth().background(Metro.AccentTile).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column {
                        MetroText(placeLabel, size = 13, color = Color(0xFFE0F4FC))
                        MetroText(
                            if (w != null) "${w.temperature.roundToInt()}°" else if (busy) "…" else "--°",
                            size = 56,
                            weight = FontWeight.Light
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier.background(Color(0x33000000))
                                .clickable(role = Role.Button) { scope.launch { InfoStore.refresh() } }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            MetroText(if (busy) "checking…" else "check now", size = 13, weight = FontWeight.SemiBold)
                        }
                        if (w != null) {
                            val icon = WeatherIcons.resolve(w.glyph)
                            Image(
                                painter = painterResource(icon.drawableRes),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(Color.White),
                                modifier = Modifier.size(72.dp)
                            )
                        }
                    }
                }
                if (w != null) {
                    val details = listOfNotNull(
                        w.condition,
                        w.feelsLike?.let { "feels ${it.roundToInt()}°" },
                        w.wind?.let { "${it.roundToInt()} mph" },
                        w.humidity?.let { "$it% humidity" }
                    ).joinToString(" · ")
                    MetroText(details, size = 14, color = Color(0xFFE0F4FC))
                } else {
                    MetroText(error ?: "Weather unavailable", size = 14, color = Color(0xFFE0F4FC))
                }
            }

            // Leaf card
            val l = leaf
            Column(Modifier.fillMaxWidth().background(Metro.TileMid).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    MetroText("leaf", size = 20, weight = FontWeight.Light)
                    Box(
                        Modifier.background(if (alarmOn) Color(0xFF7EE0B0) else Metro.TileLight)
                            .clickable(role = Role.Button) { InfoStore.toggleAlarm(context) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        MetroText(
                            if (alarmOn) "alarm on" else "alarm off",
                            size = 12,
                            color = if (alarmOn) Color(0xFF11151F) else Metro.Text,
                            weight = FontWeight.SemiBold
                        )
                    }
                }
                if (l != null && l.charging) {
                    MetroText("${l.startPct}% → ${l.targetPct}% by ${InfoStore.formatStopTime(l.stopAtEpochSecs)}", size = 16, color = Color(0xFF7EE0B0))
                    MetroText("${l.minutesLeft} min left · ${l.bandLabel}", size = 13, color = Metro.Soft)
                } else {
                    MetroText("not charging", size = 14, color = Metro.Soft)
                }
            }

            // Next hours
            if (w != null && w.hourly.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                MetroText("next hours", size = 18, weight = FontWeight.Light)
                w.hourly.take(8).forEach { h ->
                    val icon = WeatherIcons.resolve(h.glyph)
                    Row(
                        Modifier.fillMaxWidth().background(Metro.Tile).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MetroText(h.hourLabel, size = 15, modifier = Modifier.width(92.dp))
                        Box(Modifier.width(40.dp), contentAlignment = Alignment.CenterStart) {
                            Image(
                                painter = painterResource(icon.drawableRes),
                                contentDescription = icon.shortLabel,
                                colorFilter = ColorFilter.tint(Color.White),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        MetroText("${h.temp.roundToInt()}°", size = 15, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        MetroText("${h.precipPct}% rain", size = 14, color = Metro.Soft)
                    }
                }
            }

            // 5 days
            if (w != null && w.daily.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                MetroText("5 days", size = 18, weight = FontWeight.Light)
                w.daily.take(5).forEach { d ->
                    val icon = WeatherIcons.resolve(d.glyph)
                    Row(
                        Modifier.fillMaxWidth().background(Metro.TileMid).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MetroText(InfoStore.formatDayName(d.dateIso), size = 15, modifier = Modifier.width(92.dp))
                        Box(Modifier.width(40.dp), contentAlignment = Alignment.CenterStart) {
                            Image(
                                painter = painterResource(icon.drawableRes),
                                contentDescription = icon.shortLabel,
                                colorFilter = ColorFilter.tint(Color.White),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        MetroText("${d.high.roundToInt()}° / ${d.low.roundToInt()}°", size = 15, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        MetroText("${d.precipPct}%", size = 14, color = Metro.Accent)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}
