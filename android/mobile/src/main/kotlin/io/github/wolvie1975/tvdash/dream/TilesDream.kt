package io.github.wolvie1975.tvdash.dream

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.data.WeatherIcons
import io.github.wolvie1975.tvdash.phone.metro.Metro
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class TileFace(
    val number: String? = null,
    val label: String,
    val icon: Int? = null,
    val art: DreamArt? = null,
    /** A game: a small line on top, then each team and its score. */
    val top: String? = null,
    val teams: List<Pair<String, String>> = emptyList()
)

internal data class TileSpec(
    val id: String,
    val w: Int,
    val h: Int,
    val color: Color,
    val front: TileFace,
    val back: TileFace? = null
)

internal object TileWallRules {
    const val FLIP_MS = 6_000L
    const val MOVE_MS = 3 * 60_000L
    /** Flips go around the wall instead of straight down it. */
    val flipOrder = listOf("sports", "leaf", "resume", "weather", "library")

    /** Column and row of each tile on a 4 x 8 wall. */
    val tall = listOf(
        mapOf("clock" to (0 to 0), "weather" to (0 to 2), "sports" to (2 to 2), "resume" to (0 to 4), "texts" to (0 to 6), "missed" to (1 to 6), "alarm" to (2 to 6), "leaf" to (0 to 7), "library" to (2 to 7)),
        mapOf("resume" to (0 to 0), "leaf" to (0 to 2), "library" to (2 to 2), "clock" to (0 to 3), "sports" to (0 to 5), "weather" to (2 to 5), "alarm" to (0 to 7), "texts" to (2 to 7), "missed" to (3 to 7)),
        mapOf("weather" to (0 to 0), "sports" to (2 to 0), "texts" to (0 to 2), "missed" to (1 to 2), "alarm" to (2 to 2), "resume" to (0 to 3), "library" to (0 to 5), "leaf" to (2 to 5), "clock" to (0 to 6))
    )

    /** The same tiles on an 8 x 4 wall, for a phone on its side. */
    val wide = listOf(
        mapOf("clock" to (0 to 0), "resume" to (4 to 0), "weather" to (0 to 2), "sports" to (2 to 2), "alarm" to (4 to 2), "texts" to (6 to 2), "missed" to (7 to 2), "leaf" to (4 to 3), "library" to (6 to 3)),
        mapOf("resume" to (0 to 0), "clock" to (4 to 0), "alarm" to (0 to 2), "texts" to (2 to 2), "missed" to (3 to 2), "leaf" to (0 to 3), "library" to (2 to 3), "sports" to (4 to 2), "weather" to (6 to 2)),
        mapOf("weather" to (0 to 0), "sports" to (2 to 0), "clock" to (4 to 0), "resume" to (0 to 2), "leaf" to (4 to 2), "library" to (6 to 2), "texts" to (4 to 3), "missed" to (5 to 3), "alarm" to (6 to 3))
    )

    private fun game(s: DreamState): TileFace? {
        s.liveGame?.let {
            return TileFace(label = it.broadcasts.ifBlank { it.leagueLabel }, top = it.headerText.ifBlank { "live" },
                teams = listOf(it.awayName to it.awayScore, it.homeName to it.homeScore))
        }
        val next = s.nextGame ?: return null
        val at = s.nextGameAt ?: return null
        return TileFace(label = next.broadcasts.ifBlank { next.leagueLabel },
            top = DreamRules.time(at, s.is24h, period = true).lowercase(Locale.US),
            teams = listOf(next.awayName to "", next.homeName to ""))
    }

    fun tiles(s: DreamState): List<TileSpec> {
        val wet = s.wet?.takeIf { it.start.isAfter(s.now) }
        val weatherBack = when {
            s.temp == null -> null
            wet != null -> TileFace("${wet.startTemp}°", "${wet.label} from ${DreamRules.hour(wet.start, s.is24h).lowercase(Locale.US)}", WeatherIcons.drawableOrNull(wet.glyph))
            s.lowNext12h != null -> TileFace("${s.lowNext12h}°", "low, next 12 hours")
            else -> null
        }
        val tomorrow = s.tomorrow?.let {
            TileFace("${Math.round(it.high)}°", "tomorrow's high", WeatherIcons.drawableOrNull(it.glyph))
        }
        val leaf = s.leaf
        val resume = s.resume.map { TileFace(label = it.line, art = it) }
        val days = s.alarmAt?.let { java.time.temporal.ChronoUnit.DAYS.between(s.now.toLocalDate(), it.toLocalDate()) }
        return listOf(
            TileSpec("clock", 4, 2, Metro.AccentTile, TileFace(DreamRules.time(s.now, s.is24h),
                s.now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)).lowercase(Locale.US))),
            TileSpec("weather", 2, 2, Color(0xFF3D5161),
                if (s.temp != null) TileFace("${s.temp}°", s.weatherLabel, WeatherIcons.drawableOrNull(s.weatherGlyph)) else TileFace(label = "weather"),
                weatherBack),
            TileSpec("sports", 2, 2, Color(0xFFB13A30),
                if (s.sports?.count != null) TileFace(s.sports.count, s.sports.subtitle) else TileFace(label = "sports"), game(s)),
            TileSpec("resume", 4, 2, Metro.Tile, resume.firstOrNull() ?: TileFace(label = "nothing to resume"), resume.getOrNull(1)),
            TileSpec("texts", 1, 1, Color(0xFF00796B), TileFace(count(s.texts), if (s.texts == 1) "text" else "texts")),
            TileSpec("missed", 1, 1, Metro.TileLight, TileFace(count(s.missedCalls), "missed")),
            TileSpec("alarm", 2, 1, Metro.TileLight,
                if (s.alarmAt != null && days != null) TileFace(DreamRules.time(s.alarmAt, s.is24h),
                    s.alarmAt.format(DateTimeFormatter.ofPattern((if (days >= 7) "MMM d" else "EEEE") + if (s.is24h) "" else " a", Locale.US)).lowercase(Locale.US), R.drawable.ic_alarm)
                else TileFace(label = "no alarm")),
            // Not charging: tomorrow's weather takes the Leaf's place, as on Start.
            when {
                leaf == null -> TileSpec("leaf", 2, 1, Color(0xFF3D5161), tomorrow ?: TileFace(label = "leaf not charging"))
                leaf.done -> TileSpec("leaf", 2, 1, Color(0xFF2E7D46), TileFace("${leaf.pct}%", "leaf done"))
                else -> TileSpec("leaf", 2, 1, Color(0xFF2E7D46), TileFace("${leaf.pct}%", "leaf charging"),
                    TileFace(DreamRules.time(leaf.stopAt, s.is24h), "leaf reaches ${leaf.targetPct}%"))
            },
            TileSpec("library", 2, 1, Metro.Purple,
                if (s.newInLibrary != null) TileFace(s.newInLibrary, "new in library") else TileFace(label = "library"),
                s.recent.firstOrNull()?.let { TileFace(label = it.title, art = it) })
        )
    }

    private fun count(n: Int): String? = io.github.wolvie1975.tvdash.data.TileCounts.formatCount(n)
}

@Composable
internal fun TilesDream(state: DreamState, loadArt: suspend (DreamArt) -> ImageBitmap?) {
    var arrangement by remember { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TileWallRules.MOVE_MS)
            arrangement++
        }
    }
    LaunchedEffect(Unit) {
        var i = 0
        while (true) {
            delay(TileWallRules.FLIP_MS)
            val id = TileWallRules.flipOrder[i++ % TileWallRules.flipOrder.size]
            flipped = if (id in flipped) flipped - id else flipped + id
        }
    }
    TileWall(state, arrangement, flipped, loadArt)
}

@Composable
internal fun TileWall(
    state: DreamState,
    arrangement: Int,
    flipped: Set<String>,
    loadArt: suspend (DreamArt) -> ImageBitmap?
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        val wide = maxWidth > maxHeight
        val cols = if (wide) 8 else 4
        val rows = if (wide) 4 else 8
        val gap = Metro.Gap
        val unit = min((maxWidth - 24.dp - gap * (cols - 1)) / cols, (maxHeight - 24.dp - gap * (rows - 1)) / rows)
        val left = (maxWidth - unit * cols - gap * (cols - 1)) / 2
        val top = (maxHeight - unit * rows - gap * (rows - 1)) / 2
        val places = (if (wide) TileWallRules.wide else TileWallRules.tall).let { it[arrangement % it.size] }
        TileWallRules.tiles(state).forEach { tile ->
            key(tile.id) {
                val (col, row) = places.getValue(tile.id)
                val move = tween<Dp>(1_100, easing = FastOutSlowInEasing)
                val x by animateDpAsState(left + (unit + gap) * col, move, label = "x")
                val y by animateDpAsState(top + (unit + gap) * row, move, label = "y")
                FlipTile(
                    tile, tile.id in flipped && tile.back != null, state.night, unit.value / 91f, loadArt,
                    Modifier.offset(x, y).size(unit * tile.w + gap * (tile.w - 1), unit * tile.h + gap * (tile.h - 1))
                )
            }
        }
    }
}

@Composable
private fun FlipTile(
    tile: TileSpec,
    back: Boolean,
    night: Boolean,
    scale: Float,
    loadArt: suspend (DreamArt) -> ImageBitmap?,
    modifier: Modifier
) {
    val turn by animateFloatAsState(if (back) 180f else 0f, tween(800), label = "turn")
    val fill by animateColorAsState(if (night) Color.Black else tile.color, tween(1_000), label = "fill")
    val edge by animateColorAsState(if (night) lerp(Color.Black, tile.color, .62f) else tile.color, tween(1_000), label = "edge")
    val ink by animateColorAsState(if (night) Color(0xFF9A9A9A) else Color.White, tween(1_000), label = "ink")
    // Both sides load ahead, so a flip never shows an empty tile.
    val frontArt by rememberArt(tile.front.art, loadArt)
    val backArt by rememberArt(tile.back?.art, loadArt)
    val showBack = turn > 90f && tile.back != null
    Box(
        modifier
            .graphicsLayer {
                rotationX = if (showBack) turn - 180f else turn
                cameraDistance = 14f * density
            }
            .background(fill)
            .border(1.5.dp, edge)
            .clipToBounds()
    ) {
        Face(tile, if (showBack) tile.back!! else tile.front, if (showBack) backArt else frontArt, ink, if (night) .16f else 1f, scale)
    }
}

@Composable
private fun BoxScope.Face(
    tile: TileSpec,
    face: TileFace,
    picture: ImageBitmap?,
    ink: Color,
    artAlpha: Float,
    k: Float
) {
    val big = tile.h == 2
    if (face.art != null) {
        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = artAlpha) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.3f to Color.Transparent, 1f to Color(0xC8000000))))
    }
    val edge = Modifier.padding(horizontal = (13 * k).dp)
    when {
        tile.id == "clock" -> {
            TileText(face.number.orEmpty(), 124 * k, ink, edge.align(Alignment.TopStart).offset(y = (-22 * k).dp), 300)
            TileText(face.label, 19 * k, ink, edge.align(Alignment.BottomStart).padding(bottom = (9 * k).dp))
            return
        }
        tile.id == "resume" && face.art != null -> Column(edge.align(Alignment.BottomStart).padding(bottom = (9 * k).dp)) {
            TileText(face.art.title, 27 * k, ink, weight = 300)
            TileText(face.art.line, 15 * k, ink)
        }
        else -> TileText(face.label, (if (face.art != null) 18 else 15) * k, ink, edge.align(Alignment.BottomStart).padding(bottom = (8 * k).dp))
    }
    face.number?.let {
        TileText(it, (if (big) 72 else 42) * k, ink,
            if (big) edge.align(Alignment.CenterStart) else edge.align(Alignment.TopStart).offset(y = (1 * k).dp), 300)
    }
    face.icon?.let {
        val size = if (big) 58 else 30
        Image(painterResource(it), null, Modifier.align(Alignment.TopEnd).padding(top = ((if (big) 10 else 14) * k).dp, end = (12 * k).dp).size((size * k).dp),
            colorFilter = ColorFilter.tint(ink))
    }
    face.top?.let { TileText(it, 15 * k, ink, edge.align(Alignment.TopStart).padding(top = (10 * k).dp)) }
    if (face.teams.isNotEmpty()) Column(edge.align(Alignment.Center).fillMaxWidth()) {
        face.teams.forEach { (team, score) ->
            Row(Modifier.fillMaxWidth()) {
                TileText(team, 23 * k, ink, Modifier.weight(1f), 300)
                TileText(score, 23 * k, ink, weight = 300)
            }
        }
    }
}

@Composable
private fun TileText(text: String, size: Float, color: Color, modifier: Modifier = Modifier, weight: Int = 400) =
    DreamText(text, size, color, modifier, weight, DreamType.Metro)

@Composable
internal fun rememberArt(art: DreamArt?, load: suspend (DreamArt) -> ImageBitmap?): State<ImageBitmap?> =
    produceState<ImageBitmap?>(null, art?.path) {
        value = null
        while (art != null && value == null) {
            value = load(art)
            if (value == null) delay(60_000L)
        }
    }
