package io.github.wolvie1975.tvdash.phone.metro

import android.content.res.Configuration
import android.view.Display
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.playback.PlaybackService
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val playerClockFmt = DateTimeFormatter.ofPattern("h:mm", Locale.US)

@UnstableApi
@Composable
internal fun MetroPlayerScreen(
    session: PlexSession?,
    titles: List<ContinueItem>,
    busy: Boolean,
    error: String?,
    isInPip: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onPlayAnother: (ContinueItem) -> Unit,
    onEnterPip: (aspectW: Int, aspectH: Int) -> Unit,
    onExit: () -> Unit,
    onLandscapeChanged: (Boolean) -> Unit
) {
    val active by PlaybackService.activeItem.collectAsStateWithLifecycle()
    val item = active ?: return
    val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
    val videoSize by PlaybackService.videoSize.collectAsStateWithLifecycle()
    val position by PlaybackService.positionMs.collectAsStateWithLifecycle()
    val duration by PlaybackService.durationMs.collectAsStateWithLifecycle()
    val playbackError by PlaybackService.playbackError.collectAsStateWithLifecycle()
    val streamMode by PlaybackService.streamMode.collectAsStateWithLifecycle()
    val reportFailed by PlaybackService.progressReportFailed.collectAsStateWithLifecycle()

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var clock by remember { mutableStateOf(LocalTime.now().format(playerClockFmt)) }

    BackHandler(onBack = onBack)

    LaunchedEffect(isLandscape, isInPip) {
        onLandscapeChanged(isLandscape && !isInPip)
        if (isLandscape) {
            controlsVisible = true
            interactionTick++
        } else {
            controlsVisible = true
        }
    }

    // Sideways controls hide after 4 seconds while playing.
    LaunchedEffect(isLandscape, playing, controlsVisible, interactionTick, isInPip) {
        if (isLandscape && !isInPip && playing && controlsVisible) {
            delay(4_000)
            controlsVisible = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            clock = LocalTime.now().format(playerClockFmt)
            delay(15_000)
        }
    }

    val aspectW = if (videoSize.width > 0) (videoSize.width * videoSize.pixelWidthHeightRatio).toInt().coerceAtLeast(1) else 16
    val aspectH = if (videoSize.height > 0) videoSize.height else 9
    val aspect = aspectW.toFloat() / aspectH.toFloat()
    val failure = error ?: playbackError

    // Keep one persistent SurfaceView inside movableContentOf so rotating upright <-> sideways
    // moves the exact same SurfaceView without detaching or restarting ExoPlayer.
    val videoSurface = remember {
        movableContentOf<Modifier> { mod ->
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).also { view -> PlaybackService.attach(view, Display.DEFAULT_DISPLAY) }
                },
                modifier = mod,
                onRelease = { PlaybackService.detach(it) }
            )
        }
    }

    val otherTitles = remember(titles, item.id) { titles.filter { it.id != item.id } }

    Box(Modifier.fillMaxSize().background(Metro.Bg)) {
        if (isInPip) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                if (failure == null && !busy) {
                    videoSurface(Modifier.fillMaxSize())
                }
            }
        } else if (isLandscape) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black)
                    .clickable(interactionSource = null, indication = null) {
                        controlsVisible = !controlsVisible
                        interactionTick++
                    },
                contentAlignment = Alignment.Center
            ) {
                if (failure != null || busy) {
                    PlayerStatusOverlay(failure, busy, onRetry)
                } else {
                    videoSurface(Modifier.fillMaxHeight().aspectRatio(aspect, matchHeightConstraintsFirst = true))
                }

                if (controlsVisible) {
                    // Top bar: back, title, clock, Exit power icon right of clock.
                    Row(
                        Modifier.align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(Color(0xB3000000))
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.background(Color(0x99222222))
                                .clickable(role = Role.Button, onClick = onBack)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) { MetroText("‹ back", size = 13, color = Metro.Accent, weight = FontWeight.SemiBold) }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            MetroText(item.title, size = 18, weight = FontWeight.Light, maxLines = 1)
                            streamMode?.let { MetroText(it, size = 11, color = Metro.Soft, maxLines = 1) }
                        }
                        MetroText(clock, size = 18, weight = FontWeight.Light)
                        Spacer(Modifier.width(4.dp))
                        ExitButton(onExit)
                    }

                    // Bottom bar: seek bar + Metro tiles along bottom.
                    Column(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color(0xB3000000))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SeekBarRow(position, duration) { target ->
                            PlaybackService.seekTo(target)
                            interactionTick++
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Metro.Gap)
                        ) {
                            PlayerControlTile("−10 s", Modifier.weight(1f)) {
                                PlaybackService.seekBy(-10_000)
                                interactionTick++
                            }
                            PlayerControlTile(
                                if (playing) "pause" else "play",
                                Modifier.weight(1.4f),
                                background = Metro.Accent
                            ) {
                                PlaybackService.togglePlayPause()
                                interactionTick++
                            }
                            PlayerControlTile("+30 s", Modifier.weight(1f)) {
                                PlaybackService.seekBy(30_000)
                                interactionTick++
                            }
                            PlayerControlTile("mini", Modifier.weight(1f)) {
                                onEnterPip(aspectW, aspectH)
                            }
                        }
                        if (reportFailed) {
                            MetroText("Could not save progress to Plex.", size = 12, color = Metro.Advisory)
                        }
                    }
                }
            }
        } else {
            // Upright: video on top (below status bar), tiles below, next/continue titles under them.
            Column(Modifier.fillMaxSize().background(Metro.Bg).statusBarsPadding().navigationBarsPadding()) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(aspect.coerceIn(1.2f, 2.4f)).background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (failure != null || busy) {
                        PlayerStatusOverlay(failure, busy, onRetry)
                    } else {
                        videoSurface(Modifier.fillMaxSize())
                    }
                    // Top-left back + top-right Exit power icon on the video corner (spec 8.1).
                    Row(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.padding(8.dp)
                                .background(Color(0x99000000))
                                .clickable(role = Role.Button, onClick = onBack)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) { MetroText("‹ back", size = 13, color = Metro.Accent, weight = FontWeight.SemiBold) }
                        Box(Modifier.background(Color(0x66000000))) {
                            ExitButton(onExit)
                        }
                    }
                }

                Column(
                    Modifier.fillMaxWidth().padding(horizontal = Metro.Margin, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(Metro.Gap)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        MetroText(item.title, size = 24, weight = FontWeight.Light, maxLines = 2)
                        val meta = listOfNotNull(item.subtitle, item.episodeLabel, streamMode).joinToString(" · ")
                        if (meta.isNotBlank()) MetroText(meta, size = 13, color = Metro.Soft, maxLines = 1)
                    }

                    SeekBarRow(position, duration) { target -> PlaybackService.seekTo(target) }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Metro.Gap)
                    ) {
                        PlayerControlTile("−10 s", Modifier.weight(1f)) { PlaybackService.seekBy(-10_000) }
                        PlayerControlTile(
                            if (playing) "pause" else "play",
                            Modifier.weight(1.4f),
                            background = Metro.Accent
                        ) { PlaybackService.togglePlayPause() }
                        PlayerControlTile("+30 s", Modifier.weight(1f)) { PlaybackService.seekBy(30_000) }
                        PlayerControlTile("mini", Modifier.weight(1f)) { onEnterPip(aspectW, aspectH) }
                    }

                    if (reportFailed) {
                        MetroText("Could not save progress to Plex.", size = 12, color = Metro.Advisory)
                    }
                }

                if (otherTitles.isNotEmpty()) {
                    MetroText(
                        "up next",
                        size = 18,
                        weight = FontWeight.Light,
                        modifier = Modifier.padding(horizontal = Metro.Margin, vertical = 6.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = Metro.Margin),
                        verticalArrangement = Arrangement.spacedBy(Metro.Gap)
                    ) {
                        items(otherTitles) { next ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .height(74.dp)
                                    .background(Metro.Tile)
                                    .clickable(role = Role.Button) { onPlayAnother(next) }
                            ) {
                                PosterImage(session, next.poster, maxHeightPx = 160, modifier = Modifier.width(50.dp).fillMaxHeight())
                                Column(
                                    Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    MetroText(next.title, size = 15, maxLines = 1)
                                    val sub = listOfNotNull(next.subtitle, next.episodeLabel).joinToString(" · ")
                                    MetroText(sub.ifBlank { formatTimeMs(next.resumeMs.toLong()) }, size = 12, color = Metro.Soft, maxLines = 1)
                                }
                            }
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerStatusOverlay(failure: String?, busy: Boolean, onRetry: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(24.dp)
    ) {
        MetroText(failure ?: "opening title…", color = Metro.Soft)
        if (!busy && failure != null) {
            Box(
                Modifier.background(Metro.Accent)
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) { MetroText("retry playback", size = 15) }
        }
    }
}

@Composable
private fun PlayerControlTile(
    label: String,
    modifier: Modifier = Modifier,
    background: Color = Metro.Tile,
    onClick: () -> Unit
) {
    Box(
        modifier.height(52.dp).background(background).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        MetroText(label, size = 15, weight = if (background == Metro.Accent) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun SeekBarRow(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var barWidth by remember { mutableIntStateOf(1) }
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.fillMaxWidth()
                .height(24.dp)
                .onSizeChanged { barWidth = it.width.coerceAtLeast(1) }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0) {
                            val pct = (offset.x / barWidth.toFloat()).coerceIn(0f, 1f)
                            onSeek((durationMs * pct).toLong())
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFF444444)))
            Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(Metro.Accent))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MetroText(formatTimeMs(positionMs), size = 12, color = Metro.Soft)
            MetroText(if (durationMs > 0) formatTimeMs(durationMs) else "--:--", size = 12, color = Metro.Soft)
        }
    }
}
