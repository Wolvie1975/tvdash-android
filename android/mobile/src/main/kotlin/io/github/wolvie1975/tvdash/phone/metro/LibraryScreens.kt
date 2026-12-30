package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.bridge.LetterCount
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.PlexSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LibraryHubScreen(
    sections: List<LibrarySection>,
    busy: Boolean,
    error: String?,
    onOpenSection: (LibrarySection) -> Unit,
    onOpenCollections: (LibrarySection) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    val movieSection = sections.firstOrNull { it.kind == "movie" }
    val showSection = sections.firstOrNull { it.kind == "show" }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "library", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(
            Modifier.fillMaxSize().padding(horizontal = Metro.Margin),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            error?.let { MetroText(it, size = 14, color = Metro.Advisory) }
            if (busy && sections.isEmpty()) {
                MetroText("loading sections…", color = Metro.Soft)
            }
            if (movieSection != null) {
                MetroTile(
                    title = "movies",
                    subtitle = "${movieSection.itemCount} titles",
                    background = Metro.AccentTile,
                    modifier = Modifier.fillMaxWidth().height(118.dp),
                    onClick = { onOpenSection(movieSection) }
                )
            }
            if (showSection != null) {
                MetroTile(
                    title = "tv series",
                    subtitle = "${showSection.itemCount} shows",
                    background = Metro.Purple,
                    modifier = Modifier.fillMaxWidth().height(118.dp),
                    onClick = { onOpenSection(showSection) }
                )
            }
            if (movieSection != null) {
                MetroTile(
                    title = "collections",
                    subtitle = "movie collections",
                    background = Metro.TileLight,
                    modifier = Modifier.fillMaxWidth().height(104.dp),
                    onClick = { onOpenCollections(movieSection) }
                )
            }
            if (showSection != null) {
                MetroTile(
                    title = "tv collections",
                    subtitle = "show collections",
                    background = Metro.Tile,
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                    onClick = { onOpenCollections(showSection) }
                )
            }
        }
    }
}

@Composable
internal fun BrowseAllScreen(
    session: PlexSession?,
    section: LibrarySection,
    onOpenItem: (LibraryItem) -> Unit,
    onOpenLetters: () -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var items by remember(section.key) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var loading by remember(section.key) { mutableStateOf(true) }
    var error by remember(section.key) { mutableStateOf<String?>(null) }

    LaunchedEffect(session, section.key) {
        if (session == null) return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (section.kind == "movie") session.randomMovies(section.key, 10u)
                else session.randomShows(section.key, 10u)
            }
        }
        result.onSuccess { items = it }.onFailure { error = "Could not load random picks." }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(
            title = if (section.kind == "movie") "movies" else "tv series",
            backLabel = "library",
            onBack = onBack,
            onExit = onExit
        )
        Column(Modifier.fillMaxSize().padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            MetroTile(
                title = "all",
                subtitle = "A–Z · ${section.itemCount} titles",
                background = Metro.Accent,
                modifier = Modifier.fillMaxWidth().height(84.dp),
                onClick = onOpenLetters
            )
            error?.let { MetroText(it, size = 14, color = Metro.Advisory) }
            if (loading) {
                MetroText("picking 10 titles…", color = Metro.Soft)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(Metro.Gap),
                    verticalArrangement = Arrangement.spacedBy(Metro.Gap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items) { item ->
                        LibraryPosterCard(session, item) { onOpenItem(item) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LettersScreen(
    session: PlexSession?,
    section: LibrarySection,
    onSelectLetter: (String) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    val allLetters = remember { listOf("#") + ('A'..'Z').map { it.toString() } }
    var counts by remember(section.key) { mutableStateOf<Map<String, UInt>>(emptyMap()) }
    var loading by remember(section.key) { mutableStateOf(true) }

    LaunchedEffect(session, section.key) {
        if (session == null) return@LaunchedEffect
        loading = true
        val result = withContext(Dispatchers.IO) {
            runCatching { session.letterCounts(section.key) }
        }
        result.onSuccess { list: List<LetterCount> ->
            counts = list.associate { it.letter.uppercase() to it.count }
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "all", backLabel = section.title, onBack = onBack, onExit = onExit)
        if (loading) {
            MetroText("loading letters…", color = Metro.Soft, modifier = Modifier.padding(horizontal = Metro.Margin))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(Metro.Gap),
                verticalArrangement = Arrangement.spacedBy(Metro.Gap),
                modifier = Modifier.fillMaxSize().padding(horizontal = Metro.Margin)
            ) {
                items(allLetters) { letter ->
                    val count = counts[letter] ?: 0u
                    val enabled = count > 0u
                    Column(
                        Modifier.aspectRatio(1f)
                            .background(if (enabled) Metro.AccentTile else Metro.Tile)
                            .clickable(enabled = enabled, role = Role.Button) { onSelectLetter(letter) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetroText(letter, size = 24, weight = FontWeight.Light, color = if (enabled) Metro.Text else Metro.Soft)
                        MetroText(count.toString(), size = 12, color = if (enabled) Metro.Text else Metro.Soft)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LetterOpenScreen(
    session: PlexSession?,
    section: LibrarySection,
    letter: String,
    onOpenItem: (LibraryItem) -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    var items by remember(section.key, letter) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var loading by remember(section.key, letter) { mutableStateOf(true) }
    var error by remember(section.key, letter) { mutableStateOf<String?>(null) }

    LaunchedEffect(session, section.key, letter) {
        if (session == null) return@LaunchedEffect
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching { session.browseLetter(section.key, letter) }
        }
        result.onSuccess { items = it }.onFailure { error = "Could not load titles for $letter." }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = letter, backLabel = "all", onBack = onBack, onExit = onExit)
        if (loading) {
            MetroText("loading…", color = Metro.Soft, modifier = Modifier.padding(horizontal = Metro.Margin))
        } else if (error != null) {
            MetroText(error.orEmpty(), color = Metro.Advisory, modifier = Modifier.padding(horizontal = Metro.Margin))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = Metro.Margin),
                verticalArrangement = Arrangement.spacedBy(Metro.Gap)
            ) {
                items(items) { item ->
                    Row(
                        Modifier.fillMaxWidth()
                            .height(84.dp)
                            .background(Metro.Tile)
                            .clickable(role = Role.Button) { onOpenItem(item) }
                    ) {
                        PosterImage(session, item.poster, maxHeightPx = 180, modifier = Modifier.width(56.dp).fillMaxHeight())
                        Column(
                            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetroText(item.title, size = 17, maxLines = 1)
                            val meta = listOfNotNull(
                                item.year?.toString(),
                                if (item.watched) "watched" else null
                            ).joinToString(" · ")
                            MetroText(meta, size = 13, color = Metro.Soft)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryPosterCard(
    session: PlexSession?,
    item: LibraryItem,
    onClick: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().background(Metro.Tile).clickable(role = Role.Button, onClick = onClick)
    ) {
        PosterImage(
            session = session,
            path = item.poster,
            maxHeightPx = 300,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
        )
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetroText(item.title, size = 13, maxLines = 2)
            item.year?.let { MetroText(it.toString(), size = 11, color = Metro.Soft) }
        }
    }
}
