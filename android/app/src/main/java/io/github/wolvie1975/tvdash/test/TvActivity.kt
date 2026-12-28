package io.github.wolvie1975.tvdash.test

import android.app.Presentation
import android.content.res.Configuration
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import android.os.Bundle
import android.os.OutcomeReceiver
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs

class TvActivity : ComponentActivity() {
    private val controls = TvControls()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        controls.key(event, display?.displayId) || super.dispatchKeyEvent(event)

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
        val tv = requireNotNull(display)
        active = this
        configureTv(window, tv)
        setContent {
            val state by DisplayWatcher.state.collectAsStateWithLifecycle()
            LaunchedEffect(state) {
                if ((state as? TvState.Connected)?.displayId != display?.displayId) finish()
            }
            BackHandler { controls.hide() }
            TvScreen(tv.displayId, controls)
        }
    }

    companion object {
        var active: TvActivity? = null
            private set
    }

    override fun onDestroy() {
        if (active === this) active = null
        super.onDestroy()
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


private fun configureTv(window: android.view.Window, tv: Display) {
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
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
        if (window.decorView.isAttachedToWindow) {
            EventLog.record("in use ${tv.mode} window ${window.decorView.width}x${window.decorView.height}")
        }
    }, 3000)
}

class TvPresentation(private val phone: PhoneActivity, tv: Display) :
    Presentation(phone, tv, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
    private val controls = TvControls()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        controls.key(event, display?.displayId) || super.dispatchKeyEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = ComposeView(context)
        screen.setViewTreeLifecycleOwner(phone)
        screen.setViewTreeSavedStateRegistryOwner(phone)
        screen.setContent { TvScreen(display.displayId, controls) }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
        ) { controls.hide() }
        setContentView(screen)
        setCancelable(false)
        configureTv(requireNotNull(window), display)
    }
}
