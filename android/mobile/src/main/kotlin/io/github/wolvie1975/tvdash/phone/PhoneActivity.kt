package io.github.wolvie1975.tvdash.phone

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.R
import kotlinx.coroutines.delay
import java.util.Locale

private val paper = Color(0xFF101218)
private val tile = Color(0xFF26303E)
private val accent = Color(0xFF2967AF)
private val ink = Color(0xFFF6F7FA)
private val secondary = Color(0xFFBBC6D3)
private val openSans = FontFamily(Font(R.font.open_sans))

@UnstableApi
class PhoneActivity : ComponentActivity() {
    private lateinit var model: PhoneModel
    private var hasLocalAccess by mutableStateOf(false)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocalAccess = granted
        model.setNetworkAccess(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[PhoneModel::class.java]
        setContent {
            Box(Modifier.fillMaxSize().background(paper).safeDrawingPadding()) {
                when {
                    !hasLocalAccess -> LocalAccessScreen(
                        request = { permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) },
                        settings = {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                        }
                    )
                    model.playing != null -> PlayerScreen(model)
                    model.serverName == null -> SignInScreen(model, ::openPlexLink)
                    else -> ContinueScreen(model)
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

    override fun onResume() {
        super.onResume()
        hasLocalAccess = checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        model.setNetworkAccess(hasLocalAccess)
    }

    override fun onStop() {
        if (!isChangingConfigurations) model.playback.player.pause()
        super.onStop()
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
private fun ContinueScreen(model: PhoneModel) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text("Continue Watching", size = 28, bold = true)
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
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(model.titles) { title ->
                Column(
                    Modifier.fillMaxWidth().background(tile)
                        .clickable(enabled = !model.busy, role = Role.Button) { model.play(title) }
                        .padding(14.dp)
                ) {
                    Text(title.title, size = 18, bold = true)
                    val details = listOfNotNull(title.subtitle, title.episodeLabel)
                    if (details.isNotEmpty()) Text(details.joinToString(" · "), color = secondary)
                    val resume = model.resumePosition(title)
                    if (resume > 0) Text("Resume at ${formatTime(resume)}", color = secondary)
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun PlayerScreen(model: PhoneModel) {
    val title = model.playing ?: return
    val player = model.playback.player
    BackHandler(onBack = model::returnToList)
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    var videoSize by remember(player) { mutableStateOf(player.videoSize) }
    var position by remember(player) { mutableLongStateOf(player.currentPosition) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onVideoSizeChanged(size: VideoSize) { videoSize = size }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            delay(500)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Button("Back", action = model::returnToList)
            Spacer(Modifier.width(12.dp))
            Text(title.title, size = 18, bold = true)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val failure = model.error
            if (failure != null || model.busy) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(failure ?: "Opening title…", color = secondary)
                    if (!model.busy) Button("Retry playback", primary = true, action = model::retryPlayback)
                }
            } else {
                val aspect = if (videoSize.width > 0 && videoSize.height > 0) {
                    videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                } else 16f / 9f
                AndroidView(
                    factory = { context -> SurfaceView(context).also(player::setVideoSurfaceView) },
                    modifier = Modifier.aspectRatio(aspect),
                    onRelease = { player.clearVideoSurfaceView(it) }
                )
            }
        }
        if (model.error == null && !model.busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button("−10 s") { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)) }
                Button(if (playing) "Pause" else "Play", primary = true) {
                    if (player.playWhenReady) player.pause() else player.play()
                }
                Button("+30 s") { player.seekTo(player.currentPosition + 30_000) }
                Text(formatTime(position))
            }
        }
        if (model.playback.progressReportFailed) Text("Could not save progress to Plex.", color = secondary)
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
