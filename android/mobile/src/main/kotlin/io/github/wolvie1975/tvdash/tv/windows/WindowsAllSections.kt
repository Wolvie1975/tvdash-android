package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.SportsStore
import io.github.wolvie1975.tvdash.data.StreamingApps
import io.github.wolvie1975.tvdash.phone.metro.BackdropImage
import io.github.wolvie1975.tvdash.phone.metro.PosterImage
import kotlin.math.roundToInt

/**
 * V1-style 4-over-3 All Sections overview with live mini-previews over the dimmed backdrop.
 */
@Composable
internal fun AllSectionsGrid(
    focusedSection: TvSection,
    session: PlexSession?,
    continueItems: List<ContinueItem>,
    recentlyAdded: List<LibraryItem>,
    onFocusSection: (TvSection) -> Unit,
    onSelectSection: (TvSection) -> Unit
) {
    val context = LocalContext.current
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val todaySports by SportsStore.today.collectAsState()
    val lastUsedVer by StreamingApps.lastUsedVersion.collectAsStateWithLifecycle()

    val hero = continueItems.firstOrNull()
    val topApp = rememberTopAppName(context, lastUsedVer)
    val liveCount = todaySports.liveCount

    fun subtitleFor(sec: TvSection): String = when (sec) {
        TvSection.HOME -> hero?.let { item ->
            val left = remainingLabel(item)
            if (left != null) "${item.title}, $left" else item.title
        } ?: "Continue watching"
        TvSection.APPS -> if (topApp != null) "$topApp last used" else "Streaming apps"
        TvSection.INFO -> weather?.let {
            "${it.temperature.roundToInt()}° ${it.condition.lowercase()}"
        } ?: "Weather & Leaf"
        TvSection.LIBRARY -> if (recentlyAdded.isNotEmpty()) {
            "${recentlyAdded.size} new title${if (recentlyAdded.size == 1) "" else "s"}"
        } else "Movies & TV"
        TvSection.COLLECTIONS -> ""
        TvSection.SPORTS -> if (liveCount > 0) "$liveCount live now" else "Scores & schedule"
        TvSection.SETTINGS -> "Display, accounts"
    }

    val firstRow = TvSection.entries.take(4)
    val secondRow = TvSection.entries.drop(4)

    Box(Modifier.fillMaxSize().background(Color(0x990B1020))) {
        // Row 1: x = 60 + 460 * i, y = 264
        firstRow.forEachIndexed { idx, sec ->
            SectionWindowCard(
                section = sec,
                subtitle = subtitleFor(sec),
                focused = sec == focusedSection,
                modifier = Modifier.offset(x = (60 + 460 * idx).dp, y = 264.dp),
                onFocus = { onFocusSection(sec) },
                onClick = { onSelectSection(sec) }
            ) {
                SectionPreviewContent(
                    section = sec,
                    session = session,
                    hero = hero,
                    continueItems = continueItems,
                    recentlyAdded = recentlyAdded,
                    weatherTemp = weather?.temperature,
                    weatherCondition = weather?.condition,
                    liveGames = liveCount
                )
            }
        }
        // Row 2: centered 3 windows, y = 602
        val row2Width = 3 * 420 + 2 * 40
        val startX = (1920 - row2Width) / 2
        secondRow.forEachIndexed { idx, sec ->
            SectionWindowCard(
                section = sec,
                subtitle = subtitleFor(sec),
                focused = sec == focusedSection,
                modifier = Modifier.offset(x = (startX + 460 * idx).dp, y = 602.dp),
                onFocus = { onFocusSection(sec) },
                onClick = { onSelectSection(sec) }
            ) {
                SectionPreviewContent(
                    section = sec,
                    session = session,
                    hero = hero,
                    continueItems = continueItems,
                    recentlyAdded = recentlyAdded,
                    weatherTemp = weather?.temperature,
                    weatherCondition = weather?.condition,
                    liveGames = liveCount
                )
            }
        }
    }
}

private fun rememberTopAppName(context: android.content.Context, version: Int): String? {
    val prefs = context.getSharedPreferences("tvdash_streaming_apps", android.content.Context.MODE_PRIVATE)
    val ordered = StreamingApps.ordered(context)
    return ordered.firstOrNull { prefs.getLong("last_used_${it.id}", 0L) > 0L }?.name
        ?: ordered.firstOrNull()?.name
}

private fun remainingLabel(item: ContinueItem): String? {
    val dur = item.durationMs?.toLong()?.takeIf { it > 0L } ?: return null
    val mins = ((dur - item.resumeMs.toLong()).coerceAtLeast(0L) / 60_000L)
    if (mins <= 0L) return null
    val h = mins / 60L
    val m = mins % 60L
    return if (h > 0) "$h h $m min left" else "$m min left"
}

@Composable
private fun SectionWindowCard(
    section: TvSection,
    subtitle: String,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    preview: @Composable BoxScope.() -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "all-sections-scale"
    )
    Column(
        modifier.width(420.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .winInteractive(section, onFocus = onFocus, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(420.dp, 225.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF161B28))
                .winFocusRing(focused, radiusDp = 14, allSections = true),
            content = preview
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            WinText(section.label, size = 26, weight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (subtitle.isNotBlank()) {
                WinText(subtitle, size = 20, color = Win.Sub, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BoxScope.SectionPreviewContent(
    section: TvSection,
    session: PlexSession?,
    hero: ContinueItem?,
    continueItems: List<ContinueItem>,
    recentlyAdded: List<LibraryItem>,
    weatherTemp: Double?,
    weatherCondition: String?,
    liveGames: Int
) {
    when (section) {
        TvSection.HOME -> HomePreview(session, hero, continueItems)
        TvSection.APPS -> AppsPreview()
        TvSection.INFO -> InfoPreview(weatherTemp, weatherCondition)
        TvSection.LIBRARY -> LibraryPreview(session, hero, recentlyAdded, continueItems)
        TvSection.COLLECTIONS -> CollectionsPreview(session, recentlyAdded)
        TvSection.SPORTS -> SportsPreview(liveGames)
        TvSection.SETTINGS -> SettingsPreview()
    }
}

@Composable
private fun BoxScope.HomePreview(
    session: PlexSession?,
    hero: ContinueItem?,
    continueItems: List<ContinueItem>
) {
    val bg = hero?.backdrop ?: hero?.poster
    if (bg != null) {
        if (hero?.backdrop != null) {
            BackdropImage(session, bg, widthPx = 420, heightPx = 225, modifier = Modifier.fillMaxSize(), fallback = Color(0xFF1A2233))
        } else {
            PosterImage(session, bg, maxHeightPx = 260, modifier = Modifier.fillMaxSize(), fallback = Color(0xFF1A2233), alignment = Alignment.TopCenter)
        }
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to Color(0x44090D16), 0.55f to Color(0xAA090D16), 1f to Color(0xEE090D16))
        )
    )
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WinText("Up next", size = 10, color = Win.Sub)
            WinText(hero?.title ?: "tvdash", size = 24, weight = FontWeight.Bold, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                PreviewPill("Resume", Win.ButtonMain, Win.ButtonMainText)
                PreviewPill("Movie page", Color(0x44FFFFFF), Win.Text)
                PreviewPill("From start", Color(0x44FFFFFF), Win.Text)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val thumbs = continueItems.take(6)
            thumbs.forEach { item ->
                PosterImage(
                    session = session,
                    path = item.poster,
                    maxHeightPx = 90,
                    modifier = Modifier.size(44.dp, 64.dp).clip(RoundedCornerShape(4.dp)),
                    fallback = Color(0xFF283248)
                )
            }
            if (thumbs.isEmpty()) {
                repeat(5) {
                    Box(Modifier.size(44.dp, 64.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF)))
                }
            }
        }
    }
}

@Composable
private fun BoxScope.AppsPreview() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(listOf(Color(0xFF193058), Color(0xFF10192D)))
        )
    )
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WinText("Streaming", size = 10, color = Color(0xFFA78BFA), weight = FontWeight.SemiBold)
            WinText("Apps", size = 24, weight = FontWeight.Bold)
        }
        val appColors = listOf(
            Color(0xFFE50914) to "YT",
            Color(0xFFFF0000) to "YTTV",
            Color(0xFF222222) to "tv+",
            Color(0xFF1A1F71) to "Prime",
            Color(0xFF113CCF) to "D+",
            Color(0xFF1CE783) to "Hulu",
            Color(0xFFB91C1C) to "N",
            Color(0xFF7C3AED) to "Tubi"
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            appColors.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (bg, label) ->
                        Box(
                            Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(5.dp)).background(bg),
                            contentAlignment = Alignment.Center
                        ) {
                            WinText(label, size = 11, color = Color.White, weight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.InfoPreview(temp: Double?, condition: String?) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF182230), Color(0xFF0E131D)))
        )
    )
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        val headline = if (temp != null) "${temp.roundToInt()}° ${condition.orEmpty().lowercase()}" else "Weather & Leaf"
        WinText(headline, size = 18, weight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxWidth().height(92.dp)) {
            val pts = listOf(0.55f, 0.42f, 0.34f, 0.38f, 0.46f, 0.56f, 0.63f, 0.68f, 0.72f)
            val step = size.width / (pts.size - 1).toFloat()
            val path = Path()
            pts.forEachIndexed { idx, p ->
                val x = idx * step
                val y = size.height * p
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = Color(0xFFFFD27A), style = Stroke(width = 3.5f, cap = StrokeCap.Round))
            // subtle rain bars
            drawRect(Color(0x555B9DFF), Offset(size.width * 0.2f, size.height * 0.8f), Size(10f, size.height * 0.2f))
            drawRect(Color(0x555B9DFF), Offset(size.width * 0.6f, size.height * 0.72f), Size(10f, size.height * 0.28f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("Thu", "Fri", "Sat", "Sun", "Mon").forEach { d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WinText(d, size = 10, color = Win.Muted)
                    WinText("--°", size = 11, color = Win.Sub, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.LibraryPreview(
    session: PlexSession?,
    hero: ContinueItem?,
    recentlyAdded: List<LibraryItem>,
    continueItems: List<ContinueItem>
) {
    val bg = recentlyAdded.firstOrNull()?.backdrop ?: hero?.backdrop
    if (bg != null) {
        BackdropImage(session, bg, widthPx = 420, heightPx = 225, modifier = Modifier.fillMaxSize(), fallback = Color(0xFF1A2233))
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to Color(0x55090D16), 0.6f to Color(0xBB090D16), 1f to Color(0xEE090D16))
        )
    )
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WinText("Library", size = 22, weight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PreviewPill("Movies", Color(0x44FFFFFF), Win.Text)
                PreviewPill("TV Series", Color(0xFFFACC15), Color(0xFF11151F))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val posters = recentlyAdded.map { it.poster }.ifEmpty { continueItems.map { it.poster } }.take(6)
            posters.forEach { p ->
                PosterImage(session, p, maxHeightPx = 90, modifier = Modifier.size(44.dp, 64.dp).clip(RoundedCornerShape(4.dp)), fallback = Color(0xFF283248))
            }
            if (posters.isEmpty()) {
                repeat(5) {
                    Box(Modifier.size(44.dp, 64.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF)))
                }
            }
        }
    }
}

@Composable
private fun BoxScope.CollectionsPreview(
    session: PlexSession?,
    recentlyAdded: List<LibraryItem>
) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF231B2A), Color(0xFF11131D)))
        )
    )
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                WinText("Collections", size = 10, color = Color(0xFFF472B6), weight = FontWeight.SemiBold)
                WinText("Movie Sets", size = 18, weight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                recentlyAdded.take(3).forEach { item ->
                    PosterImage(session, item.poster, maxHeightPx = 70, modifier = Modifier.size(30.dp, 45.dp).clip(RoundedCornerShape(3.dp)), fallback = Color(0xFF332A3C))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(4) {
                        Box(Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x28FFFFFF)))
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.SportsPreview(liveGames: Int) {
    Box(Modifier.fillMaxSize().background(Color(0xFF141923)))
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            PreviewPill("Scoreboard", Color(0x44FFFFFF), Win.Text)
            if (liveGames > 0) PreviewPill("$liveGames live", Color(0xFFBE185D), Color.White)
            PreviewPill("Today", Color(0x22FFFFFF), Win.Sub)
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(Color(0xFF1F2736)).padding(8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(Modifier.fillMaxWidth(0.5f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x44FFFFFF)))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF)))
                        Box(Modifier.fillMaxWidth(0.85f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x22FFFFFF)))
                    }
                    Box(Modifier.fillMaxWidth(0.6f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF)))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) {
                Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x1FFFFFFF)))
            }
        }
    }
}

@Composable
private fun BoxScope.SettingsPreview() {
    Box(Modifier.fillMaxSize().background(Color(0xFF161C28)))
    val tiles = listOf(
        Color(0xFF5B9DFF) to "Display",
        Color(0xFF34D399) to "Accounts",
        Color(0xFFF59E0B) to "Streaming",
        Color(0xFFEC4899) to "Sports",
        Color(0xFF60A5FA) to "Server",
        Color(0xFFA78BFA) to "Diagnostics",
        Color(0xFF38BDF8) to "What's new",
        Color(0xFFEF4444) to "Quit"
    )
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (accent, label) ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(Color(0xFF232C3D)).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(accent))
                        Spacer(Modifier.height(6.dp))
                        WinText(label, size = 10, color = Win.Sub, weight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPill(label: String, bg: Color, fg: Color) {
    Box(
        Modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        WinText(label, size = 10, color = fg, weight = FontWeight.SemiBold)
    }
}
