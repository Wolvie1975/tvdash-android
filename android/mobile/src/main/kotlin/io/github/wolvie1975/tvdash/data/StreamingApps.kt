package io.github.wolvie1975.tvdash.data

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Display
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import io.github.wolvie1975.tvdash.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class StreamingApp(
    val id: String,
    val name: String,
    val packageName: String,
    val bgColor: Color,
    val fgColor: Color,
    @param:DrawableRes val logoRes: Int? = null
)

internal data class WatchRule(
    val appId: String,
    val serviceName: String,
    val channels: List<String>
)

internal data class SportsGame(
    val id: String,
    val league: String,
    val away: String,
    val home: String,
    val awayScore: Int?,
    val homeScore: Int?,
    val status: String,
    val live: Boolean,
    val isFinal: Boolean,
    val broadcast: String
)

/**
 * Single catalog for streaming apps (spec 9.2) and watch-button broadcast rules (spec 9.3).
 * Package names confirmed on Pixel 11 by the hardware test app.
 */
internal object StreamingApps {
    private const val PREFS = "tvdash_apps"
    private const val KEY_PREFIX = "last_used_"

    val catalog: List<StreamingApp> = listOf(
        StreamingApp("yttv", "YouTube TV", "com.google.android.apps.youtube.unplugged", Color(0xFF141414), Color(0xFFFF0000), R.drawable.logo_yttv),
        StreamingApp("netflix", "Netflix", "com.netflix.mediaclient", Color(0xFF141414), Color(0xFFE50914), R.drawable.logo_netflix),
        StreamingApp("youtube", "YouTube", "com.google.android.youtube", Color(0xFFFFFFFF), Color(0xFFFF0000), R.drawable.logo_youtube),
        StreamingApp("espn", "ESPN", "com.espn.score_center", Color(0xFF141414), Color(0xFFE52521), R.drawable.logo_espn),
        StreamingApp("appletv", "Apple TV", "com.apple.atve.androidtv.appletv", Color(0xFF1C1C1E), Color(0xFFFFFFFF), R.drawable.logo_appletv),
        StreamingApp("disney", "Disney+", "com.disney.disneyplus", Color(0xFF0A1D56), Color(0xFFFFFFFF), R.drawable.logo_disney),
        StreamingApp("hulu", "Hulu", "com.hulu.plus", Color(0xFF0B1410), Color(0xFF1CE783), R.drawable.logo_hulu),
        StreamingApp("prime", "Prime Video", "com.amazon.avod.thirdpartyclient", Color(0xFF0077C8), Color(0xFFFFFFFF), R.drawable.logo_prime),
        StreamingApp("crunchyroll", "Crunchyroll", "com.crunchyroll.crunchyroid", Color(0xFFF47521), Color(0xFFFFFFFF), R.drawable.logo_crunchyroll),
        StreamingApp("tubi", "Tubi", "com.tubitv", Color(0xFF3F1DCB), Color(0xFFFFF200), R.drawable.logo_tubi),
        StreamingApp("fandango", "Fandango at Home", "air.com.vudu.air.DownloaderTablet", Color(0xFF162C56), Color(0xFFFF7300), R.drawable.logo_fandango),
        StreamingApp("ytmusic", "YouTube Music", "com.google.android.apps.youtube.music", Color(0xFFFF0000), Color(0xFFFFFFFF), R.drawable.logo_youtube_music)
    )

    // Priority order per spec 9.3. Edit here when broadcast rights change.
    val watchRules: List<WatchRule> = listOf(
        WatchRule("yttv", "YouTube TV", listOf("espn", "espn2", "espnu", "espnews", "tnt", "tbs", "abc", "cbs", "fox", "fs1", "fs2", "nbc", "usa", "nfl network", "nba tv", "mlb network", "nhl network", "sec network", "acc network", "btn")),
        WatchRule("espn", "ESPN", listOf("espn+", "espn plus", "espn3", "sec+", "accnx")),
        WatchRule("prime", "Prime Video", listOf("prime video", "amazon prime", "prime")),
        WatchRule("netflix", "Netflix", listOf("netflix")),
        WatchRule("appletv", "Apple TV", listOf("apple tv", "apple tv+", "mls season pass"))
    )

    private val _lastUsedVersion = MutableStateFlow(0)
    val lastUsedVersion = _lastUsedVersion.asStateFlow()

    /** Called when an external app is launched on the TV so TvPresentation can dismiss itself. */
    var onLaunchedOnTv: (() -> Unit)? = null

    fun ordered(context: Context): List<StreamingApp> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return catalog.sortedByDescending { prefs.getLong(KEY_PREFIX + it.id, 0L) }
    }

    fun lastUsedLabel(context: Context, app: StreamingApp): String {
        val ts = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_PREFIX + app.id, 0L)
        if (ts <= 0L) return "Not opened yet"
        val mins = ((System.currentTimeMillis() - ts) / 60_000L).coerceAtLeast(0L)
        return when {
            mins < 1 -> "Last opened just now"
            mins < 60 -> "Last opened $mins min ago"
            mins < 24 * 60 -> "Last opened ${mins / 60} h ago"
            else -> "Last opened ${mins / (24 * 60)} d ago"
        }
    }

    fun isInstalled(context: Context, app: StreamingApp): Boolean =
        context.packageManager.getLaunchIntentForPackage(app.packageName) != null

    /** Returns the first matching streaming app from spec 9.3, or null if none carry the broadcast. */
    fun matchWatchApp(broadcast: String): StreamingApp? {
        val normalized = broadcast.lowercase()
        for (rule in watchRules) {
            if (rule.channels.any { ch -> normalized.contains(ch) }) {
                return catalog.firstOrNull { it.id == rule.appId }
            }
        }
        return null
    }

    /** Launches an installed app on the target display, or returns a user-facing error message. */
    fun launchOnDisplay(context: Context, app: StreamingApp, displayId: Int): String? {
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
            ?: return openStore(context, app)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        return try {
            context.startActivity(intent, options.toBundle())
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putLong(KEY_PREFIX + app.id, System.currentTimeMillis()).apply()
            _lastUsedVersion.value++
            if (displayId != Display.DEFAULT_DISPLAY) onLaunchedOnTv?.invoke()
            null
        } catch (_: ActivityNotFoundException) {
            "${app.name} could not open on this screen."
        } catch (_: SecurityException) {
            "${app.name} was blocked from opening on this screen."
        }
    }

    fun launchOnPhone(context: Context, app: StreamingApp): String? =
        launchOnDisplay(context, app, Display.DEFAULT_DISPLAY)

    private fun openStore(context: Context, app: StreamingApp): String? = try {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(market)
        null
    } catch (_: ActivityNotFoundException) {
        "${app.name} is not installed."
    }
}
