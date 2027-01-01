package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.WeatherInfo
import io.github.wolvie1975.tvdash.data.TileDisplay
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.notices.NoticeCounts
import java.util.Locale
import kotlin.math.roundToInt

private val OnAccentSoft = Color(0xFFD8EBF5)
private val SportsRed = Color(0xFFB13A30)
private val OnSportsSoft = Color(0xFFFADBD8)
private const val POSTER_FRACTION = 0.44f

/** Everything on Start, drawn from plain values. [StartScreen] supplies them. */
@Composable
internal fun StartContent(
    session: PlexSession?,
    serverName: String?,
    clock: String,
    date: String,
    tvOffSecondsLeft: Int?,
    busy: Boolean,
    error: String?,
    hero: ContinueItem?,
    heroUnplugged: Boolean,
    heroResumeMs: Long,
    others: List<ContinueItem>,
    resumePosition: (ContinueItem) -> Long,
    notices: NoticeCounts,
    /** Null when Settings hides the sports tile. */
    sports: TileDisplay?,
    library: TileDisplay,
    newestPoster: String?,
    weather: WeatherInfo?,
    onPlayHero: () -> Unit,
    onOpenDetail: (ContinueItem) -> Unit,
    onOpenTexts: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenInfo: () -> Unit,
    onOpenSports: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        Modifier.fillMaxSize()
            .background(Metro.Bg)
            .verticalScroll(rememberScrollState())
            .then(modifier)
            .padding(horizontal = Metro.Margin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Metro.Gap)
    ) {
        if (hero != null) {
            ResumeTile(
                session, hero, heroUnplugged, heroResumeMs, clock, date, tvOffSecondsLeft,
                onPlay = onPlayHero, onDetails = { onOpenDetail(hero) }, onExit = onExit
            )
        } else {
            ClockTile(
                clock = clock,
                date = date,
                tvOffSecondsLeft = tvOffSecondsLeft,
                minHeight = 176.dp,
                onClick = onRefresh,
                onExit = onExit
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MetroText(
                        if (busy) "loading…" else "continue watching",
                        size = 20,
                        weight = FontWeight.Light,
                        maxLines = 1
                    )
                    MetroText(serverName ?: "Plex", size = 13, color = OnAccentSoft, maxLines = 1)
                }
            }
        }

        error?.let { MetroText(it, size = 14, color = Metro.Advisory) }

        NowRows(sports?.takeIf { it.live }, notices, onOpenSports, onOpenTexts, onOpenCalls)

        if (others.isNotEmpty()) {
            LazyRow(
                Modifier.fillMaxWidth().height(170.dp),
                horizontalArrangement = Arrangement.spacedBy(Metro.Gap)
            ) {
                items(others) { item ->
                    ContinuePoster(session, item, resumePosition(item)) { onOpenDetail(item) }
                }
            }
        }

        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            LibraryTile(session, library, newestPoster, onOpenLibrary, Modifier.weight(1f).fillMaxHeight())
            InformationTile(weather, onOpenInfo, Modifier.weight(1f).fillMaxHeight())
        }

        Row(Modifier.fillMaxWidth().height(100.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            MetroTile(
                title = "apps",
                subtitle = "streaming apps",
                subtitleColor = Color(0xFFD9CCEA),
                background = Metro.Purple,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenApps
            )
            if (sports != null && !sports.live) {
                // Narrower than half the screen, so "99+" needs a smaller size to clear the title.
                SportsTile(sports, countSize = 30, onClick = onOpenSports, modifier = Modifier.weight(1f).fillMaxHeight())
            }
            SettingsTile(onOpenSettings, Modifier.width(64.dp).fillMaxHeight())
        }

        Spacer(Modifier.height(8.dp))
    }
}

/**
 * What is happening now: live games, unread texts and missed calls. Gone when there is none.
 * With all three, sports takes a row of its own so the names still fit.
 */
@Composable
private fun NowRows(
    liveSports: TileDisplay?,
    notices: NoticeCounts,
    onOpenSports: () -> Unit,
    onOpenTexts: () -> Unit,
    onOpenCalls: () -> Unit
) {
    val texts = notices.unreadTexts > 0
    val calls = notices.missedCalls > 0
    val sportsAlone = liveSports != null && texts && calls
    if (liveSports != null && sportsAlone) {
        SportsTile(liveSports, onClick = onOpenSports, modifier = Modifier.fillMaxWidth().height(88.dp))
    }
    if (liveSports == null && !texts && !calls) return
    Row(Modifier.fillMaxWidth().height(88.dp), horizontalArrangement = Arrangement.spacedBy(Metro.Gap)) {
        if (liveSports != null && !sportsAlone) {
            SportsTile(liveSports, onClick = onOpenSports, modifier = Modifier.weight(1f).fillMaxHeight())
        }
        if (texts) {
            MetroTile(
                title = "${notices.unreadTexts} text${if (notices.unreadTexts == 1) "" else "s"}",
                subtitle = listOfNotNull(notices.latestTextSender ?: "sender hidden", notices.latestTextTime)
                    .joinToString(" · "),
                subtitleColor = Color(0xFFD5F0EC),
                background = Color(0xFF00756B),
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenTexts
            )
        }
        if (calls) {
            MetroTile(
                title = "${notices.missedCalls} missed",
                subtitle = listOfNotNull(notices.latestCaller, notices.latestCallTime).joinToString(" · ")
                    .ifBlank { "tap to open Phone" },
                background = Metro.TileLight,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenCalls
            )
        }
    }
}

@Composable
private fun SportsTile(tile: TileDisplay, onClick: () -> Unit, modifier: Modifier, countSize: Int = 44) {
    MetroTile(
        title = "sports",
        subtitle = tile.subtitle,
        count = tile.count,
        countSize = countSize,
        contentDescription = tile.contentDescription,
        subtitleColor = OnSportsSoft,
        background = SportsRed,
        modifier = modifier,
        onClick = onClick
    )
}

@Composable
private fun ContinuePoster(session: PlexSession?, item: ContinueItem, resumeMs: Long, onClick: () -> Unit) {
    val spoken = listOfNotNull(item.title, item.episodeLabel).joinToString(", ")
    Box(
        Modifier.width(108.dp).fillMaxHeight()
            .background(Metro.TileLight)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "Continue $spoken"
                role = Role.Button
            }
    ) {
        // The title shows until the poster covers it, and stays when there is no poster.
        MetroText(item.title, size = 14, maxLines = 5, modifier = Modifier.padding(10.dp))
        PosterImage(session, item.poster, maxHeightPx = 480, modifier = Modifier.fillMaxSize(), fallback = Color.Transparent)
        ProgressLine(watchedFraction(item, resumeMs))
    }
}

@Composable
private fun LibraryTile(
    session: PlexSession?,
    tile: TileDisplay,
    newestPoster: String?,
    onClick: () -> Unit,
    modifier: Modifier
) {
    Row(
        modifier.background(Metro.Accent)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = tile.contentDescription
                role = Role.Button
            }
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp, top = 12.dp, bottom = 10.dp, end = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            MetroText("library", size = 20, weight = FontWeight.Light, maxLines = 1)
            tile.count?.let { MetroText(it, size = capped(30), weight = FontWeight.Light, maxLines = 1) }
            MetroText(
                if (tile.count != null && newestPoster != null) "new" else tile.subtitle,
                size = 13,
                color = Color(0xFFE0F4FC),
                maxLines = 1
            )
        }
        if (newestPoster != null) {
            PosterImage(
                session,
                newestPoster,
                maxHeightPx = 360,
                modifier = Modifier.width(80.dp).fillMaxHeight(),
                fallback = Color.Transparent
            )
        }
    }
}

@Composable
private fun InformationTile(weather: WeatherInfo?, onClick: () -> Unit, modifier: Modifier) {
    Box(modifier) {
        MetroTile(
            title = "information",
            subtitle = if (weather != null) {
                "${weather.temperature.roundToInt()}° · ${WeatherIcons.shortLabel(weather.glyph)}"
            } else {
                "weather · leaf"
            },
            subtitleEndPadding = if (weather != null) 44.dp else 0.dp,
            background = Metro.TileLight,
            modifier = Modifier.fillMaxSize(),
            onClick = onClick
        )
        if (weather != null) {
            Image(
                painter = painterResource(WeatherIcons.resolve(weather.glyph).drawableRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 8.dp)
                    .size(42.dp)
            )
        }
    }
}

@Composable
private fun SettingsTile(onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier.background(Metro.Tile).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_settings),
            contentDescription = "settings",
            modifier = Modifier.size(30.dp)
        )
    }
}

/** A size in sp that stays put when the system font is enlarged, for numbers that are already large. */
@Composable
private fun capped(size: Int): Int = (size / LocalDensity.current.fontScale.coerceAtLeast(1f)).toInt()

private fun watchedFraction(item: ContinueItem, resumeMs: Long): Float =
    item.durationMs?.takeIf { it > 0u }?.let { (resumeMs.toFloat() / it.toFloat()).coerceIn(0f, 1f) } ?: 0f

@Composable
private fun BoxScope.ProgressLine(progress: Float) {
    if (progress <= 0f) return
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66000000)))
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(4.dp).background(Metro.Text))
}

@Composable
private fun ResumeTile(
    session: PlexSession?,
    hero: ContinueItem,
    unplugged: Boolean,
    resumeMs: Long,
    clock: String,
    date: String,
    tvOffSecondsLeft: Int?,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onExit: () -> Unit
) {
    ClockTile(
        clock = clock,
        date = date,
        tvOffSecondsLeft = tvOffSecondsLeft,
        minHeight = 244.dp,
        progress = watchedFraction(hero, resumeMs),
        poster = { PosterImage(session, hero.poster, maxHeightPx = 720, modifier = Modifier.fillMaxSize()) },
        onClick = onPlay,
        onExit = onExit
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetroText(
                if (unplugged) "unplugged · paused" else "resume",
                size = 12,
                color = if (unplugged) Metro.Advisory else Metro.Text,
                weight = FontWeight.SemiBold
            )
            MetroText(hero.title, size = 22, weight = FontWeight.Light, maxLines = 2)
            val sub = listOfNotNull(hero.subtitle, hero.episodeLabel).joinToString(" · ")
            if (sub.isNotBlank()) MetroText(sub, size = 13, color = OnAccentSoft, maxLines = 1)
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetroText(if (resumeMs > 0) formatTimeMs(resumeMs) else "start", size = 13, color = OnAccentSoft)
            Box(
                Modifier.clickable(role = Role.Button, onClick = onDetails)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                MetroText("details", size = 12, color = Metro.Text, weight = FontWeight.SemiBold)
            }
        }
    }
}

/** Start's big tile: clock, date and power button on top, [content] under the line. */
@Composable
private fun ClockTile(
    clock: String,
    date: String,
    tvOffSecondsLeft: Int?,
    minHeight: Dp,
    onClick: () -> Unit,
    onExit: () -> Unit,
    progress: Float = 0f,
    poster: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        Modifier.fillMaxWidth()
            .background(Metro.AccentTile)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        // The text sets the height, so large system fonts grow the tile and the poster follows.
        if (poster != null) {
            Box(Modifier.matchParentSize()) {
                Box(Modifier.fillMaxWidth(POSTER_FRACTION).fillMaxHeight()) { poster() }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            if (poster != null) Spacer(Modifier.weight(POSTER_FRACTION))
            Column(
                Modifier.weight(1f - POSTER_FRACTION)
                    .heightIn(min = minHeight)
                    .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    MetroText(
                        clock,
                        size = capped(48),
                        weight = FontWeight.Light,
                        maxLines = 1,
                        modifier = Modifier.padding(end = 34.dp)
                    )
                    if (tvOffSecondsLeft != null) {
                        MetroText("TV is off · closing (${tvOffSecondsLeft}s)", size = 13, color = Metro.Text, maxLines = 1)
                    } else {
                        MetroText(date.lowercase(Locale.ROOT), size = 14, color = OnAccentSoft, maxLines = 1)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x40FFFFFF)))
                    Spacer(Modifier.height(8.dp))
                }
                content()
            }
        }
        ProgressLine(progress)
        ExitButton(onExit, Modifier.align(Alignment.TopEnd), color = Metro.Text)
    }
}
