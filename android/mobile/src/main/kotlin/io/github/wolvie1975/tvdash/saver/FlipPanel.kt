package io.github.wolvie1975.tvdash.saver

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.coroutines.coroutineContext
import kotlin.math.min

private val flapColor = Color(0xFF1D1E20)

/** Measured letters, kept by letter and size so a turn doesn't measure text on every frame. */
internal class FlipLetters(private val measurer: TextMeasurer, private val family: FontFamily) {
    private val kept = HashMap<Pair<Char, Float>, TextLayoutResult>()
    fun get(scope: DrawScope, char: Char, px: Float): TextLayoutResult = kept.getOrPut(char to px) {
        measurer.measure(
            char.toString(),
            TextStyle(fontSize = with(scope) { px.toSp() }, fontFamily = family, fontWeight = FontWeight.SemiBold)
        )
    }
}

/** Turns the flaps from what they show to what they should show. Nothing is drawn again once they've stopped. */
private class FlipMotion(blank: List<FlipSlot>) {
    var from by mutableStateOf(blank)
    var to by mutableStateOf(blank)
    var elapsedMs by mutableFloatStateOf(Float.MAX_VALUE)

    suspend fun turnTo(next: List<FlipSlot>) {
        from = to
        to = next
        val end = next.indices.filter { FlipRules.changes(from[it], next[it]) }
            .maxOfOrNull { next[it].delayMs + next[it].flapMs * (FlipRules.turn(from[it], next[it], it).size - 1) }
        if (end == null || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            elapsedMs = Float.MAX_VALUE
            return
        }
        elapsedMs = 0f
        val start = withFrameNanos { it }
        while (elapsedMs < end) elapsedMs = withFrameNanos { (it - start) / 1_000_000f }
        elapsedMs = Float.MAX_VALUE
    }
}

/**
 * Draws [slots], designed in a [width] x [height] space, as large as fits and in the middle.
 * [slots] must always have the same flaps in the same order.
 */
@Composable
internal fun FlipPanel(
    slots: List<FlipSlot>,
    width: Float,
    height: Float,
    letterSize: Float,
    nudge: Pair<Float, Float>,
    glow: Float,
    family: FontFamily,
    modifier: Modifier = Modifier,
    extras: DrawScope.(FlipLetters, unit: Float) -> Unit = { _, _ -> }
) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val letters = remember(measurer, family) { FlipLetters(measurer, family) }
    val motion = remember { FlipMotion(slots.map { it.copy(char = ' ') }) }
    LaunchedEffect(slots) { motion.turnTo(slots) }
    val dx by animateFloatAsState(nudge.first, tween(2_000), label = "nudgeX")
    val dy by animateFloatAsState(nudge.second, tween(2_000), label = "nudgeY")

    Canvas(modifier.graphicsLayer { alpha = glow }) {
        val u = min(size.width / width, size.height / height)
        translate((size.width - width * u) / 2f + dx * u, (size.height - height * u) / 2f + dy * u) {
            val from = motion.from
            val to = motion.to
            val elapsed = motion.elapsedMs
            to.forEachIndexed { i, slot -> drawFlap(letters, from[i], slot, i, elapsed, u, letterSize * u) }
            extras(letters, u)
        }
    }
}

private fun DrawScope.drawFlap(letters: FlipLetters, a: FlipSlot, b: FlipSlot, index: Int, elapsedMs: Float, u: Float, px: Float) {
    val topLeft = Offset(b.x * u, b.y * u)
    val box = Size(b.w * u, b.h * u)
    val middle = topLeft.y + box.height / 2f
    val corner = CornerRadius(5f * u)

    fun face(char: Char, color: Color) {
        drawRoundRect(flapColor, topLeft, box, corner)
        if (char == ' ') return
        val t = letters.get(this, char, px)
        drawText(t, color, Offset(topLeft.x + (box.width - t.size.width) / 2f, middle - t.size.height / 2f))
    }
    fun top(draw: DrawScope.() -> Unit) = clipRect(topLeft.x, topLeft.y, topLeft.x + box.width, middle) { draw() }
    fun bottom(draw: DrawScope.() -> Unit) = clipRect(topLeft.x, middle, topLeft.x + box.width, topLeft.y + box.height) { draw() }

    val flaps = (elapsedMs - b.delayMs) / b.flapMs
    val drum = if (FlipRules.changes(a, b)) FlipRules.turn(a, b, index) else null
    val last = (drum?.size ?: 0) - 1
    when {
        drum == null || flaps >= last -> face(b.char, b.color)
        flaps <= 0f -> face(a.char, a.color)
        else -> {
            val step = flaps.toInt()
            val part = flaps - step
            val colorAt = { i: Int -> if (i == 0) a.color else if (i == last) b.color else FlipRules.Ink }
            // The next letter is already behind the falling flap, and the old one is still below it.
            top { face(drum[step + 1], colorAt(step + 1)) }
            bottom { face(drum[step], colorAt(step)) }
            val pivot = Offset(topLeft.x + box.width / 2f, middle)
            if (part < .5f) scale(1f, 1f - part * 2f, pivot) { top { face(drum[step], colorAt(step)) } }
            else scale(1f, part * 2f - 1f, pivot) { bottom { face(drum[step + 1], colorAt(step + 1)) } }
        }
    }
    drawRect(Color.Black, Offset(topLeft.x, middle - u), Size(box.width, 2f * u))
}
