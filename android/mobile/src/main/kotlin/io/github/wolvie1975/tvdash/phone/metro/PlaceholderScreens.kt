package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.notices.NoticeWatcher

@Composable
internal fun AppsPlaceholderScreen(onBack: () -> Unit, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "apps", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(Modifier.padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            MetroTile(
                title = "streaming apps",
                subtitle = "arrives in Milestone 10",
                background = Metro.Purple,
                modifier = Modifier.fillMaxWidth().height(110.dp)
            )
        }
    }
}

@Composable
internal fun InfoPlaceholderScreen(onBack: () -> Unit, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "information", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(Modifier.padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            MetroTile(
                title = "weather & leaf",
                subtitle = "arrives in Milestone 9",
                background = Metro.TileLight,
                modifier = Modifier.fillMaxWidth().height(110.dp)
            )
        }
    }
}

@Composable
internal fun SettingsScreen(
    serverName: String?,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val notices by NoticeWatcher.counts.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(title = "settings", backLabel = "start", onBack = onBack, onExit = onExit)
        Column(Modifier.padding(horizontal = Metro.Margin), verticalArrangement = Arrangement.spacedBy(Metro.Gap)) {
            MetroTile(
                title = "texts and calls",
                subtitle = if (notices.connected) "notification access on" else "off · tap to enable",
                background = if (notices.connected) Metro.AccentTile else Metro.TileLight,
                modifier = Modifier.fillMaxWidth().height(88.dp),
                onClick = { NoticeWatcher.openNotificationAccessSettings(context) }
            )
            MetroTile(
                title = serverName ?: "Plex",
                subtitle = "tap to refresh Continue Watching",
                background = Metro.TileMid,
                modifier = Modifier.fillMaxWidth().height(92.dp),
                onClick = onRefresh
            )
            MetroTile(
                title = "sign out",
                subtitle = "clear saved Plex credentials",
                background = Metro.Tile,
                modifier = Modifier.fillMaxWidth().height(84.dp),
                onClick = onSignOut
            )
        }
    }
}
