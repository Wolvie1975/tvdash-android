package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibraryItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.data.StreamingApp
import io.github.wolvie1975.tvdash.data.StreamingApps
import io.github.wolvie1975.tvdash.phone.metro.BackdropImage
import io.github.wolvie1975.tvdash.phone.metro.PosterImage
import io.github.wolvie1975.tvdash.playback.PlaybackService

@Composable
internal fun WindowsHomePage(
    displayId: Int,
    session: PlexSession?,
    titles: List<ContinueItem>,
    recentlyAdded: List<LibraryItem>,
    serverName: String?,
    unpluggedId: String?,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onPlay: (ContinueItem, Long) -> Unit,
    onOpenLibrary: () -> Unit
) {
    val context = LocalContext.current
    val appVersion by StreamingApps.lastUsedVersion.collectAsStateWithLifecycle()
    val recentApps = remember(context, appVersion) { StreamingApps.ordered(context).take(4) }
    val ordered = remember(titles, unpluggedId) {
        if (unpluggedId != null) titles.sortedByDescending { it.id == unpluggedId } else titles
    }
    val hero = ordered.firstOrNull()

    Box(Modifier.fillMaxSize()) {
        if (hero == null) {
            val plexBusy by PlaybackService.plexBusy.collectAsStateWithLifecycle()
            val plexError by PlaybackService.plexError.collectAsStateWithLifecycle()
            val heading = when {
                session != null -> "Nothing to continue"
                plexBusy -> "Connecting to Plex…"
                plexError != null -> "Couldn't reach Plex"
                else -> "Connect to Plex"
            }
            val sub = when {
                session != null -> serverName ?: "Open Library to pick something to watch"
                plexBusy -> "Checking your server and Continue Watching…"
                plexError != null -> plexError!!
                else -> "Sign in on the phone or press Retry if you're already signed in."
            }
            Column(
                Modifier.align(Alignment.CenterStart).padding(start = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                WinText(heading, size = 64, weight = FontWeight.Bold, letterSpacingSp = -2.5f)
                WinText(sub, size = 26, color = if (plexError != null && session == null) Color(0xFFFF9A9D) else Win.Sub)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (session != null) {
                        WinHeroButton(
                            label = "Open Library",
                            primary = true,
                            focused = focusedKey == "btn:resume",
                            onFocus = { onFocusKey("btn:resume") },
                            onClick = onOpenLibrary
                        )
                    } else if (!plexBusy) {
                        WinHeroButton(
                            label = "Retry",
                            primary = true,
                            focused = focusedKey == "btn:resume",
                            onFocus = { onFocusKey("btn:resume") },
                            onClick = { PlaybackService.onRequestRetry?.invoke() }
                        )
                    }
                }
            }
        } else {
            val resumeMs = hero.resumeMs.toLong()
            val durMs = hero.durationMs?.toLong()
            val progress = if (durMs != null && durMs > 0) (resumeMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
            val eyebrow = listOfNotNull(
                if (hero.id == unpluggedId) "Paused · unplugged" else if (resumeMs > 0) "Up next" else "Latest",
                hero.episodeLabel
            ).joinToString(" · ")
            val timeLeft = formatTvDurationLeft(durMs, resumeMs)
            val metaLine = listOfNotNull(hero.subtitle, timeLeft.takeIf { it.isNotBlank() }).joinToString(" · ")

            // Hero text block positioned above the 262px panel
            Column(
                Modifier.align(Alignment.BottomStart)
                    .padding(start = 24.dp, bottom = 306.dp, end = 48.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WinText(eyebrow, size = 24, color = Win.Text, weight = FontWeight.SemiBold)
                WinText(
                    hero.title,
                    size = heroTitleSize(hero.title, 124),
                    weight = FontWeight.Bold,
                    letterSpacingSp = -2.5f,
                    maxLines = 2
                )
                if (metaLine.isNotBlank()) {
                    WinText(metaLine, size = 26, color = Win.Sub)
                }
                if (progress > 0f) {
                    Box(Modifier.width(560.dp).height(5.dp).background(Color(0x55FFFFFF))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Win.ButtonMain))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    WinHeroButton(
                        label = if (resumeMs > 0) "Resume" else "Play",
                        primary = true,
                        focused = focusedKey == "btn:resume",
                        onFocus = { onFocusKey("btn:resume") },
                        onClick = { onPlay(hero, resumeMs) }
                    )
                    WinHeroButton(
                        label = if (hero.kind == "episode" || hero.kind == "show") "Episodes" else "Movie page",
                        primary = false,
                        focused = focusedKey == "btn:detail",
                        onFocus = { onFocusKey("btn:detail") },
                        onClick = onOpenLibrary
                    )
                    if (resumeMs > 0) {
                        WinHeroButton(
                            label = "From start",
                            primary = false,
                            focused = focusedKey == "btn:start",
                            onFocus = { onFocusKey("btn:start") },
                            onClick = { onPlay(hero, 0L) }
                        )
                    }
                }
            }

            // Bottom glass panel (262 high): 3 columns matching v1
            Row(
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(262.dp)
                    .winGlass(18)
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Column 1: Continue watching (5)
                Column(Modifier.weight(5f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WinText("Continue watching", size = 19, color = Win.Sub, weight = FontWeight.Medium)
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ordered.drop(1).take(5).ifEmpty { ordered.take(5) }.forEach { item ->
                            val itemKey = "cw:${item.id}"
                            val p = item.durationMs?.takeIf { it > 0u }?.let {
                                (item.resumeMs.toFloat() / it.toFloat()).coerceIn(0f, 1f)
                            } ?: 0f
                            WinMediaCard(
                                session = session,
                                backdropPath = item.backdrop,
                                posterPath = item.poster,
                                title = item.title,
                                meta = formatTvDurationLeft(item.durationMs?.toLong(), item.resumeMs.toLong()),
                                progress = p,
                                focused = focusedKey == itemKey,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onFocus = { onFocusKey(itemKey) },
                                onClick = { onPlay(item, item.resumeMs.toLong()) }
                            )
                        }
                    }
                }

                // Column 2: Just added (2)
                Column(Modifier.weight(2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WinText("Just added", size = 19, color = Win.Sub, weight = FontWeight.Medium)
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        recentlyAdded.take(2).forEach { item ->
                            val itemKey = "ja:${item.id}"
                            WinMediaCard(
                                session = session,
                                backdropPath = null,
                                posterPath = item.poster,
                                title = item.title,
                                meta = item.year?.toString().orEmpty(),
                                progress = 0f,
                                focused = focusedKey == itemKey,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onFocus = { onFocusKey(itemKey) },
                                onClick = onOpenLibrary
                            )
                        }
                    }
                }

                // Column 3: Last used apps (2x2 real launcher tiles)
                Column(Modifier.weight(1.9f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WinText("Last used", size = 19, color = Win.Sub, weight = FontWeight.Medium)
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            recentApps.getOrNull(0)?.let { app ->
                                WinAppSlot(app, focusedKey == "ha:${app.id}", Modifier.weight(1f).fillMaxHeight(),
                                    onFocus = { onFocusKey("ha:${app.id}") },
                                    onClick = { StreamingApps.launchOnDisplay(context, app, displayId) })
                            }
                            recentApps.getOrNull(1)?.let { app ->
                                WinAppSlot(app, focusedKey == "ha:${app.id}", Modifier.weight(1f).fillMaxHeight(),
                                    onFocus = { onFocusKey("ha:${app.id}") },
                                    onClick = { StreamingApps.launchOnDisplay(context, app, displayId) })
                            }
                        }
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            recentApps.getOrNull(2)?.let { app ->
                                WinAppSlot(app, focusedKey == "ha:${app.id}", Modifier.weight(1f).fillMaxHeight(),
                                    onFocus = { onFocusKey("ha:${app.id}") },
                                    onClick = { StreamingApps.launchOnDisplay(context, app, displayId) })
                            }
                            recentApps.getOrNull(3)?.let { app ->
                                WinAppSlot(app, focusedKey == "ha:${app.id}", Modifier.weight(1f).fillMaxHeight(),
                                    onFocus = { onFocusKey("ha:${app.id}") },
                                    onClick = { StreamingApps.launchOnDisplay(context, app, displayId) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WinMediaCard(
    session: PlexSession?,
    backdropPath: String?,
    posterPath: String?,
    title: String,
    meta: String,
    progress: Float,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Win.Window)
            .winFocusRing(focused, radiusDp = 12)
            .pointerInput(title) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) {
                            onFocus()
                        }
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        if (backdropPath != null) {
            BackdropImage(
                session = session,
                path = backdropPath,
                widthPx = 420,
                heightPx = 300,
                modifier = Modifier.fillMaxSize(),
                fallback = Win.Window
            )
        } else {
            PosterImage(
                session = session,
                path = posterPath,
                maxHeightPx = 300,
                modifier = Modifier.fillMaxSize(),
                fallback = Win.Window,
                alignment = Alignment.TopCenter
            )
        }
        // Bottom dark scrim for crisp text readability
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.4f to Color(0x22000000),
                    1.0f to Color(0xD9000000)
                )
            )
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            WinText(title, size = 18, weight = FontWeight.SemiBold, maxLines = 2)
            if (meta.isNotBlank()) WinText(meta, size = 15, color = Win.Sub)
            if (progress > 0f) {
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x44FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Win.ButtonMain))
                }
            }
        }
    }
}

@Composable
private fun WinAppSlot(
    app: StreamingApp,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(app.bgColor)
            .winFocusRing(focused, radiusDp = 10)
            .winInteractive("ha:${app.id}", onFocus = onFocus, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        val logo = app.logoRes
        if (logo != null) {
            Image(
                painter = painterResource(logo),
                contentDescription = app.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            WinText(app.name, size = 20, color = app.fgColor, weight = FontWeight.Bold)
        }
    }
}

@Composable
private fun WinHeroButton(
    label: String,
    primary: Boolean,
    focused: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        Modifier.height(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) Win.ButtonMain else Win.Button)
            .winFocusRing(focused, radiusDp = 12)
            .pointerInput(label) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) {
                            onFocus()
                        }
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        WinText(
            label,
            size = 24,
            color = if (primary) Win.ButtonMainText else Win.Text,
            weight = FontWeight.SemiBold
        )
    }
}
