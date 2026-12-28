package io.github.wolvie1975.tvdash.test

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface TvState {
    data object None : TvState
    data class Connected(val displayId: Int, val width: Int, val height: Int) : TvState
}

fun describe(display: Display) = with(display) {
    "display $displayId $name ${mode.physicalWidth}x${mode.physicalHeight} ${mode.refreshRate}Hz flags=$flags"
}

object DisplayWatcher : DisplayManager.DisplayListener {
    private lateinit var manager: DisplayManager
    private val known = mutableMapOf<Int, String>()
    private val current = MutableStateFlow<TvState>(TvState.None)
    val state = current.asStateFlow()

    fun start(context: Context) {
        if (::manager.isInitialized) return
        manager = context.applicationContext.getSystemService(DisplayManager::class.java)!!
        manager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        manager.displays.forEach { onDisplayAdded(it.displayId) }
    }

    // Called on the main thread before either activity can react to the new display.
    var beforeSwitch: ((Int, Int) -> Unit)? = null

    val outputId: Int
        get() = (current.value as? TvState.Connected)?.displayId ?: Display.DEFAULT_DISPLAY

    private fun refresh(id: Int, event: String) {
        val displays = manager.displays
        val info = displays.firstOrNull { it.displayId == id }?.let(::describe)
        val old = known.remove(id)
        if (info != null) known[id] = info
        if (old != info || event != "changed") EventLog.record("$event ${info ?: old ?: id}")
        val tv = displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        val target = tv?.displayId ?: Display.DEFAULT_DISPLAY
        if (outputId != target) beforeSwitch?.invoke(outputId, target)
        current.value = if (tv == null) TvState.None else {
            TvState.Connected(tv.displayId, tv.mode.physicalWidth, tv.mode.physicalHeight)
        }
    }

    override fun onDisplayAdded(id: Int) = refresh(id, "added")
    override fun onDisplayChanged(id: Int) = refresh(id, "changed")
    override fun onDisplayRemoved(id: Int) = refresh(id, "removed")
}

fun openTv(context: Context, displayId: Int) {
    val intent = Intent(context, TvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
    runCatching { context.startActivity(intent, options.toBundle()) }
        .onSuccess { EventLog.record("requested TV activity on $displayId") }
        .onFailure { EventLog.record("TV launch failed: $it") }
}
