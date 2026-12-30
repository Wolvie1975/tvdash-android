package io.github.wolvie1975.tvdash.tv.windows

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun WindowsNavBar(
    activeSection: TvSection,
    allSectionsOpen: Boolean,
    focusedNavKey: String?,
    clock: String,
    continueItems: List<ContinueItem>,
    onFocusKey: (String) -> Unit,
    onSelectSection: (TvSection) -> Unit,
    onToggleAllSections: () -> Unit
) {
    var previewSection by remember { mutableStateOf<TvSection?>(null) }
    var dismissedPreview by remember { mutableStateOf<TvSection?>(null) }
    val context = LocalContext.current
    val weather by InfoStore.weather.collectAsStateWithLifecycle()
    val leaf by InfoStore.leaf.collectAsStateWithLifecycle()
    val notices by NoticeWatcher.counts.collectAsStateWithLifecycle()
    val banner by NoticeWatcher.bannerEvent.collectAsStateWithLifecycle()

    LaunchedEffect(focusedNavKey, allSectionsOpen, activeSection) {
        val sec = TvSection.entries.firstOrNull { "nav:${it.key}" == focusedNavKey }
        if (sec != null && !allSectionsOpen && sec != dismissedPreview && sec != activeSection) {
            delay(150)
            previewSection = sec
        } else {
            previewSection = null
        }
    }

    Box(
        Modifier.fillMaxWidth()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Exit) {
                            previewSection = null
                            dismissedPreview = null
                        }
                    }
                }
            }
    ) {
        Row(
            Modifier.fillMaxWidth()
                .height(104.dp)
                .background(Win.Nav)
                .border(1.dp, Win.NavBorder)
                .padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: All sections toggle
            val allFocused = focusedNavKey == "nav:all"
            Box(
                Modifier.height(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (allSectionsOpen) Win.Button else Win.Item)
                    .winFocusRing(allFocused, radiusDp = 12)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) {
                                    onFocusKey("nav:all")
                                } else if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    previewSection = null
                                    dismissedPreview = null
                                    onToggleAllSections()
                                }
                            }
                        }
                    }
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                WinText("All sections", size = 20, weight = FontWeight.Medium)
            }

            // Middle: 7 sections
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TvSection.entries.forEach { sec ->
                    val isActive = !allSectionsOpen && sec == activeSection
                    val isFocused = focusedNavKey == "nav:${sec.key}"
                    Column(
                        Modifier.height(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isActive) Color(0x1CFFFFFF) else Color.Transparent)
                            .winFocusRing(isFocused, radiusDp = 12)
                            .pointerInput(sec) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) {
                                            onFocusKey("nav:${sec.key}")
                                        } else if (event.changes.any { it.pressed && !it.previousPressed }) {
                                            previewSection = null
                                            dismissedPreview = sec
                                            onSelectSection(sec)
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            WinText(sec.glyph, size = 22, color = if (isActive || isFocused) sec.color else Win.Muted)
                            WinText(
                                sec.label,
                                size = 21,
                                color = if (isActive || isFocused) Win.Text else Win.Sub,
                                weight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(
                            Modifier.width(48.dp).height(4.dp)
                                .background(if (isActive) sec.color else Color.Transparent)
                        )
                    }
                }
            }

            // Right: unread texts/calls + weather + optional Leaf + Clock ring
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (notices.unreadTexts > 0) {
                    Box(
                        Modifier.height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF00756B))
                            .winFocusRing(focusedNavKey == "nav:texts", radiusDp = 10)
                            .winInteractive(
                                key = "nav:texts",
                                onFocus = { onFocusKey("nav:texts") },
                                onClick = { NoticeWatcher.openMessagesApp(context) }
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        WinText("${notices.unreadTexts} text${if (notices.unreadTexts == 1) "" else "s"}", size = 16, weight = FontWeight.SemiBold)
                    }
                }
                if (notices.missedCalls > 0) {
                    Box(
                        Modifier.height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Win.Button)
                            .winFocusRing(focusedNavKey == "nav:calls", radiusDp = 10)
                            .winInteractive(
                                key = "nav:calls",
                                onFocus = { onFocusKey("nav:calls") },
                                onClick = { NoticeWatcher.openPhoneApp(context) }
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        WinText("${notices.missedCalls} missed", size = 16, weight = FontWeight.SemiBold)
                    }
                }
                val w = weather
                val l = leaf
                if (w != null || (l != null && l.charging)) {
                    Column(horizontalAlignment = Alignment.End) {
                        if (w != null) {
                            WinText("${w.temperature.roundToInt()}° ${w.condition.lowercase()}", size = 18, color = Win.Sub)
                        }
                        if (l != null && l.charging) {
                            WinText("Leaf ${l.startPct}%", size = 16, color = Win.Good, weight = FontWeight.SemiBold)
                        }
                    }
                }
                val hasNoticeAlert = banner != null
                val ringProgress = when {
                    hasNoticeAlert -> 1f
                    l != null && l.charging -> (l.startPct.toFloat() / l.targetPct.coerceAtLeast(1u).toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }
                val ringColor = if (hasNoticeAlert) Win.Focus else Win.Good
                ClockRing(clock = clock, diameterDp = 80, progress = ringProgress, ringColor = ringColor)
            }
        }

        // Non-focusable preview dropdown under hovered/focused nav item.
        val pv = previewSection
        AnimatedVisibility(
            visible = pv != null && !allSectionsOpen,
            enter = fadeIn(animationSpec = androidx.compose.animation.core.tween(180)) +
                slideInVertically(animationSpec = androidx.compose.animation.core.tween(180)) { -14 },
            exit = fadeOut(animationSpec = androidx.compose.animation.core.tween(120)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 112.dp)
        ) {
            if (pv != null) {
                Column(
                    Modifier.width(460.dp).winGlass(16).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WinText(pv.label, size = 22, color = pv.color, weight = FontWeight.SemiBold)
                    if (pv == TvSection.HOME && continueItems.isNotEmpty()) {
                        continueItems.take(5).forEach { item ->
                            WinText(item.title, size = 19, color = Win.Sub)
                        }
                    } else {
                        WinText(pv.summary, size = 19, color = Win.Muted)
                    }
                }
            }
        }
    }
}

/** Section 4.5: All sections grid (420x225 windows, 4 top row + 3 centered bottom row). */
@Composable
internal fun AllSectionsGrid(
    focusedSection: TvSection,
    snapshots: Map<TvSection, Bitmap>,
    onFocusSection: (TvSection) -> Unit,
    onSelectSection: (TvSection) -> Unit
) {
    val firstRow = TvSection.entries.take(4)
    val secondRow = TvSection.entries.drop(4)

    Box(Modifier.fillMaxSize().background(Win.Bg)) {
        // Row 1: x = 60 + 460 * i, y = 240
        firstRow.forEachIndexed { idx, sec ->
            SectionWindowCard(
                section = sec,
                snapshot = snapshots[sec],
                focused = sec == focusedSection,
                modifier = Modifier.offset(x = (60 + 460 * idx).dp, y = 240.dp),
                onFocus = { onFocusSection(sec) },
                onClick = { onSelectSection(sec) }
            )
        }
        // Row 2: centered 3 windows, y = 580
        val row2Width = 3 * 420 + 2 * 40
        val startX = (1920 - row2Width) / 2
        secondRow.forEachIndexed { idx, sec ->
            SectionWindowCard(
                section = sec,
                snapshot = snapshots[sec],
                focused = sec == focusedSection,
                modifier = Modifier.offset(x = (startX + 460 * idx).dp, y = 580.dp),
                onFocus = { onFocusSection(sec) },
                onClick = { onSelectSection(sec) }
            )
        }
    }
}

@Composable
private fun SectionWindowCard(
    section: TvSection,
    snapshot: Bitmap?,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Column(
        modifier.width(420.dp)
            .winInteractive(section, onFocus = onFocus, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(420.dp, 225.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Win.Window)
                .winFocusRing(focused, radiusDp = 16, allSections = true),
            contentAlignment = Alignment.Center
        ) {
            if (snapshot != null) {
                Image(
                    bitmap = snapshot.asImageBitmap(),
                    contentDescription = section.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WinText(section.glyph, size = 48, color = section.color)
                    WinText(section.label, size = 24, weight = FontWeight.SemiBold)
                }
            }
        }
        WinText(section.label, size = 26, weight = FontWeight.SemiBold)
        WinText(section.summary, size = 21, color = Win.Muted)
    }
}
