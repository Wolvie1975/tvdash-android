package io.github.wolvie1975.tvdash.data

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class AccentPreset(val name: String, val hex: Long)

/** What the phone shows as Android's screen saver. [id] is what gets saved, so don't change it. */
internal enum class DreamStyle(val id: String, val label: String, val help: String) {
    TILES("tiles", "live tiles", "start's tiles, flipping and trading places"),
    ART("art", "library art", "pictures from your library behind a clock"),
    DIAL("dial", "night dial", "the next 12 hours around a clock");

    companion object {
        fun of(id: String?): DreamStyle = entries.firstOrNull { it.id == id } ?: TILES
    }
}

internal data class SettingsSnapshot(
    // Display / TV screen
    val pictureSize: String = "Fit to TV",
    val screensaverMinutes: Int = 10,
    val startupAnimation: Boolean = true,
    val timeFormat24h: Boolean = false,
    val textSize: String = "Normal",
    // Accounts
    val leafAlarmLeadMinutes: Int = 0,
    val weatherUnits: String = "F",
    val sportsDbUrl: String = "",
    // Apps
    val disabledAppIds: Set<String> = emptySet(),
    // Sports
    val showSports: Boolean = true,
    val showGamesTile: Boolean = true,
    val enabledWatchServices: Set<String> = setOf("yttv", "espn", "prime", "netflix", "appletv"),
    // Playback
    val qualityHome: String = "Original",
    val qualityAway: String = "1080p",
    val autoSkipIntros: Boolean = false,
    val autoPlayNext: Boolean = true,
    // Under the TV
    val dimAtNight: Boolean = true,
    val dimWhilePlaying: Boolean = true,
    val showLeafCharging: Boolean = true,
    val tvNoticesMode: String = "Name",
    // Look (phone)
    val accentHex: Long = 0xFF1BA1E2L,
    val dreamStyle: DreamStyle = DreamStyle.TILES
)

/**
 * Shared persisted settings for both TV (Windows) and phone (Metro) (specs 5.10 & 8.8).
 * There is intentionally no UI switcher: TV is always Windows, phone is always Metro.
 */
internal object AppSettings {
    private const val PREFS = "tvdash_settings"

    val pictureSizeChoices = listOf("Fit to TV", "Fill", "Original")
    val screensaverChoices = listOf(5, 10, 20, 30, 0)
    val textSizeChoices = listOf("Small", "Normal", "Large")
    val leafLeadChoices = listOf(0, 5, 10, 15)
    val weatherUnitChoices = listOf("F", "C")
    val qualityHomeChoices = listOf("Original", "1080p", "720p")
    val qualityAwayChoices = listOf("1080p", "720p", "480p", "Original")
    val tvNoticeChoices = listOf("Name", "Count only", "Off")
    val watchServiceCatalog = listOf(
        "yttv" to "YouTube TV",
        "espn" to "ESPN",
        "prime" to "Prime Video",
        "netflix" to "Netflix",
        "appletv" to "Apple TV",
        "peacock" to "Peacock",
        "paramount" to "Paramount+"
    )
    val accentPresets = listOf(
        AccentPreset("Cyan", 0xFF1BA1E2L),
        AccentPreset("Cobalt", 0xFF0050EFL),
        AccentPreset("Emerald", 0xFF008A00L),
        AccentPreset("Crimson", 0xFFE51400L),
        AccentPreset("Violet", 0xFF6A00FFL),
        AccentPreset("Amber", 0xFFF0A30AL)
    )

    private val _state = MutableStateFlow(SettingsSnapshot())
    val state = _state.asStateFlow()

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val creds = PlexCredentials(context.applicationContext)
        val legacySportsPassword = p.getString("sports_db_url", null)
        if (!legacySportsPassword.isNullOrBlank()) {
            runCatching { creds.saveSportsPassword(legacySportsPassword.trim()) }
            p.edit().remove("sports_db_url").apply()
        } else if (legacySportsPassword != null) {
            p.edit().remove("sports_db_url").apply()
        }
        val sportsPassword = runCatching { creds.readSportsPassword() }.getOrNull().orEmpty()
        val defaultServices = setOf("yttv", "espn", "prime", "netflix", "appletv")
        _state.value = SettingsSnapshot(
            pictureSize = p.getString("picture_size", "Fit to TV") ?: "Fit to TV",
            screensaverMinutes = p.getInt("screensaver_minutes", 10),
            startupAnimation = p.getBoolean("startup_animation", true),
            timeFormat24h = p.getBoolean("time_format_24h", false),
            textSize = p.getString("text_size", "Normal") ?: "Normal",
            leafAlarmLeadMinutes = p.getInt("leaf_alarm_lead_minutes", 0),
            weatherUnits = p.getString("weather_units", "F") ?: "F",
            sportsDbUrl = sportsPassword,
            disabledAppIds = p.getStringSet("disabled_app_ids", emptySet())?.toSet() ?: emptySet(),
            showSports = p.getBoolean("show_sports", true),
            showGamesTile = p.getBoolean("show_games_tile", true),
            enabledWatchServices = p.getStringSet("enabled_watch_services", defaultServices)?.toSet() ?: defaultServices,
            qualityHome = p.getString("quality_home", "Original") ?: "Original",
            qualityAway = p.getString("quality_away", "1080p") ?: "1080p",
            autoSkipIntros = p.getBoolean("auto_skip_intros", false),
            autoPlayNext = p.getBoolean("auto_play_next", true),
            dimAtNight = p.getBoolean("dim_at_night", true),
            dimWhilePlaying = p.getBoolean("dim_while_playing", true),
            showLeafCharging = p.getBoolean("show_leaf_charging", true),
            tvNoticesMode = p.getString("tv_notices_mode", "Name") ?: "Name",
            accentHex = p.getLong("accent_hex", 0xFF1BA1E2L),
            dreamStyle = DreamStyle.of(p.getString("dream_style", null))
        )
    }

    fun update(context: Context, transform: (SettingsSnapshot) -> SettingsSnapshot) {
        val previous = _state.value
        val next = transform(previous)
        _state.value = next
        val creds = PlexCredentials(context.applicationContext)
        if (next.sportsDbUrl != previous.sportsDbUrl) {
            val trimmed = next.sportsDbUrl.trim()
            runCatching {
                if (trimmed.isEmpty()) creds.clearSportsPassword()
                else creds.saveSportsPassword(trimmed)
            }
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("picture_size", next.pictureSize)
            .putInt("screensaver_minutes", next.screensaverMinutes)
            .putBoolean("startup_animation", next.startupAnimation)
            .putBoolean("time_format_24h", next.timeFormat24h)
            .putString("text_size", next.textSize)
            .putInt("leaf_alarm_lead_minutes", next.leafAlarmLeadMinutes)
            .putString("weather_units", next.weatherUnits)
            .remove("sports_db_url")
            .putStringSet("disabled_app_ids", next.disabledAppIds)
            .putBoolean("show_sports", next.showSports)
            .putBoolean("show_games_tile", next.showGamesTile)
            .putStringSet("enabled_watch_services", next.enabledWatchServices)
            .putString("quality_home", next.qualityHome)
            .putString("quality_away", next.qualityAway)
            .putBoolean("auto_skip_intros", next.autoSkipIntros)
            .putBoolean("auto_play_next", next.autoPlayNext)
            .putBoolean("dim_at_night", next.dimAtNight)
            .putBoolean("dim_while_playing", next.dimWhilePlaying)
            .putBoolean("show_leaf_charging", next.showLeafCharging)
            .putString("tv_notices_mode", next.tvNoticesMode)
            .putLong("accent_hex", next.accentHex)
            .putString("dream_style", next.dreamStyle.id)
            .apply()
    }

    fun toggleAppEnabled(context: Context, appId: String) = update(context) { s ->
        val next = if (appId in s.disabledAppIds) s.disabledAppIds - appId else s.disabledAppIds + appId
        s.copy(disabledAppIds = next)
    }

    fun toggleWatchService(context: Context, serviceId: String) = update(context) { s ->
        val next = if (serviceId in s.enabledWatchServices) s.enabledWatchServices - serviceId else s.enabledWatchServices + serviceId
        s.copy(enabledWatchServices = next)
    }

    fun <T> cycle(choices: List<T>, current: T): T {
        val idx = choices.indexOf(current)
        return if (idx < 0) choices.first() else choices[(idx + 1) % choices.size]
    }

    fun screensaverLabel(minutes: Int): String = if (minutes <= 0) "Off" else "After $minutes min"
    fun leafLeadLabel(minutes: Int): String = if (minutes <= 0) "Off" else "$minutes min early"
    fun timeFormatLabel(is24h: Boolean): String = if (is24h) "24-hour" else "12-hour"
    fun accentColor(hex: Long): Color = Color(hex.toInt())

    fun openDisplaySettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openDreamSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun appVersion(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName ?: "2.0"
    }.getOrDefault("2.0")
}
