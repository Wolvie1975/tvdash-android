package io.github.wolvie1975.tvdash.test

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.hardware.display.DisplayManager
import android.media.session.MediaSessionManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.SurfaceView
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun Label(text: String, size: Int = 18) {
    BasicText(text, style = TextStyle(color = Color.White, fontSize = size.sp))
}

@Composable
fun Action(title: String, run: () -> Unit) {
    Box(Modifier.background(Color.DarkGray).clickable(onClick = run).padding(14.dp)) {
        Label(title)
    }
}

@Composable
fun Playback(content: @Composable (MediaController, Long) -> Unit) {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            if (!future.isCancelled) {
                runCatching { future.get() }
                    .onSuccess { controller = it }
                    .onFailure { EventLog.record("controller error $it") }
            }
        }, context.mainExecutor)
        onDispose { MediaController.releaseFuture(future) }
    }
    val player = controller
    if (player == null) {
        Label("Connecting to player…")
    } else {
        var tick by remember { mutableLongStateOf(0) }
        LaunchedEffect(player) {
            while (true) {
                delay(1000)
                tick++
            }
        }
        key(player) { content(player, tick) }
    }
}

@Composable
fun Video(displayId: Int, modifier: Modifier) {
    AndroidView(
        factory = { context -> SurfaceView(context).also { PlaybackService.attach(it, displayId) } },
        modifier = modifier,
        onRelease = { PlaybackService.detach(it) }
    )
}

fun position(player: MediaController): String {
    val seconds = player.currentPosition / 1000
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
fun TestMenu(
    presentation: Boolean,
    select: (Boolean) -> Unit,
    reopen: () -> Unit,
    openOtherApps: () -> Unit,
    openNotices: () -> Unit,
    close: () -> Unit
) {
    BackHandler(onBack = close)
    val context = LocalContext.current
    val lines by EventLog.lines.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Action("Close", close)
        Label("${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${BuildConfig.BUILD_TYPE}")
        val state by DisplayWatcher.state.collectAsStateWithLifecycle()
        val tv = state as? TvState.Connected
        Label("TV: ${tv ?: "disconnected"}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("TV method: " + if (presentation) "Presentation" else "Activity") {
                select(!presentation)
            }
            if (tv != null) Action("Reopen TV screen", reopen)
        }
        Action("Other apps", openOtherApps)
        Action("Texts and calls", openNotices)
        Action("Pause active media (2.4)") {
            val mgr = context.getSystemService(MediaSessionManager::class.java)
            val listener = ComponentName(context, NoticeWatcher::class.java)
            runCatching {
                val sessions = mgr?.getActiveSessions(listener).orEmpty()
                EventLog.record("Active media sessions: ${sessions.size}")
                sessions.forEach { s ->
                    s.transportControls.pause()
                    EventLog.record("Sent pause to ${s.packageName}")
                }
            }.onFailure { err ->
                EventLog.record("Pause active media failed: ${err.javaClass.simpleName}: ${err.message}")
            }
        }
        Label("player created: ${EventLog.creations}")
        Action("Copy event log") {
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText("tvtest", lines.joinToString("\n")))
        }
        Column {
            lines.asReversed().forEach { Label(it, 14) }
        }
    }
}

class PhoneActivity : ComponentActivity() {
    private var noticeOverlayJob: Job? = null
    private var noticeOverlayStatus by mutableStateOf<String?>(null)

    private fun scheduleNoticeOverlay(displayId: Int) {
        noticeOverlayJob?.cancel()
        noticeOverlayStatus = "TV label scheduled in 10 seconds."
        noticeOverlayJob = lifecycleScope.launch {
            noticeOverlayStatus = showNoticeTestLabel(applicationContext, displayId)
        }
    }

    private var presentation: TvPresentation? = null
    private var usePresentation by mutableStateOf(false)
    private var launchIssue by mutableStateOf<String?>(null)

    private val phoneFocused = MutableStateFlow(false)
    private var reopen by mutableIntStateOf(0)
    private var needsFocus by mutableStateOf(false)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        phoneFocused.value = hasFocus
    }

    private fun dismissPresentation() {
        presentation?.dismiss()
        presentation = null
    }

    private suspend fun showTv(id: Int?, reopen: Boolean) {
        launchIssue = null
        needsFocus = false
        dismissPresentation()
        if (reopen || usePresentation) TvActivity.active?.finish()
        if (id == null) return
        // Try Presentation as soon as HDMI appears. Desktop setup may move
        // focus away from the phone before the window has been created.
        if (!usePresentation) delay(700)
        if (id != DisplayWatcher.outputId || isFinishing || isDestroyed) return
        if (usePresentation) {
            showPresentation(id)
        } else {
            openTv(this, id)
            // Android can reject a launch without throwing from startActivity.
            delay(2500)
            if (TvActivity.active?.display?.displayId != id) {
                EventLog.record("No TV activity appeared on display $id")
                launchIssue = "TV did not open. Try Presentation in Test menu."
            }
        }
    }

    private suspend fun showPresentation(id: Int) {
        // DisplayManager can list HDMI before WindowManager accepts a window.
        // Re-read the display each time. A new display ID cancels this effect.
        val manager = getSystemService(DisplayManager::class.java)!!
        val waits = longArrayOf(0, 350, 1000, 2000, 4000)
        for ((index, wait) in waits.withIndex()) {
            if (index > 0 && !phoneFocused.value) {
                needsFocus = true
                EventLog.record("Waiting for phone focus before retry on display $id")
                // Also retry if desktop initialization completes without a focus change.
                withTimeoutOrNull(wait) { phoneFocused.first { it } }
            } else {
                delay(wait)
            }
            if (id != DisplayWatcher.outputId || isFinishing || isDestroyed) return
            val display = manager.getDisplay(id)
            if (display == null || !display.isValid) {
                EventLog.record("Waiting for display $id, attempt ${index + 1}")
                continue
            }
            try {
                EventLog.record("Opening display $id, phoneFocus=${hasWindowFocus()}, flags=${display.flags}")
                presentation = TvPresentation(this, display).also { it.show() }
                needsFocus = false
                EventLog.record("Presentation shown on display $id, attempt ${index + 1}")
                return
            } catch (error: WindowManager.InvalidDisplayException) {
                EventLog.record("Display $id unavailable on attempt ${index + 1}: ${error.message}")
            } catch (error: RuntimeException) {
                EventLog.record("Presentation failed: $error")
                needsFocus = false
                launchIssue = "Presentation failed. See Test menu."
                return
            }
        }
        EventLog.record("Display $id unavailable after ${waits.size} attempts")
        needsFocus = true
        if (!phoneFocused.value) {
            // The display ID or an explicit retry cancels this suspended effect.
            phoneFocused.first { it }
            if (id == DisplayWatcher.outputId && !isFinishing && !isDestroyed) {
                EventLog.record("Phone regained focus. Retrying display $id")
                reopen++
            }
        }
    }

    override fun onDestroy() {
        dismissPresentation()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Spec 2.1 step 2: if launched from the TV's taskbar, open TvActivity there and close.
        val myDisplayId = display?.displayId ?: Display.DEFAULT_DISPLAY
        if (myDisplayId != Display.DEFAULT_DISPLAY) {
            EventLog.record("PhoneActivity launched on external display $myDisplayId; forwarding to TvActivity")
            openTv(this, myDisplayId)
            finish()
            return
        }
        val prefs = getPreferences(MODE_PRIVATE)
        usePresentation = prefs.getBoolean("presentation", false)
        DisplayWatcher.start(this)
        setContent {
            val state by DisplayWatcher.state.collectAsStateWithLifecycle()
            val tv = state as? TvState.Connected
            var otherAppDisplay by rememberSaveable { mutableStateOf<Int?>(null) }
            var blackScreen by rememberSaveable { mutableStateOf(false) }
            var blackReveal by remember { mutableStateOf(false) }
            LaunchedEffect(blackScreen, blackReveal, tv) {
                val activeBlack = blackScreen && tv != null && !blackReveal
                window.attributes = window.attributes.apply {
                    screenBrightness = if (activeBlack) 0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                if (activeBlack) bars.hide(WindowInsetsCompat.Type.systemBars())
                else bars.show(WindowInsetsCompat.Type.systemBars())
                if (blackReveal) {
                    delay(5000)
                    blackReveal = false
                }
            }
            LaunchedEffect(tv?.displayId, reopen, otherAppDisplay) {
                window.decorView.keepScreenOn = tv != null
                if (otherAppDisplay != null && otherAppDisplay == tv?.displayId) {
                    dismissPresentation()
                    TvActivity.active?.finish()
                    return@LaunchedEffect
                }
                if (otherAppDisplay != null) {
                    otherAppDisplay = null
                    return@LaunchedEffect
                }
                showTv(tv?.displayId, reopen > 0)
            }
            var menu by rememberSaveable { mutableStateOf(false) }
            var otherApps by rememberSaveable { mutableStateOf(false) }
            var notices by rememberSaveable { mutableStateOf(false) }
            val activeBlack = blackScreen && tv != null && !menu && !otherApps && !notices
            if (activeBlack) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black).clickable { blackReveal = true },
                    contentAlignment = Alignment.Center
                ) {
                    if (blackReveal) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Label("Running on the TV", 20)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Action("Show on TV") {
                                    otherAppDisplay = null
                                    reopen++
                                }
                                Action("Exit black") {
                                    blackScreen = false
                                    blackReveal = false
                                }
                            }
                        }
                    }
                }
                return@setContent
            }
            Column(
                Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Playback { player, tick ->
                    val onTvLaunch: (Int) -> Unit = { displayId ->
                        player.pause()
                        otherAppDisplay = displayId
                    }
                    if (notices) {
                        NoticeTestScreen(tv?.displayId, noticeOverlayStatus, ::scheduleNoticeOverlay,
                            onTvLaunch, back = { notices = false })
                    } else if (otherApps) {
                        OtherAppsScreen(tv?.displayId, onTvLaunch, back = { otherApps = false })
                    } else if (menu) {
                        TestMenu(usePresentation, { selected ->
                            usePresentation = selected
                            prefs.edit().putBoolean("presentation", selected).apply()
                        }, {
                            otherAppDisplay = null
                            reopen++
                            menu = false
                        }, openOtherApps = { otherApps = true }, openNotices = { notices = true }) { menu = false }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Action("Test menu") { menu = true }
                            if (tv != null) {
                                Action("Black screen") {
                                    blackScreen = true
                                    blackReveal = false
                                }
                            }
                            if (tv != null && (needsFocus || otherAppDisplay == tv.displayId)) {
                                Action("Show on TV") {
                                    if (presentation == null || otherAppDisplay != null) {
                                        otherAppDisplay = null
                                        reopen++
                                    }
                                }
                            }
                        }
                        if (tv != null) {
                            launchIssue?.let { Label(it, 16) }
                            val now = java.time.LocalTime.now()
                            val left = (player.duration - player.currentPosition).coerceAtLeast(0)
                            val format = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                                Label(now.format(format), 56)
                                Label("${(left + 59999) / 60000} minutes left", 32)
                                Label("Ends at ${now.plusSeconds(left / 1000).format(format)}", 32)
                                Label("Counter $tick", 24)
                            }
                        } else {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Video(Display.DEFAULT_DISPLAY, Modifier.aspectRatio(16f / 9))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Action(if (player.playWhenReady) "Pause" else "Resume") {
                                    if (player.playWhenReady) player.pause() else player.play()
                                }
                                Spacer(Modifier.width(16.dp))
                                Label(position(player))
                            }
                        }
                    }
                }
            }
        }
    }
}
