package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.data.StreamingApps

@Composable
internal fun AppsScreen(onBack: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val version by StreamingApps.lastUsedVersion.collectAsStateWithLifecycle()
    val apps = remember(context, version) { StreamingApps.ordered(context) }
    var launchError by remember { mutableStateOf<String?>(null) }
    val hero = apps.firstOrNull()
    val rest = apps.drop(1)

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "apps", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(
            Modifier.fillMaxSize().padding(horizontal = Metro.Margin),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            launchError?.let { MetroText(it, size = 14, color = Metro.Advisory) }

            // Last used app large on top (spec 8.2).
            if (hero != null) {
                val installed = StreamingApps.isInstalled(context, hero)
                Box(
                    Modifier.fillMaxWidth()
                        .height(128.dp)
                        .background(if (installed) hero.bgColor else Metro.Tile)
                        .clickable(role = Role.Button) {
                            launchError = StreamingApps.launchOnPhone(context, hero)
                        }
                        .padding(18.dp)
                ) {
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        val logo = hero.logoRes
                        if (logo != null) {
                            Image(
                                painter = painterResource(logo),
                                contentDescription = hero.name,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart,
                                modifier = Modifier.fillMaxWidth(0.62f).height(54.dp).alpha(if (installed) 1f else 0.5f)
                            )
                        } else {
                            MetroText(
                                hero.name,
                                size = 28,
                                color = if (installed) hero.fgColor else Metro.Text,
                                weight = FontWeight.Bold
                            )
                        }
                        MetroText(
                            if (installed) StreamingApps.lastUsedLabel(context, hero) else "tap to install",
                            size = 13,
                            color = if (installed) hero.fgColor.copy(alpha = 0.78f) else Metro.Accent
                        )
                    }
                }
            }

            // Remaining apps 3 across.
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(Metro.Gap),
                verticalArrangement = Arrangement.spacedBy(Metro.Gap),
                modifier = Modifier.fillMaxSize()
            ) {
                items(rest) { app ->
                    val installed = StreamingApps.isInstalled(context, app)
                    Box(
                        Modifier.fillMaxWidth()
                            .height(98.dp)
                            .background(if (installed) app.bgColor else Metro.Tile)
                            .clickable(role = Role.Button) {
                                launchError = StreamingApps.launchOnPhone(context, app)
                            }
                            .padding(14.dp)
                    ) {
                        val logo = app.logoRes
                        if (logo != null) {
                            Image(
                                painter = painterResource(logo),
                                contentDescription = app.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .fillMaxWidth()
                                    .height(if (installed) 46.dp else 36.dp)
                                    .alpha(if (installed) 1f else 0.45f)
                            )
                        } else {
                            MetroText(
                                app.name,
                                size = 18,
                                color = if (installed) app.fgColor else Metro.Soft,
                                weight = FontWeight.Bold,
                                maxLines = 2,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        if (!installed) {
                            MetroText(
                                "install",
                                size = 11,
                                color = Metro.Accent,
                                modifier = Modifier.align(Alignment.BottomStart)
                            )
                        }
                    }
                }
            }
        }
    }
}
