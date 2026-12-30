package io.github.wolvie1975.tvdash.under

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.playback.PlaybackService
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val bg = Color(0xFF0B1020)
private val card = Color(0xFF171E30)
private val accent = Color(0xFF5B9DFF)
private val ink = Color(0xFFF1F3F7)
private val muted = Color(0xFFA0A6B5)
private val inter = FontFamily(Font(R.font.inter_regular))
private val clockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ROOT)

@UnstableApi
@Composable
internal fun UnderTvScreen(
    tvState: TvState.Connected,
    busy: Boolean = false,
    error: String? = null,
    onRetry: () -> Unit = {},
    onShowOnTv: () -> Unit
) {
    val active by PlaybackService.activeItem.collectAsStateWithLifecycle()
    val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
    val position by PlaybackService.positionMs.collectAsStateWithLifecycle()
    val server by PlaybackService.serverName.collectAsStateWithLifecycle()
    var clock by remember { mutableStateOf(LocalTime.now().format(clockFormat)) }

    LaunchedEffect(Unit) {
        while (true) {
            clock = LocalTime.now().format(clockFormat)
            delay(15_000)
        }
    }

    Column(
        Modifier.fillMaxSize().background(bg).safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(clock, style = TextStyle(color = ink, fontSize = 36.sp, fontFamily = inter, fontWeight = FontWeight.Bold))
            BasicText(
                "TV ${tvState.width}×${tvState.height} · ${tvState.refreshRate.toInt()} Hz",
                style = TextStyle(color = muted, fontSize = 14.sp, fontFamily = inter)
            )
        }

        Column(
            Modifier.fillMaxWidth().background(card).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val item = active
            if (item == null) {
                BasicText("Under the TV · Idle", style = TextStyle(color = muted, fontSize = 14.sp, fontFamily = inter))
                BasicText(
                    server ?: if (busy) "Connecting to Plex…" else "Not connected to Plex",
                    style = TextStyle(color = ink, fontSize = 22.sp, fontFamily = inter, fontWeight = FontWeight.SemiBold)
                )
                error?.let {
                    BasicText(it, style = TextStyle(color = Color(0xFFFF9A9D), fontSize = 13.sp, fontFamily = inter))
                }
            } else {
                BasicText(
                    if (playing) "Under the TV · Playing" else "Under the TV · Paused",
                    style = TextStyle(color = accent, fontSize = 14.sp, fontFamily = inter, fontWeight = FontWeight.Medium)
                )
                BasicText(
                    item.title,
                    style = TextStyle(color = ink, fontSize = 22.sp, fontFamily = inter, fontWeight = FontWeight.SemiBold)
                )
                BasicText(
                    formatUnderTime(position),
                    style = TextStyle(color = muted, fontSize = 16.sp, fontFamily = inter)
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier.background(accent)
                        .clickable(role = Role.Button, onClick = PlaybackService::togglePlayPause)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    BasicText(
                        if (playing) "Pause" else "Play",
                        style = TextStyle(color = Color(0xFF11151F), fontSize = 15.sp, fontFamily = inter, fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.background(card)
                    .clickable(role = Role.Button, onClick = onShowOnTv)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                BasicText("Show on TV", style = TextStyle(color = ink, fontSize = 15.sp, fontFamily = inter))
            }
            if (server == null) {
                Box(
                    Modifier.background(accent)
                        .clickable(role = Role.Button, onClick = onRetry)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    BasicText("Retry Plex", style = TextStyle(color = Color(0xFF11151F), fontSize = 15.sp, fontFamily = inter, fontWeight = FontWeight.SemiBold))
                }
            }
        }
    }
}

private fun formatUnderTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
