package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.SportsStore
import io.github.wolvie1975.tvdash.data.TileCounts
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import io.github.wolvie1975.tvdash.playback.PlaybackService
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val clockFmt = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val dateFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

@UnstableApi
@Composable
internal fun StartScreen(
    session: PlexSession?,
    serverName: String?,
    titles: List<ContinueItem>,
    libraryNewCount: Int,
    busy: Boolean,
    error: String?,
    tvOffSecondsLeft: Int?,
    resumePosition: (ContinueItem) -> Long,
    onPlayContinue: (ContinueItem) -> Unit,
    onOpenDetail: (ContinueItem) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenInfo: () -> Unit,
    onOpenSports: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onRefreshLibraryCount: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val notices by NoticeWatcher.counts.collectAsStateWithLifecycle()
    val settings by io.github.wolvie1975.tvdash.data.AppSettings.state.collectAsStateWithLifecycle()
    val todaySports by SportsStore.today.collectAsStateWithLifecycle()
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val recentlyAdded by PlaybackService.recentlyAdded.collectAsStateWithLifecycle()
    val unpluggedId by PlaybackService.unpluggedPausedItemId.collectAsStateWithLifecycle()
    var clock by remember { mutableStateOf(LocalTime.now().format(clockFmt)) }
    var date by remember { mutableStateOf(LocalDate.now().format(dateFmt)) }
    LaunchedEffect(Unit) {
        while (true) {
            clock = LocalTime.now().format(clockFmt)
            date = LocalDate.now().format(dateFmt)
            delay(15_000)
        }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(lifecycleOwner, settings.sportsDbUrl) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            onRefreshLibraryCount()
            if (settings.sportsDbUrl.isBlank()) return@repeatOnLifecycle
            while (true) {
                SportsStore.refresh(0)
                nowMs = System.currentTimeMillis()
                val intervalMs = if (SportsStore.today.value.liveCount > 0) {
                    TileCounts.SPORTS_LIVE_REFRESH_MS
                } else {
                    TileCounts.SPORTS_IDLE_REFRESH_MS
                }
                delay(intervalMs)
            }
        }
    }

    val libraryTile = remember(libraryNewCount, serverName) {
        TileCounts.libraryOnStart(libraryNewCount, serverName)
    }
    val sportsTile = remember(todaySports, settings.sportsDbUrl, nowMs, date) {
        TileCounts.sportsOnStart(
            hasAccount = settings.sportsDbUrl.isNotBlank(),
            liveCount = todaySports.liveCount,
            todayCount = todaySports.todayCount,
            fetchedAtMs = todaySports.fetchedAtMs,
            fetchedDayIso = todaySports.fetchedDayIso,
            failed = todaySports.lastFetchFailed,
            nowMs = nowMs,
            currentDayIso = TileCounts.todayIso()
        )
    }
    val introProgress = remember { Animatable(if (settings.startupAnimation) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (settings.startupAnimation) {
            introProgress.animateTo(1f, tween(durationMillis = 520, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)))
        }
    }

    val ordered = remember(titles, unpluggedId) {
        if (unpluggedId != null) titles.sortedByDescending { it.id == unpluggedId } else titles
    }
    val hero = ordered.firstOrNull()
    val heroUnplugged = hero != null && hero.id == unpluggedId && PlaybackService.isUnpluggedBadgeVisible(hero.id)
    val heroPausedHere = heroUnplugged && PlaybackService.activeItem.value?.id == hero?.id

    StartContent(
        session = session,
        serverName = serverName,
        clock = clock,
        date = date,
        tvOffSecondsLeft = tvOffSecondsLeft,
        busy = busy,
        error = error,
        hero = hero,
        heroUnplugged = heroUnplugged,
        heroResumeMs = when {
            hero == null -> 0L
            heroPausedHere -> PlaybackService.currentPosition()
            else -> resumePosition(hero)
        },
        others = ordered.drop(1),
        resumePosition = resumePosition,
        notices = notices,
        sports = sportsTile.takeIf { settings.showGamesTile },
        library = libraryTile,
        newestPoster = recentlyAdded.firstNotNullOfOrNull { it.poster },
        weather = weather,
        onPlayHero = {
            if (heroPausedHere) PlaybackService.togglePlayPause() else hero?.let(onPlayContinue)
        },
        onOpenDetail = onOpenDetail,
        onOpenTexts = { NoticeWatcher.openMessagesApp(context) },
        onOpenCalls = { NoticeWatcher.openPhoneApp(context) },
        onOpenLibrary = onOpenLibrary,
        onOpenApps = onOpenApps,
        onOpenInfo = onOpenInfo,
        onOpenSports = onOpenSports,
        onOpenSettings = onOpenSettings,
        onRefresh = onRefresh,
        onExit = onExit,
        modifier = Modifier.graphicsLayer {
            val p = introProgress.value
            alpha = p
            rotationY = (1f - p) * -18f
            translationY = (1f - p) * 24f
        }
    )
}
