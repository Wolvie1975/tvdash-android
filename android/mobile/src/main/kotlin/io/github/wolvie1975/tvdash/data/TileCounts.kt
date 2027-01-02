package io.github.wolvie1975.tvdash.data

import io.github.wolvie1975.tvdash.bridge.NewReleases
import io.github.wolvie1975.tvdash.bridge.PlexSession
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal data class TileDisplay(
    val count: String?,
    val subtitle: String,
    val contentDescription: String,
    /** Games are on right now, so Start moves the tile up. */
    val live: Boolean = false
)

internal object TileCounts {
    const val LIVE_START_MAX_AGE_MS = 5L * 60L * 1000L
    const val LIBRARY_REFRESH_INTERVAL_MS = 15L * 60L * 1000L
    const val SPORTS_LIVE_REFRESH_MS = 60L * 1000L
    const val SPORTS_IDLE_REFRESH_MS = 10L * 60L * 1000L
    private const val NEW_RELEASE_DAYS = 7L

    /** Where the count of new releases is kept. The old count, by date added, was under another name. */
    const val LIBRARY_COUNT_KEY = "library_released_count"
    const val LIBRARY_COUNT_AT_KEY = "library_released_count_at_ms"

    private val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE

    fun formatCount(count: Int): String? = when {
        count <= 0 -> null
        count > 99 -> "99+"
        else -> count.toString()
    }

    fun todayIso(date: LocalDate = LocalDate.now()): String = date.format(isoFmt)

    /** What's new in the library by release date, not by when the file was added (spec 11.1). */
    fun newReleases(session: PlexSession, today: LocalDate = LocalDate.now()): NewReleases =
        session.newReleases(since = todayIso(today.minusDays(NEW_RELEASE_DAYS)), until = todayIso(today))

    /**
     * Resolves Start screen's Sports tile count and subtitle (spec 11.1 & 11.2).
     * After a failed refresh, live counts expire after 5 minutes; today's game count expires at midnight.
     */
    fun sportsOnStart(
        hasAccount: Boolean,
        liveCount: Int,
        todayCount: Int,
        fetchedAtMs: Long,
        fetchedDayIso: String,
        failed: Boolean,
        nowMs: Long,
        currentDayIso: String
    ): TileDisplay {
        if (!hasAccount || fetchedAtMs <= 0L || fetchedDayIso != currentDayIso) {
            return TileDisplay(null, "scores · watch", "Sports, scores and watch")
        }
        val ageMs = (nowMs - fetchedAtMs).coerceAtLeast(0L)
        val effectiveLive = if (failed && ageMs > LIVE_START_MAX_AGE_MS) 0 else liveCount
        return when {
            effectiveLive > 0 -> {
                val c = formatCount(effectiveLive)
                TileDisplay(c, "live now", "Sports, $c live now", live = true)
            }
            todayCount > 0 -> {
                val c = formatCount(todayCount)
                val sub = if (todayCount == 1) "game today" else "games today"
                TileDisplay(c, sub, "Sports, $c $sub")
            }
            else -> TileDisplay(null, "scores · watch", "Sports, scores and watch")
        }
    }

    /** Resolves Start screen's Library tile count and subtitle (spec 11.1). */
    fun libraryOnStart(
        newCount: Int,
        serverName: String?
    ): TileDisplay {
        val c = formatCount(newCount)
        return if (c != null) {
            TileDisplay(c, "new this week", "Library, $c new this week")
        } else {
            val fallback = serverName?.takeIf { it.isNotBlank() } ?: "movies · tv · collections"
            TileDisplay(null, fallback, "Library, $fallback")
        }
    }
}
