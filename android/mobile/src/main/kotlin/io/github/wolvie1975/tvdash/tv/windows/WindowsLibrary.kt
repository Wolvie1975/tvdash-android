package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LetterCount
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.phone.metro.PosterImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WindowsLibraryPage(
    session: PlexSession?,
    sections: List<LibrarySection>,
    continueItems: List<ContinueItem>,
    tabKind: String,
    onTabKindChange: (String) -> Unit,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onBackdropChanged: (art: String?, poster: String?) -> Unit,
    onOpenBrowseAll: (LibrarySection) -> Unit,
    onOpenItem: (LibraryItem) -> Unit,
    onPlayEpisode: (ContinueItem, Long) -> Unit
) {
    val movieSection = sections.firstOrNull { it.kind == "movie" }
    val showSection = sections.firstOrNull { it.kind == "show" }
    val activeSection = if (tabKind == "movie") movieSection ?: showSection else showSection ?: movieSection
    var items by remember(activeSection?.key) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var loading by remember(activeSection?.key) { mutableStateOf(true) }
    var highlighted by remember(activeSection?.key) { mutableStateOf<LibraryItem?>(null) }

    // Map continue items by id so highlighted Continue Watching titles show their widescreen art.
    val continueById = remember(continueItems) { continueItems.associateBy { it.id } }

    LaunchedEffect(highlighted?.id) {
        val h = highlighted ?: return@LaunchedEffect
        val art = continueById[h.id]?.backdrop ?: h.backdrop
        onBackdropChanged(art, h.poster)
    }

    LaunchedEffect(session, activeSection?.key, continueItems) {
        val sec = activeSection ?: return@LaunchedEffect
        if (session == null) return@LaunchedEffect
        loading = true
        val cwMatching = continueItems
            .filter { if (sec.kind == "movie") it.kind == "movie" else it.kind == "episode" || it.kind == "show" }
            .map {
                LibraryItem(
                    id = it.id, kind = it.kind,
                    title = if (it.kind == "episode") it.subtitle ?: it.title else it.title,
                    subtitle = if (it.kind == "episode") it.title else it.subtitle,
                    episodeLabel = it.episodeLabel, year = null, durationMs = it.durationMs,
                    resumeMs = it.resumeMs, poster = it.poster, backdrop = it.backdrop, summary = null, watched = false
                )
            }
        val res = withContext(Dispatchers.IO) {
            runCatching {
                if (sec.kind == "movie") session.randomMovies(sec.key, 16u)
                else session.randomShows(sec.key, 16u)
            }
        }
        val extra = res.getOrDefault(emptyList())
        val merged = (cwMatching + extra).distinctBy { it.id }
        items = merged
        highlighted = merged.firstOrNull()
        loading = false
    }

    Box(Modifier.fillMaxSize()) {
        // Highlighted title block above the 438 px bottom shelf panel.
        val hero = highlighted
        if (hero != null) {
            Column(
                Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 472.dp, end = 60.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WinText(
                    if (activeSection?.kind == "movie") "Movies" else "TV Series",
                    size = 24,
                    color = Win.Next,
                    weight = FontWeight.SemiBold
                )
                WinText(hero.title, size = heroTitleSize(hero.title, 96), weight = FontWeight.Bold, letterSpacingSp = -2.5f, maxLines = 1)
                val meta = listOfNotNull(
                    hero.year?.toString(),
                    formatTvDurationLeft(hero.durationMs?.toLong(), hero.resumeMs.toLong()).takeIf { it.isNotBlank() },
                    if (hero.watched) "Watched" else null
                ).joinToString(" · ")
                if (meta.isNotBlank()) WinText(meta, size = 24, color = Win.Sub)
            }
        }

        // Bottom glass panel (438 px high): tabs + Browse all + shelf of 8 posters.
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(438.dp)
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
                    if (movieSection != null) {
                        WinTabButton("Movies", active = tabKind == "movie", focused = focusedKey == "lib:movies",
                            activeColor = Win.Next,
                            onFocus = { onFocusKey("lib:movies") }) { onTabKindChange("movie") }
                    }
                    if (showSection != null) {
                        WinTabButton("TV Series", active = tabKind == "show", focused = focusedKey == "lib:shows",
                            activeColor = Win.Next,
                            onFocus = { onFocusKey("lib:shows") }) { onTabKindChange("show") }
                    }
                }
                if (activeSection != null) {
                    WinTabButton("Browse all  →", active = false, focused = focusedKey == "lib:browse",
                        onFocus = { onFocusKey("lib:browse") }) { onOpenBrowseAll(activeSection) }
                }
            }

            if (loading) {
                WinText("Loading…", size = 22, color = Win.Muted)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items.take(8).forEach { item ->
                        val k = "lib:${item.id}"
                        PosterCardTv(
                            session = session,
                            item = item,
                            focused = focusedKey == k,
                            modifier = Modifier.weight(1f).height(272.dp),
                            onFocus = {
                                onFocusKey(k)
                                highlighted = item
                            },
                            onClick = {
                                val cw = continueById[item.id]
                                if (item.kind == "episode" && cw != null) {
                                    onPlayEpisode(cw, cw.resumeMs.toLong())
                                } else {
                                    onOpenItem(item)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WindowsBrowseAllPage(
    session: PlexSession?,
    section: LibrarySection,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onSelectLetter: (String) -> Unit,
    onBack: () -> Unit
) {
    val letters = remember { listOf("All", "#") + ('A'..'Z').map { it.toString() } }
    var counts by remember(section.key) { mutableStateOf<Map<String, UInt>>(emptyMap()) }
    var loading by remember(section.key) { mutableStateOf(true) }

    LaunchedEffect(session, section.key) {
        if (session == null) return@LaunchedEffect
        loading = true
        val res = withContext(Dispatchers.IO) { runCatching { session.letterCounts(section.key) } }
        res.onSuccess { list: List<LetterCount> ->
            counts = list.associate { it.letter.uppercase() to it.count }
        }
        loading = false
    }

    Column(
        Modifier.fillMaxSize().winGlass(18).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            WinTabButton("‹ Library", active = false, focused = focusedKey == "ba:back",
                onFocus = { onFocusKey("ba:back") }, onClick = onBack)
            WinText(section.title, size = 34, weight = FontWeight.Bold)
            WinText("${section.itemCount} titles", size = 22, color = Win.Muted)
        }

        if (loading) {
            WinText("Loading letters…", size = 22, color = Win.Muted)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(7),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(letters) { letter ->
                    val count = if (letter == "All") section.itemCount else counts[letter] ?: 0u
                    val enabled = letter == "All" || count > 0u
                    val k = "ba:$letter"
                    Column(
                        Modifier.height(140.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (letter == "All") Win.Focus else if (enabled) Win.Item else Color(0x0DFFFFFF))
                            .winFocusRing(focusedKey == k && enabled, radiusDp = 12)
                            .winInteractive(k, onFocus = { onFocusKey(k) }, onClick = { onSelectLetter(letter) }, enabled = enabled)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        WinText(
                            letter,
                            size = 38,
                            color = if (letter == "All") Win.ButtonMainText else if (enabled) Win.Text else Win.Muted,
                            weight = FontWeight.Bold
                        )
                        WinText(
                            if (letter == "All") "10 random" else "$count titles",
                            size = 18,
                            color = if (letter == "All") Win.ButtonMainText else Win.Muted
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WindowsBrowseItemsPage(
    session: PlexSession?,
    section: LibrarySection,
    letter: String,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onOpenItem: (LibraryItem) -> Unit,
    onBack: () -> Unit
) {
    var items by remember(section.key, letter) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var loading by remember(section.key, letter) { mutableStateOf(true) }

    LaunchedEffect(session, section.key, letter) {
        if (session == null) return@LaunchedEffect
        loading = true
        val res = withContext(Dispatchers.IO) {
            runCatching {
                when {
                    letter == "All" && section.kind == "movie" -> session.randomMovies(section.key, 10u)
                    letter == "All" -> session.randomShows(section.key, 10u)
                    else -> session.browseLetter(section.key, letter)
                }
            }
        }
        res.onSuccess { items = it }
        loading = false
    }

    Column(
        Modifier.fillMaxSize().winGlass(18).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                WinTabButton("‹ Browse all", active = false, focused = focusedKey == "bi:back",
                    onFocus = { onFocusKey("bi:back") }, onClick = onBack)
                WinText("${section.title} · $letter", size = 32, weight = FontWeight.Bold)
            }
            WinText("${items.size} titles", size = 20, color = Win.Muted)
        }

        if (loading) {
            WinText("Loading…", size = 22, color = Win.Muted)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(8),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items) { item ->
                    val k = "bi:${item.id}"
                    PosterCardTv(
                        session = session,
                        item = item,
                        focused = focusedKey == k,
                        modifier = Modifier.fillMaxWidth().height(272.dp),
                        onFocus = { onFocusKey(k) },
                        onClick = { onOpenItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun PosterCardTv(
    session: PlexSession?,
    item: LibraryItem,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    val p = item.durationMs?.takeIf { it > 0u }?.let {
        (item.resumeMs.toFloat() / it.toFloat()).coerceIn(0f, 1f)
    } ?: 0f
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Win.Window)
            .winFocusRing(focused, radiusDp = 12)
            .winInteractive(item.id, onFocus = onFocus, onClick = onClick)
    ) {
        PosterImage(
            session = session,
            path = item.poster,
            maxHeightPx = 360,
            modifier = Modifier.fillMaxSize(),
            fallback = Win.Window
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.45f to Color(0x22000000),
                    1.0f to Color(0xD9000000)
                )
            )
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            WinText(item.title, size = 16, weight = FontWeight.SemiBold, maxLines = 2)
            val meta = formatTvDurationLeft(item.durationMs?.toLong(), item.resumeMs.toLong())
                .ifBlank { item.year?.toString().orEmpty() }
            if (meta.isNotBlank()) WinText(meta, size = 14, color = Win.Sub)
            if (p > 0f) {
                Spacer(Modifier.height(3.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x44FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(Win.ButtonMain))
                }
            }
        }
    }
}

@Composable
internal fun WinTabButton(
    label: String,
    active: Boolean,
    focused: Boolean,
    activeColor: Color = Win.ButtonMain,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        Modifier.height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) activeColor else Win.Button)
            .winFocusRing(focused, radiusDp = 12)
            .winInteractive(label, onFocus = onFocus, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        WinText(
            label,
            size = 20,
            color = if (active) Win.ButtonMainText else Win.Text,
            weight = FontWeight.SemiBold
        )
    }
}
