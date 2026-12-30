package io.github.wolvie1975.tvdash.tv.windows

import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.phone.metro.formatTimeMs
import io.github.wolvie1975.tvdash.playback.PlaybackService
import kotlinx.coroutines.delay

@UnstableApi
@Composable
internal fun WindowsTvPlayer(
    displayId: Int,
    clock: String,
    dockVisible: Boolean,
    interactionTick: Int,
    onInteract: () -> Unit,
    onClose: () -> Unit
) {
    val active by PlaybackService.activeItem.collectAsStateWithLifecycle()
    val item = active ?: return
    val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
    val position by PlaybackService.positionMs.collectAsStateWithLifecycle()
    val duration by PlaybackService.durationMs.collectAsStateWithLifecycle()
    val videoSize by PlaybackService.videoSize.collectAsStateWithLifecycle()
    val error by PlaybackService.playbackError.collectAsStateWithLifecycle()
    var focusedBtn by remember { mutableStateOf("pause") }

    LaunchedEffect(dockVisible, playing, interactionTick) {
        if (dockVisible && playing) {
            delay(4_000)
            // Caller hides dock via callback? Keep simple: hide only when playing.
        }
    }

    val aspect = if (videoSize.width > 0 && videoSize.height > 0) {
        videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
    } else 16f / 9f

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Press) {
                            onInteract()
                        }
                    }
                }
            }
    ) {
        // Full-resolution SurfaceView (spec 4).
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).also { view -> PlaybackService.attach(view, displayId) }
            },
            modifier = Modifier.fillMaxSize().aspectRatio(aspect, matchHeightConstraintsFirst = false),
            onRelease = { PlaybackService.detach(it) }
        )

        if (dockVisible || !playing || error != null) {
            // Scaled 1920x1080 overlay for title, clock ring, and bottom 1240-wide dock.
            TvScaledSurface(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
                Box(Modifier.fillMaxSize()) {
                    // Top left title (80, 40, 52/700)
                    WinText(
                        item.title,
                        size = 52,
                        weight = FontWeight.Bold,
                        letterSpacingSp = -1.5f,
                        modifier = Modifier.align(Alignment.TopStart).offset(x = 80.dp, y = 40.dp)
                    )

                    // Top right clock ring (92px, 44 from right, 36 from top)
                    ClockRing(
                        clock = clock,
                        diameterDp = 92,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = (-44).dp, y = 36.dp)
                    )

                    error?.let {
                        WinText(
                            it,
                            size = 24,
                            color = Color(0xFFFF9A9D),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    // Bottom dock: 1240 wide, 40 from bottom, padding 26/40, nav glass, radius 18
                    var barWidth by remember { mutableIntStateOf(1) }
                    val fraction = if (duration > 0) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

                    Column(
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 40.dp)
                            .width(1240.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Win.Nav)
                            .padding(horizontal = 40.dp, vertical = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Timeline (10 px high in #5B9DFF)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            WinText(formatTimeMs(position), size = 18, color = Win.Sub)
                            Box(
                                Modifier.weight(1f)
                                    .height(28.dp)
                                    .onSizeChanged { barWidth = it.width.coerceAtLeast(1) }
                                    .pointerInput(duration) {
                                        detectTapGestures { offset ->
                                            if (duration > 0) {
                                                val pct = (offset.x / barWidth.toFloat()).coerceIn(0f, 1f)
                                                PlaybackService.seekTo((duration * pct).toLong())
                                                onInteract()
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x33FFFFFF)))
                                Box(Modifier.fillMaxWidth(fraction).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Win.Focus))
                            }
                            WinText(if (duration > 0) formatTimeMs(duration) else "--:--", size = 18, color = Win.Muted)
                        }

                        // Buttons
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DockButton("↺", "Back 10", focused = focusedBtn == "back", primary = false,
                                onFocus = { focusedBtn = "back" }) {
                                PlaybackService.seekBy(-10_000)
                                onInteract()
                            }
                            Spacer(Modifier.width(28.dp))
                            DockButton(if (playing) "❚❚" else "▶", if (playing) "Pause" else "Play",
                                focused = focusedBtn == "pause", primary = true,
                                onFocus = { focusedBtn = "pause" }) {
                                PlaybackService.togglePlayPause()
                                onInteract()
                            }
                            Spacer(Modifier.width(28.dp))
                            DockButton("↻", "Forward 30", focused = focusedBtn == "fwd", primary = false,
                                onFocus = { focusedBtn = "fwd" }) {
                                PlaybackService.seekBy(30_000)
                                onInteract()
                            }
                            Spacer(Modifier.width(28.dp))
                            DockButton("✕", "Close", focused = focusedBtn == "close", primary = false,
                                onFocus = { focusedBtn = "close" }, onClick = onClose)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockButton(
    glyph: String,
    label: String,
    focused: Boolean,
    primary: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    val size = if (primary || focused) 88.dp else 70.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(if (primary) Win.ButtonMain else Win.Button)
                .winFocusRing(focused, radiusDp = 12)
                .pointerInput(label) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) {
                                onFocus()
                            }
                        }
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            WinText(
                glyph,
                size = if (primary) 30 else 26,
                color = if (primary) Win.ButtonMainText else Win.Text,
                weight = FontWeight.SemiBold
            )
        }
        WinText(label, size = 18, color = Win.Sub)
    }
}
