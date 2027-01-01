package io.github.wolvie1975.tvdash.dream

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

internal data class ArtSlide(val index: Int, val art: DreamArt, val picture: ImageBitmap)

private const val SLIDE_MS = 50_000L
private const val PAN_MS = 56_000

/** What's being watched, then what's new, each picture drifting behind the clock. */
@Composable
internal fun ArtDream(state: DreamState, loadArt: suspend (DreamArt) -> ImageBitmap?) {
    val pictures = remember(state.resume, state.recent) {
        (state.resume.take(4) + state.recent.take(6)).distinctBy { it.path }
    }
    var slide by remember { mutableStateOf<ArtSlide?>(null) }
    LaunchedEffect(pictures) {
        if (pictures.isEmpty()) {
            slide = null
            return@LaunchedEffect
        }
        var i = (slide?.index ?: -1) + 1
        var failed = 0
        while (true) {
            val art = pictures[i % pictures.size]
            val picture = loadArt(art)
            if (picture != null) {
                slide = ArtSlide(i, art, picture)
                failed = 0
                delay(SLIDE_MS)
            } else if (++failed >= pictures.size) {
                // Plex is out of reach. Keep what's up and try again later.
                failed = 0
                delay(SLIDE_MS * 2)
            }
            i++
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        Crossfade(slide, animationSpec = tween(2_400), label = "picture") { s ->
            if (s != null) {
                val pan = remember { Animatable(0f) }
                LaunchedEffect(Unit) { pan.animateTo(1f, tween(PAN_MS, easing = LinearEasing)) }
                DriftingPicture(s.picture) { if (s.index % 2 == 0) pan.value else 1f - pan.value }
            }
        }
        ArtWords(state, slide)
    }
}

/** Fills the screen and slides along whichever side of the picture doesn't fit. */
@Composable
internal fun DriftingPicture(picture: ImageBitmap, pan: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val scale = max(size.width / picture.width, size.height / picture.height) * 1.08f
        val w = picture.width * scale
        val h = picture.height * scale
        // Stay off the very edges, where most artwork has nothing to look at.
        val at = .12f + .76f * pan()
        val left = (size.width - w) * at
        val top = (size.height - h) * (if (size.width > size.height) at else .5f)
        drawContext.transform.translate(left, top)
        drawImage(picture, IntOffset.Zero, IntSize(picture.width, picture.height), IntOffset.Zero,
            IntSize(w.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.Medium)
        drawContext.transform.translate(-left, -top)
    }
}

@Composable
internal fun ArtWords(state: DreamState, slide: ArtSlide?) {
    val veil by animateColorAsState(if (state.night) Color(0xD2000000) else Color.Transparent, tween(1_500), label = "veil")
    val ink by animateColorAsState(if (state.night) Color(0xFFA8A19A) else Color.White, tween(1_500), label = "ink")
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(veil)
            .background(Brush.verticalGradient(0f to Color(0x99000000), .4f to Color.Transparent, .55f to Color.Transparent, 1f to Color(0xCC000000)))
    ) {
        val wide = maxWidth > maxHeight
        val side = if (wide) 56.dp else 28.dp
        // A new height with every picture, so the clock never burns in.
        val step = (slide?.index ?: (state.now.minute / 5)) % 3
        val top by animateDpAsState((if (wide) 20 + step * 10 else 64 + step * 26).dp, tween(2_400), label = "top")
        Column(Modifier.padding(start = side, end = side).offset(y = top)) {
            DreamText(DreamRules.time(state.now, state.is24h), if (wide) 104f else 112f, ink, weight = 300)
            val day = state.now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US))
            DreamText(listOfNotNull(day, state.temp?.let { "$it°" }).joinToString(" · "), 21f, ink)
        }
        AnimatedContent(
            slide?.art,
            Modifier.align(Alignment.BottomStart).padding(start = side, end = side, bottom = if (wide) 32.dp else 60.dp),
            transitionSpec = { fadeIn(tween(900, 1_500)) togetherWith fadeOut(tween(600)) },
            label = "title"
        ) { art ->
            if (art != null) Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                DreamText(art.title, 34f, ink, weight = 500)
                DreamText(art.line, 21f, ink)
                art.progress?.let {
                    Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(4.dp).background(ink.copy(alpha = .27f))) {
                        Box(Modifier.fillMaxWidth(it.coerceIn(0f, 1f)).fillMaxHeight().background(ink))
                    }
                }
            }
        }
    }
}
