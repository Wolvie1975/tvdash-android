package io.github.wolvie1975.tvdash.test

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import android.view.SurfaceView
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay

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
fun TestMenu(presentation: Boolean, select: (Boolean) -> Unit, reopen: () -> Unit, close: () -> Unit) {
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
    private var presentation: TvPresentation? = null
    private var usePresentation by mutableStateOf(false)
    private var launchIssue by mutableStateOf<String?>(null)

    private fun dismissPresentation() {
        presentation?.dismiss()
        presentation = null
    }

    private suspend fun showTv(id: Int?, reopen: Boolean) {
        launchIssue = null
        dismissPresentation()
        if (reopen || usePresentation) TvActivity.active?.finish()
        if (id == null) return
        // Allow desktop setup and any previous window teardown to finish.
        delay(700)
        if (id != DisplayWatcher.outputId || isFinishing || isDestroyed) return
        if (usePresentation) {
            val tv = getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(id) ?: return
            try {
                presentation = TvPresentation(this, tv).also { it.show() }
            } catch (error: RuntimeException) {
                EventLog.record("Presentation failed: $error")
                launchIssue = "Presentation failed. See Test menu."
            }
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

    override fun onDestroy() {
        dismissPresentation()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getPreferences(MODE_PRIVATE)
        usePresentation = prefs.getBoolean("presentation", false)
        DisplayWatcher.start(this)
        setContent {
            val state by DisplayWatcher.state.collectAsStateWithLifecycle()
            val tv = state as? TvState.Connected
            var reopen by remember { mutableIntStateOf(0) }
            LaunchedEffect(tv?.displayId, reopen) {
                window.decorView.keepScreenOn = tv != null
                showTv(tv?.displayId, reopen > 0)
            }
            var menu by remember { mutableStateOf(false) }
            Column(
                Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Playback { player, tick ->
                    if (menu) {
                        TestMenu(usePresentation, { selected ->
                            usePresentation = selected
                            prefs.edit().putBoolean("presentation", selected).apply()
                        }, {
                            reopen++
                            menu = false
                        }) { menu = false }
                    } else {
                        Action("Test menu") { menu = true }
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
                                Video(android.view.Display.DEFAULT_DISPLAY, Modifier.aspectRatio(16f / 9))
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
