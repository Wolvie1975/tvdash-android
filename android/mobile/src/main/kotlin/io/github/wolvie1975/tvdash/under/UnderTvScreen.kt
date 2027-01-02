package io.github.wolvie1975.tvdash.under

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.notices.NoticeBannerEvent
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import io.github.wolvie1975.tvdash.playback.PlaybackService
import io.github.wolvie1975.tvdash.widget.WidgetTileRules
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

private val bg = Color(0xFF0B1020)
private val windowBg = Color(0xFF222735)
private val ink = Color(0xFFF1F3F7)
private val sub = Color(0xFFD3D9E4)
private val muted = Color(0xFFA0A6B5)
private val blue = Color(0xFF5B9DFF)
private val yellow = Color(0xFFFBBF24)
private val teal = Color(0xFF2DD4BF)
private val green = Color(0xFF7EE0B0)
private val inter = FontFamily(Font(R.font.inter_regular))
private val clockFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val endFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val dateFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

private val burnInOffsets = listOf(
    0 to 0, 3 to 2, 6 to 0, 4 to -3, -2 to -4, -6 to -1, -3 to 3, 0 to 5
)

/**
 * Section 7: Phone under the TV — small windows laid out at 844 x 390 dp.
 * Large numbers stay large; text shortens if needed.
 */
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
    val duration by PlaybackService.durationMs.collectAsStateWithLifecycle()
    val server by PlaybackService.serverName.collectAsStateWithLifecycle()
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val leaf by InfoStore.leaf.collectAsStateWithLifecycle()
    val notices by NoticeWatcher.counts.collectAsStateWithLifecycle()
    val banner by NoticeWatcher.bannerEvent.collectAsStateWithLifecycle()
    var takeoverEvent by remember { mutableStateOf<NoticeBannerEvent?>(null) }

    LaunchedEffect(banner?.id) {
        if (banner != null) {
            takeoverEvent = banner
            delay(10_000)
            if (takeoverEvent?.id == banner?.id) takeoverEvent = null
        }
    }

    var clock by remember { mutableStateOf(LocalTime.now().format(clockFmt)) }
    var dateLabel by remember { mutableStateOf(LocalDate.now().format(dateFmt)) }
    var showOverlay by remember { mutableStateOf(false) }
    var shiftIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            clock = LocalTime.now().format(clockFmt)
            dateLabel = LocalDate.now().format(dateFmt)
            delay(15_000)
        }
    }

    // Subtle burn-in protection: shift by up to 6 dp every 3 minutes.
    LaunchedEffect(Unit) {
        while (true) {
            delay(180_000)
            shiftIdx = (shiftIdx + 1) % burnInOffsets.size
        }
    }

    // Tap shows controls for 5 seconds while playing (spec 7).
    LaunchedEffect(showOverlay) {
        if (showOverlay) {
            delay(5_000)
            showOverlay = false
        }
    }

    val (dx, dy) = burnInOffsets[shiftIdx]
    val item = active
    val isPlayingVideo = item != null

    Box(
        Modifier.fillMaxSize()
            .background(bg)
            .systemBarsPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showOverlay = true }
            .padding(14.dp)
            .offset(x = dx.dp, y = dy.dp)
    ) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Compute live Leaf charging state once so both left cards can display it.
            val l = leaf
            val isCharging = l != null && l.charging
            val leafEstimatedPct = if (isCharging && l != null) {
                WidgetTileRules.estimateLeafPct(
                    startPct = l.startPct.toInt(),
                    targetPct = l.targetPct.toInt(),
                    totalMinutes = l.minutesLeft,
                    stopAtEpochSecs = l.stopAtEpochSecs,
                    nowEpochSecs = System.currentTimeMillis() / 1000L
                )
            } else null

            // Large window (~62% width: 500 of 802)
            val unreadTotal = notices.unreadTexts + notices.missedCalls
            val takeover = takeoverEvent
            if (takeover != null) {
                SmallWindow(
                    title = if (takeover.isCall) "Phone" else "Messages",
                    accent = blue,
                    modifier = Modifier.weight(500f).fillMaxHeight()
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        UnderText(
                            if (takeover.isCall) "${takeover.count} missed call${if (takeover.count == 1) "" else "s"}"
                            else "${takeover.count} unread message${if (takeover.count == 1) "" else "s"}",
                            size = 24,
                            color = blue,
                            weight = FontWeight.SemiBold
                        )
                        UnderText(takeover.senderName, size = 76, weight = FontWeight.Light, lineHeight = 82, maxLines = 2)
                        UnderText(if (takeover.isCall) "missed call" else "sent a text", size = 22, color = sub)
                    }
                }
            } else if (isPlayingVideo && item != null) {
                val leftMs = (duration - position).coerceAtLeast(0L)
                val minsLeft = if (duration > 0) ceil(leftMs / 60_000.0).toInt().coerceAtLeast(1) else 0
                val endLabel = if (!playing) {
                    "paused"
                } else if (duration > 0) {
                    "ends ${LocalTime.now().plusSeconds(leftMs / 1000).format(endFmt)}"
                } else {
                    "playing"
                }
                val progress = if (duration > 0) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

                SmallWindow(
                    title = "Now playing",
                    accent = yellow,
                    trailing = if (isCharging && l != null && leafEstimatedPct != null) {
                        {
                            Row(
                                Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(green.copy(alpha = 0.22f))
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(green))
                                UnderText(
                                    "Leaf $leafEstimatedPct% · ${l.targetPct}% by ${InfoStore.formatStopTime(l.stopAtEpochSecs)}",
                                    size = 13,
                                    color = green,
                                    weight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else null,
                    modifier = Modifier.weight(500f).fillMaxHeight().alpha(if (playing) 1f else 0.72f)
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                UnderText(
                                    if (minsLeft > 0) minsLeft.toString() else "–",
                                    size = 138,
                                    weight = FontWeight.Light,
                                    lineHeight = 134
                                )
                                UnderText("min\nleft", size = 20, color = sub, maxLines = 2, modifier = Modifier.padding(bottom = 18.dp))
                            }
                            UnderText(
                                endLabel,
                                size = 22,
                                color = if (playing) sub else yellow,
                                weight = FontWeight.Medium,
                                modifier = Modifier.padding(bottom = 20.dp)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            UnderText(item.title, size = 26, weight = FontWeight.SemiBold, maxLines = 1)
                            val subLine = listOfNotNull(item.subtitle, item.episodeLabel).joinToString(" · ")
                            if (subLine.isNotBlank()) UnderText(subLine, size = 16, color = muted, maxLines = 1)
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(yellow))
                            }
                        }
                    }
                }
            } else {
                SmallWindow(
                    title = if (unreadTotal > 0) "$dateLabel · $unreadTotal unread" else dateLabel,
                    accent = blue,
                    modifier = Modifier.weight(500f).fillMaxHeight()
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        UnderText(clock, size = 112, weight = FontWeight.Light, lineHeight = 112)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isCharging && l != null && leafEstimatedPct != null) {
                                val frac = (leafEstimatedPct.toFloat() / l.targetPct.coerceAtLeast(1u).toFloat()).coerceIn(0f, 1f)
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(green.copy(alpha = 0.16f))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    UnderText(
                                        "Leaf $leafEstimatedPct%",
                                        size = 20,
                                        color = green,
                                        weight = FontWeight.SemiBold
                                    )
                                    Box(
                                        Modifier.weight(1f)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color(0x33FFFFFF))
                                    ) {
                                        Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(green))
                                    }
                                    UnderText(
                                        "${l.targetPct}% by ${InfoStore.formatStopTime(l.stopAtEpochSecs)}",
                                        size = 15,
                                        color = ink
                                    )
                                }
                            }
                            val status = when {
                                error != null -> error
                                busy -> "Connecting to Plex…"
                                server != null -> "$server · TV ${tvState.width}×${tvState.height}"
                                else -> "Not connected to Plex"
                            }
                            UnderText(status, size = 18, color = if (error != null) Color(0xFFFF9A9D) else sub, maxLines = 1)
                        }
                    }
                }
            }

            // Right column (~38% width: 302 of 802)
            Column(
                Modifier.weight(302f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (isPlayingVideo) {
                    SmallWindow(
                        title = if (unreadTotal > 0) "Now · $unreadTotal unread" else "Now",
                        accent = blue,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        Column(
                            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            UnderText(clock, size = 44, weight = FontWeight.Light, lineHeight = 46)
                            UnderText("TV ${tvState.width}×${tvState.height} · ${tvState.refreshRate.toInt()} Hz", size = 14, color = muted)
                        }
                    }
                } else {
                    SmallWindow(
                        title = "Weather",
                        accent = teal,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        Column(
                            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                UnderText(
                                    weather?.let { "${it.temperature.roundToInt()}°" } ?: "--°",
                                    size = 56,
                                    weight = FontWeight.Light,
                                    lineHeight = 58
                                )
                                WeatherIcons.drawableOrNull(weather?.glyph)?.let { iconRes ->
                                    Image(
                                        painter = painterResource(iconRes),
                                        contentDescription = weather?.condition,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            UnderText(
                                weather?.condition?.lowercase(Locale.US) ?: "weather loading",
                                size = 15,
                                color = sub
                            )
                        }
                    }
                }

                // Lower-right tile is a full-size "Show on TV" button for easy readability & tapping.
                Box(
                    Modifier.weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(blue)
                        .clickable(role = Role.Button, onClick = onShowOnTv)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        UnderText(
                            "Show on TV",
                            size = 34,
                            color = Color(0xFF0E1422),
                            weight = FontWeight.Bold,
                            lineHeight = 36
                        )
                        UnderText(
                            "Bring tvdash to front",
                            size = 15,
                            color = Color(0xCC0E1422),
                            weight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Ephemeral touch overlay (companion remote while playing, Show on TV, Retry when disconnected).
        if ((showOverlay && isPlayingVideo) || server == null) {
            Row(
                Modifier.align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE60B1020))
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isPlayingVideo) {
                    OverlayBtn("-10s", Color(0x33FFFFFF), ink) {
                        PlaybackService.seekBy(-10_000)
                        showOverlay = true
                    }
                    OverlayBtn(if (playing) "Pause" else "Play", yellow, Color(0xFF1C1505)) {
                        PlaybackService.togglePlayPause()
                        showOverlay = true
                    }
                    OverlayBtn("+30s", Color(0x33FFFFFF), ink) {
                        PlaybackService.seekBy(30_000)
                        showOverlay = true
                    }
                    OverlayBtn("Stop", Color(0x33FFFFFF), ink) {
                        PlaybackService.stopPlayback()
                        showOverlay = false
                    }
                }
                if (server == null) {
                    OverlayBtn("Retry Plex", blue, Color(0xFF11151F)) { onRetry() }
                }
            }
        }
    }
}

@Composable
private fun SmallWindow(
    title: String,
    accent: Color,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(windowBg)) {
        Row(
            Modifier.fillMaxWidth()
                .height(38.dp)
                .background(accent.copy(alpha = 0.22f))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(12.dp).background(accent))
                UnderText(title, size = 18, weight = FontWeight.SemiBold, maxLines = 1)
            }
            trailing?.invoke()
        }
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
    }
}

@Composable
private fun OverlayBtn(label: String, bgColor: Color, fgColor: Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        UnderText(label, size = 15, color = fgColor, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun UnderText(
    text: String,
    size: Int,
    color: Color = ink,
    weight: FontWeight = FontWeight.Normal,
    lineHeight: Int = (size * 1.15f).toInt(),
    maxLines: Int = 1,
    modifier: Modifier = Modifier
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            lineHeight = lineHeight.sp,
            fontFamily = inter,
            fontWeight = weight
        )
    )
}
