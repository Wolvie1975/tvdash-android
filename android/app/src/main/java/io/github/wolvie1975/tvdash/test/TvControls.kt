package io.github.wolvie1975.tvdash.test

import android.view.KeyEvent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.delay

// Each TV window owns its own input state. Only the service owns the player.
internal class TvControls {
    var player: Player? = null
    var visible by mutableStateOf(true)
    var selected by mutableIntStateOf(1)
    var lastKey by mutableStateOf("—")
    var lastClick by mutableStateOf("—")
    var inputCount by mutableIntStateOf(0)
    val buttons = arrayOfNulls<Rect>(3)

    fun reveal() {
        visible = true
        inputCount++
    }

    fun hide() {
        visible = false
        selected = 1
    }

    fun activate(index: Int) {
        val target = player ?: return
        reveal()
        when (index) {
            0 -> target.seekTo((target.currentPosition - 10_000).coerceAtLeast(0))
            1 -> if (target.playWhenReady) target.pause() else target.play()
            2 -> target.seekTo(target.currentPosition + 30_000)
        }
    }

    fun key(event: KeyEvent, displayId: Int?): Boolean {
        val code = event.keyCode
        val handled = when (code) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
            else -> false
        }
        if (event.action != KeyEvent.ACTION_DOWN) return handled
        val wasVisible = visible
        reveal()
        if (!handled || event.repeatCount > 0) return handled
        lastKey = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
        EventLog.record("TV key $lastKey on display $displayId")
        when (code) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> hide()
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> activate(1)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val left = code == KeyEvent.KEYCODE_DPAD_LEFT
                if (wasVisible) selected = (selected + if (left) -1 else 1).coerceIn(0, 2)
                else activate(if (left) 0 else 2)
            }
            else -> activate(selected)
        }
        return true
    }
}

@Composable
internal fun TvScreen(displayId: Int, controls: TvControls) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val focused = LocalWindowInfo.current.isWindowFocused
    Box(
        Modifier.fillMaxSize().background(Color.Black).onSizeChanged { size = it }
            .pointerInput(controls) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Move && event.type != PointerEventType.Press) continue
                        val point = event.changes.first().position
                        controls.reveal()
                        val index = controls.buttons.indexOfFirst { it?.contains(point) == true }
                        if (index >= 0) controls.selected = index
                        if (event.type == PointerEventType.Press) {
                            controls.lastClick = "${point.x.toInt()}, ${point.y.toInt()}"
                            EventLog.record("TV press ${controls.lastClick} on display $displayId")
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Playback { player, _ ->
            DisposableEffect(player) {
                controls.player = player
                onDispose { controls.player = null }
            }
            var playing by remember(player) { mutableStateOf(player.isPlaying) }
            DisposableEffect(player) {
                val listener = object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        playing = isPlaying
                    }
                }
                player.addListener(listener)
                onDispose { player.removeListener(listener) }
            }
            LaunchedEffect(controls.inputCount, playing) {
                if (playing) {
                    delay(4000)
                    controls.hide()
                }
            }
            var inCorner by remember { mutableStateOf(false) }
            val density = LocalDensity.current
            val fullW = with(density) { size.width.toDp() }
            val fullH = with(density) { size.height.toDp() }
            val scale = if (size.width > 0 && size.height > 0) {
                minOf(size.width / 1920f, size.height / 1080f)
            } else 1f
            val targetW = if (inCorner) with(density) { (488f * scale).toDp() } else fullW
            val targetH = if (inCorner) with(density) { (274f * scale).toDp() } else fullH
            val targetX = if (inCorner) with(density) { (1400f * scale).toDp() } else 0.dp
            val targetY = if (inCorner) with(density) { (32f * scale).toDp() } else 0.dp
            val animSpec = tween<androidx.compose.ui.unit.Dp>(300, easing = CubicBezierEasing(0.3f, 0.7f, 0.2f, 1f))
            val animW by animateDpAsState(targetW, animSpec, label = "vw")
            val animH by animateDpAsState(targetH, animSpec, label = "vh")
            val animX by animateDpAsState(targetX, animSpec, label = "vx")
            val animY by animateDpAsState(targetY, animSpec, label = "vy")
            Box(Modifier.fillMaxSize()) {
                Video(
                    displayId,
                    if (size.width > 0 && size.height > 0) {
                        Modifier.offset(x = animX, y = animY).size(width = animW, height = animH)
                    } else {
                        Modifier.fillMaxSize()
                    }
                )
            }
            if (controls.visible) {
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(20.dp)
                        .background(Color(0xEA101014)).padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val labels = listOf("−10 s", if (player.playWhenReady) "Pause" else "Play", "+30 s")
                        labels.forEachIndexed { index, label ->
                            val active = controls.selected == index
                            Box(
                                Modifier.width(112.dp).height(52.dp)
                                    .onGloballyPositioned { controls.buttons[index] = it.boundsInRoot() }
                                    .background(if (active) Color(0xFF165692) else Color.DarkGray)
                                    .border(2.dp, if (active) Color.White else Color.Transparent)
                                    .clickable {
                                        controls.selected = index
                                        controls.activate(index)
                                    },
                                contentAlignment = Alignment.Center
                            ) { Label(label) }
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            Modifier.height(52.dp)
                                .background(if (inCorner) Color(0xFF28604A) else Color.DarkGray)
                                .clickable {
                                    inCorner = !inCorner
                                    EventLog.record("TV video corner=$inCorner on display $displayId")
                                }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) { Label(if (inCorner) "Full" else "Corner") }
                        Spacer(Modifier.width(16.dp))
                        Label(position(player))
                    }
                    Spacer(Modifier.height(6.dp))
                    Label("${size.width}×${size.height}   Focus $focused   Key ${controls.lastKey}   Click ${controls.lastClick}   Corner $inCorner", 14)
                }
            }
        }
    }
}
