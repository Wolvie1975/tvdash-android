package io.github.wolvie1975.tvdash.tv.windows

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.EpisodeRecord
import io.github.wolvie1975.tvdash.bridge.MovieInfo
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.SeasonRecord
import io.github.wolvie1975.tvdash.phone.metro.AvatarImage
import io.github.wolvie1975.tvdash.phone.metro.PosterImage
import io.github.wolvie1975.tvdash.phone.metro.formatTimeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun WindowsMoviePage(
    session: PlexSession?,
    movieId: String,
    fallbackTitle: String,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onBackdropChanged: (art: String?, poster: String?) -> Unit,
    onPlay: (ContinueItem, Long) -> Unit,
    onBack: () -> Unit
) {
    var detail by remember(movieId) { mutableStateOf<MovieInfo?>(null) }
    var loading by remember(movieId) { mutableStateOf(true) }
    var retryTick by remember(movieId) { mutableIntStateOf(0) }
    var activeTab by remember { mutableStateOf("cast") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(session, movieId, retryTick) {
        if (session == null) return@LaunchedEffect
        loading = true
        var res = withContext(Dispatchers.IO) { runCatching { session.movieDetail(movieId) } }
        if (res.isFailure) {
            kotlinx.coroutines.delay(400)
            res = withContext(Dispatchers.IO) { runCatching { session.movieDetail(movieId) } }
        }
        res.onSuccess {
            detail = it
            onBackdropChanged(it.backdrop, it.poster)
        }.onFailure {
            Log.w("tvdash-detail", "tv movieDetail($movieId) failed: $it")
        }
        loading = false
    }

    Box(Modifier.fillMaxSize()) {
        WinTabButton("‹ Back", active = false, focused = focusedKey == "mv:back",
            onFocus = { onFocusKey("mv:back") }, onClick = onBack)

        if (loading) {
            WinText("Loading…", size = 26, color = Win.Muted, modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp))
            return@Box
        }
        val info = detail ?: run {
            Column(
                Modifier.align(Alignment.CenterStart).padding(start = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                WinText("Could not load $fallbackTitle", size = 26, color = Win.Live)
                WinActionBtn("Retry", primary = true, focused = focusedKey == "mv:retry",
                    onFocus = { onFocusKey("mv:retry") }) { retryTick++ }
            }
            return@Box
        }

        val playable = ContinueItem(
            id = info.id,
            kind = "movie",
            title = info.title,
            subtitle = info.year?.toString(),
            episodeLabel = null,
            durationMs = info.durationMs.takeIf { it > 0u },
            resumeMs = info.resumeMs,
            poster = info.poster,
            backdrop = info.backdrop
        )
        val progress = if (info.durationMs > 0u) (info.resumeMs.toFloat() / info.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        val totalMins = (info.durationMs.toLong() / 60_000L).coerceAtLeast(0L)
        val runtime = if (totalMins >= 60) "${totalMins / 60} h ${totalMins % 60} min" else if (totalMins > 0) "$totalMins min" else null

        // Hero text block matching v1 Movie page (no side poster; full-bleed widescreen backdrop behind).
        Column(
            Modifier.align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 360.dp, end = 200.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WinText(info.title, size = heroTitleSize(info.title, 104), weight = FontWeight.Bold, letterSpacingSp = -2.5f, maxLines = 1)
            val facts = listOfNotNull(
                info.year?.toString(),
                runtime,
                info.contentRating,
                info.genres.joinToString(", ").takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (facts.isNotBlank()) WinText(facts, size = 24, color = Win.Sub)
            if (info.summary.isNotBlank()) WinText(info.summary, size = 21, color = Win.Text, maxLines = 2)
            if (progress > 0f) {
                Box(Modifier.width(560.dp).height(5.dp).background(Color(0x44FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Win.Focus))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                WinActionBtn(
                    if (info.resumeMs > 0u) "Resume" else "Play",
                    primary = true,
                    focused = focusedKey == "mv:play",
                    onFocus = { onFocusKey("mv:play") }
                ) { onPlay(playable, info.resumeMs.toLong()) }
                if (info.resumeMs > 0u) {
                    WinActionBtn("From start", primary = false, focused = focusedKey == "mv:start",
                        onFocus = { onFocusKey("mv:start") }) { onPlay(playable, 0L) }
                }
                WinActionBtn(
                    if (info.watched) "Mark unwatched" else "Mark watched",
                    primary = false,
                    focused = focusedKey == "mv:watched",
                    onFocus = { onFocusKey("mv:watched") }
                ) {
                    val next = !info.watched
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { session?.setWatched(info.id, next) }.isSuccess }
                        if (ok) detail = info.copy(watched = next, resumeMs = if (next) 0u else info.resumeMs)
                    }
                }
            }
        }

        // Bottom glass panel (328 high): yellow Cast & crew tab + circular headshot cards.
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(328.dp)
                .winGlass(18)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (info.people.isNotEmpty()) {
                        WinTabButton("Cast & crew", active = activeTab == "cast", focused = focusedKey == "mv:tab:cast",
                            activeColor = Win.Next,
                            onFocus = { onFocusKey("mv:tab:cast"); activeTab = "cast" }) { activeTab = "cast" }
                    }
                    if (info.collections.isNotEmpty()) {
                        WinTabButton("Collections", active = activeTab == "col", focused = focusedKey == "mv:tab:col",
                            activeColor = Win.Next,
                            onFocus = { onFocusKey("mv:tab:col"); activeTab = "col" }) { activeTab = "col" }
                    }
                }
                if (activeTab == "cast" && info.people.isNotEmpty()) {
                    WinText("1 of ${((info.people.size + 7) / 8).coerceAtLeast(1)}", size = 18, color = Win.Muted)
                }
            }
            if (activeTab == "cast") {
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    info.people.take(8).forEach { person ->
                        Column(
                            Modifier.weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Win.Item)
                                .padding(horizontal = 10.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            AvatarImage(session = session, path = person.thumb, name = person.name, sizeDp = 90)
                            Spacer(Modifier.height(14.dp))
                            WinText(person.name, size = 18, weight = FontWeight.SemiBold, maxLines = 2)
                            if (person.role.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                WinText(person.role, size = 16, color = Win.Muted, maxLines = 1)
                            }
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    info.collections.forEach { col ->
                        Box(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(Win.Item).padding(horizontal = 24.dp, vertical = 18.dp)
                        ) {
                            WinText(col, size = 20, weight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WindowsShowPage(
    session: PlexSession?,
    showId: String,
    showTitle: String,
    showPoster: String?,
    showBackdrop: String?,
    showSummary: String?,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onBackdropChanged: (art: String?, poster: String?) -> Unit,
    onPlayEpisode: (ContinueItem, Long) -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(showId, showBackdrop, showPoster) {
        onBackdropChanged(showBackdrop, showPoster)
    }
    var seasons by remember(showId) { mutableStateOf<List<SeasonRecord>>(emptyList()) }
    var selectedSeason by remember(showId) { mutableStateOf<SeasonRecord?>(null) }
    var episodes by remember(selectedSeason?.id) { mutableStateOf<List<EpisodeRecord>>(emptyList()) }
    var loadingSeasons by remember(showId) { mutableStateOf(true) }
    var loadingEps by remember(selectedSeason?.id) { mutableStateOf(false) }
    val seasonListState = rememberLazyListState()
    val episodeListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(session, showId) {
        if (session == null) return@LaunchedEffect
        loadingSeasons = true
        val res = withContext(Dispatchers.IO) { runCatching { session.showSeasons(showId) } }
        res.onSuccess { list ->
            seasons = list
            selectedSeason = list.firstOrNull { it.watchedCount < it.episodeCount } ?: list.firstOrNull()
        }
        loadingSeasons = false
    }

    LaunchedEffect(session, selectedSeason?.id) {
        val season = selectedSeason ?: return@LaunchedEffect
        if (session == null) return@LaunchedEffect
        loadingEps = true
        val res = withContext(Dispatchers.IO) { runCatching { session.seasonEpisodes(season.id) } }
        res.onSuccess { episodes = it }
        loadingEps = false
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        // Left column (680 wide): poster, title, summary
        Column(
            Modifier.width(680.dp).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            WinTabButton("‹ Back", active = false, focused = focusedKey == "sh:back",
                onFocus = { onFocusKey("sh:back") }, onClick = onBack)
            Spacer(Modifier.weight(1f))
            PosterImage(
                session = session,
                path = showPoster,
                maxHeightPx = 420,
                modifier = Modifier.size(180.dp, 270.dp).clip(RoundedCornerShape(12.dp)),
                fallback = Win.Window
            )
            WinText(showTitle, size = heroTitleSize(showTitle, 76), weight = FontWeight.Bold, letterSpacingSp = -2.5f, maxLines = 2)
            if (!showSummary.isNullOrBlank()) {
                WinText(showSummary, size = 20, color = Win.Sub, maxLines = 4)
            }
            val nextEp = episodes.firstOrNull { !it.watched || it.resumeMs > 0u } ?: episodes.firstOrNull()
            if (nextEp != null) {
                WinActionBtn(
                    if (nextEp.resumeMs > 0u) "Resume S${nextEp.seasonIndex} E${nextEp.index}" else "Play S${nextEp.seasonIndex} E${nextEp.index}",
                    primary = true,
                    focused = focusedKey == "sh:play",
                    onFocus = { onFocusKey("sh:play") }
                ) {
                    val item = ContinueItem(
                        id = nextEp.id, kind = "episode", title = nextEp.title,
                        subtitle = showTitle, episodeLabel = "S${nextEp.seasonIndex} · E${nextEp.index}",
                        durationMs = nextEp.durationMs, resumeMs = nextEp.resumeMs,
                        poster = nextEp.poster, backdrop = null
                    )
                    onPlayEpisode(item, nextEp.resumeMs.toLong())
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // Right column (930 wide): Seasons + Episodes
        Row(
            Modifier.weight(1f).fillMaxHeight().winGlass(18).padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            LazyColumn(
                state = seasonListState,
                modifier = Modifier.width(216.dp).fillMaxHeight().pointerInput(seasonListState) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Scroll) {
                                val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                if (dy != 0f) scope.launch { seasonListState.scrollBy(dy * 120f) }
                            }
                        }
                    }
                },
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (loadingSeasons) item { WinText("Loading…", size = 18, color = Win.Muted) }
                items(seasons) { s ->
                    val isSelected = s.id == selectedSeason?.id
                    val k = "se:${s.id}"
                    Column(
                        Modifier.fillMaxWidth()
                            .height(84.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) Win.ButtonMain else Win.Item)
                            .winFocusRing(focusedKey == k, radiusDp = 12)
                            .winInteractive(k, onFocus = { onFocusKey(k) }, onClick = { selectedSeason = s })
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        WinText(s.title, size = 18, color = if (isSelected) Win.ButtonMainText else Win.Text, weight = FontWeight.SemiBold)
                        WinText(
                            if (s.episodeCount > 0u && s.watchedCount >= s.episodeCount) "Watched" else "${s.watchedCount} of ${s.episodeCount}",
                            size = 15,
                            color = if (isSelected) Win.ButtonMainText else Win.Muted
                        )
                    }
                }
            }

            LazyColumn(
                state = episodeListState,
                modifier = Modifier.weight(1f).fillMaxHeight().pointerInput(episodeListState) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Scroll) {
                                val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                if (dy != 0f) scope.launch { episodeListState.scrollBy(dy * 120f) }
                            }
                        }
                    }
                },
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (loadingEps) item { WinText("Loading episodes…", size = 18, color = Win.Muted) }
                itemsIndexed(episodes) { _, ep ->
                    val k = "ep:${ep.id}"
                    Row(
                        Modifier.fillMaxWidth()
                            .height(100.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Win.Item)
                            .winFocusRing(focusedKey == k, radiusDp = 12)
                            .winInteractive(k, onFocus = { onFocusKey(k) }, onClick = {
                                val item = ContinueItem(
                                    id = ep.id, kind = "episode", title = ep.title,
                                    subtitle = showTitle, episodeLabel = "S${ep.seasonIndex} · E${ep.index}",
                                    durationMs = ep.durationMs, resumeMs = ep.resumeMs,
                                    poster = ep.poster, backdrop = null
                                )
                                onPlayEpisode(item, ep.resumeMs.toLong())
                            })
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PosterImage(
                            session = session,
                            path = ep.poster,
                            maxHeightPx = 180,
                            modifier = Modifier.size(150.dp, 84.dp).clip(RoundedCornerShape(8.dp)),
                            fallback = Win.Window
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            WinText("${ep.index} · ${ep.title}", size = 20, weight = FontWeight.SemiBold)
                            val meta = listOfNotNull(
                                ep.durationMs?.let { formatTimeMs(it.toLong()) },
                                if (ep.resumeMs > 0u) "at ${formatTimeMs(ep.resumeMs.toLong())}" else null,
                                if (ep.watched) "✓" else null
                            ).joinToString(" · ")
                            if (meta.isNotBlank()) WinText(meta, size = 16, color = Win.Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WinActionBtn(
    label: String,
    primary: Boolean,
    focused: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        Modifier.height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) Win.ButtonMain else Win.Button)
            .winFocusRing(focused, radiusDp = 12)
            .winInteractive(label, onFocus = onFocus, onClick = onClick)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        WinText(label, size = 22, color = if (primary) Win.ButtonMainText else Win.Text, weight = FontWeight.SemiBold)
    }
}
