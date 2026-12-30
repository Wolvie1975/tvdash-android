package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.SportsStore
import io.github.wolvie1975.tvdash.data.StreamingApps

@Composable
internal fun ScoreboardScreen(onBack: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val games by SportsStore.games.collectAsStateWithLifecycle()
    val busy by SportsStore.busy.collectAsStateWithLifecycle()
    val error by SportsStore.error.collectAsStateWithLifecycle()
    var launchError by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(settings.sportsDbUrl, refreshTick) {
        if (settings.sportsDbUrl.isNotBlank()) {
            SportsStore.refresh(0)
        }
    }

    val watchServices = remember {
        StreamingApps.watchRules.mapNotNull { rule ->
            StreamingApps.catalog.firstOrNull { it.id == rule.appId }
        }
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "scoreboard", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Metro.Margin),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            if (settings.sportsDbUrl.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val liveCount = games.count { it.status == "live" || it.groupIsLive }
                    MetroText(
                        when {
                            busy -> "refreshing…"
                            liveCount > 0 -> "$liveCount live"
                            games.isNotEmpty() -> "${games.size} games today"
                            else -> "today's games"
                        },
                        size = 13,
                        color = if (liveCount > 0) Color(0xFFFF8A95) else Metro.Soft
                    )
                    Box(
                        Modifier.background(Metro.TileMid)
                            .clickable(role = Role.Button) { refreshTick++ }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        MetroText(if (busy) "…" else "↻ refresh", size = 13, color = Metro.Accent, weight = FontWeight.SemiBold)
                    }
                }
            }
            error?.let { MetroText(it, size = 14, color = Metro.Advisory) }
            launchError?.let { MetroText(it, size = 14, color = Metro.Advisory) }

            if (settings.sportsDbUrl.isBlank()) {
                MetroTile(
                    title = "sql server password not set",
                    subtitle = "add it in settings › accounts › mynewsfeed scores",
                    background = Metro.Tile,
                    modifier = Modifier.fillMaxWidth().height(92.dp)
                )
            } else if (busy && games.isEmpty()) {
                MetroText("loading today's games…", size = 14, color = Metro.Soft)
            } else if (games.isNotEmpty()) {
                games.forEach { game ->
                    val isLive = game.status == "live" || game.groupIsLive
                    val watchApp = StreamingApps.matchWatchApp(game.broadcasts)
                        ?.takeIf { it.id in settings.enabledWatchServices }
                    Column(
                        Modifier.fillMaxWidth()
                            .background(if (isLive) Color(0xFF4C1D24) else Metro.Tile)
                            .clickable(enabled = watchApp != null, role = Role.Button) {
                                if (watchApp != null) launchError = StreamingApps.launchOnPhone(context, watchApp)
                            }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            MetroText(game.leagueLabel, size = 12, color = Metro.Soft)
                            MetroText(
                                if (isLive) "● ${game.headerText.ifBlank { "live" }}" else game.statusText.ifBlank { game.headerText },
                                size = 12,
                                color = if (isLive) Color(0xFFFF8A95) else Metro.Accent,
                                weight = FontWeight.SemiBold
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            MetroText(game.awayName, size = 16, weight = if (game.awayLeading) FontWeight.Bold else FontWeight.Normal)
                            MetroText(game.awayScore, size = 16, weight = if (game.awayLeading) FontWeight.Bold else FontWeight.Normal)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            MetroText(game.homeName, size = 16, weight = if (game.homeLeading) FontWeight.Bold else FontWeight.Normal)
                            MetroText(game.homeScore, size = 16, weight = if (game.homeLeading) FontWeight.Bold else FontWeight.Normal)
                        }
                        val meta = listOfNotNull(
                            game.broadcasts.takeIf { it.isNotBlank() },
                            watchApp?.let { "tap to watch on ${it.name}" }
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) {
                            MetroText(meta, size = 12, color = Metro.Soft)
                        }
                    }
                }
            } else {
                MetroTile(
                    title = "no games today",
                    subtitle = "check back later",
                    background = Metro.Tile,
                    modifier = Modifier.fillMaxWidth().height(76.dp)
                )
            }

            MetroText("watch services", size = 14, color = Metro.Soft)
            watchServices.forEach { app ->
                val installed = StreamingApps.isInstalled(context, app)
                Row(
                    Modifier.fillMaxWidth()
                        .height(68.dp)
                        .background(if (installed) app.bgColor else Metro.Tile)
                        .clickable(role = Role.Button) {
                            launchError = StreamingApps.launchOnPhone(context, app)
                        }
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetroText(app.name, size = 18, color = if (installed) app.fgColor else Metro.Text, weight = FontWeight.Bold)
                    MetroText(
                        if (installed) "open" else "install",
                        size = 13,
                        color = if (installed) app.fgColor.copy(alpha = 0.8f) else Metro.Accent
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
