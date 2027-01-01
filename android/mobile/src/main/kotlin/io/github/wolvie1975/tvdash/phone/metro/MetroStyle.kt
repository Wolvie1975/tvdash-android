package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wolvie1975.tvdash.R
import java.util.Locale

internal object Metro {
    val Bg = Color(0xFF000000)
    val Accent = Color(0xFF1BA1E2)
    val AccentTile = Color(0xFF0E70A0)
    val Tile = Color(0xFF222222)
    val TileMid = Color(0xFF262626)
    val TileLight = Color(0xFF333333)
    val Purple = Color(0xFF6A3FA0)
    val Live = Color(0xFFA20025)
    val Advisory = Color(0xFFF09609)
    val Bar = Color(0xFF1A1A1A)
    val Text = Color(0xFFFFFFFF)
    val Soft = Color(0xFFA0A0A0)
    val Font = FontFamily(Font(R.font.open_sans))
    val Margin: Dp = 20.dp
    val Gap: Dp = 8.dp
}

internal enum class MetroTab(val label: String) {
    HOME("home"),
    LIBRARY("library"),
    APPS("apps"),
    INFO("info")
}

@Composable
internal fun MetroText(
    text: String,
    size: Int = 15,
    color: Color = Metro.Text,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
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
            fontFamily = Metro.Font,
            fontWeight = weight
        )
    )
}

@Composable
internal fun MetroHeader(
    title: String,
    backLabel: String? = null,
    onBack: (() -> Unit)? = null,
    onExit: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(start = Metro.Margin, end = Metro.Margin - 10.dp, top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            if (backLabel != null && onBack != null) {
                Box(
                    Modifier.clickable(role = Role.Button, onClick = onBack)
                        .defaultMinSize(minHeight = 32.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    MetroText(
                        "‹ ${backLabel.uppercase(Locale.ROOT)}",
                        size = 13,
                        color = Metro.Accent,
                        weight = FontWeight.SemiBold
                    )
                }
            }
            MetroText(title, size = 34, weight = FontWeight.Light, maxLines = 1)
        }
        ExitButton(onExit)
    }
}

@Composable
internal fun ExitButton(onExit: () -> Unit, modifier: Modifier = Modifier, color: Color = Metro.Soft) {
    Box(
        modifier.size(48.dp).clickable(role = Role.Button, onClick = onExit),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(22.dp)) {
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            val pad = 1.dp.toPx()
            drawArc(
                color = color,
                startAngle = -55f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = Size(size.width - pad * 2, size.height - pad * 2),
                style = stroke
            )
            drawLine(
                color = color,
                start = Offset(size.width / 2f, pad),
                end = Offset(size.width / 2f, size.height * 0.48f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun MetroBottomBar(
    current: MetroTab,
    onSelect: (MetroTab) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(Metro.Bar).navigationBarsPadding().height(64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MetroTab.entries.forEach { tab ->
            val active = tab == current
            Column(
                Modifier.weight(1f).fillMaxHeight()
                    .clickable(role = Role.Tab) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.width(36.dp).height(3.dp)
                        .background(if (active) Metro.Accent else Color.Transparent)
                )
                Spacer(Modifier.height(6.dp))
                MetroText(
                    tab.label,
                    size = 14,
                    color = if (active) Metro.Text else Metro.Soft,
                    weight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
internal fun MetroTile(
    title: String,
    subtitle: String? = null,
    count: String? = null,
    countSize: Int = 44,
    contentDescription: String? = null,
    subtitleColor: Color = Color.Unspecified,
    subtitleEndPadding: Dp = 0.dp,
    background: Color = Metro.Tile,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val clickable = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    val semanticsMod = if (contentDescription != null) {
        Modifier.clearAndSetSemantics {
            this.contentDescription = contentDescription
            if (onClick != null) this.role = Role.Button
        }
    } else Modifier
    val resolvedSubtitleColor = if (subtitleColor != Color.Unspecified) {
        subtitleColor
    } else if (background == Metro.Accent) {
        Color(0xFFE0F4FC)
    } else {
        Metro.Soft
    }
    Box(modifier.background(background).then(clickable).then(semanticsMod)) {
        if (!count.isNullOrBlank()) {
            MetroText(
                text = count,
                size = countSize,
                weight = FontWeight.Light,
                color = Metro.Text,
                maxLines = 1,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 14.dp)
            )
        }
        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            MetroText(
                title,
                size = 20,
                weight = FontWeight.Light,
                maxLines = 2,
                modifier = if (!count.isNullOrBlank()) Modifier.padding(end = (56 * countSize / 44).dp) else Modifier
            )
            if (!subtitle.isNullOrBlank()) {
                MetroText(
                    subtitle,
                    size = 13,
                    color = resolvedSubtitleColor,
                    maxLines = 1,
                    modifier = if (subtitleEndPadding > 0.dp) Modifier.padding(end = subtitleEndPadding) else Modifier
                )
            }
        }
    }
}

internal fun formatTimeMs(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) {
        String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
    }
}
