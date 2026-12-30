package io.github.wolvie1975.tvdash.phone.metro

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.EpisodeRecord
import io.github.wolvie1975.tvdash.bridge.MovieInfo
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.SeasonRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun MovieDetailScreen(
    session: PlexSession?,
    movieId: String,
    fallbackTitle: String,
    onPlay: (ContinueItem, Long) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var detail by remember(movieId) { mutableStateOf<MovieInfo?>(null) }
    var loading by remember(movieId) { mutableStateOf(true) }
    var error by remember(movieId) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(session, movieId) {
        if (session == null) return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching { session.movieDetail(movieId) }
        }
        result.onSuccess { detail = it }.onFailure {
            Log.w("tvdash-detail", "movieDetail($movieId) failed: $it")
            error = "Could not load movie details."
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = detail?.title ?: fallbackTitle, backLabel = "back", onBack = onBack, onExit = onExit)
        if (loading) {
            MetroText("loading…", color = Metro.Soft, modifier = Modifier.padding(horizontal = Metro.Margin))
            return@Column
        }
        error?.let {
            MetroText(it, color = Metro.Advisory, modifier = Modifier.padding(horizontal = Metro.Margin))
        }
        val info = detail ?: return@Column
        val playable = ContinueItem(
            id = info.id,
            kind = "movie",
            title = info.title,
            subtitle = info.year?.toString(),
            episodeLabel = null,
            durationMs = info.durationMs.takeIf { it > 0u },
            resumeMs = info.resumeMs,
            poster = info.poster,
            backdrop = null
        )

        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Metro.Margin, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            Row(Modifier.fillMaxWidth().height(210.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
                PosterImage(session, info.poster, maxHeightPx = 440, modifier = Modifier.width(140.dp).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
                    MetroTile(
                        title = if (info.resumeMs > 0u) "resume" else "play",
                        subtitle = if (info.resumeMs > 0u) formatTimeMs(info.resumeMs.toLong()) else formatTimeMs(info.durationMs.toLong()),
                        background = Metro.Accent,
                        modifier = Modifier.weight(1.3f).fillMaxWidth(),
                        onClick = { onPlay(playable, info.resumeMs.toLong()) }
                    )
                    if (info.resumeMs > 0u) {
                        MetroTile(
                            title = "from start",
                            background = Metro.TileLight,
                            modifier = Modifier.weight(0.7f).fillMaxWidth(),
                            onClick = { onPlay(playable, 0L) }
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
                val meta = listOfNotNull(
                    info.year?.toString(),
                    info.contentRating,
                    info.resolution,
                    info.audio
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    MetroText(meta, size = 13, color = Metro.Soft, modifier = Modifier.weight(1f))
                }
                Box(
                    Modifier.background(Metro.Tile)
                        .clickable(role = Role.Button) {
                            val nextWatched = !info.watched
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching { session?.setWatched(info.id, nextWatched) }.isSuccess
                                }
                                if (ok) {
                                    detail = info.copy(watched = nextWatched, resumeMs = if (nextWatched) 0u else info.resumeMs)
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    MetroText(
                        if (info.watched) "mark unwatched" else "mark watched",
                        size = 12,
                        color = Metro.Accent,
                        weight = FontWeight.SemiBold
                    )
                }
            }

            if (info.summary.isNotBlank()) {
                MetroText(info.summary, size = 15, color = Metro.Text)
            }
            if (info.genres.isNotEmpty()) {
                MetroText("genres: ${info.genres.joinToString(", ")}", size = 13, color = Metro.Soft)
            }
            if (info.cast.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                MetroText("cast", size = 18, weight = FontWeight.Light)
                MetroText(info.cast.joinToString(", "), size = 14, color = Metro.Soft)
            }
            if (info.collections.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                MetroText("collections", size = 18, weight = FontWeight.Light)
                MetroText(info.collections.joinToString(", "), size = 14, color = Metro.Accent)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
internal fun ShowDetailScreen(
    session: PlexSession?,
    showId: String,
    showTitle: String,
    showPoster: String?,
    showSummary: String?,
    onOpenSeason: (SeasonRecord) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var seasons by remember(showId) { mutableStateOf<List<SeasonRecord>>(emptyList()) }
    var loading by remember(showId) { mutableStateOf(true) }
    var error by remember(showId) { mutableStateOf<String?>(null) }

    LaunchedEffect(session, showId) {
        if (session == null) return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching { session.showSeasons(showId) }
        }
        result.onSuccess { seasons = it }.onFailure { error = "Could not load seasons." }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = showTitle, backLabel = "back", onBack = onBack, onExit = onExit)
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = Metro.Margin),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PosterImage(session, showPoster, maxHeightPx = 300, modifier = Modifier.width(104.dp).height(156.dp))
                    MetroText(showSummary.orEmpty(), size = 14, color = Metro.Soft, modifier = Modifier.weight(1f))
                }
            }
            if (loading) {
                item { MetroText("loading seasons…", color = Metro.Soft) }
            }
            error?.let { msg -> item { MetroText(msg, color = Metro.Advisory) } }
            itemsIndexed(seasons) { _, season ->
                val done = season.episodeCount > 0u && season.watchedCount >= season.episodeCount
                Row(
                    Modifier.fillMaxWidth()
                        .height(82.dp)
                        .background(if (done) Metro.Tile else Metro.TileMid)
                        .clickable(role = Role.Button) { onOpenSeason(season) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        MetroText(season.title, size = 19, weight = FontWeight.Light, maxLines = 1)
                        MetroText(
                            "${season.watchedCount} / ${season.episodeCount} watched",
                            size = 13,
                            color = if (done) Metro.Soft else Metro.Accent
                        )
                    }
                    if (season.episodeCount > 0u) {
                        val frac = (season.watchedCount.toFloat() / season.episodeCount.toFloat()).coerceIn(0f, 1f)
                        Box(Modifier.width(72.dp).height(4.dp).background(Color(0xFF444444))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Metro.Accent))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
internal fun SeasonScreen(
    session: PlexSession?,
    showTitle: String,
    season: SeasonRecord,
    onPlayEpisode: (ContinueItem, Long) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var episodes by remember(season.id) { mutableStateOf<List<EpisodeRecord>>(emptyList()) }
    var loading by remember(season.id) { mutableStateOf(true) }
    var error by remember(season.id) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(session, season.id) {
        if (session == null) return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching { session.seasonEpisodes(season.id) }
        }
        result.onSuccess { list ->
            episodes = list
        }.onFailure { error = "Could not load episodes." }
        loading = false
    }

    val nextIndex = remember(episodes) {
        episodes.indexOfFirst { !it.watched || it.resumeMs > 0u }
    }

    LaunchedEffect(loading, episodes.size, nextIndex) {
        if (!loading && episodes.isNotEmpty() && nextIndex > 0) {
            listState.scrollToItem(nextIndex)
        }
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = season.title, backLabel = showTitle, onBack = onBack, onExit = onExit)
        if (loading) {
            MetroText("loading episodes…", color = Metro.Soft, modifier = Modifier.padding(horizontal = Metro.Margin))
        } else if (error != null) {
            MetroText(error.orEmpty(), color = Metro.Advisory, modifier = Modifier.padding(horizontal = Metro.Margin))
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = Metro.Margin),
                verticalArrangement = Arrangement.spacedBy(Metro.Gap)
            ) {
                itemsIndexed(episodes) { idx, ep ->
                    val isNext = idx == nextIndex
                    Column(
                        Modifier.fillMaxWidth()
                            .background(if (isNext) Metro.AccentTile else Metro.Tile)
                            .then(if (isNext) Modifier.border(2.dp, Metro.Accent) else Modifier)
                            .clickable(role = Role.Button) {
                                val item = ContinueItem(
                                    id = ep.id,
                                    kind = "episode",
                                    title = ep.title,
                                    subtitle = showTitle,
                                    episodeLabel = "S${ep.seasonIndex} · E${ep.index}",
                                    durationMs = ep.durationMs,
                                    resumeMs = ep.resumeMs,
                                    poster = ep.poster,
                                    backdrop = null
                                )
                                onPlayEpisode(item, ep.resumeMs.toLong())
                            }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            MetroText("E${ep.index} · ${ep.title}", size = 16, weight = if (isNext) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, modifier = Modifier.weight(1f))
                            val badge = when {
                                ep.resumeMs > 0u -> formatTimeMs(ep.resumeMs.toLong())
                                ep.watched -> "✓"
                                isNext -> "next"
                                else -> ""
                            }
                            if (badge.isNotEmpty()) {
                                MetroText(badge, size = 12, color = if (isNext) Metro.Text else Metro.Soft)
                            }
                        }
                        val epSummary = ep.summary
                        if (!epSummary.isNullOrBlank()) {
                            MetroText(epSummary, size = 13, color = if (isNext) Color(0xFFD8EBF5) else Metro.Soft, maxLines = 2)
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}
