package io.github.wolvie1975.tvdash.phone

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.playback.PlaybackService
import io.github.wolvie1975.tvdash.tv.TvPresentation
import io.github.wolvie1975.tvdash.under.UnderTvScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val paper = Color(0xFF101218)
private val tile = Color(0xFF26303E)
private val accent = Color(0xFF2967AF)
private val warning = Color(0xFFFBBF24)
private val ink = Color(0xFFF6F7FA)
private val secondary = Color(0xFFBBC6D3)
private val openSans = FontFamily(Font(R.font.open_sans))
private val clockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ROOT)

@UnstableApi
class PhoneActivity : ComponentActivity() {
    private lateinit var model: PhoneModel
    private var hasLocalAccess by mutableStateOf(false)
    private var tvOffSecondsLeft by mutableStateOf<Int?>(null)
    private var tvOffJob: Job? = null
    private var presentation: TvPresentation? = null

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocalAccess = granted
        model.setNetworkAccess(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DisplayWatcher.start(this)
        startService(Intent(this, PlaybackService::class.java))
        model = ViewModelProvider(this)[PhoneModel::class.java]

        setContent {
            val tvState by DisplayWatcher.state.collectAsStateWithLifecycle()
            val activeItem by PlaybackService.activeItem.collectAsStateWithLifecycle()
            val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()

            LaunchedEffect(tvState) {
                when (val s = tvState) {
                    is TvState.Connected -> {
                        cancelTvOffCountdown()
                        showOnTv()
                    }
                    TvState.None -> {
                        dismissPresentation()
                        startTvOffCheck()
                    }
                }
            }

            LaunchedEffect(playing) {
                if (playing) cancelTvOffCountdown()
            }

            val connected = tvState as? TvState.Connected
            if (connected != null && hasLocalAccess) {
                UnderTvScreen(tvState = connected, onShowOnTv = ::showOnTv)
            } else {
                Box(Modifier.fillMaxSize().background(paper).safeDrawingPadding()) {
                    when {
                        !hasLocalAccess -> LocalAccessScreen(
                            request = { permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) },
                            settings = {
                                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                            }
                        )
                        activeItem != null && !isUnpluggedPaused(activeItem!!.id) -> PlayerScreen(model)
                        model.serverName == null -> SignInScreen(model, ::openPlexLink)
                        else -> ContinueScreen(model, tvOffSecondsLeft)
                    }
                }
            }
        }

        if (savedInstanceState == null &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED &&
            !getPreferences(MODE_PRIVATE).getBoolean("local_network_requested", false)
        ) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("local_network_requested", true).apply()
            permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.action == MotionEvent.ACTION_DOWN) cancelTvOffCountdown()
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        hasLocalAccess = checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        model.setNetworkAccess(hasLocalAccess)
    }

    override fun onStop() {
        if (!isChangingConfigurations && DisplayWatcher.state.value is TvState.None) {
            PlaybackService.pauseAndSave()
        }
        super.onStop()
    }

    override fun onDestroy() {
        cancelTvOffCountdown()
        dismissPresentation()
        super.onDestroy()
    }

    private fun isUnpluggedPaused(itemId: String): Boolean =
        PlaybackService.isUnpluggedBadgeVisible(itemId) && !PlaybackService.isPlaying.value

    private fun showOnTv() {
        val tv = DisplayWatcher.externalDisplay() ?: return
        if (presentation?.display?.displayId == tv.displayId && presentation?.isShowing == true) return
        dismissPresentation()
        runCatching {
            TvPresentation(this, tv).also {
                it.show()
                presentation = it
            }
        }
    }

    private fun dismissPresentation() {
        presentation?.dismiss()
        presentation = null
    }

    private fun isExternallyPowered(): Boolean {
        val status = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
        return status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    private fun startTvOffCheck() {
        // Only run after a real disconnect, not initial launch when unplugged.
        if (PlaybackService.activeItem.value == null && PlaybackService.unpluggedPausedItemId.value == null) return
        cancelTvOffCountdown()
        tvOffJob = lifecycleScope.launch {
            delay(2_000)
            if (!isExternallyPowered() || DisplayWatcher.state.value is TvState.Connected) return@launch
            for (seconds in 30 downTo 1) {
                if (!isExternallyPowered() || DisplayWatcher.state.value is TvState.Connected) {
                    tvOffSecondsLeft = null
                    return@launch
                }
                tvOffSecondsLeft = seconds
                delay(1_000)
            }
            tvOffSecondsLeft = null
            PlaybackService.pauseAndSave()
            stopService(Intent(this@PhoneActivity, PlaybackService::class.java))
            finishAndRemoveTask()
        }
    }

    private fun cancelTvOffCountdown() {
        tvOffJob?.cancel()
        tvOffJob = null
        tvOffSecondsLeft = null
    }

    private fun openPlexLink(): Boolean = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://plex.tv/link")))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

@Composable
private fun LocalAccessScreen(request: () -> Unit, settings: () -> Unit) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Connect to Plex", size = 28, bold = true)
        Text("Allow local network access so tvdash can find and play from your Plex server.", color = secondary)
        Button("Allow local network", primary = true, action = request)
        Button("Open app settings", action = settings)
    }
}

@UnstableApi
@Composable
private fun SignInScreen(model: PhoneModel, openLink: () -> Boolean) {
    var browserError by remember { mutableStateOf(false) }
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Sign in to Plex", size = 28, bold = true)
        val code = model.signInCode
        when {
            code != null -> {
                Text("Enter this code at plex.tv/link.", color = secondary)
                Text(code.code, size = 38, bold = true)
                Button("Open plex.tv/link", primary = true) { browserError = !openLink() }
                Button("Cancel", action = model::cancelSignIn)
                if (browserError) Text("Open plex.tv/link in a browser.", color = secondary)
            }
            model.busy -> Text("Connecting to Plex…", color = secondary)
            else -> {
                model.error?.let { Text(it, color = secondary) }
                if (model.hasSavedSignIn) {
                    Button("Retry Plex connection", primary = true, action = model::retry)
                    Button("Clear saved sign-in", action = model::signOut)
                } else {
                    Button("Get Plex sign-in code", primary = true, action = model::beginSignIn)
                    if (model.error != null) Button("Clear saved sign-in", action = model::signOut)
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun ContinueScreen(model: PhoneModel, tvOffSecondsLeft: Int?) {
    val unpluggedId by PlaybackService.unpluggedPausedItemId.collectAsStateWithLifecycle()
    var clock by remember { mutableStateOf(LocalTime.now().format(clockFormat)) }
    LaunchedEffect(Unit) {
        while (true) {
            clock = LocalTime.now().format(clockFormat)
            delay(15_000)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Continue Watching", size = 26, bold = true)
            Text(clock, size = 16, color = secondary)
        }
        if (tvOffSecondsLeft != null) {
            Text("TV is off · closing (${tvOffSecondsLeft}s)", size = 14, color = warning)
        }
        model.serverName?.let { Text(it, color = secondary) }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Refresh", enabled = !model.busy, action = model::refresh)
            Button("Sign out", enabled = !model.busy, action = model::signOut)
        }
        Spacer(Modifier.height(12.dp))
        model.error?.let { Text(it, color = secondary) }
        if (model.busy) Text("Loading…", color = secondary)
        if (model.titles.isEmpty() && !model.busy) Text("Nothing to continue on this server.", color = secondary)

        // Move unplugged/paused title to the top as the big tile.
        val ordered = if (unpluggedId != null) {
            model.titles.sortedByDescending { it.id == unpluggedId }
        } else model.titles

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ordered) { title ->
                val isUnplugged = title.id == unpluggedId && PlaybackService.isUnpluggedBadgeVisible(title.id)
                Column(
                    Modifier.fillMaxWidth()
                        .background(tile)
                        .then(if (isUnplugged) Modifier.border(2.dp, warning) else Modifier)
                        .clickable(enabled = !model.busy, role = Role.Button) {
                            if (isUnplugged && PlaybackService.activeItem.value?.id == title.id) {
                                PlaybackService.togglePlayPause()
                            } else {
                                model.play(title)
                            }
                        }
                        .padding(if (isUnplugged) 20.dp else 14.dp)
                ) {
                    if (isUnplugged) {
                        Text("unplugged · paused", size = 13, color = warning, bold = true)
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(title.title, size = if (isUnplugged) 22 else 18, bold = true)
                    val details = listOfNotNull(title.subtitle, title.episodeLabel)
                    if (details.isNotEmpty()) Text(details.joinToString(" · "), color = secondary)
                    val resume = if (isUnplugged && PlaybackService.activeItem.value?.id == title.id) {
                        PlaybackService.currentPosition()
                    } else model.resumePosition(title)
                    if (resume > 0) Text("Resume at ${formatTime(resume)}", color = secondary)
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun PlayerScreen(model: PhoneModel) {
    val title by PlaybackService.activeItem.collectAsStateWithLifecycle()
    val item = title ?: return
    val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
    val videoSize by PlaybackService.videoSize.collectAsStateWithLifecycle()
    val position by PlaybackService.positionMs.collectAsStateWithLifecycle()
    val playbackError by PlaybackService.playbackError.collectAsStateWithLifecycle()
    val streamMode by PlaybackService.streamMode.collectAsStateWithLifecycle()
    val reportFailed by PlaybackService.progressReportFailed.collectAsStateWithLifecycle()
    BackHandler(onBack = model::returnToList)

    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Button("Back", action = model::returnToList)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(item.title, size = 18, bold = true)
                streamMode?.let { Text(it, size = 12, color = secondary) }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val failure = model.error ?: playbackError
            if (failure != null || model.busy) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(failure ?: "Opening title…", color = secondary)
                    if (!model.busy) Button("Retry playback", primary = true, action = model::retryPlayback)
                }
            } else {
                val aspect = if (videoSize.width > 0 && videoSize.height > 0) {
                    videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                } else 16f / 9f
                AndroidView(
                    factory = { context ->
                        SurfaceView(context).also { view -> PlaybackService.attach(view, Display.DEFAULT_DISPLAY) }
                    },
                    modifier = Modifier.aspectRatio(aspect),
                    onRelease = { PlaybackService.detach(it) }
                )
            }
        }
        if (model.error == null && playbackError == null && !model.busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button("−10 s") { PlaybackService.seekBy(-10_000) }
                Button(if (playing) "Pause" else "Play", primary = true, action = PlaybackService::togglePlayPause)
                Button("+30 s") { PlaybackService.seekBy(30_000) }
                Text(formatTime(position))
            }
        }
        if (reportFailed) Text("Could not save progress to Plex.", color = secondary)
    }
}

private fun formatTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

@Composable
private fun Button(label: String, primary: Boolean = false, enabled: Boolean = true, action: () -> Unit) {
    Box(
        Modifier.background(if (primary) accent else tile)
            .clickable(enabled = enabled, role = Role.Button, onClick = action)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = if (enabled) ink else secondary) }
}

@Composable
private fun Text(text: String, size: Int = 16, color: Color = ink, bold: Boolean = false) {
    BasicText(
        text,
        style = TextStyle(
            color = color, fontSize = size.sp, fontFamily = openSans,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
    )
}
