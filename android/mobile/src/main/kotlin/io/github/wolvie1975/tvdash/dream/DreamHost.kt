package io.github.wolvie1975.tvdash.dream

import android.app.AlarmManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.OptIn
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.connectPlex
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.DreamStyle
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.PlexCredentials
import io.github.wolvie1975.tvdash.data.SportsStore
import io.github.wolvie1975.tvdash.data.TileCounts
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import io.github.wolvie1975.tvdash.playback.PlaybackService
import io.github.wolvie1975.tvdash.widget.WidgetTileRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private data class DreamLibrary(
    val resume: List<DreamArt> = emptyList(),
    val recent: List<DreamArt> = emptyList(),
    val newCount: Int = 0
)

/** The time, to the minute. It changes as the minute does, on every screen that uses it. */
@Composable
internal fun rememberMinute(): ZonedDateTime {
    var now by remember { mutableStateOf(ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)
            // Never more than a second, so a change of time zone or clock shows at once.
            delay(minOf(1_000L, 60_000L - System.currentTimeMillis() % 60_000L))
        }
    }
    return now
}

/** The chosen screen saver with live data. Used by [TvdashDreamService] and by the preview in Settings, which sets [night]. */
@Composable
internal fun DreamHost(style: DreamStyle, night: Boolean? = null, onNight: (Boolean) -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    var session by remember { mutableStateOf<PlexSession?>(null) }
    var library by remember { mutableStateOf(DreamLibrary()) }

    LaunchedEffect(Unit) {
        while (true) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val s = session ?: openSession(context) ?: return@runCatching null
                    s to readLibrary(s)
                }.getOrNull()
            }
            if (loaded != null) {
                session = loaded.first
                library = loaded.second
            } else {
                // The server may have moved to another address, so look for it again next time.
                session = null
            }
            delay(if (loaded != null) 30 * 60_000L else 5 * 60_000L)
        }
    }

    val live = rememberDreamState(night)
    val state = remember(live, library) {
        live.copy(
            newInLibrary = TileCounts.formatCount(library.newCount),
            resume = library.resume,
            recent = library.recent
        )
    }
    LaunchedEffect(state.night) { onNight(state.night) }

    val large = style == DreamStyle.ART
    val loadArt: suspend (DreamArt) -> ImageBitmap? = { art -> readArt(session, art, large) }
    when (style) {
        DreamStyle.TILES -> TilesDream(state, loadArt)
        DreamStyle.ART -> ArtDream(state, loadArt)
        DreamStyle.DIAL -> DialDream(state)
    }
}

/** Weather, the Leaf, scores, counts and the alarm, kept fresh while it's on screen. The library is left empty. */
@Composable
internal fun rememberDreamState(night: Boolean?): DreamState {
    val context = LocalContext.current.applicationContext
    val settings by AppSettings.state.collectAsState()
    val weather by InfoStore.weather.collectAsState()
    val leaf by InfoStore.leaf.collectAsState()
    val today by SportsStore.today.collectAsState()
    val notices by NoticeWatcher.counts.collectAsState()
    val now = rememberMinute()

    LaunchedEffect(Unit) {
        while (true) {
            InfoStore.refresh()
            // The Leaf's percentage is worked out every minute. This only finds out when charging starts or ends.
            delay(10 * 60_000L)
        }
    }
    LaunchedEffect(settings.sportsDbUrl, settings.showSports) {
        while (settings.showSports && settings.sportsDbUrl.isNotBlank()) {
            SportsStore.refresh(0, todayOnly = true)
            delay(if (SportsStore.today.value.liveCount > 0) TileCounts.SPORTS_LIVE_REFRESH_MS else TileCounts.SPORTS_IDLE_REFRESH_MS)
        }
    }
    return remember(now, settings, weather, leaf, today, notices, night) {
        val w = weather
        val sports = if (!settings.showSports) null else TileCounts.sportsOnStart(
            hasAccount = settings.sportsDbUrl.isNotBlank(),
            liveCount = today.liveCount,
            todayCount = today.todayCount,
            fetchedAtMs = today.fetchedAtMs,
            fetchedDayIso = today.fetchedDayIso,
            failed = today.lastFetchFailed,
            nowMs = System.currentTimeMillis(),
            currentDayIso = TileCounts.todayIso(now.toLocalDate())
        )
        // No number means no scores that can be trusted, so no game either.
        val games = if (sports?.count != null) today.games else emptyList()
        val next = DreamRules.nextGame(games, now)
        val live = if (sports?.live == true) games.filter(SportsStore::isLive) else emptyList()
        DreamState(
            now = now,
            is24h = settings.timeFormat24h,
            temp = w?.temperature?.roundToInt(),
            weatherGlyph = w?.glyph,
            weatherLabel = WeatherIcons.shortLabel(w?.glyph),
            wet = w?.let { DreamRules.wetSpell(it.hourly, now, InfoStore.placeZone) },
            lowNext12h = w?.let { DreamRules.lowNext12h(it.hourly, now, InfoStore.placeZone) },
            tomorrow = w?.daily?.firstOrNull { it.dateIso == now.toLocalDate().plusDays(1).toString() },
            leaf = DreamRules.leaf(leaf, now) { info, secs ->
                WidgetTileRules.estimateLeafPct(
                    info.startPct.toInt(), info.targetPct.toInt(), info.minutesLeft, info.stopAtEpochSecs, secs
                )
            },
            sports = sports,
            liveGame = live.firstOrNull(),
            liveGames = live,
            nextGame = next?.first,
            nextGameAt = next?.second,
            texts = notices.unreadTexts,
            missedCalls = notices.missedCalls,
            alarmAt = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
                ?.let { Instant.ofEpochMilli(it).atZone(now.zone) }?.takeIf { it.isAfter(now) },
            night = night ?: DreamRules.isNight(now.toLocalTime())
        )
    }
}

/** tvdash's own connection while it's running, otherwise a new one from the saved account. */
@OptIn(UnstableApi::class)
private fun openSession(context: Context): PlexSession? {
    PlaybackService.plexSession.value?.let { return it }
    val credentials = PlexCredentials(context)
    val token = credentials.readToken() ?: return null
    return connectPlex(credentials.clientId(), token)
}

private fun readLibrary(session: PlexSession): DreamLibrary {
    val resume = session.continueWatching().mapNotNull { item ->
        val path = item.backdrop ?: return@mapNotNull null
        val length = item.durationMs?.toLong()?.takeIf { it > 0L }
        DreamArt(
            path = path,
            title = item.title,
            line = if (length != null) DreamRules.timeLeft(length, item.resumeMs.toLong()) else "Continue watching",
            progress = if (length != null && item.resumeMs > 0uL) item.resumeMs.toFloat() / length else null
        )
    }
    val recent = runCatching { session.recentlyAdded(12u) }.getOrDefault(emptyList())
        .mapNotNull { item -> item.backdrop?.let { DreamArt(it, item.title, "New in your library") } }
        .distinctBy { it.path }
    val since = System.currentTimeMillis() / 1000L - TileCounts.SEVEN_DAYS_SECS
    val count = runCatching { session.recentlyAddedCount(since).toInt() }.getOrDefault(0)
    return DreamLibrary(resume, recent, count)
}

private suspend fun readArt(session: PlexSession?, art: DreamArt, large: Boolean): ImageBitmap? {
    if (session == null) return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val bytes = if (large) session.backdropBytes(art.path, 2560u, 1440u) else session.backdropBytes(art.path, 1280u, 720u)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
}
