package io.github.wolvie1975.tvdash.widget

import android.app.job.JobParameters
import android.app.job.JobService
import io.github.wolvie1975.tvdash.bridge.connectPlex
import io.github.wolvie1975.tvdash.bridge.fetchLeafCharge
import io.github.wolvie1975.tvdash.bridge.fetchScoreboardGames
import io.github.wolvie1975.tvdash.bridge.fetchWeather
import io.github.wolvie1975.tvdash.data.PlexCredentials
import io.github.wolvie1975.tvdash.data.SportsStore
import io.github.wolvie1975.tvdash.data.TileCounts
import io.github.wolvie1975.tvdash.data.WeatherIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * Periodically refreshes widget data (weather, Leaf, today's scores, and library count)
 * from stored accounts without starting PhoneActivity or PlaybackService (spec 11.6).
 */
class WidgetRefreshJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        if (params == null) return false
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                runRefresh()
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = null
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runRefresh() {
        val ctx = applicationContext
        val nowMs = System.currentTimeMillis()
        val nowEpochSecs = nowMs / 1000L
        val todayIso = TileCounts.todayIso()

        val infoPrefs = ctx.getSharedPreferences("tvdash_info", MODE_PRIVATE)
        val lat = java.lang.Double.longBitsToDouble(
            infoPrefs.getLong("place_lat", java.lang.Double.doubleToRawLongBits(41.8781))
        )
        val lon = java.lang.Double.longBitsToDouble(
            infoPrefs.getLong("place_lon", java.lang.Double.doubleToRawLongBits(-87.6298))
        )
        val tz = infoPrefs.getString("place_tz", "America/Chicago") ?: "America/Chicago"
        val leafUrl = (infoPrefs.getString("leaf_url_v2", null)?.trim().orEmpty())
            .ifBlank { "https://616home.tailbf31bc.ts.net/dashboard/" }
            .trimEnd('/') + "/"

        val settingsPrefs = ctx.getSharedPreferences("tvdash_settings", MODE_PRIVATE)
        val sportsPassword = settingsPrefs.getString("sports_db_url", "")?.trim().orEmpty()

        val creds = PlexCredentials(ctx)
        val plexToken = runCatching { creds.readToken() }.getOrNull()
        val clientId = runCatching { creds.clientId() }.getOrNull()

        var weatherResult: io.github.wolvie1975.tvdash.bridge.WeatherInfo? = null
        var leafResult: io.github.wolvie1975.tvdash.bridge.LeafChargeInfo? = null
        var gamesResult: List<io.github.wolvie1975.tvdash.bridge.ScoreboardGameInfo>? = null
        var libraryCountResult: UInt? = null

        withTimeoutOrNull(20_000L) {
            val wJob = async { runCatching { fetchWeather(lat, lon, tz) }.getOrNull() }
            val lJob = async { runCatching { fetchLeafCharge(leafUrl) }.getOrNull() }
            val gJob = async {
                if (sportsPassword.isEmpty()) null
                else runCatching { fetchScoreboardGames(sportsPassword, todayIso) }.getOrNull()
            }
            val pJob = async {
                if (plexToken.isNullOrBlank() || clientId.isNullOrBlank()) null
                else runCatching {
                    val session = connectPlex(clientId, plexToken)
                    session.recentlyAddedCount(nowEpochSecs - TileCounts.SEVEN_DAYS_SECS)
                }.getOrNull()
            }
            weatherResult = wJob.await()
            leafResult = lJob.await()
            gamesResult = gJob.await()
            libraryCountResult = pJob.await()
        }

        val existing = TvdashWidgetStore.load(ctx)
        var updated = existing

        weatherResult?.let { w ->
            updated = updated.copy(
                weatherTemp = w.temperature.roundToInt(),
                weatherLabel = WeatherIcons.shortLabel(w.glyph),
                weatherGlyph = w.glyph,
                weatherFetchedAtMs = nowMs
            )
        }

        leafResult?.let { l ->
            updated = if (l.charging) {
                val pct = WidgetTileRules.estimateLeafPct(
                    startPct = l.startPct.toInt(),
                    targetPct = l.targetPct.toInt(),
                    totalMinutes = l.minutesLeft,
                    stopAtEpochSecs = l.stopAtEpochSecs,
                    nowEpochSecs = nowEpochSecs
                )
                updated.copy(
                    leafCharging = true,
                    leafPct = pct,
                    leafFetchedAtMs = nowMs
                )
            } else {
                updated.copy(
                    leafCharging = false,
                    leafPct = null,
                    leafFetchedAtMs = nowMs
                )
            }
        }

        gamesResult?.let { list ->
            updated = updated.copy(
                liveGamesCount = list.count(SportsStore::isLive),
                todayGamesCount = list.size,
                gamesDayIso = todayIso,
                gamesFetchedAtMs = nowMs
            )
        }

        libraryCountResult?.let { count ->
            val value = count.toInt().coerceAtLeast(0)
            updated = updated.copy(
                libraryNewCount = value,
                libraryFetchedAtMs = nowMs
            )
            // Keep Start's cached library count in sync too.
            ctx.getSharedPreferences("tvdash_tile_cache", MODE_PRIVATE).edit()
                .putInt("library_new_count", value)
                .putLong("library_new_count_at_ms", nowMs)
                .apply()
        }

        TvdashWidgetStore.save(ctx, updated)
    }
}
