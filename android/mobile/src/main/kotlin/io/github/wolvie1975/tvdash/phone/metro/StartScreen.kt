package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import io.github.wolvie1975.tvdash.playback.PlaybackService
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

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
    val others = ordered.drop(1)

    Column(
        Modifier.fillMaxSize()
            .background(Metro.Bg)
            .verticalScroll(rememberScrollState())
            .graphicsLayer {
                val p = introProgress.value
                alpha = p
                rotationY = (1f - p) * -18f
                translationY = (1f - p) * 24f
            }
            .padding(horizontal = Metro.Margin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Metro.Gap)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column {
                MetroText(clock, size = 56, weight = FontWeight.Light)
                MetroText(date.lowercase(Locale.ROOT), size = 15, color = Metro.Soft)
                if (tvOffSecondsLeft != null) {
                    Spacer(Modifier.height(4.dp))
                    MetroText("TV is off · closing (${tvOffSecondsLeft}s)", size = 13, color = Metro.Advisory)
                }
            }
            ExitButton(onExit)
        }

        error?.let { MetroText(it, size = 14, color = Metro.Advisory) }

        Spacer(Modifier.height(4.dp))

        // Big Resume tile
        if (hero != null) {
            val isUnplugged = hero.id == unpluggedId && PlaybackService.isUnpluggedBadgeVisible(hero.id)
            val resumeMs = if (isUnplugged && PlaybackService.activeItem.value?.id == hero.id) {
                PlaybackService.currentPosition()
            } else resumePosition(hero)
            val progress = hero.durationMs?.takeIf { it > 0u }?.let {
                (resumeMs.toFloat() / it.toFloat()).coerceIn(0f, 1f)
            } ?: 0f

            Box(
                Modifier.fillMaxWidth()
                    .height(176.dp)
                    .background(Metro.AccentTile)
                    .clickable(role = Role.Button) {
                        if (isUnplugged && PlaybackService.activeItem.value?.id == hero.id) {
                            PlaybackService.togglePlayPause()
                        } else {
                            onPlayContinue(hero)
                        }
                    }
            ) {
                Row(Modifier.fillMaxSize()) {
                    PosterImage(
                        session = session,
                        path = hero.poster,
                        maxHeightPx = 360,
                        modifier = Modifier.width(118.dp).fillMaxHeight()
                    )
                    Column(
                        Modifier.weight(1f).fillMaxHeight().padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            MetroText(
                                if (isUnplugged) "unplugged · paused" else "resume",
                                size = 12,
                                color = if (isUnplugged) Metro.Advisory else Metro.Text,
                                weight = FontWeight.SemiBold
                            )
                            MetroText(hero.title, size = 22, weight = FontWeight.Light, maxLines = 2)
                            val sub = listOfNotNull(hero.subtitle, hero.episodeLabel).joinToString(" · ")
                            if (sub.isNotBlank()) MetroText(sub, size = 13, color = Color(0xFFD8EBF5), maxLines = 1)
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MetroText(
                                if (resumeMs > 0) formatTimeMs(resumeMs) else "start",
                                size = 13,
                                color = Color(0xFFD8EBF5)
                            )
                            Box(
                                Modifier.clickable(role = Role.Button) { onOpenDetail(hero) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                MetroText("details", size = 12, color = Metro.Text, weight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (progress > 0f) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x44000000)))
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(4.dp).background(Metro.Text))
                }
            }
        } else {
            MetroTile(
                title = if (busy) "loading…" else "continue watching",
                subtitle = serverName ?: "Plex",
                background = Metro.Tile,
                modifier = Modifier.fillMaxWidth().height(120.dp),
                onClick = onRefresh
            )
        }

        // Spec 8.2: Texts (#00756B) & missed calls (#333333) row directly under the big tile,
        // only shown while there is something new. If only one has items, it fills the row.
        if (notices.unreadTexts > 0 || notices.missedCalls > 0) {
            Row(Modifier.fillMaxWidth().height(86.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
                if (notices.unreadTexts > 0) {
                    val subText = listOfNotNull(notices.latestTextSender, notices.latestTextTime).joinToString(" · ")
                    MetroTile(
                        title = "${notices.unreadTexts} text${if (notices.unreadTexts == 1) "" else "s"}",
                        subtitle = subText.ifBlank { "tap to open Messages" },
                        subtitleColor = Color(0xFFD5F0EC),
                        background = Color(0xFF00756B),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { NoticeWatcher.openMessagesApp(context) }
                    )
                }
                if (notices.missedCalls > 0) {
                    val subCall = listOfNotNull(notices.latestCaller, notices.latestCallTime).joinToString(" · ")
                    MetroTile(
                        title = "${notices.missedCalls} missed",
                        subtitle = subCall.ifBlank { "tap to open Phone" },
                        background = Metro.TileLight,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { NoticeWatcher.openPhoneApp(context) }
                    )
                }
            }
        }

        // Row: Continue watching (2..n) + Library
        Row(Modifier.fillMaxWidth().height(112.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            val next = others.firstOrNull()
            MetroTile(
                title = next?.title ?: "refresh",
                subtitle = if (next != null) {
                    if (others.size > 1) "continue · 1/${others.size}" else "continue watching"
                } else "check Plex",
                background = Metro.TileMid,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = { if (next != null) onOpenDetail(next) else onRefresh() }
            )
            MetroTile(
                title = "library",
                subtitle = libraryTile.subtitle,
                count = libraryTile.count,
                contentDescription = libraryTile.contentDescription,
                subtitleColor = Color(0xFFE0F4FC),
                background = Metro.Accent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenLibrary
            )
        }

        // More continue items if present
        if (others.size > 1) {
            Row(Modifier.fillMaxWidth().height(104.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
                others.drop(1).take(2).forEach { item ->
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .background(Metro.Tile)
                            .clickable(role = Role.Button) { onOpenDetail(item) }
                    ) {
                        Row(Modifier.fillMaxSize()) {
                            PosterImage(
                                session = session,
                                path = item.poster,
                                maxHeightPx = 220,
                                modifier = Modifier.width(68.dp).fillMaxHeight()
                            )
                            Column(
                                Modifier.weight(1f).padding(10.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                MetroText(item.title, size = 14, maxLines = 2)
                                val r = resumePosition(item)
                                if (r > 0) MetroText(formatTimeMs(r), size = 12, color = Metro.Soft)
                            }
                        }
                    }
                }
                if (others.size == 2) Spacer(Modifier.weight(1f))
            }
        }

        // Row: Apps + Info
        Row(Modifier.fillMaxWidth().height(100.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            MetroTile(
                title = "apps",
                subtitle = "streaming apps",
                background = Metro.Purple,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenApps
            )
            val w = weather
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val infoSub = if (w != null) {
                    "${w.temperature.roundToInt()}° · ${WeatherIcons.shortLabel(w.glyph)}"
                } else {
                    "weather · leaf"
                }
                MetroTile(
                    title = "information",
                    subtitle = infoSub,
                    subtitleEndPadding = if (w != null) 44.dp else 0.dp,
                    background = Metro.TileLight,
                    modifier = Modifier.fillMaxSize(),
                    onClick = onOpenInfo
                )
                if (w != null) {
                    val icon = WeatherIcons.resolve(w.glyph)
                    Image(
                        painter = painterResource(icon.drawableRes),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier.align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 8.dp)
                            .size(42.dp)
                    )
                }
            }
        }

        // Row: Sports (respecting Settings › Sports › Show games tile) + Settings
        Row(Modifier.fillMaxWidth().height(88.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            if (settings.showGamesTile) {
                MetroTile(
                    title = "sports",
                    subtitle = sportsTile.subtitle,
                    count = sportsTile.count,
                    contentDescription = sportsTile.contentDescription,
                    subtitleColor = Color(0xFFFADBD8),
                    background = Color(0xFFB13A30),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = onOpenSports
                )
            }
            MetroTile(
                title = "settings",
                subtitle = "account · playback",
                background = Metro.Tile,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenSettings
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}
