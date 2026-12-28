package io.github.wolvie1975.tvdash.test

import android.content.res.Configuration
import android.os.Bundle
import android.os.OutcomeReceiver
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs

class TvActivity : ComponentActivity() {
    private fun onPhone(): Boolean {
        if (display?.displayId != Display.DEFAULT_DISPLAY && display != null) return false
        EventLog.record("TV activity on phone or missing display, closing")
        finish()
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (onPhone()) return
        DisplayWatcher.start(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        val tv = requireNotNull(display)
        val modes = tv.supportedModes
        modes.forEach { EventLog.record("supported $it") }
        fun mode(w: Int, h: Int) = modes.firstOrNull {
            it.physicalWidth == w && it.physicalHeight == h && abs(it.refreshRate - 60f) < 1f
        }
        val choice = mode(3840, 2160) ?: mode(1920, 1080)
        if (choice != null) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = choice.modeId }
        }
        EventLog.record("requested ${choice ?: "current mode"}")
        window.decorView.postDelayed({
            if (!isDestroyed && !isFinishing) {
                EventLog.record("in use ${display?.mode} window ${window.decorView.width}x${window.decorView.height}")
            }
        }, 3000)
        setContent {
            val state by DisplayWatcher.state.collectAsStateWithLifecycle()
            LaunchedEffect(state) {
                if ((state as? TvState.Connected)?.displayId != display?.displayId) finish()
            }
            BackHandler { }
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Playback { player, tick ->
                    Video(tv.displayId, Modifier.aspectRatio(16f / 9))
                    Row(Modifier.align(Alignment.BottomCenter).padding(24.dp).background(Color.Black),
                        verticalAlignment = Alignment.CenterVertically) {
                        Action("−10 s") { player.seekTo((player.currentPosition - 10000).coerceAtLeast(0)) }
                        Action(if (player.playWhenReady) "Pause" else "Play") {
                            if (player.playWhenReady) player.pause() else player.play()
                        }
                        Action("+30 s") { player.seekTo(player.currentPosition + 30000) }
                        Label(position(player))
                    }
                }
            }
        }
    }

    private var fullscreenRequested = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || isFinishing || onPhone()) return
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.hide(WindowInsetsCompat.Type.systemBars())
        if (!isInMultiWindowMode || fullscreenRequested) return
        fullscreenRequested = true
        requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, object : OutcomeReceiver<Void, Throwable> {
            override fun onResult(result: Void?) {
                EventLog.record("fullscreen granted")
                bars.hide(WindowInsetsCompat.Type.systemBars())
            }

            override fun onError(error: Throwable) {
                EventLog.record("fullscreen declined: $error")
            }
        })
    }

    override fun onResume() {
        super.onResume()
        onPhone()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        onPhone()
    }
}
