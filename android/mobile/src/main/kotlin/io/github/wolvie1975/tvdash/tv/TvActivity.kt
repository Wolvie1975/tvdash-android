package io.github.wolvie1975.tvdash.tv

import android.app.ActivityOptions
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.OutcomeReceiver
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.bridge.CollectionRecord
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import io.github.wolvie1975.tvdash.display.TvReturnNotification
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.display.configureTvWindow
import io.github.wolvie1975.tvdash.notices.NoticeBannerEvent
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import io.github.wolvie1975.tvdash.phone.PhoneActivity
import io.github.wolvie1975.tvdash.phone.metro.BackdropImage
import io.github.wolvie1975.tvdash.phone.metro.PosterImage
import io.github.wolvie1975.tvdash.playback.PlaybackService
import io.github.wolvie1975.tvdash.saver.FlipBoardSaver
import io.github.wolvie1975.tvdash.saver.TvScreensaver
import io.github.wolvie1975.tvdash.tv.windows.*
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val tvClockFmt = DateTimeFormatter.ofPattern("h:mm", Locale.US)

internal class TvKeyController {
    var onSectionShortcut: ((TvSection) -> Unit)? = null
    var onEscape: (() -> Unit)? = null
    var onHome: (() -> Unit)? = null
    var onSeek: ((Long) -> Unit)? = null
    var onMoveDockFocus: ((Int) -> Unit)? = null
    var onConfirmDock: (() -> Unit)? = null
    var onOpenNotice: (() -> Unit)? = null
    /** Any key, or the mouse moved or clicked. */
    var onAnyInput: (() -> Unit)? = null
    /** True when the key only woke the screen, so it must do nothing else. */
    var onUserActivity: ((KeyEvent) -> Boolean)? = null

    fun handle(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (onUserActivity?.invoke(event) == true) return true
        val hasVideo = PlaybackService.activeItem.value != null
        return when (event.keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (hasVideo) {
                    PlaybackService.togglePlayPause()
                    true
                } else false
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
                if (hasVideo && onConfirmDock != null) {
                    onConfirmDock?.invoke()
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (hasVideo) {
                    onMoveDockFocus?.invoke(-1) ?: onSeek?.invoke(-10_000)
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (hasVideo) {
                    onMoveDockFocus?.invoke(1) ?: onSeek?.invoke(30_000)
                    true
                } else false
            }
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> {
                onEscape?.invoke()
                true
            }
            KeyEvent.KEYCODE_M -> {
                if (NoticeWatcher.bannerEvent.value != null) {
                    onOpenNotice?.invoke()
                    true
                } else false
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
    private var fullscreenRequested = false

    private fun onPhone(): Boolean {
        val id = display?.displayId
        if (id != null && id != Display.DEFAULT_DISPLAY) return false
        finish()
        return true
    }

    private fun ensurePhoneScreen() {
        val intent = Intent(this, PhoneActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
        runCatching { startActivity(intent, options.toBundle()) }
            .onFailure { Log.w("tvdash-display", "could not bring up phone screen: $it") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (onPhone()) return
        DisplayWatcher.start(this)
        AppSettings.init(this)
        InfoStore.init(this)
        runCatching { startService(Intent(this, PlaybackService::class.java)) }
        val tv = requireNotNull(display)
        configureTvWindow(window, tv)
        TvReturnNotification.show(this, tv.displayId)
        ensurePhoneScreen()
        setContent {
            val state by DisplayWatcher.state.collectAsStateWithLifecycle()
            LaunchedEffect(state) {
                if ((state as? TvState.Connected)?.displayId != display?.displayId) finish()
            }
            WindowsTvApp(tv.displayId, keys) {
                TvReturnNotification.cancel(this)
                PlaybackService.pauseAndSave()
                stopService(Intent(this, PlaybackService::class.java))
                finishAndRemoveTask()
            }
            BackHandler { keys.onEscape?.invoke() }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || isFinishing || onPhone()) return
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.hide(WindowInsetsCompat.Type.systemBars())
        if (!isInMultiWindowMode || fullscreenRequested) return
        fullscreenRequested = true
        requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, object : OutcomeReceiver<Void, Throwable> {
            override fun onResult(result: Void?) {
                Log.i("tvdash-display", "TvActivity fullscreen granted")
                bars.hide(WindowInsetsCompat.Type.systemBars())
            }

            override fun onError(error: Throwable) {
                Log.w("tvdash-display", "TvActivity fullscreen declined: $error")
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

    override fun onUserInteraction() {
        super.onUserInteraction()
        keys.onAnyInput?.invoke()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        keys.handle(event) || super.dispatchKeyEvent(event)
}

private sealed interface TvSubRoute {
    data object None : TvSubRoute
    data class BrowseAll(val section: LibrarySection) : TvSubRoute
    data class BrowseItems(val section: LibrarySection, val letter: String) : TvSubRoute
    data class Movie(val id: String, val title: String) : TvSubRoute
    data class Show(val id: String, val title: String, val poster: String?, val backdrop: String?, val summary: String?) : TvSubRoute
    data class CollectionDetail(val collection: CollectionRecord) : TvSubRoute
}

@UnstableApi
@Composable
private fun WindowsTvApp(displayId: Int, keys: TvKeyController, onQuit: () -> Unit) {
    val activeItem by PlaybackService.activeItem.collectAsStateWithLifecycle()
    val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
    val session by PlaybackService.plexSession.collectAsStateWithLifecycle()
    val serverName by PlaybackService.serverName.collectAsStateWithLifecycle()
    val titles by PlaybackService.titles.collectAsStateWithLifecycle()
    val sections by PlaybackService.sections.collectAsStateWithLifecycle()
    val recentlyAdded by PlaybackService.recentlyAdded.collectAsStateWithLifecycle()
    val unpluggedId by PlaybackService.unpluggedPausedItemId.collectAsStateWithLifecycle()
    val banner by NoticeWatcher.bannerEvent.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(banner?.id) {
        if (banner != null) {
            delay(5_000)
            NoticeWatcher.clearBanner()
        }
    }

    var section by remember { mutableStateOf(TvSection.HOME) }
    val subStack = remember { mutableStateListOf<TvSubRoute>() }
    val currentSub = subStack.lastOrNull() ?: TvSubRoute.None
    var allSectionsOpen by remember { mutableStateOf(false) }
    var focusedKey by remember { mutableStateOf("btn:resume") }
    var focusedAllSection by remember { mutableStateOf(TvSection.HOME) }
    var libraryTabKind by remember { mutableStateOf("movie") }
    var subBackdrop by remember { mutableStateOf<Pair<String?, String?>>(null to null) }
    var dockVisible by remember { mutableStateOf(true) }
    var focusedDockIndex by remember { mutableIntStateOf(1) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var idleTick by remember { mutableIntStateOf(0) }
    var openingOpen by remember { mutableStateOf(false) }
    var openingPlayed by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf(LocalTime.now().format(tvClockFmt)) }
    val settings by io.github.wolvie1975.tvdash.data.AppSettings.state.collectAsStateWithLifecycle()
    val leaf by io.github.wolvie1975.tvdash.data.InfoStore.leaf.collectAsStateWithLifecycle()

    LaunchedEffect(settings.startupAnimation) {
        if (!openingPlayed && settings.startupAnimation && activeItem == null) {
            openingPlayed = true
            openingOpen = true
        }
    }

    fun pushSub(route: TvSubRoute) { subStack.add(route) }
    fun popSub(): Boolean = if (subStack.isNotEmpty()) { subStack.removeAt(subStack.lastIndex); true } else false
    fun openItem(item: LibraryItem) {
        if (item.kind == "show") pushSub(TvSubRoute.Show(item.id, item.title, item.poster, item.backdrop, item.summary))
        else pushSub(TvSubRoute.Movie(item.id, item.title))
    }
    fun startPlay(item: ContinueItem, pos: Long) {
        dockVisible = true
        interactionTick++
        PlaybackService.onRequestPlayAt?.invoke(item, pos)
            ?: PlaybackService.onRequestPlay?.invoke(item)
    }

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

    // Idle TV screensaver timer (spec 5.11): never starts while video is playing.
    val videoPlaying = activeItem != null && playing
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(settings.screensaverMinutes, videoPlaying, interactionTick, idleTick, TvScreensaver.on) {
        if (videoPlaying) TvScreensaver.on = false
        if (TvScreensaver.on || settings.screensaverMinutes <= 0 || videoPlaying) return@LaunchedEffect
        // Another app on the TV stops this screen, and the wait with it. It starts over on the way back.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(settings.screensaverMinutes * 60_000L)
            TvScreensaver.on = true
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { TvScreensaver.on = false }
    DisposableEffect(Unit) { onDispose { TvScreensaver.on = false } }
    val closeScreensaver: () -> Unit = {
        TvScreensaver.on = false
        interactionTick++
    }

    // The mouse starts the wait over too, at most once a second.
    DisposableEffect(keys) {
        var last = 0L
        keys.onAnyInput = {
            val at = android.os.SystemClock.uptimeMillis()
            if (at - last >= 1_000L) {
                last = at
                idleTick++
            }
        }
        onDispose { keys.onAnyInput = null }
    }

    // Keyboard routing.
    DisposableEffect(keys, activeItem, allSectionsOpen, dockVisible, focusedDockIndex) {
        keys.onUserActivity = { event ->
            if (openingOpen) openingOpen = false
            // M opens the text or call on show, without closing the screensaver (spec 9.4).
            val noticeKey = event.keyCode == KeyEvent.KEYCODE_M && NoticeWatcher.bannerEvent.value != null
            val wakes = TvScreensaver.on && !noticeKey
            if (wakes) TvScreensaver.on = false
            if (activeItem != null && !noticeKey) dockVisible = true
            interactionTick++
            wakes
        }
        keys.onSeek = { delta ->
            if (!dockVisible) PlaybackService.seekBy(delta)
            dockVisible = true
            interactionTick++
        }
        keys.onMoveDockFocus = if (activeItem != null && dockVisible) { delta ->
            focusedDockIndex = (focusedDockIndex + delta).coerceIn(0, 3)
            interactionTick++
        } else null
        keys.onConfirmDock = if (activeItem != null && dockVisible) {
            {
                when (focusedDockIndex) {
                    0 -> PlaybackService.seekBy(-10_000)
                    1 -> PlaybackService.togglePlayPause()
                    2 -> PlaybackService.seekBy(30_000)
                    3 -> PlaybackService.stopPlayback()
                }
                interactionTick++
            }
        } else null
        keys.onSectionShortcut = { target ->
            if (activeItem != null) PlaybackService.stopPlayback()
            subStack.clear()
            section = target
            allSectionsOpen = false
        }
        keys.onHome = {
            if (activeItem != null) PlaybackService.stopPlayback()
            subStack.clear()
            section = TvSection.HOME
            allSectionsOpen = false
            focusedKey = "btn:resume"
        }
        keys.onOpenNotice = {
            val ev = NoticeWatcher.bannerEvent.value
            if (ev != null) {
                if (ev.isCall) NoticeWatcher.openPhoneApp(context, displayId)
                else NoticeWatcher.openMessagesApp(context, displayId)
                NoticeWatcher.clearBanner()
            }
        }
        keys.onEscape = {
            when {
                activeItem != null && dockVisible && playing -> dockVisible = false
                activeItem != null -> PlaybackService.stopPlayback()
                subStack.isNotEmpty() -> popSub()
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
        Box(Modifier.fillMaxSize()) {
            WindowsTvPlayer(
                displayId = displayId,
                clock = clock,
                dockVisible = dockVisible,
                interactionTick = interactionTick,
                focusedDockIndex = focusedDockIndex,
                onFocusDockIndex = { focusedDockIndex = it },
                onInteract = {
                    dockVisible = true
                    interactionTick++
                },
                onHideDock = { dockVisible = false },
                onClose = PlaybackService::stopPlayback
            )
            // A paused video can sit long enough for the screensaver too.
            if (TvScreensaver.on) FlipBoardSaver(titles, recentlyAdded.firstOrNull(), closeScreensaver)
        }
        return
    }

    TvScaledSurface {
        Box(Modifier.fillMaxSize().background(Win.Bg)) {
            // Full-bleed widescreen backdrop behind everything below the nav (stays visible in All sections too).
            val hero = remember(titles, unpluggedId) {
                if (unpluggedId != null) titles.sortedByDescending { it.id == unpluggedId }.firstOrNull()
                else titles.firstOrNull()
            }
            val bgArt = if (section == TvSection.HOME && currentSub == TvSubRoute.None) {
                hero?.backdrop
            } else {
                subBackdrop.first ?: hero?.backdrop
            }
            val bgPoster = if (section == TvSection.HOME && currentSub == TvSubRoute.None) {
                hero?.poster
            } else {
                subBackdrop.second ?: hero?.poster
            }
            if (bgArt != null || bgPoster != null) {
                Box(Modifier.fillMaxSize()) {
                    if (bgArt != null) {
                        BackdropImage(
                            session = session,
                            path = bgArt,
                            widthPx = 1920,
                            heightPx = 1080,
                            modifier = Modifier.fillMaxSize(),
                            fallback = Win.Bg
                        )
                    } else {
                        PosterImage(
                            session = session,
                            path = bgPoster,
                            maxHeightPx = 1080,
                            modifier = Modifier.fillMaxSize(),
                            fallback = Win.Bg,
                            alignment = Alignment.TopCenter
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(
                                0.0f to Color(0xBF0B1020),
                                0.42f to Color(0x730B1020),
                                0.78f to Color(0x1A0B1020),
                                1.0f to Color(0x330B1020)
                            )
                        )
                    )
                }
            }

            if (!allSectionsOpen) {
                // Active page area (120, 142, 1680 x 900). Direct swap avoids frozen Crossfade layers.
                Box(
                    Modifier.offset(x = 120.dp, y = 142.dp)
                        .size(1680.dp, 900.dp)
                ) {
                    val current: Any = if (currentSub != TvSubRoute.None) currentSub else section
                    run {
                        when (current) {
                            is TvSubRoute.BrowseAll -> WindowsBrowseAllPage(
                                session = session,
                                section = current.section,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onSelectLetter = { letter -> pushSub(TvSubRoute.BrowseItems(current.section, letter)) },
                                onBack = { popSub() }
                            )
                            is TvSubRoute.BrowseItems -> WindowsBrowseItemsPage(
                                session = session,
                                section = current.section,
                                letter = current.letter,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onOpenItem = ::openItem,
                                onBack = { popSub() }
                            )
                            is TvSubRoute.Movie -> WindowsMoviePage(
                                session = session,
                                movieId = current.id,
                                fallbackTitle = current.title,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onBackdropChanged = { art, poster -> subBackdrop = art to poster },
                                onPlay = ::startPlay,
                                onBack = { popSub() }
                            )
                            is TvSubRoute.Show -> WindowsShowPage(
                                session = session,
                                showId = current.id,
                                showTitle = current.title,
                                showPoster = current.poster,
                                showBackdrop = current.backdrop,
                                showSummary = current.summary,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onBackdropChanged = { art, poster -> subBackdrop = art to poster },
                                onPlayEpisode = ::startPlay,
                                onBack = { popSub() }
                            )
                            is TvSubRoute.CollectionDetail -> WindowsCollectionDetailPage(
                                session = session,
                                collection = current.collection,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onBackdropChanged = { art, poster -> subBackdrop = art to poster },
                                onPlay = ::startPlay,
                                onOpenMovie = ::openItem,
                                onBack = { popSub() }
                            )
                            TvSection.HOME -> WindowsHomePage(
                                displayId = displayId,
                                session = session,
                                titles = titles,
                                recentlyAdded = recentlyAdded,
                                serverName = serverName,
                                unpluggedId = unpluggedId,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onPlay = ::startPlay,
                                onOpenLibrary = {
                                    subStack.clear()
                                    section = TvSection.LIBRARY
                                }
                            )
                            TvSection.APPS -> WindowsAppsPage(
                                displayId = displayId,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it }
                            )
                            TvSection.SPORTS -> WindowsSportsPage(
                                displayId = displayId,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it }
                            )
                            TvSection.LIBRARY -> WindowsLibraryPage(
                                session = session,
                                sections = sections,
                                continueItems = titles,
                                tabKind = libraryTabKind,
                                onTabKindChange = { libraryTabKind = it },
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onBackdropChanged = { art, poster -> subBackdrop = art to poster },
                                onOpenBrowseAll = { sec -> pushSub(TvSubRoute.BrowseAll(sec)) },
                                onOpenItem = ::openItem,
                                onPlayEpisode = ::startPlay
                            )
                            TvSection.INFO -> WindowsInformationPage(
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it }
                            )
                            TvSection.COLLECTIONS -> WindowsCollectionsPage(
                                session = session,
                                sections = sections,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onBackdropChanged = { art, poster -> subBackdrop = art to poster },
                                onOpenCollection = { col -> pushSub(TvSubRoute.CollectionDetail(col)) }
                            )
                            TvSection.SETTINGS -> WindowsSettingsPage(
                                serverName = serverName,
                                focusedKey = focusedKey,
                                onFocusKey = { focusedKey = it },
                                onPreviewScreensaver = { TvScreensaver.on = true },
                                onPreviewOpening = { openingOpen = true },
                                onQuit = onQuit
                            )
                            is TvSection -> TvSectionPlaceholder(current)
                            else -> TvSectionPlaceholder(section)
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = allSectionsOpen,
                enter = fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.92f),
                exit = fadeOut(tween(180)) + scaleOut(tween(200), targetScale = 0.95f)
            ) {
                AllSectionsGrid(
                    focusedSection = focusedAllSection,
                    session = session,
                    continueItems = titles,
                    recentlyAdded = recentlyAdded,
                    onFocusSection = { focusedAllSection = it },
                    onSelectSection = { target ->
                        subStack.clear()
                        section = target
                        allSectionsOpen = false
                    }
                )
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
                    subStack.clear()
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

            // Spec 6.1: TV opening animation (ring and section windows glide in).
            if (openingOpen) {
                WindowsOpeningOverlay(
                    leafPct = leaf?.takeIf { it.charging }?.startPct?.toInt(),
                    clock = clock,
                    onFinish = { openingOpen = false }
                )
            }

            // Spec 5.11: TV idle screensaver layer inside TvActivity/TvPresentation.
            if (TvScreensaver.on) FlipBoardSaver(titles, recentlyAdded.firstOrNull(), closeScreensaver)

            // Spec 9.4: Non-focusable 5 s slide-in bar at top right when a text or call arrives.
            val activeBanner = banner
            if (activeBanner != null) {
                TvNoticeBar(
                    event = activeBanner,
                    clock = clock,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = (-32).dp, y = 24.dp),
                    onClick = {
                        if (activeBanner.isCall) NoticeWatcher.openPhoneApp(context, displayId)
                        else NoticeWatcher.openMessagesApp(context, displayId)
                        NoticeWatcher.clearBanner()
                    }
                )
            }
        }
    }
}

@Composable
private fun TvNoticeBar(
    event: NoticeBannerEvent,
    clock: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .height(116.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Win.Nav)
            .winFocusRing(true, radiusDp = 18)
            .winInteractive("notice:${event.id}", onFocus = {}, onClick = onClick)
            .padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WinText(event.senderName, size = 30, weight = FontWeight.Bold)
            WinText(event.subtitle, size = 18, color = Win.Sub)
        }
        WinText("M Open", size = 18, color = Win.Focus, weight = FontWeight.SemiBold)
        ClockRing(clock = clock, diameterDp = 92, progress = 1f, ringColor = Win.Focus)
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
