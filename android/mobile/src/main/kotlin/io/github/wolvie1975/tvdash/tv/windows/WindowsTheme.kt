package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wolvie1975.tvdash.R
import kotlin.math.min
import kotlin.math.roundToInt

internal object Win {
    val Bg = Color(0xFF0B1020)
    val Nav = Color(0xF00F1420)      // 94%
    val NavBorder = Color(0x1FFFFFFF) // 12%
    val Glass = Color(0xE00F1420)    // 88%
    val GlassEdge = Color(0x24FFFFFF) // 14%
    val Window = Color(0xFF222735)
    val Item = Color(0x17FFFFFF)     // 9%
    val Button = Color(0x2EFFFFFF)   // 18%
    val ButtonMain = Color(0xFFF1F3F7)
    val ButtonMainText = Color(0xFF11151F)
    val Text = Color(0xFFF1F3F7)
    val Sub = Color(0xFFD3D9E4)
    val Muted = Color(0xFFA0A6B5)
    val Focus = Color(0xFF5B9DFF)
    val Good = Color(0xFF7EE0B0)
    val Next = Color(0xFFFBBF24)
    val Live = Color(0xFFFF5A5F)
    val Track = Color(0xFF3B4557)
    val Font = FontFamily(Font(R.font.inter_regular))

    const val DESIGN_W = 1920f
    const val DESIGN_H = 1080f
}

internal enum class TvSection(
    val key: String,
    val label: String,
    val color: Color,
    val glyph: String,
    val summary: String
) {
    HOME("home", "Home", Color(0xFF5B9DFF), "⌂", "Continue watching"),
    APPS("apps", "Apps", Color(0xFFA78BFA), "⊞", "Streaming apps"),
    INFO("info", "Information", Color(0xFF2DD4BF), "◷", "Weather & Leaf"),
    LIBRARY("library", "Library", Color(0xFFFBBF24), "▦", "Movies & TV series"),
    COLLECTIONS("collections", "Collections", Color(0xFFF472B6), "▤", "Movie & show sets"),
    SPORTS("sports", "Sports", Color(0xFFFB7185), "◎", "Today's games"),
    SETTINGS("settings", "Settings", Color(0xFFA9B6C9), "⚙", "Display & accounts")
}

/**
 * Scales a fixed 1920x1080 design canvas evenly into any TV window in raw pixels
 * (1x at 1080p, 2x at 4K), ignoring Android density.
 */
@Composable
internal fun TvScaledSurface(
    modifier: Modifier = Modifier,
    backgroundColor: Color = Win.Bg,
    content: @Composable BoxScope.(scale: Float) -> Unit
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().background(backgroundColor)) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val scale = min(widthPx / Win.DESIGN_W, heightPx / Win.DESIGN_H)
        val scaledW = with(density) { (Win.DESIGN_W * scale).toDp() }
        val scaledH = with(density) { (Win.DESIGN_H * scale).toDp() }
        // Provide a fixed dp scale via layout so every child uses 1.dp == 1 design px on 1080p.
        Box(Modifier.size(scaledW, scaledH).align(Alignment.Center)) {
            val factor = scale / density.density
            Layout(
                content = {
                    Box(Modifier.requiredSize(1920.dp, 1080.dp)) {
                        content(scale)
                    }
                }
            ) { measurables, _ ->
                val placeable = measurables.first().measure(
                    Constraints.fixed((1920 * density.density).roundToInt(), (1080 * density.density).roundToInt())
                )
                layout((Win.DESIGN_W * scale).roundToInt(), (Win.DESIGN_H * scale).roundToInt()) {
                    placeable.placeWithLayer(0, 0) {
                        scaleX = factor
                        scaleY = factor
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WinText(
    text: String,
    size: Int = 21,
    color: Color = Win.Text,
    weight: FontWeight = FontWeight.Normal,
    letterSpacingSp: Float = 0f,
    maxLines: Int = 1,
    textAlign: TextAlign = TextAlign.Unspecified,
    modifier: Modifier = Modifier
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            fontFamily = Win.Font,
            fontWeight = weight,
            letterSpacing = letterSpacingSp.sp,
            textAlign = textAlign
        )
    )
}

/** 4 px blue focus ring, 3 px outside the item (5 px white on All sections). */
internal fun Modifier.winFocusRing(
    focused: Boolean,
    radiusDp: Int = 12,
    allSections: Boolean = false
): Modifier {
    if (!focused) return this
    val ringColor = if (allSections) Color.White else Win.Focus
    val ringWidth = if (allSections) 5.dp else 4.dp
    return this.border(ringWidth, ringColor, RoundedCornerShape(radiusDp.dp))
}

internal fun Modifier.winGlass(radiusDp: Int = 18): Modifier =
    this.clip(RoundedCornerShape(radiusDp.dp))
        .background(Win.Glass)
        .border(1.dp, Win.GlassEdge, RoundedCornerShape(radiusDp.dp))

/** Reliable mouse hover-focus and click handler for scaled TV windows. */
internal fun Modifier.winInteractive(
    key: Any,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    enabled: Boolean = true
): Modifier = if (!enabled) this else composed {
    val currentOnFocus by rememberUpdatedState(onFocus)
    val currentOnClick by rememberUpdatedState(onClick)
    pointerInput(key) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressedNow = event.changes.any { it.pressed && !it.previousPressed }
                when {
                    pressedNow -> currentOnClick()
                    event.type == PointerEventType.Enter || event.type == PointerEventType.Move -> currentOnFocus()
                }
            }
        }
    }
}

@Composable
internal fun ClockRing(
    clock: String,
    diameterDp: Int = 88,
    progress: Float = 0f,
    ringColor: Color = Win.Good,
    modifier: Modifier = Modifier
) {
    Box(modifier.size(diameterDp.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
            val pad = 3.5.dp.toPx()
            val arcSize = androidx.compose.ui.geometry.Size(size.width - pad * 2, size.height - pad * 2)
            drawArc(
                color = Win.Track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(pad, pad),
                size = arcSize,
                style = stroke
            )
            if (progress > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(pad, pad),
                    size = arcSize,
                    style = stroke
                )
            }
        }
        WinText(clock, size = if (diameterDp >= 90) 24 else 21, weight = FontWeight.SemiBold)
    }
}

internal fun heroTitleSize(title: String, base: Int = 104): Int = when {
    title.length > 34 -> (base * 0.56f).toInt()
    title.length > 26 -> (base * 0.68f).toInt()
    title.length > 18 -> (base * 0.82f).toInt()
    else -> base
}

internal fun formatTvDurationLeft(durationMs: Long?, resumeMs: Long): String {
    if (durationMs == null || durationMs <= 0) return ""
    val leftSec = ((durationMs - resumeMs).coerceAtLeast(0)) / 1000
    val hours = leftSec / 3600
    val mins = (leftSec % 3600) / 60
    return if (hours > 0) "${hours}h ${mins}m left" else "${mins}m left"
}
