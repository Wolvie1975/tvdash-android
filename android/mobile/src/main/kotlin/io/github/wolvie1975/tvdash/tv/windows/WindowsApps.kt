package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.data.StreamingApp
import io.github.wolvie1975.tvdash.data.StreamingApps

@Composable
internal fun WindowsAppsPage(
    displayId: Int,
    focusedKey: String,
    onFocusKey: (String) -> Unit
) {
    val context = LocalContext.current
    val version by StreamingApps.lastUsedVersion.collectAsStateWithLifecycle()
    val apps = remember(context, version) { StreamingApps.ordered(context) }
    var highlighted by remember(apps) { mutableStateOf(apps.firstOrNull()) }
    var launchError by remember { mutableStateOf<String?>(null) }

    val hero = highlighted
    Box(Modifier.fillMaxSize()) {
        // Subtle glow and large faded logo behind highlighted app in its brand color.
        if (hero != null) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.radialGradient(
                        0.0f to hero.bgColor.copy(alpha = 0.28f),
                        0.7f to Color.Transparent
                    )
                )
            )
            hero.logoRes?.let { logo ->
                Image(
                    painter = painterResource(logo),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 96.dp, bottom = 280.dp)
                        .size(width = 640.dp, height = 340.dp)
                        .alpha(0.18f)
                )
            }
            Column(
                Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 384.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val installed = StreamingApps.isInstalled(context, hero)
                WinText(
                    if (installed) StreamingApps.lastUsedLabel(context, hero) else "Not installed",
                    size = 24,
                    color = Win.Sub,
                    weight = FontWeight.Medium
                )
                WinText(hero.name, size = heroTitleSize(hero.name, 120), weight = FontWeight.Bold, letterSpacingSp = -2.5f)
                launchError?.let { WinText(it, size = 22, color = Win.Live) }
            }
        }

        // Bottom shelf: 344 high, 6 x 2 grid, tiles 260 x 117 (spec 5.2).
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(344.dp)
                .winGlass(18)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WinText("Apps", size = 20, color = Win.Muted, weight = FontWeight.Medium)
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(apps) { app ->
                    val installed = StreamingApps.isInstalled(context, app)
                    val k = "app:${app.id}"
                    AppTileTv(
                        app = app,
                        installed = installed,
                        focused = focusedKey == k,
                        onFocus = {
                            onFocusKey(k)
                            highlighted = app
                        },
                        onClick = {
                            launchError = StreamingApps.launchOnDisplay(context, app, displayId)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppTileTv(
    app: StreamingApp,
    installed: Boolean,
    focused: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        Modifier.fillMaxWidth()
            .height(117.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (installed) app.bgColor else Color(0xFF2B3040))
            .winFocusRing(focused, radiusDp = 12)
            .winInteractive("app:${app.id}", onFocus = onFocus, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        val logo = app.logoRes
        if (installed) {
            if (logo != null) {
                Image(
                    painter = painterResource(logo),
                    contentDescription = app.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                WinText(app.name, size = 28, color = app.fgColor, weight = FontWeight.Bold)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (logo != null) {
                    Image(
                        painter = painterResource(logo),
                        contentDescription = app.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().weight(1f).alpha(0.45f)
                    )
                } else {
                    WinText(app.name, size = 18, color = Win.Muted, weight = FontWeight.Medium)
                }
                WinText("Install", size = 15, color = Win.Focus, weight = FontWeight.SemiBold)
            }
        }
    }
}
