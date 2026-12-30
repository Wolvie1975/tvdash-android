package io.github.wolvie1975.tvdash.tv

import android.app.Presentation
import android.content.res.Configuration
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.display.configureTvWindow
import io.github.wolvie1975.tvdash.phone.PhoneActivity
import io.github.wolvie1975.tvdash.phone.metro.BackdropImage
import io.github.wolvie1975.tvdash.phone.metro.PosterImage
import io.github.wolvie1975.tvdash.playback.PlaybackService
import io.github.wolvie1975.tvdash.tv.windows.*
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val tvClockFmt = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val zoomEasing = CubicBezierEasing(0.3f, 0.7f, 0.2f, 1f)

internal class TvKeyController {
    var onSectionShortcut: ((TvSection) -> Unit)? = null
    var onEscape: (() -> Unit)? = null
    var onHome: (() -> Unit)? = null
    var onSeek: ((Long) -> Unit)? = null
    var onUserActivity: (() -> Unit)? = null

    fun handle(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        onUserActivity?.invoke()
        val hasVideo = PlaybackService.activeItem.value != null
        return when (event.keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (hasVideo) {
                    PlaybackService.togglePlayPause()
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (hasVideo) {
                    onSeek?.invoke(-10_000)
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (hasVideo) {
                    onSeek?.invoke(30_000)
                    true
                } else false
            }
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> {
                onEscape?.invoke()
                true
            }
            KeyEvent.KEYCODE_HOME -> {
                onHome?.invoke()
                true
            }
            KeyEvent.KEYCODE_1 -> { onSectionShortcut?.invoke(TvSection.HOME); true }
            KeyEvent.KEYCODE_2 -> { onSectionShortcut?.invoke(TvSection.APPS); true }
            KeyEvent.KEYCODE_3 -> { onSectionShortcut?.invoke(TvSection.INFO); true }
            KeyEvent.KEYCODE_4 -> { onSectionShortcut?.invoke(TvSection.LIBRARY); true }
            KeyEvent.KEYCODE_5 -> { onSectionShortcut?.invoke(TvSection.COLLECTIONS); true }
            KeyEvent.KEYCODE_6 -> { onSectionShortcut?.invoke(TvSection.SPORTS); true }
            KeyEvent.KEYCODE_7 -> { onSectionShortcut?.invoke(TvSection.SETTINGS); true }
            else -> false
        }
    }
}

@UnstableApi
class TvActivity : ComponentActivity() {
    private val keys = TvKeyController()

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
            WindowsTvApp(tv.displayId, keys)
            BackHandler { keys.onEscape?.invoke() }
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        keys.handle(event) || super.dispatchKeyEvent(event)
}

@UnstableApi
class TvPresentation(private val phone: PhoneActivity, tv: Display) :
    Presentation(phone, tv, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
    private val keys = TvKeyController()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = ComposeView(context)
        screen.setViewTreeLifecycleOwner(phone)
        screen.setViewTreeSavedStateRegistryOwner(phone)
        screen.setContent { WindowsTvApp(display.displayId, keys) }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
        ) { keys.onEscape?.invoke() }
        setContentView(screen)
        setCancelable(false)
        configureTvWindow(requireNotNull(window), display)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        keys.handle(event) || super.dispatchKeyEvent(event)
}

@UnstableApi
@Composable
private fun WindowsTvApp(displayId: Int, keys: TvKeyController) {
    val activeItem by PlaybackService.activeItem.collectAsStateWithLifecycle()
    val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
    val session by PlaybackService.plexSession.collectAsStateWithLifecycle()
    val serverName by PlaybackService.serverName.collectAsStateWithLifecycle()
    val titles by PlaybackService.titles.collectAsStateWithLifecycle()
    val recentlyAdded by PlaybackService.recentlyAdded.collectAsStateWithLifecycle()
    val unpluggedId by PlaybackService.unpluggedPausedItemId.collectAsStateWithLifecycle()

    var section by remember { mutableStateOf(TvSection.HOME) }
    var allSectionsOpen by remember { mutableStateOf(false) }
    var focusedKey by remember { mutableStateOf("btn:resume") }
    var focusedAllSection by remember { mutableStateOf(TvSection.HOME) }
    var dockVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var clock by remember { mutableStateOf(LocalTime.now().format(tvClockFmt)) }

    LaunchedEffect(Unit) {
        while (true) {
            clock = LocalTime.now().format(tvClockFmt)
            delay(15_000)
        }
    }

    // Auto-hide player dock after 4 seconds while playing.
    LaunchedEffect(activeItem, dockVisible, playing, interactionTick) {
        if (activeItem != null && dockVisible && playing) {
            delay(4_000)
            dockVisible = false
        }
    }

    // Keyboard routing.
    DisposableEffect(keys, activeItem, allSectionsOpen, dockVisible) {
        keys.onUserActivity = {
            if (activeItem != null) {
                dockVisible = true
                interactionTick++
            }
        }
        keys.onSeek = { delta ->
            if (!dockVisible) PlaybackService.seekBy(delta)
            dockVisible = true
            interactionTick++
        }
        keys.onSectionShortcut = { target ->
            if (activeItem != null) PlaybackService.stopPlayback()
            section = target
            allSectionsOpen = false
        }
        keys.onHome = {
            if (activeItem != null) PlaybackService.stopPlayback()
            section = TvSection.HOME
            allSectionsOpen = false
            focusedKey = "btn:resume"
        }
        keys.onEscape = {
            when {
                activeItem != null && dockVisible && playing -> dockVisible = false
                activeItem != null -> PlaybackService.stopPlayback()
                !allSectionsOpen -> {
                    focusedAllSection = section
                    allSectionsOpen = true
                }
                else -> {
                    section = TvSection.HOME
                    allSectionsOpen = false
                }
            }
        }
        onDispose { }
    }

    if (activeItem != null) {
        WindowsTvPlayer(
            displayId = displayId,
            clock = clock,
            dockVisible = dockVisible,
            interactionTick = interactionTick,
            onInteract = {
                dockVisible = true
                interactionTick++
            },
            onClose = PlaybackService::stopPlayback
        )
        return
    }

    val zoom by animateFloatAsState(
        targetValue = if (allSectionsOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 600, easing = zoomEasing),
        label = "tv-zoom"
    )

    TvScaledSurface {
        Box(Modifier.fillMaxSize().background(Win.Bg)) {
            // Full-bleed widescreen backdrop behind everything below the nav (spec 4.2).
            val hero = remember(titles, unpluggedId) {
                if (unpluggedId != null) titles.sortedByDescending { it.id == unpluggedId }.firstOrNull()
                else titles.firstOrNull()
            }
            if (!allSectionsOpen && section == TvSection.HOME && hero != null) {
                Box(Modifier.fillMaxSize().padding(top = 104.dp)) {
                    if (hero.backdrop != null) {
                        BackdropImage(
                            session = session,
                            path = hero.backdrop,
                            widthPx = 1920,
                            heightPx = 976,
                            modifier = Modifier.fillMaxSize(),
                            fallback = Win.Bg
                        )
                    } else {
                        PosterImage(
                            session = session,
                            path = hero.poster,
                            maxHeightPx = 1080,
                            modifier = Modifier.fillMaxSize(),
                            fallback = Win.Bg,
                            alignment = Alignment.TopCenter
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(
                                0.0f to Color(0xD90B1020),
                                0.42f to Color(0x8C0B1020),
                                0.78f to Color(0x260B1020),
                                1.0f to Color(0x400B1020)
                            )
                        )
                    )
                }
            }

            // All sections grid fades in as zoom approaches 1.
            if (zoom > 0.01f) {
                Box(Modifier.fillMaxSize().alpha(zoom)) {
                    AllSectionsGrid(
                        focusedSection = focusedAllSection,
                        snapshots = emptyMap(),
                        onFocusSection = { focusedAllSection = it },
                        onSelectSection = { target ->
                            section = target
                            allSectionsOpen = false
                        }
                    )
                }
            }

            // Active page area (120, 142, 1680 x 900) shrinks slightly on zoom out.
            if (zoom < 0.99f) {
                val pageScale = 1f - 0.55f * zoom
                Box(
                    Modifier.offset(x = 120.dp, y = 142.dp)
                        .size(1680.dp, 900.dp)
                        .graphicsLayer {
                            scaleX = pageScale
                            scaleY = pageScale
                            alpha = 1f - zoom
                        }
                ) {
                    Crossfade(
                        targetState = section,
                        animationSpec = tween(durationMillis = 200),
                        label = "tv-section-fade"
                    ) { current ->
                        when (current) {
                            TvSection.HOME -> WindowsHomePage(
                                session = session,
                                titles = titles,
                                recentlyAdded = recentlyAdded,
                                serverName = serverName,
                                unpluggedId = unpluggedId,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onPlay = { item, pos ->
                                    dockVisible = true
                                    interactionTick++
                                    PlaybackService.onRequestPlayAt?.invoke(item, pos)
                                        ?: PlaybackService.onRequestPlay?.invoke(item)
                                },
                                onOpenLibrary = { section = TvSection.LIBRARY }
                            )
                            else -> TvSectionPlaceholder(current)
                        }
                    }
                }
            }

            // Persistent top nav bar (1920 x 104).
            WindowsNavBar(
                activeSection = section,
                allSectionsOpen = allSectionsOpen,
                focusedNavKey = focusedKey,
                clock = clock,
                continueItems = titles,
                onFocusKey = { focusedKey = it },
                onSelectSection = { target ->
                    section = target
                    allSectionsOpen = false
                },
                onToggleAllSections = {
                    if (allSectionsOpen) {
                        allSectionsOpen = false
                    } else {
                        focusedAllSection = section
                        allSectionsOpen = true
                    }
                }
            )
        }
    }
}

@Composable
private fun TvSectionPlaceholder(section: TvSection) {
    Box(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(Win.Window),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            WinText(section.glyph, size = 72, color = section.color)
            WinText(section.label, size = 48, weight = FontWeight.Bold, letterSpacingSp = -1.5f)
            WinText(section.summary, size = 24, color = Win.Muted)
        }
    }
}
