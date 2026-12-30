package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.wolvie1975.tvdash.data.StreamingApps

@Composable
internal fun ScoreboardScreen(onBack: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    var launchError by remember { mutableStateOf<String?>(null) }
    val watchServices = remember {
        StreamingApps.watchRules.mapNotNull { rule ->
            StreamingApps.catalog.firstOrNull { it.id == rule.appId }
        }
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "scoreboard", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(
            Modifier.fillMaxSize().padding(horizontal = Metro.Margin),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            MetroTile(
                title = "no live games loaded",
                subtitle = "connect sports DB in Settings (M12)",
                background = Metro.Tile,
                modifier = Modifier.fillMaxWidth().height(92.dp)
            )
            launchError?.let { MetroText(it, size = 14, color = Metro.Advisory) }
            Spacer(Modifier.height(4.dp))
            MetroText("watch services", size = 18, weight = FontWeight.Light)
            watchServices.forEachIndexed { idx, app ->
                val installed = StreamingApps.isInstalled(context, app)
                Row(
                    Modifier.fillMaxWidth()
                        .height(60.dp)
                        .background(if (installed) app.bgColor else Metro.Tile)
                        .clickable(role = Role.Button) {
                            launchError = StreamingApps.launchOnPhone(context, app)
                        }
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetroText(
                        "${idx + 1}. ${app.name}",
                        size = 18,
                        color = if (installed) app.fgColor else Metro.Soft,
                        weight = FontWeight.SemiBold,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                    MetroText(
                        if (installed) "open" else "install",
                        size = 13,
                        color = if (installed) app.fgColor.copy(alpha = 0.85f) else Metro.Accent,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                }
            }
        }
    }
}
