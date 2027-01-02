package io.github.wolvie1975.tvdash.phone

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.bridge.CollectionRecord
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.SeasonRecord
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import io.github.wolvie1975.tvdash.display.TvReturnNotification
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.display.openTvActivity
import io.github.wolvie1975.tvdash.phone.metro.*
import io.github.wolvie1975.tvdash.playback.PlaybackService
import io.github.wolvie1975.tvdash.saver.FlipClockSaver
import io.github.wolvie1975.tvdash.saver.TvScreensaver
import io.github.wolvie1975.tvdash.under.UnderTvScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    data object Sports : PhoneRoute
    data object Settings : PhoneRoute
}

@UnstableApi
class PhoneActivity : ComponentActivity() {
    private lateinit var model: PhoneModel
    private val pendingRoute = kotlinx.coroutines.flow.MutableStateFlow<PhoneRoute?>(null)
    private var hasLocalAccess by mutableStateOf(false)
    private var serviceStarted = false
    private var isInPip by mutableStateOf(false)
    private var tvOffSecondsLeft by mutableStateOf<Int?>(null)
    private var tvOffJob: Job? = null

    private fun forwardIfOnExternalDisplay(): Boolean {
        val currentDisplayId = display?.displayId ?: return false
        if (currentDisplayId == Display.DEFAULT_DISPLAY) return false
        openTvActivity(this, currentDisplayId)
        finish()
        return true
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocalAccess = granted
        model.setNetworkAccess(granted)
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val tv = DisplayWatcher.externalDisplay() ?: return@registerForActivityResult
            TvReturnNotification.show(this, tv.displayId)
        }
    }

    private fun maybeRequestReturnNotificationPermission() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("tvdash_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("asked_return_notif_perm", false)) return
        prefs.edit().putBoolean("asked_return_notif_perm", true).apply()
        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (forwardIfOnExternalDisplay()) return
        DisplayWatcher.start(this)
        AppSettings.init(this)
        InfoStore.init(this)
        ensurePlaybackService()
        io.github.wolvie1975.tvdash.data.StreamingApps.onLaunchedOnTv = {
            PlaybackService.pauseAndSave()
        }
        model = ViewModelProvider(this)[PhoneModel::class.java]
        lifecycleScope.launch {
            while (true) {
                InfoStore.refresh()
                delay(10 * 60 * 1000L)
            }
        }

        setContent {
            val tvState by DisplayWatcher.state.collectAsStateWithLifecycle()
            val activeItem by PlaybackService.activeItem.collectAsStateWithLifecycle()
            val playing by PlaybackService.isPlaying.collectAsStateWithLifecycle()
            val stack = remember {
                val list = mutableStateListOf<PhoneRoute>(PhoneRoute.Start)
                widgetRoute(intent)?.takeIf { it != PhoneRoute.Start }?.let(list::add)
                list
            }
            val newWidgetRoute by pendingRoute.collectAsStateWithLifecycle()
            LaunchedEffect(newWidgetRoute) {
                val r = newWidgetRoute ?: return@LaunchedEffect
                stack.clear()
                stack.add(PhoneRoute.Start)
                if (r != PhoneRoute.Start) stack.add(r)
                pendingRoute.value = null
            }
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
                when (val s = tvState) {
                    is TvState.Connected -> {
                        cancelTvOffCountdown()
                        maybeRequestReturnNotificationPermission()
                        TvReturnNotification.show(this@PhoneActivity, s.displayId)
                        showOnTv()
                    }
                    TvState.None -> {
                        TvReturnNotification.cancel(this@PhoneActivity)
                        startTvOffCheck()
                    }
                }
            }

            LaunchedEffect(playing) {
                if (playing) cancelTvOffCountdown()
            }

            // Keep the Home Screen widget snapshot warm without overwriting good data during startup/reconnect.
            val weather by InfoStore.weather.collectAsStateWithLifecycle()
            val leaf by InfoStore.leaf.collectAsStateWithLifecycle()
            val todaySports by io.github.wolvie1975.tvdash.data.SportsStore.today.collectAsStateWithLifecycle()
            val appSettings by AppSettings.state.collectAsStateWithLifecycle()
            LaunchedEffect(appSettings.sportsDbUrl) {
                if (appSettings.sportsDbUrl.isNotBlank()) {
                    io.github.wolvie1975.tvdash.data.SportsStore.refresh(0)
                }
            }
            LaunchedEffect(model.serverName, model.titles, model.libraryNewCount, weather, leaf, todaySports) {
                val existing = io.github.wolvie1975.tvdash.widget.TvdashWidgetStore.load(this@PhoneActivity)
                val nowMs = System.currentTimeMillis()
                val nowEpochSecs = nowMs / 1000L
                val top = model.titles.firstOrNull()
                val w = weather
                val l = leaf
                val leafPct = l?.takeIf { it.charging }?.let {
                    io.github.wolvie1975.tvdash.widget.WidgetTileRules.estimateLeafPct(
                        startPct = it.startPct.toInt(),
                        targetPct = it.targetPct.toInt(),
                        totalMinutes = it.minutesLeft,
                        stopAtEpochSecs = it.stopAtEpochSecs,
                        nowEpochSecs = nowEpochSecs
                    )
                }
                val baseSnap = existing.copy(
                    signedIn = existing.signedIn || model.serverName != null,
                    leafCharging = l?.charging ?: existing.leafCharging,
                    leafPct = if (l != null) leafPct else existing.leafPct,
                    leafFetchedAtMs = if (l != null) nowMs else existing.leafFetchedAtMs,
                    weatherTemp = if (w != null) kotlin.math.round(w.temperature).toInt() else existing.weatherTemp,
                    weatherLabel = if (w != null) io.github.wolvie1975.tvdash.data.WeatherIcons.shortLabel(w.glyph) else existing.weatherLabel,
                    weatherGlyph = if (w != null) w.glyph else existing.weatherGlyph,
                    weatherFetchedAtMs = if (w != null) nowMs else existing.weatherFetchedAtMs,
                    liveGamesCount = if (todaySports.fetchedAtMs > 0L) todaySports.liveCount else existing.liveGamesCount,
                    todayGamesCount = if (todaySports.fetchedAtMs > 0L) todaySports.todayCount else existing.todayGamesCount,
                    gamesDayIso = if (todaySports.fetchedAtMs > 0L) todaySports.fetchedDayIso else existing.gamesDayIso,
                    gamesFetchedAtMs = if (todaySports.fetchedAtMs > 0L) todaySports.fetchedAtMs else existing.gamesFetchedAtMs,
                    libraryNewCount = if (model.serverName != null) model.libraryNewCount else existing.libraryNewCount,
                    libraryFetchedAtMs = if (model.serverName != null) nowMs else existing.libraryFetchedAtMs
                )
                if (model.serverName != null && top != null) {
                    val left = top.durationMs?.takeIf { it > 0u }?.let { dur ->
                        val mins = ((dur.toLong() - top.resumeMs.toLong()).coerceAtLeast(0L) / 60_000L)
                        if (mins >= 60) "${mins / 60} h ${mins % 60} m left" else "$mins min left"
                    } ?: top.subtitle.orEmpty()
                    val more = model.titles.drop(1).take(io.github.wolvie1975.tvdash.widget.WidgetPosters.COUNT).map {
                        io.github.wolvie1975.tvdash.widget.WidgetTitle.from(it, model.resumePosition(it))
                    }
                    io.github.wolvie1975.tvdash.widget.TvdashWidgetStore.save(
                        this@PhoneActivity,
                        baseSnap.copy(
                            signedIn = true,
                            upNextTitle = top.title,
                            upNextMeta = left,
                            moreTitles = more
                        )
                    )
                    val session = model.plexSession
                    if (session != null) {
                        val newPosters = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            io.github.wolvie1975.tvdash.widget.WidgetPosters.sync(this@PhoneActivity, session, more)
                        }
                        if (newPosters) {
                            io.github.wolvie1975.tvdash.widget.TvdashWidgetProvider.refreshAll(this@PhoneActivity)
                        }
                        val artPath = top.backdrop ?: top.poster
                        if (!artPath.isNullOrBlank()) {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val bytes = runCatching {
                                    if (top.backdrop != null) session.backdropBytes(artPath, 720u, 405u)
                                    else session.posterBytes(artPath, 480u)
                                }.getOrNull()
                                if (bytes != null && bytes.isNotEmpty()) {
                                    java.io.File(filesDir, "widget_bg.jpg").writeBytes(bytes)
                                }
                            }
                            io.github.wolvie1975.tvdash.widget.TvdashWidgetProvider.refreshAll(this@PhoneActivity)
                        }
                    }
                } else if (baseSnap != existing) {
                    io.github.wolvie1975.tvdash.widget.TvdashWidgetStore.save(
                        this@PhoneActivity,
                        baseSnap
                    )
                }
            }

            val connected = tvState as? TvState.Connected
            val underTv = connected != null && hasLocalAccess
            val showPlayer = !underTv && activeItem != null && !isUnpluggedPaused(activeItem!!.id)

            // The phone turns into the clock under the TV's flip board while the screensaver is on (UI spec 5.11).
            val flipClock = underTv && TvScreensaver.on

            // Keep the phone's system bars accessible while the TV is connected so the user can
            // freely pull down notifications, go Home, or switch apps without pausing the TV.
            LaunchedEffect(underTv, showPlayer, flipClock) {
                requestedOrientation = when {
                    underTv -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    showPlayer -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
                    else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                if (underTv) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    setImmersiveBars(flipClock)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    if (!showPlayer) setImmersiveBars(false)
                }
            }

            if (flipClock) {
                FlipClockSaver(onWake = { TvScreensaver.on = false })
            } else if (underTv && connected != null) {
                UnderTvScreen(
                    tvState = connected,
                    busy = model.busy,
                    error = model.error,
                    onRetry = model::retry,
                    onShowOnTv = ::showOnTv
                )
            } else {
                BackHandler(enabled = !showPlayer && stack.size > 1) { pop() }

                val showBottomBar = hasLocalAccess && model.serverName != null && !showPlayer && currentRoute != PhoneRoute.Start
                val activeTab = when (currentRoute) {
                    PhoneRoute.Start -> MetroTab.HOME
                    PhoneRoute.Apps -> MetroTab.APPS
                    PhoneRoute.Info -> MetroTab.INFO
                    else -> MetroTab.LIBRARY
                }

                Column(
                    Modifier.fillMaxSize().background(Metro.Bg)
                        .then(if (showPlayer) Modifier else Modifier.statusBarsPadding())
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            !hasLocalAccess -> LocalAccessScreen(
                                request = { permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) },
                                settings = {
                                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                                }
                            )
                            showPlayer -> MetroPlayerScreen(
                                session = model.plexSession,
                                titles = model.titles,
                                busy = model.busy,
                                error = model.error,
                                isInPip = isInPip,
                                onRetry = model::retryPlayback,
                                onBack = model::returnToList,
                                onPlayAnother = model::play,
                                onEnterPip = ::enterPip,
                                onExit = ::exitApp,
                                onLandscapeChanged = ::setImmersiveBars
                            )
                            model.serverName == null -> SignInScreen(model, ::openPlexLink, ::exitApp)
                            else -> when (currentRoute) {
                                PhoneRoute.Start -> StartScreen(
                                    session = model.plexSession,
                                    serverName = model.serverName,
                                    titles = model.titles,
                                    libraryNewCount = model.libraryNewCount,
                                    busy = model.busy,
                                    error = model.error,
                                    tvOffSecondsLeft = tvOffSecondsLeft,
                                    resumePosition = model::resumePosition,
                                    onPlayContinue = model::play,
                                    onOpenDetail = ::openContinueDetail,
                                    onOpenLibrary = { push(PhoneRoute.Library) },
                                    onOpenApps = { push(PhoneRoute.Apps) },
                                    onOpenInfo = { push(PhoneRoute.Info) },
                                    onOpenSports = { push(PhoneRoute.Sports) },
                                    onOpenSettings = { push(PhoneRoute.Settings) },
                                    onRefresh = model::refresh,
                                    onRefreshLibraryCount = { model.refreshLibraryCountIfStale() },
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
                                            poster = item.poster,
                                            backdrop = null
                                        )
                                        model.playAt(c, item.resumeMs.toLong())
                                    },
                                    onBack = ::pop,
                                    onExit = ::exitApp
                                )
                                PhoneRoute.Apps -> AppsScreen(::pop, ::exitApp)
                                PhoneRoute.Info -> InformationScreen(::pop, ::exitApp)
                                PhoneRoute.Sports -> ScoreboardScreen(::pop, ::exitApp)
                                PhoneRoute.Settings -> MetroSettingsScreen(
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (forwardIfOnExternalDisplay()) return
        setIntent(intent)
        widgetRoute(intent)?.let { pendingRoute.value = it }
    }

    /** The page a tap on the widget asks for, or null when the intent isn't from the widget. */
    private fun widgetRoute(intent: Intent?): PhoneRoute? = when (intent?.getStringExtra("tvdash_route")) {
        null -> null
        "info" -> PhoneRoute.Info
        "sports" -> PhoneRoute.Sports
        "library" -> PhoneRoute.Library
        "apps" -> PhoneRoute.Apps
        "title" -> {
            val id = intent.getStringExtra("tvdash_title_id").orEmpty()
            val name = intent.getStringExtra("tvdash_title_name").orEmpty()
            when {
                id.isEmpty() -> PhoneRoute.Start
                intent.getStringExtra("tvdash_title_kind") == "show" ->
                    PhoneRoute.Show(id, name, intent.getStringExtra("tvdash_title_poster"), null)
                else -> PhoneRoute.Movie(id, name)
            }
        }
        else -> PhoneRoute.Start
    }

    override fun onResume() {
        super.onResume()
        ensurePlaybackService()
        hasLocalAccess = checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        model.setNetworkAccess(hasLocalAccess)
    }

    private fun ensurePlaybackService() {
        if (serviceStarted) return
        runCatching {
            startService(Intent(this, PlaybackService::class.java))
            serviceStarted = true
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip = isInPictureInPictureMode
    }

    override fun onStop() {
        if (!isChangingConfigurations && !isInPictureInPictureMode && DisplayWatcher.state.value is TvState.None) {
            PlaybackService.pauseAndSave()
        }
        super.onStop()
    }

    private fun enterPip(aspectW: Int, aspectH: Int) {
        val ratio = (aspectW.toFloat() / aspectH.coerceAtLeast(1).toFloat()).coerceIn(0.42f, 2.38f)
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .build()
        runCatching { enterPictureInPictureMode(params) }
    }

    private fun setImmersiveBars(immersive: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onDestroy() {
        io.github.wolvie1975.tvdash.data.StreamingApps.onLaunchedOnTv = null
        cancelTvOffCountdown()
        super.onDestroy()
    }

    internal fun exitApp() {
        cancelTvOffCountdown()
        TvReturnNotification.cancel(this)
        PlaybackService.pauseAndSave()
        stopService(Intent(this, PlaybackService::class.java))
        finishAndRemoveTask()
    }

    private fun isUnpluggedPaused(itemId: String): Boolean =
        PlaybackService.isUnpluggedBadgeVisible(itemId) && !PlaybackService.isPlaying.value

    private fun showOnTv() {
        val tv = DisplayWatcher.externalDisplay() ?: return
        openTvActivity(this, tv.displayId)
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
