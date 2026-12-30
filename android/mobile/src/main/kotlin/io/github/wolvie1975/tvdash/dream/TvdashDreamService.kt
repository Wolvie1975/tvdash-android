package io.github.wolvie1975.tvdash.dream

import android.service.dreams.DreamService
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import io.github.wolvie1975.tvdash.phone.metro.MetroText
import io.github.wolvie1975.tvdash.widget.TvdashWidgetStore
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Android DreamService screen saver: big drifting type (spec 8.10).
 * Never shows message sender names over the lock screen (count only).
 */
class TvdashDreamService : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        AppSettings.init(this)
        InfoStore.init(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val hour = LocalTime.now().hour
        isScreenBright = !(hour >= 22 || hour < 6)

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@TvdashDreamService)
            setViewTreeSavedStateRegistryOwner(this@TvdashDreamService)
            setContent { BigTypeDreamScreen() }
        }
        setContentView(view)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDetachedFromWindow() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}

@Composable
private fun BigTypeDreamScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings by AppSettings.state.collectAsState()
    val weather by InfoStore.weather.collectAsState()
    val leaf by InfoStore.leaf.collectAsState()
    val notices by NoticeWatcher.counts.collectAsState()

    var now by remember { mutableStateOf(LocalTime.now()) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var drift by remember { mutableFloatStateOf(0f) }
    var tickerIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            today = LocalDate.now()
            drift += 0.017f // ~60 s sweep each way
            delay(160)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            InfoStore.refresh()
            delay(30 * 60_000L)
        }
    }

    val tickerItems = remember(leaf, notices.unreadTexts, weather) {
        val list = mutableListOf<String>()
        if (leaf?.charging == true) list.add("Leaf ${leaf!!.startPct}% by ${InfoStore.formatStopTime(leaf!!.stopAtEpochSecs)}")
        if (notices.unreadTexts > 0) list.add("${notices.unreadTexts} unread")
        val snap = TvdashWidgetStore.load(context)
        if (snap.upNextTitle.isNotBlank()) list.add("Up next: ${snap.upNextTitle}")
        list
    }

    LaunchedEffect(tickerItems.size) {
        while (true) {
            delay(8_000)
            if (tickerItems.isNotEmpty()) tickerIndex = (tickerIndex + 1) % tickerItems.size
        }
    }

    val timeFmt = remember(settings.timeFormat24h) {
        DateTimeFormatter.ofPattern(if (settings.timeFormat24h) "HH:mm" else "h:mm", Locale.US)
    }
    val dayText = today.format(DateTimeFormatter.ofPattern("EEEE", Locale.US)).lowercase(Locale.US)
    val weatherText = weather?.let { "${it.temperature.roundToInt()}° ${it.condition.lowercase(Locale.US)}" } ?: ""
    val accent = AppSettings.accentColor(settings.accentHex)

    val shiftTop = (sin(drift.toDouble()) * 36.0).toFloat()
    val shiftMid = (-sin(drift.toDouble()) * 28.0).toFloat()
    val shiftBot = (sin(drift.toDouble() + 0.8) * 32.0).toFloat()

    Box(
        Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetroText(
                dayText,
                size = 56,
                color = accent,
                weight = FontWeight.Light,
                maxLines = 1,
                modifier = Modifier.offset(x = shiftTop.dp)
            )
            MetroText(
                now.format(timeFmt),
                size = 136,
                color = Color.White,
                weight = FontWeight.Light,
                maxLines = 1,
                modifier = Modifier.offset(x = shiftMid.dp)
            )
            if (weatherText.isNotBlank()) {
                MetroText(
                    weatherText,
                    size = 42,
                    color = Color(0xFF6B6B6B),
                    weight = FontWeight.Light,
                    maxLines = 1,
                    modifier = Modifier.offset(x = shiftBot.dp)
                )
            }
        }

        if (tickerItems.isNotEmpty()) {
            val line = tickerItems[tickerIndex % tickerItems.size]
            MetroText(
                line,
                size = 18,
                color = Color(0xFF9EA6B2),
                weight = FontWeight.Normal,
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 28.dp)
            )
        }
    }
}
