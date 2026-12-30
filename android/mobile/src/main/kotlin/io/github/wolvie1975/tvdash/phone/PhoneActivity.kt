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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import io.github.wolvie1975.tvdash.bridge.CollectionRecord
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.SeasonRecord
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.phone.metro.*
import io.github.wolvie1975.tvdash.playback.PlaybackService
import io.github.wolvie1975.tvdash.tv.TvPresentation
import io.github.wolvie1975.tvdash.under.UnderTvScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val openSans = FontFamily(Font(R.font.open_sans))

private sealed interface PhoneRoute {
    data object Start : PhoneRoute
    data object Library : PhoneRoute
    data class BrowseAll(val section: LibrarySection) : PhoneRoute
    data class Letters(val section: LibrarySection) : PhoneRoute
    data class LetterOpen(val section: LibrarySection, val letter: String) : PhoneRoute
    data class Movie(val id: String, val title: String) : PhoneRoute
    data class Show(val id: String, val title: String, val poster: String?, val summary: String?) : PhoneRoute
    data class Season(val showTitle: String, val season: SeasonRecord) : PhoneRoute
    data class Collections(val section: LibrarySection) : PhoneRoute
    data class CollectionDetail(val collection: CollectionRecord) : PhoneRoute
    data object Apps : PhoneRoute
    data object Info : PhoneRoute
    data object Settings : PhoneRoute
}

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
            val stack = remember { mutableStateListOf<PhoneRoute>(PhoneRoute.Start) }
            val currentRoute = stack.lastOrNull() ?: PhoneRoute.Start

            fun push(route: PhoneRoute) {
                stack.add(route)
            }

            fun pop() {
                if (stack.size > 1) stack.removeAt(stack.lastIndex)
            }

            fun goTab(tab: MetroTab) {
                stack.clear()
                when (tab) {
                    MetroTab.HOME -> stack.add(PhoneRoute.Start)
                    MetroTab.LIBRARY -> {
                        stack.add(PhoneRoute.Start)
                        stack.add(PhoneRoute.Library)
                    }
                    MetroTab.APPS -> {
                        stack.add(PhoneRoute.Start)
                        stack.add(PhoneRoute.Apps)
                    }
                    MetroTab.INFO -> {
                        stack.add(PhoneRoute.Start)
                        stack.add(PhoneRoute.Info)
                    }
                }
            }

            fun openLibraryItem(item: LibraryItem) {
                if (item.kind == "show") {
                    push(PhoneRoute.Show(item.id, item.title, item.poster, item.summary))
                } else {
                    push(PhoneRoute.Movie(item.id, item.title))
                }
            }

            fun openContinueDetail(item: ContinueItem) {
                if (item.kind == "show") {
                    push(PhoneRoute.Show(item.id, item.title, item.poster, null))
                } else {
                    push(PhoneRoute.Movie(item.id, item.title))
                }
            }

            LaunchedEffect(tvState) {
                when (tvState) {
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
                val showPlayer = activeItem != null && !isUnpluggedPaused(activeItem!!.id)
                BackHandler(enabled = !showPlayer && stack.size > 1) { pop() }

                val showBottomBar = hasLocalAccess && model.serverName != null && !showPlayer && currentRoute != PhoneRoute.Start
                val activeTab = when (currentRoute) {
                    PhoneRoute.Start -> MetroTab.HOME
                    PhoneRoute.Apps -> MetroTab.APPS
                    PhoneRoute.Info -> MetroTab.INFO
                    else -> MetroTab.LIBRARY
                }

                Column(Modifier.fillMaxSize().background(Metro.Bg).statusBarsPadding()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            !hasLocalAccess -> LocalAccessScreen(
                                request = { permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) },
                                settings = {
                                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                                }
                            )
                            showPlayer -> PlayerScreen(model, ::exitApp)
                            model.serverName == null -> SignInScreen(model, ::openPlexLink, ::exitApp)
                            else -> when (currentRoute) {
                                PhoneRoute.Start -> StartScreen(
                                    session = model.plexSession,
                                    serverName = model.serverName,
                                    titles = model.titles,
                                    busy = model.busy,
                                    error = model.error,
                                    tvOffSecondsLeft = tvOffSecondsLeft,
                                    resumePosition = model::resumePosition,
                                    onPlayContinue = model::play,
                                    onOpenDetail = ::openContinueDetail,
                                    onOpenLibrary = { push(PhoneRoute.Library) },
                                    onOpenApps = { push(PhoneRoute.Apps) },
                                    onOpenInfo = { push(PhoneRoute.Info) },
                                    onOpenSettings = { push(PhoneRoute.Settings) },
                                    onRefresh = model::refresh,
                                    onExit = ::exitApp
                                )
                                PhoneRoute.Library -> LibraryHubScreen(
                                    sections = model.sections,
                                    busy = model.busy,
                                    error = model.error,
                                    onOpenSection = { push(PhoneRoute.BrowseAll(it)) },
                                    onOpenCollections = { push(PhoneRoute.Collections(it)) },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.BrowseAll -> BrowseAllScreen(
                                    session = model.plexSession,
                                    section = currentRoute.section,
                                    onOpenItem = ::openLibraryItem,
                                    onOpenLetters = { push(PhoneRoute.Letters(currentRoute.section)) },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.Letters -> LettersScreen(
                                    session = model.plexSession,
                                    section = currentRoute.section,
                                    onSelectLetter = { push(PhoneRoute.LetterOpen(currentRoute.section, it)) },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.LetterOpen -> LetterOpenScreen(
                                    session = model.plexSession,
                                    section = currentRoute.section,
                                    letter = currentRoute.letter,
                                    onOpenItem = ::openLibraryItem,
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.Movie -> MovieDetailScreen(
                                    session = model.plexSession,
                                    movieId = currentRoute.id,
                                    fallbackTitle = currentRoute.title,
                                    onPlay = model::playAt,
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.Show -> ShowDetailScreen(
                                    session = model.plexSession,
                                    showId = currentRoute.id,
                                    showTitle = currentRoute.title,
                                    showPoster = currentRoute.poster,
                                    showSummary = currentRoute.summary,
                                    onOpenSeason = { push(PhoneRoute.Season(currentRoute.title, it)) },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.Season -> SeasonScreen(
                                    session = model.plexSession,
                                    showTitle = currentRoute.showTitle,
                                    season = currentRoute.season,
                                    onPlayEpisode = model::playAt,
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.Collections -> CollectionsScreen(
                                    session = model.plexSession,
                                    section = currentRoute.section,
                                    onOpenCollection = { push(PhoneRoute.CollectionDetail(it)) },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                is PhoneRoute.CollectionDetail -> CollectionDetailScreen(
                                    session = model.plexSession,
                                    collection = currentRoute.collection,
                                    onOpenItem = ::openLibraryItem,
                                    onPlayItem = { item ->
                                        val c = ContinueItem(
                                            id = item.id,
                                            kind = item.kind,
                                            title = item.title,
                                            subtitle = item.year?.toString(),
                                            episodeLabel = item.episodeLabel,
                                            durationMs = item.durationMs,
                                            resumeMs = item.resumeMs,
                                            poster = item.poster
                                        )
                                        model.playAt(c, item.resumeMs.toLong())
                                    },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                PhoneRoute.Apps -> AppsPlaceholderScreen(::pop, ::exitApp)
                                PhoneRoute.Info -> InfoPlaceholderScreen(::pop, ::exitApp)
                                PhoneRoute.Settings -> SettingsScreen(
                                    serverName = model.serverName,
                                    onRefresh = {
                                        model.refresh()
                                        goTab(MetroTab.HOME)
                                    },
                                    onSignOut = {
                                        model.signOut()
                                        goTab(MetroTab.HOME)
                                    },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                            }
                        }
                    }
                    if (showBottomBar) {
                        MetroBottomBar(current = activeTab, onSelect = ::goTab)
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

    private fun exitApp() {
        cancelTvOffCountdown()
        dismissPresentation()
        PlaybackService.pauseAndSave()
        stopService(Intent(this, PlaybackService::class.java))
        finishAndRemoveTask()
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
            exitApp()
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
        MetroText("connect to plex", size = 28, weight = FontWeight.Light)
        MetroText("Allow local network access so tvdash can find and play from your Plex server.", color = Metro.Soft)
        MetroTile("allow local network", background = Metro.Accent, modifier = Modifier.fillMaxWidth().height(56.dp), onClick = request)
        MetroTile("open app settings", background = Metro.Tile, modifier = Modifier.fillMaxWidth().height(56.dp), onClick = settings)
    }
}

@UnstableApi
@Composable
private fun SignInScreen(model: PhoneModel, openLink: () -> Boolean, onExit: () -> Unit) {
    var browserError by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        MetroHeader(title = "sign in", onExit = onExit)
        Column(Modifier.padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val code = model.signInCode
            when {
                code != null -> {
                    MetroText("Enter this code at plex.tv/link.", color = Metro.Soft)
                    MetroText(code.code, size = 40, weight = FontWeight.Light)
                    MetroTile("open plex.tv/link", background = Metro.Accent, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        browserError = !openLink()
                    }
                    MetroTile("cancel", background = Metro.Tile, modifier = Modifier.fillMaxWidth().height(56.dp), onClick = model::cancelSignIn)
                    if (browserError) MetroText("Open plex.tv/link in a browser.", color = Metro.Soft)
                }
                model.busy -> MetroText("Connecting to Plex…", color = Metro.Soft)
                else -> {
                    model.error?.let { MetroText(it, color = Metro.Advisory) }
                    if (model.hasSavedSignIn) {
                        MetroTile("retry plex connection", background = Metro.Accent, modifier = Modifier.fillMaxWidth().height(56.dp), onClick = model::retry)
                        MetroTile("clear saved sign-in", background = Metro.Tile, modifier = Modifier.fillMaxWidth().height(56.dp), onClick = model::signOut)
                    } else {
                        MetroTile("get plex sign-in code", background = Metro.Accent, modifier = Modifier.fillMaxWidth().height(56.dp), onClick = model::beginSignIn)
                    }
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun PlayerScreen(model: PhoneModel, onExit: () -> Unit) {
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
        Modifier.fillMaxSize().background(Color.Black).navigationBarsPadding().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.background(Metro.Tile).clickable(role = Role.Button, onClick = model::returnToList)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) { MetroText("‹ back", size = 14, color = Metro.Accent, weight = FontWeight.SemiBold) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MetroText(item.title, size = 17, weight = FontWeight.SemiBold, maxLines = 1)
                streamMode?.let { MetroText(it, size = 12, color = Metro.Soft, maxLines = 1) }
            }
            ExitButton(onExit)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val failure = model.error ?: playbackError
            if (failure != null || model.busy) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetroText(failure ?: "Opening title…", color = Metro.Soft)
                    if (!model.busy) {
                        Box(
                            Modifier.background(Metro.Accent).clickable(role = Role.Button, onClick = model::retryPlayback)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) { MetroText("retry playback", size = 15) }
                    }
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
                SmallControl("−10 s") { PlaybackService.seekBy(-10_000) }
                SmallControl(if (playing) "pause" else "play", primary = true, action = PlaybackService::togglePlayPause)
                SmallControl("+30 s") { PlaybackService.seekBy(30_000) }
                BasicText(
                    formatTimeMs(position),
                    style = TextStyle(color = Metro.Text, fontSize = 15.sp, fontFamily = openSans)
                )
            }
        }
        if (reportFailed) MetroText("Could not save progress to Plex.", size = 13, color = Metro.Advisory)
    }
}

@Composable
private fun SmallControl(label: String, primary: Boolean = false, action: () -> Unit) {
    Box(
        Modifier.background(if (primary) Metro.Accent else Metro.Tile)
            .clickable(role = Role.Button, onClick = action)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { MetroText(label, size = 14) }
}
