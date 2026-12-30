package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.bridge.CollectionRecord
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.PlexSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CollectionsScreen(
    session: PlexSession?,
    section: LibrarySection,
    onOpenCollection: (CollectionRecord) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var collections by remember(section.key) { mutableStateOf<List<CollectionRecord>>(emptyList()) }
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
    }

    val inProgress = collections.firstOrNull { it.watchedCount > 0u && it.watchedCount < it.itemCount }
    val rest = collections.filter { it.id != inProgress?.id }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "collections", backLabel = "library", onBack = onBack, onExit = onExit)
        Column(Modifier.fillMaxSize().padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            error?.let { MetroText(it, size = 14, color = Metro.Advisory) }
            if (loading) {
                MetroText("loading collections…", color = Metro.Soft)
            } else {
                if (inProgress != null) {
                    MetroTile(
                        title = inProgress.title,
                        subtitle = "${inProgress.watchedCount} / ${inProgress.itemCount} watched",
                        background = Metro.AccentTile,
                        modifier = Modifier.fillMaxWidth().height(104.dp),
                        onClick = { onOpenCollection(inProgress) }
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(Metro.Gap),
                    verticalArrangement = Arrangement.spacedBy(Metro.Gap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(rest) { col ->
                        MetroTile(
                            title = col.title,
                            subtitle = "${col.watchedCount} / ${col.itemCount}",
                            background = Metro.Tile,
                            modifier = Modifier.fillMaxWidth().height(108.dp),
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
