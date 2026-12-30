package io.github.wolvie1975.tvdash.display

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import io.github.wolvie1975.tvdash.tv.TvActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

sealed interface TvState {
    data object None : TvState
    data class Connected(
        val displayId: Int,
        val width: Int,
        val height: Int,
        val refreshRate: Float
    ) : TvState
}

object DisplayWatcher : DisplayManager.DisplayListener {
    private const val TAG = "tvdash-display"
    private lateinit var manager: DisplayManager
    private val current = MutableStateFlow<TvState>(TvState.None)
    val state = current.asStateFlow()

    /** Called synchronously on the main thread before either screen reacts to a display change. */
    var beforeSwitch: ((fromDisplayId: Int, toDisplayId: Int) -> Unit)? = null

    val outputId: Int
        get() = (current.value as? TvState.Connected)?.displayId ?: Display.DEFAULT_DISPLAY

    fun start(context: Context) {
        if (::manager.isInitialized) return
        manager = context.applicationContext.getSystemService(DisplayManager::class.java)!!
        manager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        refresh("init")
    }

    fun externalDisplay(): Display? {
        if (!::manager.isInitialized) return null
        return manager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    private fun refresh(event: String) {
        val tv = manager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        val from = outputId
        val to = tv?.displayId ?: Display.DEFAULT_DISPLAY
        if (from != to) {
            Log.i(TAG, "display switch ($event): $from -> $to")
            beforeSwitch?.invoke(from, to)
        }
        current.value = if (tv == null) {
            TvState.None
        } else {
            TvState.Connected(
                displayId = tv.displayId,
                width = tv.mode.physicalWidth,
                height = tv.mode.physicalHeight,
                refreshRate = tv.mode.refreshRate
            )
        }
    }

    override fun onDisplayAdded(displayId: Int) = refresh("added $displayId")
    override fun onDisplayChanged(displayId: Int) = refresh("changed $displayId")
    override fun onDisplayRemoved(displayId: Int) = refresh("removed $displayId")
}

fun configureTvWindow(window: Window, tv: Display) {
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
    val modes = tv.supportedModes
    fun findMode(w: Int, h: Int) = modes.firstOrNull {
        it.physicalWidth == w && it.physicalHeight == h && abs(it.refreshRate - 60f) < 1f
    }
    val choice = findMode(3840, 2160) ?: findMode(1920, 1080)
    if (choice != null && tv.mode.modeId != choice.modeId) {
        window.attributes = window.attributes.apply { preferredDisplayModeId = choice.modeId }
        Log.i("tvdash-display", "requested mode ${choice.physicalWidth}x${choice.physicalHeight}@${choice.refreshRate}Hz")
    } else {
        Log.i("tvdash-display", "keeping mode ${tv.mode.physicalWidth}x${tv.mode.physicalHeight}@${tv.mode.refreshRate}Hz")
    }
}

fun openTvActivity(context: Context, displayId: Int) {
    val intent = Intent(context, TvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
    runCatching { context.startActivity(intent, options.toBundle()) }
        .onFailure { Log.w("tvdash-display", "TV activity launch failed: $it") }
}
