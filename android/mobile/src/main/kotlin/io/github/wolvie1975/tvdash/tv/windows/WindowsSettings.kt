package io.github.wolvie1975.tvdash.tv.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wolvie1975.tvdash.bridge.PlaceInfo
import io.github.wolvie1975.tvdash.data.AppSettings
import io.github.wolvie1975.tvdash.data.InfoStore
import io.github.wolvie1975.tvdash.data.StreamingApps
import io.github.wolvie1975.tvdash.notices.NoticeWatcher
import kotlinx.coroutines.launch

private enum class TvSettingsPage(val label: String, val badge: Color, val glyph: String) {
    DISPLAY("Display", Color(0xFF3568D4), "D"),
    ACCOUNTS("Accounts", Color(0xFF27804F), "A"),
    APPS("Apps", Color(0xFFB3601C), "P"),
    SPORTS("Sports", Color(0xFFB13A30), "S"),
    PLAYBACK("Playback", Color(0xFF6748C4), "▶"),
    UNDER_TV("Phone under the TV", Color(0xFF1D7577), "U"),
    ABOUT("About", Color(0xFF5B6473), "i"),
    QUIT("Quit tvdash", Color(0xFFFF8A95), "×")
}

@Composable
internal fun WindowsSettingsPage(
    serverName: String?,
    focusedKey: String,
    onFocusKey: (String) -> Unit,
    onPreviewScreensaver: () -> Unit = {},
    onPreviewOpening: () -> Unit = {},
    onQuit: () -> Unit
) {
    val context = LocalContext.current
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val placeLabel by InfoStore.placeLabel.collectAsStateWithLifecycle()
    val leafUrl by InfoStore.leafUrl.collectAsStateWithLifecycle()
    val leafStatusLabel by InfoStore.leafStatus.collectAsStateWithLifecycle()
    val notices by NoticeWatcher.counts.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var openPage by remember { mutableStateOf<TvSettingsPage?>(null) }
    var confirmQuit by remember { mutableStateOf(false) }
    var editingLocation by remember { mutableStateOf(false) }
    var editingLeaf by remember { mutableStateOf(false) }
    var editingSports by remember { mutableStateOf(false) }
    var cityQuery by remember { mutableStateOf("") }
    var cityResults by remember { mutableStateOf<List<PlaceInfo>>(emptyList()) }
    var cityStatus by remember { mutableStateOf<String?>(null) }
    var leafDraft by remember(leafUrl) { mutableStateOf(leafUrl) }
    var leafStatus by remember { mutableStateOf<String?>(null) }
    var sportsDraft by remember(settings.sportsDbUrl) { mutableStateOf(settings.sportsDbUrl) }
    var sportsStatus by remember { mutableStateOf<String?>(null) }

    fun runCitySearch() {
        val q = cityQuery.trim()
        if (q.isEmpty()) return
        scope.launch {
            cityStatus = "Searching…"
            cityResults = InfoStore.searchCity(q)
            cityStatus = if (cityResults.isEmpty()) "No matches — try just the city name" else "Select a city:"
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 40.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Win.Window)
        ) {
            // Window title bar (52 high, spec 5.10)
            Row(
                Modifier.fillMaxWidth()
                    .height(52.dp)
                    .background(Color(0x33A9B6C9))
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(14.dp).background(openPage?.badge ?: Color(0xFF5B9DFF), RoundedCornerShape(3.dp)))
                WinText("Settings", size = 20, weight = FontWeight.SemiBold)
                openPage?.let {
                    WinText("· ${it.label}", size = 20, color = Win.Sub, weight = FontWeight.Medium)
                }
            }

            if (openPage == null) {
                val pages = TvSettingsPage.entries
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    for (rowStart in listOf(0, 4)) {
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            pages.subList(rowStart, rowStart + 4).forEach { page ->
                                val status = when (page) {
                                    TvSettingsPage.DISPLAY -> "${settings.pictureSize} · ${AppSettings.timeFormatLabel(settings.timeFormat24h)}"
                                    TvSettingsPage.ACCOUNTS -> serverName ?: "Plex disconnected"
                                    TvSettingsPage.APPS -> "${StreamingApps.catalog.count { it.id !in settings.disabledAppIds }} of ${StreamingApps.catalog.size} on"
                                    TvSettingsPage.SPORTS -> if (settings.showSports) "${settings.enabledWatchServices.size} services on" else "Hidden"
                                    TvSettingsPage.PLAYBACK -> "Home ${settings.qualityHome} · Away ${settings.qualityAway}"
                                    TvSettingsPage.UNDER_TV -> "Notices: ${settings.tvNoticesMode}"
                                    TvSettingsPage.ABOUT -> "Version ${AppSettings.appVersion(context)}"
                                    TvSettingsPage.QUIT -> "Saves place and exits"
                                }
                                val k = "set:${page.name}"
                                Column(
                                    Modifier.weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color(0xFF2D3343))
                                        .winFocusRing(focusedKey == k, radiusDp = 16)
                                        .winInteractive(
                                            key = k,
                                            onFocus = { onFocusKey(k) },
                                            onClick = {
                                                if (page == TvSettingsPage.QUIT) confirmQuit = true
                                                else openPage = page
                                            }
                                        ),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        Modifier.size(96.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(page.badge),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        WinText(
                                            page.glyph,
                                            size = 42,
                                            color = if (page == TvSettingsPage.QUIT) Color(0xFF2B0B0E) else Color.White,
                                            weight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(Modifier.height(18.dp))
                                    WinText(
                                        page.label,
                                        size = 24,
                                        color = if (page == TvSettingsPage.QUIT) Color(0xFFFF8A95) else Win.Text,
                                        weight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    WinText(status, size = 16, color = Win.Sub)
                                }
                            }
                        }
                    }
                }
            } else {
                val activePage = openPage!!
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 32.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        WinTabButton(
                            label = "‹ Settings",
                            active = false,
                            focused = focusedKey == "set:back",
                            onFocus = { onFocusKey("set:back") }
                        ) { openPage = null }
                        WinText(activePage.label, size = 30, weight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))

                    when (activePage) {
                        TvSettingsPage.DISPLAY -> {
                            SettingsChoiceRow("Picture size", "How tvdash fills the TV display", settings.pictureSize,
                                focusedKey == "row:pic", { onFocusKey("row:pic") }) {
                                AppSettings.update(context) { it.copy(pictureSize = AppSettings.cycle(AppSettings.pictureSizeChoices, it.pictureSize)) }
                            }
                            SettingsChoiceRow("Resolution", "Opens Android display settings", "Open",
                                focusedKey == "row:res", { onFocusKey("row:res") }) {
                                AppSettings.openDisplaySettings(context)
                            }
                            SettingsChoiceRow("Screensaver", "Idle time before the flip board starts",
                                AppSettings.screensaverLabel(settings.screensaverMinutes),
                                focusedKey == "row:ss", { onFocusKey("row:ss") }) {
                                AppSettings.update(context) { it.copy(screensaverMinutes = AppSettings.cycle(AppSettings.screensaverChoices, it.screensaverMinutes)) }
                            }
                            SettingsChoiceRow("Preview screensaver", "Show the flip board and the phone's clock now",
                                "Preview",
                                focusedKey == "row:ss_prev", { onFocusKey("row:ss_prev") }) {
                                onPreviewScreensaver()
                            }
                            SettingsToggleRow("Opening animation", "Ring and windows fly up when connected",
                                settings.startupAnimation, focusedKey == "row:anim", { onFocusKey("row:anim") }) {
                                AppSettings.update(context) { it.copy(startupAnimation = !it.startupAnimation) }
                            }
                            SettingsChoiceRow("Preview opening", "Replay the TV startup animation",
                                "Preview",
                                focusedKey == "row:anim_prev", { onFocusKey("row:anim_prev") }) {
                                onPreviewOpening()
                            }
                            SettingsChoiceRow("Time format", "Clocks on TV and under-TV display",
                                AppSettings.timeFormatLabel(settings.timeFormat24h),
                                focusedKey == "row:tf", { onFocusKey("row:tf") }) {
                                AppSettings.update(context) { it.copy(timeFormat24h = !it.timeFormat24h) }
                            }
                            SettingsChoiceRow("Text size", "Readability scale for TV menus", settings.textSize,
                                focusedKey == "row:ts", { onFocusKey("row:ts") }) {
                                AppSettings.update(context) { it.copy(textSize = AppSettings.cycle(AppSettings.textSizeChoices, it.textSize)) }
                            }
                        }
                        TvSettingsPage.ACCOUNTS -> {
                            SettingsChoiceRow("Plex", "Manage sign-in on the phone", serverName ?: "Not connected",
                                focusedKey == "row:plex", { onFocusKey("row:plex") }) {}
                            SettingsChoiceRow("Nissan Leaf", "My-Dashboard URL (${leafUrl.ifBlank { "not set" }})",
                                leafStatusLabel,
                                focusedKey == "row:leaf", { onFocusKey("row:leaf") }) {
                                editingLeaf = !editingLeaf
                            }
                            if (editingLeaf) {
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF232938))
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            Modifier.weight(1f)
                                                .height(54.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF343D52))
                                                .padding(horizontal = 16.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (leafDraft.isEmpty()) {
                                                WinText("http://192.168.1.x:port", size = 19, color = Win.Muted)
                                            }
                                            BasicTextField(
                                                value = leafDraft,
                                                onValueChange = { leafDraft = it },
                                                singleLine = true,
                                                textStyle = TextStyle(color = Color.White, fontSize = 20.sp),
                                                cursorBrush = SolidColor(Win.Focus),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                                keyboardActions = KeyboardActions(onDone = {
                                                    InfoStore.setLeafUrl(context, leafDraft)
                                                    leafStatus = "Saved"
                                                    scope.launch { InfoStore.refresh() }
                                                }),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        WinTabButton(
                                            label = "Save",
                                            active = true,
                                            focused = focusedKey == "row:leaf_save",
                                            onFocus = { onFocusKey("row:leaf_save") }
                                        ) {
                                            InfoStore.setLeafUrl(context, leafDraft)
                                            leafStatus = if (leafDraft.isBlank()) "Cleared" else "Saved — checking Leaf…"
                                            scope.launch { InfoStore.refresh() }
                                        }
                                    }
                                    leafStatus?.let { WinText(it, size = 18, color = Win.Sub) }
                                }
                            }
                            SettingsChoiceRow("MyNewsFeed scores", "Click to set SQL Server password",
                                if (settings.sportsDbUrl.isBlank()) "Not set" else "Saved",
                                focusedKey == "row:sports_db", { onFocusKey("row:sports_db") }) {
                                editingSports = !editingSports
                            }
                            if (editingSports) {
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF232938))
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            Modifier.weight(1f)
                                                .height(54.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF343D52))
                                                .padding(horizontal = 16.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (sportsDraft.isEmpty()) {
                                                WinText("SQL Server password", size = 19, color = Win.Muted)
                                            }
                                            BasicTextField(
                                                value = sportsDraft,
                                                onValueChange = { sportsDraft = it },
                                                singleLine = true,
                                                visualTransformation = PasswordVisualTransformation(),
                                                textStyle = TextStyle(color = Color.White, fontSize = 20.sp),
                                                cursorBrush = SolidColor(Win.Focus),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                                keyboardActions = KeyboardActions(onDone = {
                                                    AppSettings.update(context) { it.copy(sportsDbUrl = sportsDraft.trim()) }
                                                    sportsStatus = "Password saved"
                                                }),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        WinTabButton(
                                            label = "Save",
                                            active = true,
                                            focused = focusedKey == "row:sports_save",
                                            onFocus = { onFocusKey("row:sports_save") }
                                        ) {
                                            AppSettings.update(context) { it.copy(sportsDbUrl = sportsDraft.trim()) }
                                            sportsStatus = if (sportsDraft.isBlank()) "Cleared" else "Password saved (live SQL feed wires next)"
                                        }
                                    }
                                    sportsStatus?.let { WinText(it, size = 18, color = Win.Sub) }
                                }
                            }
                            SettingsChoiceRow("Leaf alarm rings early", "Ring before the charging target is met",
                                AppSettings.leafLeadLabel(settings.leafAlarmLeadMinutes),
                                focusedKey == "row:lead", { onFocusKey("row:lead") }) {
                                AppSettings.update(context) { it.copy(leafAlarmLeadMinutes = AppSettings.cycle(AppSettings.leafLeadChoices, it.leafAlarmLeadMinutes)) }
                            }
                            SettingsChoiceRow("Weather location", "Click to search and change city", placeLabel,
                                focusedKey == "row:loc", { onFocusKey("row:loc") }) {
                                editingLocation = !editingLocation
                            }
                            if (editingLocation) {
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF232938))
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            Modifier.weight(1f)
                                                .height(54.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF343D52))
                                                .padding(horizontal = 16.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (cityQuery.isEmpty()) {
                                                WinText("Type city name (e.g. Austin or Chicago)", size = 19, color = Win.Muted)
                                            }
                                            BasicTextField(
                                                value = cityQuery,
                                                onValueChange = { cityQuery = it },
                                                singleLine = true,
                                                textStyle = TextStyle(color = Color.White, fontSize = 20.sp),
                                                cursorBrush = SolidColor(Win.Focus),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                                keyboardActions = KeyboardActions(onSearch = { runCitySearch() }),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        WinTabButton(
                                            label = "Find",
                                            active = true,
                                            focused = focusedKey == "row:city_find",
                                            onFocus = { onFocusKey("row:city_find") }
                                        ) { runCitySearch() }
                                    }
                                    cityStatus?.let { WinText(it, size = 18, color = Win.Sub) }
                                    cityResults.take(6).forEachIndexed { idx, place ->
                                        val rk = "row:city:$idx"
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .height(56.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (focusedKey == rk) Color(0xFF3A4257) else Color(0xFF2D3343))
                                                .winFocusRing(focusedKey == rk, radiusDp = 10)
                                                .winInteractive(
                                                    key = rk,
                                                    onFocus = { onFocusKey(rk) },
                                                    onClick = {
                                                        InfoStore.setPlace(context, place)
                                                        cityResults = emptyList()
                                                        cityQuery = ""
                                                        cityStatus = "Saved: ${place.label}"
                                                        editingLocation = false
                                                        scope.launch { InfoStore.refresh() }
                                                    }
                                                )
                                                .padding(horizontal = 18.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            WinText(place.label, size = 20, weight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                            SettingsChoiceRow("Weather units", "Temperature scale", "°${settings.weatherUnits}",
                                focusedKey == "row:unit", { onFocusKey("row:unit") }) {
                                AppSettings.update(context) { it.copy(weatherUnits = AppSettings.cycle(AppSettings.weatherUnitChoices, it.weatherUnits)) }
                            }
                            SettingsChoiceRow("Texts and calls", "Android Notification Access",
                                if (notices.connected) "Allowed" else "Off · open",
                                focusedKey == "row:noti", { onFocusKey("row:noti") }) {
                                NoticeWatcher.openNotificationAccessSettings(context)
                            }
                        }
                        TvSettingsPage.APPS -> {
                            StreamingApps.ordered(context).forEach { app ->
                                val enabled = app.id !in settings.disabledAppIds
                                val installed = StreamingApps.isInstalled(context, app)
                                SettingsToggleRow(
                                    title = app.name,
                                    help = if (installed) "Installed on Pixel" else "Not installed",
                                    checked = enabled,
                                    focused = focusedKey == "row:app:${app.id}",
                                    onFocus = { onFocusKey("row:app:${app.id}") }
                                ) { AppSettings.toggleAppEnabled(context, app.id) }
                            }
                        }
                        TvSettingsPage.SPORTS -> {
                            SettingsToggleRow("Show Sports", "Show Sports in TV navigation",
                                settings.showSports, focusedKey == "row:sports_on", { onFocusKey("row:sports_on") }) {
                                AppSettings.update(context) { it.copy(showSports = !it.showSports) }
                            }
                            AppSettings.watchServiceCatalog.forEach { (id, name) ->
                                SettingsToggleRow(
                                    title = name,
                                    help = "Include in Watch buttons (spec 9.3)",
                                    checked = id in settings.enabledWatchServices,
                                    focused = focusedKey == "row:ws:$id",
                                    onFocus = { onFocusKey("row:ws:$id") }
                                ) { AppSettings.toggleWatchService(context, id) }
                            }
                        }
                        TvSettingsPage.PLAYBACK -> {
                            SettingsChoiceRow("Quality at home", "Preferred stream quality on home Wi-Fi",
                                settings.qualityHome, focusedKey == "row:qh", { onFocusKey("row:qh") }) {
                                AppSettings.update(context) { it.copy(qualityHome = AppSettings.cycle(AppSettings.qualityHomeChoices, it.qualityHome)) }
                            }
                            SettingsChoiceRow("Quality away from home", "Preferred stream quality off home Wi-Fi",
                                settings.qualityAway, focusedKey == "row:qa", { onFocusKey("row:qa") }) {
                                AppSettings.update(context) { it.copy(qualityAway = AppSettings.cycle(AppSettings.qualityAwayChoices, it.qualityAway)) }
                            }
                            SettingsToggleRow("Skip intros automatically", "Jump past detected episode intros",
                                settings.autoSkipIntros, focusedKey == "row:skip", { onFocusKey("row:skip") }) {
                                AppSettings.update(context) { it.copy(autoSkipIntros = !it.autoSkipIntros) }
                            }
                            SettingsToggleRow("Play next episode automatically", "Continue to the next episode when one ends",
                                settings.autoPlayNext, focusedKey == "row:next", { onFocusKey("row:next") }) {
                                AppSettings.update(context) { it.copy(autoPlayNext = !it.autoPlayNext) }
                            }
                        }
                        TvSettingsPage.UNDER_TV -> {
                            SettingsToggleRow("Dim at night", "Lower brightness from 10 PM to 6 AM",
                                settings.dimAtNight, focusedKey == "row:dn", { onFocusKey("row:dn") }) {
                                AppSettings.update(context) { it.copy(dimAtNight = !it.dimAtNight) }
                            }
                            SettingsToggleRow("Dim while playing", "Lower brightness during video playback",
                                settings.dimWhilePlaying, focusedKey == "row:dp", { onFocusKey("row:dp") }) {
                                AppSettings.update(context) { it.copy(dimWhilePlaying = !it.dimWhilePlaying) }
                            }
                            SettingsToggleRow("Show Leaf while charging", "Display charging progress in the right window",
                                settings.showLeafCharging, focusedKey == "row:sl", { onFocusKey("row:sl") }) {
                                AppSettings.update(context) { it.copy(showLeafCharging = !it.showLeafCharging) }
                            }
                            SettingsChoiceRow("Texts and calls on the TV", "What appears in the TV banner",
                                settings.tvNoticesMode, focusedKey == "row:tm", { onFocusKey("row:tm") }) {
                                AppSettings.update(context) { it.copy(tvNoticesMode = AppSettings.cycle(AppSettings.tvNoticeChoices, it.tvNoticesMode)) }
                            }
                        }
                        TvSettingsPage.ABOUT -> {
                            SettingsChoiceRow("Version", "tvdash v2 for Android", AppSettings.appVersion(context),
                                focusedKey == "row:ver", { onFocusKey("row:ver") }) {}
                            SettingsChoiceRow("Plex", "Active media server", serverName ?: "Not connected",
                                focusedKey == "row:aplex", { onFocusKey("row:aplex") }) {}
                            SettingsChoiceRow("Texts and calls", "Notification listener status",
                                if (notices.connected) "Connected" else "Off",
                                focusedKey == "row:anoti", { onFocusKey("row:anoti") }) {}
                            SettingsChoiceRow("Weather", "Configured location", placeLabel,
                                focusedKey == "row:aloc", { onFocusKey("row:aloc") }) {}
                            SettingsChoiceRow("Nissan Leaf", "My-Dashboard connection",
                                if (leafUrl.isBlank()) "Not configured" else "Configured",
                                focusedKey == "row:aleaf", { onFocusKey("row:aleaf") }) {}
                        }
                        TvSettingsPage.QUIT -> Unit
                    }
                }
            }
        }

        if (confirmQuit) {
            Box(
                Modifier.fillMaxSize().background(Color(0xB8000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.width(560.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Win.Window)
                        .padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WinText("Quit tvdash?", size = 32, weight = FontWeight.Bold)
                    WinText(
                        "Saves your place and closes tvdash on both the TV and phone.",
                        size = 20,
                        color = Win.Sub
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(
                            Modifier.height(60.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Win.Button)
                                .winFocusRing(focusedKey == "quit:cancel", radiusDp = 12)
                                .winInteractive("quit:cancel", onFocus = { onFocusKey("quit:cancel") }, onClick = { confirmQuit = false })
                                .padding(horizontal = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            WinText("Cancel", size = 22, weight = FontWeight.SemiBold)
                        }
                        Box(
                            Modifier.height(60.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFFF8A95))
                                .winFocusRing(focusedKey == "quit:confirm", radiusDp = 12)
                                .winInteractive("quit:confirm", onFocus = { onFocusKey("quit:confirm") }, onClick = {
                                    confirmQuit = false
                                    onQuit()
                                })
                                .padding(horizontal = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            WinText("Quit", size = 22, color = Color(0xFF2B0B0E), weight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsChoiceRow(
    title: String,
    help: String,
    value: String,
    focused: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color(0xFF3A4257) else Color(0xFF2D3343))
            .winFocusRing(focused, radiusDp = 12)
            .winInteractive("row:$title", onFocus = onFocus, onClick = onClick)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            WinText(title, size = 23, weight = FontWeight.SemiBold)
            WinText(help, size = 18, color = Win.Sub)
        }
        WinText(value, size = 21, color = Color(0xFF8FBCFF), weight = FontWeight.Medium)
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    help: String,
    checked: Boolean,
    focused: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color(0xFF3A4257) else Color(0xFF2D3343))
            .winFocusRing(focused, radiusDp = 12)
            .winInteractive("row:$title", onFocus = onFocus, onClick = onClick)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            WinText(title, size = 23, weight = FontWeight.SemiBold)
            WinText(help, size = 18, color = Win.Sub)
        }
        Box(
            Modifier.size(width = 72.dp, height = 40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (checked) Win.Focus else Color(0xFF4A5368))
                .padding(4.dp)
        ) {
            Box(
                Modifier.size(32.dp)
                    .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                    .background(Color.White, CircleShape)
            )
        }
    }
}
