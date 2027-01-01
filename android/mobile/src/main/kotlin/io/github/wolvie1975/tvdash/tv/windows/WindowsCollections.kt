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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.bridge.CollectionRecord
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.phone.metro.PosterImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Watched titles per collection id. A collection whose count couldn't be read is left out. */
private suspend fun loadWatchedCounts(session: PlexSession, collections: List<CollectionRecord>): Map<String, UInt> =
    coroutineScope {
        val slots = Semaphore(4)
        collections.map { col ->
            async(Dispatchers.IO) {
                slots.withPermit {
                    try {
                        col.id to session.collectionWatchedCount(col.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }.awaitAll().filterNotNull().toMap()
    }

@Composable
internal fun WindowsCollectionsPage(
    session: PlexSession?,
    sections: List<LibrarySection>,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onBackdropChanged: (art: String?, poster: String?) -> Unit,
    onOpenCollection: (CollectionRecord) -> Unit
) {
    val movieSection = sections.firstOrNull { it.kind == "movie" }
    var collections by remember(movieSection?.key) { mutableStateOf<List<CollectionRecord>>(emptyList()) }
    var watchedCounts by remember(movieSection?.key) { mutableStateOf<Map<String, UInt>>(emptyMap()) }
    var loading by remember(movieSection?.key) { mutableStateOf(true) }
    var highlighted by remember(movieSection?.key) { mutableStateOf<CollectionRecord?>(null) }

    LaunchedEffect(highlighted?.id) {
        val h = highlighted ?: return@LaunchedEffect
        onBackdropChanged(null, h.poster)
    }

    LaunchedEffect(session, movieSection?.key) {
        val sec = movieSection ?: return@LaunchedEffect
        if (session == null) return@LaunchedEffect
        loading = true
        val res = withContext(Dispatchers.IO) { runCatching { session.collections(sec.key) } }
        var loaded: List<CollectionRecord> = emptyList()
        res.onSuccess { list ->
            val sorted = list.sortedBy { it.title.lowercase() }
            loaded = sorted
            collections = sorted
            highlighted = sorted.firstOrNull()
        }
        loading = false
        if (loaded.isNotEmpty()) {
            val counts = loadWatchedCounts(session, loaded)
            watchedCounts = counts
            val updated = loaded.map { col ->
                val watched = counts[col.id]
                if (watched != null) col.copy(watchedCount = watched) else col
            }
            collections = updated
            val currentId = highlighted?.id
            highlighted = updated.firstOrNull { it.id == currentId }
                ?: updated.firstOrNull { it.watchedCount > 0u && it.watchedCount < it.itemCount }
                ?: updated.firstOrNull()
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Above panel: highlighted collection name and poster fan.
        val hero = highlighted
        if (hero != null) {
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 24.dp, bottom = 450.dp, end = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    WinText("Collections", size = 24, color = Color(0xFFF472B6), weight = FontWeight.SemiBold)
                    WinText(hero.title, size = heroTitleSize(hero.title, 76), weight = FontWeight.Bold, letterSpacingSp = -2.5f, maxLines = 2)
                    val heroWatched = watchedCounts[hero.id]
                    val watchedLabel = if (heroWatched != null) {
                        "$heroWatched of ${hero.itemCount} watched"
                    } else {
                        "${hero.itemCount} titles"
                    }
                    val meta = listOfNotNull(
                        watchedLabel,
                        if (hero.minYear != null && hero.maxYear != null) "${hero.minYear}–${hero.maxYear}" else null
                    ).joinToString(" · ")
                    WinText(meta, size = 24, color = Win.Sub)
                }
                PosterImage(
                    session = session,
                    path = hero.poster,
                    maxHeightPx = 420,
                    modifier = Modifier.size(214.dp, 321.dp).clip(RoundedCornerShape(14.dp)),
                    fallback = Win.Window
                )
            }
        }

        // Bottom glass panel (412 px high): 6 x 4 grid of collections.
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(412.dp)
                .winGlass(18)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (loading) {
                WinText("Loading collections…", size = 22, color = Win.Muted)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(6),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(collections) { col ->
                        val k = "co:${col.id}"
                        val watched = watchedCounts[col.id]
                        val p = if (watched != null && col.itemCount > 0u) (watched.toFloat() / col.itemCount.toFloat()).coerceIn(0f, 1f) else 0f
                        Box(
                            Modifier.fillMaxWidth()
                                .height(72.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Win.Item)
                                .winFocusRing(focusedKey == k, radiusDp = 10)
                                .winInteractive(
                                    k,
                                    onFocus = {
                                        onFocusKey(k)
                                        highlighted = col
                                    },
                                    onClick = { onOpenCollection(col) }
                                )
                        ) {
                            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                PosterImage(
                                    session = session,
                                    path = col.poster,
                                    maxHeightPx = 120,
                                    modifier = Modifier.size(48.dp, 72.dp),
                                    fallback = Win.Window
                                )
                                Column(
                                    Modifier.weight(1f).padding(horizontal = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    WinText(col.title, size = 16, weight = FontWeight.Medium)
                                    WinText(
                                        when {
                                            watched == null -> "${col.itemCount} titles"
                                            col.itemCount > 0u && watched >= col.itemCount -> "✓"
                                            else -> "$watched of ${col.itemCount}"
                                        },
                                        size = 14,
                                        color = Win.Muted
                                    )
                                }
                            }
                            if (p > 0f && p < 1f) {
                                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x44000000)))
                                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(p).height(3.dp).background(Color(0xFFF472B6)))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WindowsCollectionDetailPage(
    session: PlexSession?,
    collection: CollectionRecord,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onBackdropChanged: (art: String?, poster: String?) -> Unit,
    onPlay: (ContinueItem, Long) -> Unit,
    onOpenMovie: (LibraryItem) -> Unit,
    onBack: () -> Unit
) {
    var items by remember(collection.id) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var loading by remember(collection.id) { mutableStateOf(true) }
    var sortMode by remember { mutableStateOf("release") } // collection | release | az
    var hideWatched by remember { mutableStateOf(false) }
    var highlighted by remember(collection.id) { mutableStateOf<LibraryItem?>(null) }

    LaunchedEffect(highlighted?.id) {
        val h = highlighted ?: return@LaunchedEffect
        onBackdropChanged(h.backdrop, h.poster)
    }

    LaunchedEffect(session, collection.id) {
        if (session == null) return@LaunchedEffect
        loading = true
        val res = withContext(Dispatchers.IO) { runCatching { session.collectionItems(collection.id) } }
        res.onSuccess { list ->
            items = list
            highlighted = list.firstOrNull { !it.watched } ?: list.firstOrNull()
        }
        loading = false
    }

    val displayed = remember(items, sortMode, hideWatched) {
        val filtered = if (hideWatched) items.filter { !it.watched } else items
        when (sortMode) {
            "az" -> filtered.sortedBy { it.title.lowercase() }
            "collection" -> filtered
            else -> filtered.sortedBy { it.year ?: 0u }
        }
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        // Left column: Back, sort/filter, collection & highlighted movie info
        Column(Modifier.width(680.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WinTabButton("‹ Collections", active = false, focused = focusedKey == "cd:back",
                    onFocus = { onFocusKey("cd:back") }, onClick = onBack)
                WinTabButton("Order: $sortMode", active = false, focused = focusedKey == "cd:order",
                    onFocus = { onFocusKey("cd:order") }) {
                    sortMode = when (sortMode) {
                        "collection" -> "release"
                        "release" -> "az"
                        else -> "collection"
                    }
                }
                WinTabButton(if (hideWatched) "Hiding watched" else "Hide watched", active = hideWatched,
                    focused = focusedKey == "cd:hide", onFocus = { onFocusKey("cd:hide") }) {
                    hideWatched = !hideWatched
                }
            }

            Spacer(Modifier.weight(1f))
            WinText("${collection.title} · ${collection.watchedCount} of ${collection.itemCount} watched", size = 22, color = Color(0xFFF472B6), weight = FontWeight.SemiBold)
            val h = highlighted
            if (h != null) {
                WinText(h.title, size = heroTitleSize(h.title, 80), weight = FontWeight.Bold, letterSpacingSp = -2.5f, maxLines = 2)
                val meta = listOfNotNull(h.year?.toString(), if (h.watched) "Watched" else null).joinToString(" · ")
                if (meta.isNotBlank()) WinText(meta, size = 24, color = Win.Sub)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    WinActionBtn(
                        if (h.resumeMs > 0u) "Resume" else "Play",
                        primary = true,
                        focused = focusedKey == "cd:play",
                        onFocus = { onFocusKey("cd:play") }
                    ) {
                        val c = ContinueItem(
                            id = h.id, kind = h.kind, title = h.title,
                            subtitle = h.year?.toString(), episodeLabel = h.episodeLabel,
                            durationMs = h.durationMs, resumeMs = h.resumeMs,
                            poster = h.poster, backdrop = null
                        )
                        onPlay(c, h.resumeMs.toLong())
                    }
                    WinActionBtn("Movie page", primary = false, focused = focusedKey == "cd:detail",
                        onFocus = { onFocusKey("cd:detail") }) { onOpenMovie(h) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // Right column (930 wide): 5 x 3 poster grid
        Box(Modifier.weight(1f).fillMaxHeight().winGlass(18).padding(20.dp)) {
            if (loading) {
                WinText("Loading…", size = 22, color = Win.Muted)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayed) { item ->
                        val k = "cd:${item.id}"
                        PosterCardTv(
                            session = session,
                            item = item,
                            focused = focusedKey == k,
                            modifier = Modifier.fillMaxWidth().height(253.dp),
                            onFocus = {
                                onFocusKey(k)
                                highlighted = item
                            },
                            onClick = { onOpenMovie(item) }
                        )
                    }
                }
            }
        }
    }
}
