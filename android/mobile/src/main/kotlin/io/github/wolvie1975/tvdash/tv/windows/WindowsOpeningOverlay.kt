package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val flyInEasing = CubicBezierEasing(0.15f, 0.7f, 0.25f, 1f)
private val growEasing = CubicBezierEasing(0.45f, 0f, 0.15f, 1f)

private data class OpeningWindowSpec(
    val label: String,
    val glyph: String,
    val color: Color,
    val targetX: Float,
    val targetY: Float,
    val targetW: Float,
    val targetH: Float
)

// 4-over-3 grid matching TV All sections layout at 1920x1080.
private val openingWindows = listOf(
    OpeningWindowSpec("Home", "⌂", Color(0xFF5B9DFF), 160f, 430f, 380f, 220f),
    OpeningWindowSpec("Apps", "⊞", Color(0xFF9F7AEA), 566f, 430f, 380f, 220f),
    OpeningWindowSpec("Information", "◔", Color(0xFF2DD4BF), 972f, 430f, 380f, 220f),
    OpeningWindowSpec("Library", "▶", Color(0xFFFBBF24), 1378f, 430f, 380f, 220f),
    OpeningWindowSpec("Collections", "❐", Color(0xFFF472B6), 363f, 680f, 380f, 220f),
    OpeningWindowSpec("Sports", "★", Color(0xFFF87171), 769f, 680f, 380f, 220f),
    OpeningWindowSpec("Settings", "⚙", Color(0xFF94A3B8), 1175f, 680f, 380f, 220f)
)

/**
 * TV opening animation faithful to spec 6.1 (3.4 s total, single clock, 1920×1080 layout):
 * - 0.00–0.50 s: Background glow fades in.
 * - 0.72–1.30 s: Ring rises from bottom center (289 px -> 211 px at y=154).
 * - 0.87–1.55 s (+0.11 s each): 7 section windows fly up from bottom into 4-over-3 grid.
 * - 1.00–2.25 s: Ring fills to Leaf charge (or 100% then empties if not charging).
 * - 2.50–2.85 s: Other 6 windows fade out.
 * - 2.50–3.30 s: Home window grows to fill page area; ring flies to top-right clock (1844, 52, 92 px).
 */
@Composable
internal fun WindowsOpeningOverlay(
    leafPct: Int?,
    clock: String,
    onFinish: () -> Unit
) {
    val clockMs = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        clockMs.animateTo(3400f, tween(durationMillis = 3400, easing = LinearEasing))
        onFinish()
    }

    val t = clockMs.value / 1000f
    fun seg(start: Float, end: Float): Float = ((t - start) / (end - start)).coerceIn(0f, 1f)
    fun lerp(a: Float, b: Float, u: Float): Float = a + (b - a) * u

    val bgAlpha = seg(0f, 0.50f)
    val ringEnter = flyInEasing.transform(seg(0.72f, 1.30f))
    val ringExit = growEasing.transform(seg(2.50f, 3.30f))

    // Ring geometry at 1920x1080
    val ringD = lerp(lerp(289f, 211f, ringEnter), 92f, ringExit)
    val ringCx = lerp(960f, 1844f, ringExit)
    val ringCy = lerp(lerp(1120f, 260f, ringEnter), 52f, ringExit)
    val ringLeft = ringCx - ringD / 2f
    val ringTop = ringCy - ringD / 2f
    val ringAlpha = if (t < 0.72f) 0f else (1f - seg(3.15f, 3.40f))

    // Ring fill: 0 -> Leaf% (or 100% then back to 0 when not charging).
    val fillUp = seg(1.00f, 2.25f)
    val targetFill = if (leafPct != null) (leafPct / 100f).coerceIn(0.05f, 1f) else 1f
    val ringProgress = if (leafPct != null) {
        targetFill * fillUp
    } else {
        targetFill * fillUp * (1f - seg(2.50f, 3.10f))
    }

    // Overall overlay fade out in the last 0.35 s so live Home takes over cleanly.
    val backdropFade = if (t < 2.50f) bgAlpha else bgAlpha * (1f - seg(2.85f, 3.35f))

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.changes.any { it.pressed }) onFinish()
                    }
                }
            }
    ) {
        val sx = maxWidth.value / 1920f
        val sy = maxHeight.value / 1080f

        // Background glow layer
        Box(
            Modifier.fillMaxSize()
                .alpha(backdropFade)
                .background(
                    Brush.radialGradient(
                        0.0f to Color(0xFF1A2B55),
                        0.65f to Color(0xFF070B16)
                    )
                )
        )

        // 7 section windows
        openingWindows.forEachIndexed { idx, spec ->
            val enterStart = 0.87f + 0.11f * idx
            val enterU = flyInEasing.transform(seg(enterStart, enterStart + 0.68f))
            if (enterU <= 0f) return@forEachIndexed

            val isHome = idx == 0
            val startX = 160f + (idx % 4) * 406f
            val startY = 1140f

            val x: Float
            val y: Float
            val w: Float
            val h: Float
            val alpha: Float

            if (isHome) {
                val growU = growEasing.transform(seg(2.50f, 3.30f))
                x = lerp(lerp(startX, spec.targetX, enterU), 0f, growU)
                y = lerp(lerp(startY, spec.targetY, enterU), 104f, growU)
                w = lerp(spec.targetW, 1920f, growU)
                h = lerp(spec.targetH, 976f, growU)
                alpha = enterU.coerceIn(0f, 1f) * (1f - seg(3.05f, 3.38f))
            } else {
                x = lerp(startX, spec.targetX, enterU)
                y = lerp(startY, spec.targetY, enterU)
                w = spec.targetW
                h = spec.targetH
                alpha = enterU.coerceIn(0f, 1f) * (1f - seg(2.50f, 2.85f))
            }

            if (alpha > 0.01f) {
                Column(
                    Modifier.offset(x = (x * sx).dp, y = (y * sy).dp)
                        .size(width = (w * sx).dp, height = (h * sy).dp)
                        .alpha(alpha)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF141C30)),
                    verticalArrangement = Arrangement.Top
                ) {
                    // Window tinted title bar
                    Row(
                        Modifier.fillMaxWidth()
                            .height((36 * sy).dp)
                            .background(spec.color.copy(alpha = 0.24f))
                            .padding(horizontal = (14 * sx).dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size((10 * sx).dp).background(spec.color, RoundedCornerShape(2.dp)))
                        WinText(spec.label, size = (16 * sy).toInt().coerceAtLeast(11), weight = FontWeight.SemiBold)
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            WinText(spec.glyph, size = (44 * sy).toInt().coerceAtLeast(18), color = spec.color)
                            WinText(spec.label, size = (24 * sy).toInt().coerceAtLeast(12), weight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Clock ring rising from bottom center, filling, then flying to top-right clock slot.
        if (ringAlpha > 0.01f) {
            Box(
                Modifier.offset(x = (ringLeft * sx).dp, y = (ringTop * sy).dp)
                    .size((ringD * sx).dp)
                    .alpha(ringAlpha),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = (if (ringD > 140f) 14f else 8f) * sx
                    drawArc(
                        color = Color(0x33FFFFFF),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke.dp.toPx(), cap = StrokeCap.Round)
                    )
                    if (ringProgress > 0.005f) {
                        drawArc(
                            color = if (leafPct != null) Color(0xFF7EE0B0) else Color(0xFF5B9DFF),
                            startAngle = -90f,
                            sweepAngle = 360f * ringProgress,
                            useCenter = false,
                            style = Stroke(width = stroke.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                WinText(
                    clock,
                    size = (ringD * 0.22f * sy).toInt().coerceAtLeast(14),
                    weight = FontWeight.Light
                )
            }
        }
    }
}
