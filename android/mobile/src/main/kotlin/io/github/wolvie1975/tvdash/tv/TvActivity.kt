package io.github.wolvie1975.tvdash.tv

import android.app.Presentation
import android.content.res.Configuration
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.display.configureTvWindow
import io.github.wolvie1975.tvdash.phone.PhoneActivity
import io.github.wolvie1975.tvdash.playback.PlaybackService
import java.util.Locale

private val bg = Color(0xFF0B1020)
private val card = Color(0xFF171E30)
private val focusRing = Color(0xFF5B9DFF)
private val ink = Color(0xFFF1F3F7)
private val muted = Color(0xFFA0A6B5)
private val inter = FontFamily(Font(R.font.inter_regular))

@UnstableApi
class TvActivity : ComponentActivity() {
    private fun onPhone(): Boolean {
        if (display?.displayId != Display.DEFAULT_DISPLAY && display != null) return false
        finish()
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (onPhone()) return
        DisplayWatcher.start(this)
        val tv = requireNotNull(display)
        configureTvWindow(window, tv)
        setContent {
            val state by DisplayWatcher.state.collectAsStateWithLifecycle()
            LaunchedEffect(state) {
                if ((state as? TvState.Connected)?.displayId != display?.displayId) finish()
            }
            BackHandler { PlaybackService.stopPlayback() }
            TvPlainScreen(tv.displayId)
        }
    }

    override fun onResume() {
        super.onResume()
        onPhone()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        onPhone()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (PlaybackService.activeItem.value != null) {
                        PlaybackService.togglePlayPause()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@UnstableApi
class TvPresentation(private val phone: PhoneActivity, tv: Display) :
    Presentation(phone, tv, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = ComposeView(context)
        screen.setViewTreeLifecycleOwner(phone)
        screen.setViewTreeSavedStateRegistryOwner(phone)
        screen.setContent { TvPlainScreen(display.displayId) }
        setContentView(screen)
        setCancelable(false)
        configureTvWindow(requireNotNull(window), display)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (PlaybackService.activeItem.value != null) {
                        PlaybackService.togglePlayPause()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@UnstableApi
@Composable
private fun TvPlainScreen(displayId: Int) {
    val active by PlaybackService.activeItem.collectAsStateWithLifecycle()
    val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
    val position by PlaybackService.positionMs.collectAsStateWithLifecycle()
    val videoSize by PlaybackService.videoSize.collectAsStateWithLifecycle()
    val error by PlaybackService.playbackError.collectAsStateWithLifecycle()
    val server by PlaybackService.serverName.collectAsStateWithLifecycle()
    val titles by PlaybackService.titles.collectAsStateWithLifecycle()
    val unpluggedId by PlaybackService.unpluggedPausedItemId.collectAsStateWithLifecycle()

    val item = active
    if (item != null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            val aspect = if (videoSize.width > 0 && videoSize.height > 0) {
                videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            } else 16f / 9f
            AndroidView(
                factory = { context ->
                    SurfaceView(context).also { view -> PlaybackService.attach(view, displayId) }
                },
                modifier = Modifier.fillMaxSize().aspectRatio(aspect, matchHeightConstraintsFirst = false),
                onRelease = { PlaybackService.detach(it) }
            )
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x990B1020)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BasicText(
                    "${item.title} · ${formatTvTime(position)}",
                    style = TextStyle(color = ink, fontSize = 24.sp, fontFamily = inter, fontWeight = FontWeight.SemiBold)
                )
                error?.let {
                    BasicText(it, style = TextStyle(color = Color(0xFFFF9A9D), fontSize = 18.sp, fontFamily = inter))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.background(focusRing)
                            .clickable(role = Role.Button, onClick = PlaybackService::togglePlayPause)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        BasicText(
                            if (playing) "Pause" else "Play",
                            style = TextStyle(color = Color(0xFF11151F), fontSize = 18.sp, fontFamily = inter, fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Box(
                        Modifier.background(card)
                            .clickable(role = Role.Button, onClick = PlaybackService::stopPlayback)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        BasicText("Back to Home", style = TextStyle(color = ink, fontSize = 18.sp, fontFamily = inter))
                    }
                }
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().background(bg).padding(48.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            BasicText("tvdash · Home", style = TextStyle(color = ink, fontSize = 40.sp, fontFamily = inter, fontWeight = FontWeight.Bold))
            BasicText(server ?: "Plex", style = TextStyle(color = muted, fontSize = 20.sp, fontFamily = inter))
            if (titles.isEmpty()) {
                BasicText("Nothing in Continue Watching.", style = TextStyle(color = muted, fontSize = 20.sp, fontFamily = inter))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(titles) { index, title ->
                        val selected = if (unpluggedId != null) title.id == unpluggedId else index == 0
                        Column(
                            Modifier.fillMaxWidth()
                                .background(card)
                                .then(if (selected) Modifier.border(2.dp, focusRing) else Modifier)
                                .clickable(role = Role.Button) { PlaybackService.onRequestPlay?.invoke(title) }
                                .padding(18.dp)
                        ) {
                            BasicText(
                                title.title,
                                style = TextStyle(color = ink, fontSize = 22.sp, fontFamily = inter, fontWeight = FontWeight.SemiBold)
                            )
                            val meta = listOfNotNull(
                                title.subtitle,
                                title.episodeLabel,
                                if (title.id == unpluggedId) "paused" else null
                            )
                            if (meta.isNotEmpty()) {
                                BasicText(meta.joinToString(" · "), style = TextStyle(color = muted, fontSize = 16.sp, fontFamily = inter))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTvTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
