package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.bridge.ScoreboardGameInfo
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.SportsStore
import io.github.wolvie1975.tvdash.data.StreamingApps
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sportsDateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

@Composable
internal fun WindowsSportsPage(
    displayId: Int,
    focusedKey: String,
    onFocusKey: (String) -> Unit
) {
    val context = LocalContext.current
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val games by SportsStore.games.collectAsStateWithLifecycle()
    val busy by SportsStore.busy.collectAsStateWithLifecycle()
    val error by SportsStore.error.collectAsStateWithLifecycle()

    var dayOffset by remember { mutableIntStateOf(0) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var launchError by remember { mutableStateOf<String?>(null) }
    val dateLabel = remember(dayOffset) {
        LocalDate.now().plusDays(dayOffset.toLong()).format(sportsDateFmt)
    }
    val hasPassword = settings.sportsDbUrl.isNotBlank()

    // Refresh when day, password, or manual refresh changes, and auto-refresh every 60 s while games are live (else 10 min).
    LaunchedEffect(dayOffset, settings.sportsDbUrl, refreshTick) {
        if (!hasPassword) return@LaunchedEffect
        while (true) {
            SportsStore.refresh(dayOffset)
            val interval = if (SportsStore.liveCount > 0) 60_000L else 10 * 60_000L
            delay(interval)
        }
    }

    val watchServices = remember {
        StreamingApps.watchRules.mapNotNull { rule ->
            StreamingApps.catalog.firstOrNull { it.id == rule.appId }
        }
    }
    val featured = remember(games) {
        val live = games.filter { it.status == "live" || it.groupIsLive }
        (live.ifEmpty { games.filter { it.status != "final" } }).ifEmpty { games }.take(3)
    }
    val rest = remember(games, featured) {
        val ids = featured.map { it.key }.toSet()
        games.filter { it.key !in ids }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Top line: Scoreboard · date ‹ ›
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                WinText("Scoreboard", size = 44, weight = FontWeight.Bold, letterSpacingSp = -1.5f)
                WinTabButton("‹", active = false, focused = focusedKey == "sp:prev",
                    onFocus = { onFocusKey("sp:prev") }) { dayOffset-- }
                WinText(dateLabel, size = 24, color = Win.Sub, weight = FontWeight.Medium)
                WinTabButton("›", active = false, focused = focusedKey == "sp:next",
                    onFocus = { onFocusKey("sp:next") }) { dayOffset++ }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val liveCount = games.count { it.status == "live" || it.groupIsLive }
                WinText(
                    when {
                        busy && games.isEmpty() -> "Loading scores…"
                        liveCount > 0 -> "$liveCount live"
                        games.isNotEmpty() -> "${games.size} games"
                        else -> "MyNewsFeed SQL Server"
                    },
                    size = 20,
                    color = if (liveCount > 0) Win.Live else Win.Muted,
                    weight = if (liveCount > 0) FontWeight.SemiBold else FontWeight.Normal
                )
                if (hasPassword) {
                    WinTabButton(
                        label = if (busy) "Refreshing…" else "↻ Refresh",
                        active = false,
                        focused = focusedKey == "sp:refresh",
                        onFocus = { onFocusKey("sp:refresh") }
                    ) { refreshTick++ }
                }
            }
        }

        launchError?.let { WinText(it, size = 20, color = Win.Live) }
        error?.let { WinText(it, size = 20, color = Win.Live) }

        if (!hasPassword) {
            Column(
                Modifier.fillMaxWidth().winGlass(18).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WinText("Enter SQL Server password in Settings", size = 26, weight = FontWeight.SemiBold)
                WinText(
                    "Open Settings › Accounts › MyNewsFeed scores to enter your database password and load live scores.",
                    size = 20,
                    color = Win.Sub
                )
            }
        } else if (featured.isNotEmpty()) {
            // Featured large windows (up to 3 live/next games).
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                featured.forEach { game ->
                    val watchApp = StreamingApps.matchWatchApp(game.broadcasts)
                        ?.takeIf { it.id in settings.enabledWatchServices }
                    FeaturedGameCard(
                        game = game,
                        watchAppName = watchApp?.name,
                        focused = focusedKey == "game:${game.key}",
                        modifier = Modifier.weight(1f),
                        onFocus = { onFocusKey("game:${game.key}") },
                        onWatch = {
                            if (watchApp != null) {
                                launchError = StreamingApps.launchOnDisplay(context, watchApp, displayId)
                            }
                        }
                    )
                }
            }

            if (rest.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().winGlass(18).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    WinText("More games", size = 20, color = Win.Sub, weight = FontWeight.SemiBold)
                    rest.chunked(3).forEach { rowGames ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            rowGames.forEach { game ->
                                CompactGameCard(
                                    game = game,
                                    modifier = Modifier.weight(1f),
                                    focused = focusedKey == "game:${game.key}",
                                    onFocus = { onFocusKey("game:${game.key}") },
                                    onClick = {
                                        val watch = StreamingApps.matchWatchApp(game.broadcasts)
                                            ?.takeIf { it.id in settings.enabledWatchServices }
                                        if (watch != null) {
                                            launchError = StreamingApps.launchOnDisplay(context, watch, displayId)
                                        }
                                    }
                                )
                            }
                            repeat(3 - rowGames.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        } else if (!busy && error == null) {
            Column(
                Modifier.fillMaxWidth().winGlass(18).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WinText("No games scheduled for $dateLabel", size = 26, weight = FontWeight.SemiBold)
            }
        }

        // Five streaming watch services (spec 9.3).
        Column(
            Modifier.fillMaxWidth().winGlass(18).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WinText("Watch services", size = 20, color = Win.Sub, weight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                watchServices.forEachIndexed { idx, app ->
                    val installed = StreamingApps.isInstalled(context, app)
                    val k = "ws:${app.id}"
                    Column(
                        Modifier.weight(1f)
                            .height(124.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (installed) app.bgColor else Win.Window)
                            .winFocusRing(focusedKey == k, radiusDp = 14)
                            .winInteractive(
                                key = k,
                                onFocus = { onFocusKey(k) },
                                onClick = { launchError = StreamingApps.launchOnDisplay(context, app, displayId) }
                            )
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        WinText("${idx + 1}", size = 15, color = if (installed) app.fgColor.copy(alpha = 0.7f) else Win.Muted)
                        val logo = app.logoRes
                        if (logo != null) {
                            Image(
                                painter = painterResource(logo),
                                contentDescription = app.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().height(42.dp).alpha(if (installed) 1f else 0.5f)
                            )
                        } else {
                            WinText(app.name, size = 22, color = if (installed) app.fgColor else Win.Text, weight = FontWeight.Bold)
                        }
                        WinText(
                            if (installed) "Open on TV" else "Install",
                            size = 15,
                            color = if (installed) app.fgColor.copy(alpha = 0.85f) else Win.Focus
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedGameCard(
    game: ScoreboardGameInfo,
    watchAppName: String?,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onWatch: () -> Unit
) {
    val isLive = game.status == "live" || game.groupIsLive
    Column(
        modifier
            .height(250.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Win.Window)
            .winFocusRing(focused, radiusDp = 16)
            .winInteractive("game:${game.key}", onFocus = onFocus, onClick = onWatch)
    ) {
        Row(
            Modifier.fillMaxWidth()
                .height(40.dp)
                .background(if (isLive) Color(0x44E5484D) else Color(0x33A9B6C9))
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WinText(
                if (isLive) "● ${game.headerText.ifBlank { "Live" }}" else game.headerText.ifBlank { game.statusText },
                size = 17,
                color = if (isLive) Win.Live else Win.Text,
                weight = FontWeight.SemiBold,
                maxLines = 1
            )
            WinText(game.leagueLabel, size = 15, color = Win.Sub, maxLines = 1)
        }
        Column(
            Modifier.fillMaxSize().padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    WinText(game.awayName, size = 24, weight = if (game.awayLeading) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                    WinText(game.awayScore, size = 34, weight = if (game.awayLeading) FontWeight.Bold else FontWeight.Normal)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    WinText(game.homeName, size = 24, weight = if (game.homeLeading) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                    WinText(game.homeScore, size = 34, weight = if (game.homeLeading) FontWeight.Bold else FontWeight.Normal)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WinText(game.broadcasts.ifBlank { game.venue }, size = 16, color = Win.Muted, maxLines = 1, modifier = Modifier.weight(1f))
                if (watchAppName != null) {
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(Win.ButtonMain)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        WinText("Watch on $watchAppName", size = 16, color = Win.ButtonMainText, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactGameCard(
    game: ScoreboardGameInfo,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF232938))
            .winFocusRing(focused, radiusDp = 12)
            .winInteractive("game:${game.key}", onFocus = onFocus, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            WinText(game.leagueLabel, size = 14, color = Win.Muted)
            WinText(game.statusText.ifBlank { game.headerText }, size = 14, color = if (game.status == "live") Win.Live else Win.Sub)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            WinText(game.awayName, size = 18, weight = if (game.awayLeading) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            WinText(game.awayScore, size = 18, weight = if (game.awayLeading) FontWeight.Bold else FontWeight.Normal)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            WinText(game.homeName, size = 18, weight = if (game.homeLeading) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            WinText(game.homeScore, size = 18, weight = if (game.homeLeading) FontWeight.Bold else FontWeight.Normal)
        }
        if (game.broadcasts.isNotBlank()) {
            WinText(game.broadcasts, size = 13, color = Win.Focus, maxLines = 1)
        }
    }
}
