package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.bridge.CollectionRecord
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.PlexSession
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

/** Name and count on the left, the whole poster on the right edge. */
@Composable
private fun CollectionTile(
    session: PlexSession?,
    collection: CollectionRecord,
    subtitle: String,
    titleSize: Int,
    background: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(modifier.fillMaxWidth().height(108.dp).background(background).clickable(role = Role.Button, onClick = onClick)) {
        // The name has about 90 dp beside the poster, so a larger system font would cut it off.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1f))) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 12.dp, top = 10.dp, end = 6.dp, bottom = 10.dp)) {
                MetroText(
                    collection.title,
                    size = titleSize,
                    maxLines = 3,
                    modifier = Modifier.weight(1f)
                )
                MetroText(subtitle, size = 13, color = if (background == Metro.Tile) Metro.Soft else Metro.Text, maxLines = 1)
            }
        }
        PosterImage(
            session = session,
            path = collection.poster,
            maxHeightPx = 300,
            modifier = Modifier.width(72.dp).fillMaxHeight()
        )
    }
}

@Composable
internal fun CollectionsScreen(
    session: PlexSession?,
    section: LibrarySection,
    onOpenCollection: (CollectionRecord) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var collections by remember(section.key) { mutableStateOf<List<CollectionRecord>>(emptyList()) }
    var watched by remember(section.key) { mutableStateOf<Map<String, UInt>>(emptyMap()) }
    var loading by remember(section.key) { mutableStateOf(true) }
    var error by remember(section.key) { mutableStateOf<String?>(null) }

    LaunchedEffect(session, section.key) {
        if (session == null) return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching { session.collections(section.key) }
        }
        result.onSuccess { list ->
            collections = list.sortedBy { it.title.lowercase() }
        }.onFailure {
            error = "Could not load collections."
        }
        loading = false
        watched = loadWatchedCounts(session, collections)
    }

    val inProgress = collections.firstOrNull { col -> watched[col.id]?.let { it > 0u && it < col.itemCount } == true }
    val rest = collections.filter { it.id != inProgress?.id }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "collections", backLabel = "library", onBack = onBack, onExit = onExit)
        Column(Modifier.fillMaxSize().padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            error?.let { MetroText(it, size = 14, color = Metro.Advisory) }
            if (loading) {
                MetroText("loading collections…", color = Metro.Soft)
            } else {
                if (inProgress != null) {
                    CollectionTile(
                        session = session,
                        collection = inProgress,
                        subtitle = "${watched[inProgress.id]} / ${inProgress.itemCount} watched",
                        titleSize = 20,
                        background = Metro.AccentTile,
                        onClick = { onOpenCollection(inProgress) }
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(Metro.Gap),
                    verticalArrangement = Arrangement.spacedBy(Metro.Gap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(rest, key = { it.id }) { col ->
                        CollectionTile(
                            session = session,
                            collection = col,
                            // Until the count is in, or if it can't be read, show only the total.
                            subtitle = watched[col.id]?.let { "$it / ${col.itemCount}" }
                                ?: if (col.itemCount == 1u) "1 title" else "${col.itemCount} titles",
                            titleSize = 15,
                            background = Metro.Tile,
                            onClick = { onOpenCollection(col) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CollectionDetailScreen(
    session: PlexSession?,
    collection: CollectionRecord,
    onOpenItem: (LibraryItem) -> Unit,
    onPlayItem: (LibraryItem) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var items by remember(collection.id) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var loading by remember(collection.id) { mutableStateOf(true) }
    var hideWatched by remember { mutableStateOf(false) }
    var newestFirst by remember { mutableStateOf(false) }

    LaunchedEffect(session, collection.id) {
        if (session == null) return@LaunchedEffect
        loading = true
        val result = withContext(Dispatchers.IO) {
            runCatching { session.collectionItems(collection.id) }
        }
        result.onSuccess { items = it }
        loading = false
    }

    val displayed = remember(items, hideWatched, newestFirst) {
        val filtered = if (hideWatched) items.filter { !it.watched } else items
        if (newestFirst) filtered.sortedByDescending { it.year ?: 0u } else filtered.sortedBy { it.year ?: 0u }
    }
    val playNext = items.firstOrNull { !it.watched } ?: items.firstOrNull()

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = collection.title, backLabel = "collections", onBack = onBack, onExit = onExit)
        Column(Modifier.fillMaxSize().padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
                MetroTile(
                    title = "play next",
                    subtitle = playNext?.title,
                    background = Metro.Accent,
                    modifier = Modifier.weight(1.4f).height(76.dp),
                    onClick = { playNext?.let(onPlayItem) }
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
                    Box(
                        Modifier.fillMaxWidth().height(34.dp).background(Metro.TileLight)
                            .clickable(role = Role.Button) { newestFirst = !newestFirst }
                            .padding(horizontal = 8.dp),
                    ) {
                        MetroText(if (newestFirst) "newest first" else "oldest first", size = 12, weight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier.fillMaxWidth().height(34.dp).background(if (hideWatched) Metro.AccentTile else Metro.Tile)
                            .clickable(role = Role.Button) { hideWatched = !hideWatched }
                            .padding(horizontal = 8.dp),
                    ) {
                        MetroText(if (hideWatched) "hiding watched" else "hide watched", size = 12, weight = FontWeight.SemiBold)
                    }
                }
            }

            if (loading) {
                MetroText("loading…", color = Metro.Soft)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(Metro.Gap),
                    verticalArrangement = Arrangement.spacedBy(Metro.Gap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayed) { item ->
                        LibraryPosterCard(session, item) { onOpenItem(item) }
                    }
                }
            }
        }
    }
}
