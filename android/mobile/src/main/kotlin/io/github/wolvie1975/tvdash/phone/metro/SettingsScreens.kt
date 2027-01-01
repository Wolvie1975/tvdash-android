package io.github.wolvie1975.tvdash.phone.metro

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.bridge.PlaceInfo
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.DreamStyle
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.StreamingApps
import io.github.wolvie1975.tvdash.dream.DreamHost
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import kotlinx.coroutines.launch

private enum class MetroSettingsPage(val title: String, val help: String) {
    ACCOUNTS("accounts", "plex, leaf, weather, sports feed, and texts"),
    PLAYBACK("playback", "streaming quality and auto-play"),
    APPS("apps", "choose which streaming apps appear"),
    SPORTS("sports", "scoreboard tile and watch services"),
    TV_SCREEN("tv screen", "picture size, idle timer, and text size"),
    UNDER_TV("under the tv", "dimming, leaf, and tv notices"),
    LOOK("look", "accent color, clock format, and screen saver"),
    ABOUT("about", "version and connection status")
}

@Composable
internal fun MetroSettingsScreen(
    serverName: String?,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val placeLabel by InfoStore.placeLabel.collectAsStateWithLifecycle()
    val leafUrl by InfoStore.leafUrl.collectAsStateWithLifecycle()
    val notices by NoticeWatcher.counts.collectAsStateWithLifecycle()
    var openPage by remember { mutableStateOf<MetroSettingsPage?>(null) }

    // Accounts inline editors
    var cityQuery by remember { mutableStateOf("") }
    var cityResults by remember { mutableStateOf<List<PlaceInfo>>(emptyList()) }
    var cityStatus by remember { mutableStateOf<String?>(null) }
    var leafDraft by remember(leafUrl) { mutableStateOf(leafUrl) }
    var sportsDraft by remember(settings.sportsDbUrl) { mutableStateOf(settings.sportsDbUrl) }

    // Night or day look of the preview, or null when it is closed.
    var previewNight by remember { mutableStateOf<Boolean?>(null) }
    previewNight?.let { night ->
        Dialog({ previewNight = null }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().clickable(onClickLabel = "close") { previewNight = null }) {
                DreamHost(settings.dreamStyle, night)
            }
        }
    }

    val handleBack = {
        if (openPage != null) openPage = null else onBack()
    }

    Column(Modifier.fillMaxSize().background(Metro.Bg)) {
        MetroHeader(
            title = openPage?.title ?: "settings",
            backLabel = if (openPage != null) "settings" else "start",
            onBack = handleBack,
            onExit = onExit
        )
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Metro.Margin, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(Metro.Gap)
        ) {
            if (openPage == null) {
                MetroSettingsPage.entries.forEach { page ->
                    val summary = when (page) {
                        MetroSettingsPage.ACCOUNTS -> serverName ?: "not connected"
                        MetroSettingsPage.PLAYBACK -> "home ${settings.qualityHome.lowercase()} · away ${settings.qualityAway.lowercase()}"
                        MetroSettingsPage.APPS -> "${StreamingApps.catalog.count { it.id !in settings.disabledAppIds }} of ${StreamingApps.catalog.size} on"
                        MetroSettingsPage.SPORTS -> if (settings.showSports) "${settings.enabledWatchServices.size} services on" else "hidden"
                        MetroSettingsPage.TV_SCREEN -> "${settings.pictureSize.lowercase()} · ${AppSettings.screensaverLabel(settings.screensaverMinutes).lowercase()}"
                        MetroSettingsPage.UNDER_TV -> "notices: ${settings.tvNoticesMode.lowercase()}"
                        MetroSettingsPage.LOOK -> "${AppSettings.timeFormatLabel(settings.timeFormat24h).lowercase()} · accent"
                        MetroSettingsPage.ABOUT -> "version ${AppSettings.appVersion(context)}"
                    }
                    MetroTile(
                        title = page.title,
                        subtitle = summary,
                        background = Metro.Tile,
                        modifier = Modifier.fillMaxWidth().height(76.dp),
                        onClick = { openPage = page }
                    )
                }
            } else {
                val page = openPage!!
                MetroText(page.help, size = 14, color = Metro.Soft)
                Spacer(Modifier.height(4.dp))

                when (page) {
                    MetroSettingsPage.ACCOUNTS -> {
                        SettingsRowTile(
                            title = serverName ?: "Plex",
                            value = "refresh",
                            subtitle = "tap to refresh continue watching"
                        ) { onRefresh() }
                        SettingsRowTile(
                            title = "texts and calls",
                            value = if (notices.connected) "on" else "off",
                            subtitle = "android notification access"
                        ) { NoticeWatcher.openNotificationAccessSettings(context) }
                        SettingsRowTile(
                            title = "leaf alarm rings early",
                            value = AppSettings.leafLeadLabel(settings.leafAlarmLeadMinutes).lowercase(),
                            subtitle = "before target charge time"
                        ) {
                            AppSettings.update(context) { it.copy(leafAlarmLeadMinutes = AppSettings.cycle(AppSettings.leafLeadChoices, it.leafAlarmLeadMinutes)) }
                        }
                        SettingsRowTile(
                            title = "weather units",
                            value = "°${settings.weatherUnits}",
                            subtitle = "temperature scale"
                        ) {
                            AppSettings.update(context) { it.copy(weatherUnits = AppSettings.cycle(AppSettings.weatherUnitChoices, it.weatherUnits)) }
                        }

                        // Weather city search
                        Column(
                            Modifier.fillMaxWidth().background(Metro.Tile).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetroText("weather location", size = 16, weight = FontWeight.SemiBold)
                            MetroText(placeLabel, size = 13, color = Metro.Accent)
                            SettingsInputRow(
                                value = cityQuery,
                                placeholder = "city name (e.g. Austin)",
                                buttonLabel = "find",
                                onValueChange = { cityQuery = it },
                                onSubmit = {
                                    if (cityQuery.isNotBlank()) {
                                        scope.launch {
                                            cityStatus = "searching..."
                                            cityResults = InfoStore.searchCity(cityQuery.trim())
                                            cityStatus = if (cityResults.isEmpty()) {
                                                "no matches — try just the city name"
                                            } else {
                                                "tap a city below:"
                                            }
                                        }
                                    }
                                }
                            )
                            cityStatus?.let { MetroText(it, size = 12, color = Metro.Soft) }
                            cityResults.take(6).forEach { place ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(Metro.TileMid)
                                        .clickable(role = Role.Button) {
                                            InfoStore.setPlace(context, place)
                                            cityResults = emptyList()
                                            cityQuery = ""
                                            cityStatus = "saved: ${place.label}"
                                            scope.launch { InfoStore.refresh() }
                                        }
                                        .padding(12.dp)
                                ) {
                                    MetroText(place.label, size = 14)
                                }
                            }
                        }

                        // Leaf My-Dashboard URL
                        Column(
                            Modifier.fillMaxWidth().background(Metro.Tile).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetroText("nissan leaf url", size = 16, weight = FontWeight.SemiBold)
                            MetroText("my-dashboard base url", size = 12, color = Metro.Soft)
                            SettingsInputRow(
                                value = leafDraft,
                                placeholder = "http://192.168.1.x:port",
                                buttonLabel = "save",
                                onValueChange = { leafDraft = it },
                                onSubmit = {
                                    InfoStore.setLeafUrl(context, leafDraft)
                                    scope.launch { InfoStore.refresh() }
                                }
                            )
                        }

                        // Sports Postgres URL
                        Column(
                            Modifier.fillMaxWidth().background(Metro.Tile).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetroText("mynewsfeed scores url", size = 16, weight = FontWeight.SemiBold)
                            MetroText("postgres connection for live scoreboard", size = 12, color = Metro.Soft)
                            SettingsInputRow(
                                value = sportsDraft,
                                placeholder = "postgres://host/db",
                                buttonLabel = "save",
                                onValueChange = { sportsDraft = it },
                                onSubmit = {
                                    AppSettings.update(context) { it.copy(sportsDbUrl = sportsDraft.trim()) }
                                }
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        MetroTile(
                            title = "sign out of plex",
                            subtitle = "clear saved credentials",
                            background = Metro.TileLight,
                            modifier = Modifier.fillMaxWidth().height(72.dp),
                            onClick = onSignOut
                        )
                    }

                    MetroSettingsPage.PLAYBACK -> {
                        SettingsRowTile("quality at home", settings.qualityHome.lowercase(), "on home wi-fi") {
                            AppSettings.update(context) { it.copy(qualityHome = AppSettings.cycle(AppSettings.qualityHomeChoices, it.qualityHome)) }
                        }
                        SettingsRowTile("quality away from home", settings.qualityAway.lowercase(), "on mobile or away wi-fi") {
                            AppSettings.update(context) { it.copy(qualityAway = AppSettings.cycle(AppSettings.qualityAwayChoices, it.qualityAway)) }
                        }
                        SettingsRowTile("skip intros automatically", if (settings.autoSkipIntros) "on" else "off", "jump past detected intros") {
                            AppSettings.update(context) { it.copy(autoSkipIntros = !it.autoSkipIntros) }
                        }
                        SettingsRowTile("play next episode automatically", if (settings.autoPlayNext) "on" else "off", "continue when episode ends") {
                            AppSettings.update(context) { it.copy(autoPlayNext = !it.autoPlayNext) }
                        }
                    }

                    MetroSettingsPage.APPS -> {
                        StreamingApps.ordered(context).forEach { app ->
                            val enabled = app.id !in settings.disabledAppIds
                            val installed = StreamingApps.isInstalled(context, app)
                            SettingsRowTile(
                                title = app.name.lowercase(),
                                value = if (enabled) "on" else "off",
                                subtitle = if (installed) "installed" else "not installed"
                            ) { AppSettings.toggleAppEnabled(context, app.id) }
                        }
                    }

                    MetroSettingsPage.SPORTS -> {
                        SettingsRowTile("show sports", if (settings.showSports) "on" else "off", "show in tv navigation") {
                            AppSettings.update(context) { it.copy(showSports = !it.showSports) }
                        }
                        SettingsRowTile("show games tile", if (settings.showGamesTile) "on" else "off", "show on phone start screen") {
                            AppSettings.update(context) { it.copy(showGamesTile = !it.showGamesTile) }
                        }
                        AppSettings.watchServiceCatalog.forEach { (id, name) ->
                            SettingsRowTile(
                                title = name.lowercase(),
                                value = if (id in settings.enabledWatchServices) "on" else "off",
                                subtitle = "watch button service"
                            ) { AppSettings.toggleWatchService(context, id) }
                        }
                    }

                    MetroSettingsPage.TV_SCREEN -> {
                        SettingsRowTile("picture size", settings.pictureSize.lowercase(), "how tvdash fills the tv") {
                            AppSettings.update(context) { it.copy(pictureSize = AppSettings.cycle(AppSettings.pictureSizeChoices, it.pictureSize)) }
                        }
                        SettingsRowTile("resolution", "open", "android display settings") {
                            AppSettings.openDisplaySettings(context)
                        }
                        SettingsRowTile("screensaver", AppSettings.screensaverLabel(settings.screensaverMinutes).lowercase(), "idle timer on tv") {
                            AppSettings.update(context) { it.copy(screensaverMinutes = AppSettings.cycle(AppSettings.screensaverChoices, it.screensaverMinutes)) }
                        }
                        SettingsRowTile("opening animation", if (settings.startupAnimation) "on" else "off", "ring and windows when connected") {
                            AppSettings.update(context) { it.copy(startupAnimation = !it.startupAnimation) }
                        }
                        SettingsRowTile("text size", settings.textSize.lowercase(), "readability scale on tv") {
                            AppSettings.update(context) { it.copy(textSize = AppSettings.cycle(AppSettings.textSizeChoices, it.textSize)) }
                        }
                    }

                    MetroSettingsPage.UNDER_TV -> {
                        SettingsRowTile("dim at night", if (settings.dimAtNight) "on" else "off", "10 pm to 6 am") {
                            AppSettings.update(context) { it.copy(dimAtNight = !it.dimAtNight) }
                        }
                        SettingsRowTile("dim while playing", if (settings.dimWhilePlaying) "on" else "off", "during video playback") {
                            AppSettings.update(context) { it.copy(dimWhilePlaying = !it.dimWhilePlaying) }
                        }
                        SettingsRowTile("show leaf while charging", if (settings.showLeafCharging) "on" else "off", "bottom-right window") {
                            AppSettings.update(context) { it.copy(showLeafCharging = !it.showLeafCharging) }
                        }
                        SettingsRowTile("texts and calls on tv", settings.tvNoticesMode.lowercase(), "name, count only, or off") {
                            AppSettings.update(context) { it.copy(tvNoticesMode = AppSettings.cycle(AppSettings.tvNoticeChoices, it.tvNoticesMode)) }
                        }
                    }

                    MetroSettingsPage.LOOK -> {
                        SettingsRowTile("time format", AppSettings.timeFormatLabel(settings.timeFormat24h).lowercase(), "12-hour or 24-hour") {
                            AppSettings.update(context) { it.copy(timeFormat24h = !it.timeFormat24h) }
                        }
                        MetroText("screen saver", size = 16, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                        DreamStyle.entries.forEach { style ->
                            DreamStyleRow(style, selected = settings.dreamStyle == style) {
                                AppSettings.update(context) { it.copy(dreamStyle = style) }
                            }
                        }
                        SettingsRowTile("preview", "show", "tap the screen to close it") { previewNight = false }
                        SettingsRowTile("preview at night", "show", "how it dims from 10 pm to 6 am") { previewNight = true }
                        SettingsRowTile("when it shows", "open", "pick tvdash in android's screen saver settings") {
                            AppSettings.openDreamSettings(context)
                        }
                        Column(
                            Modifier.fillMaxWidth().background(Metro.Tile).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetroText("accent color", size = 16, weight = FontWeight.SemiBold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                AppSettings.accentPresets.forEach { preset ->
                                    val selected = settings.accentHex == preset.hex
                                    Box(
                                        Modifier.size(40.dp)
                                            .background(Color(preset.hex.toInt()), CircleShape)
                                            .then(if (selected) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                                            .clickable(role = Role.Button) {
                                                AppSettings.update(context) { it.copy(accentHex = preset.hex) }
                                            }
                                    )
                                }
                            }
                        }
                    }

                    MetroSettingsPage.ABOUT -> {
                        SettingsRowTile("version", AppSettings.appVersion(context), "tvdash v2 for android") {}
                        SettingsRowTile("plex", serverName ?: "not connected", "active media server") {}
                        SettingsRowTile("texts and calls", if (notices.connected) "on" else "off", "notification access") {}
                        SettingsRowTile("weather", placeLabel, "configured city") {}
                        SettingsRowTile("nissan leaf", if (leafUrl.isBlank()) "not set" else "set", "my-dashboard url") {}
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** One of the three screen savers. The chosen one is filled with the accent. */
@Composable
private fun DreamStyleRow(style: DreamStyle, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(if (selected) Metro.AccentTile else Metro.Tile)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        MetroText(style.label, size = 16, weight = FontWeight.SemiBold)
        MetroText(style.help, size = 12, color = if (selected) Color(0xFFE0F4FC) else Metro.Soft)
    }
}

@Composable
private fun SettingsRowTile(
    title: String,
    value: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .background(Metro.Tile)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetroText(title, size = 16, weight = FontWeight.SemiBold)
            MetroText(subtitle, size = 12, color = Metro.Soft)
        }
        Spacer(Modifier.width(12.dp))
        MetroText(value, size = 14, color = Metro.Accent, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsInputRow(
    value: String,
    placeholder: String,
    buttonLabel: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f)
                .background(Metro.TileMid)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (value.isEmpty()) {
                MetroText(placeholder, size = 13, color = Metro.Soft)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                cursorBrush = SolidColor(Metro.Accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Box(
            Modifier.background(Metro.AccentTile)
                .clickable(role = Role.Button, onClick = onSubmit)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            MetroText(buttonLabel, size = 13, weight = FontWeight.SemiBold)
        }
    }
}
