package io.github.wolvie1975.tvdash.data

import io.github.wolvie1975.tvdash.bridge.ScoreboardGameInfo
import io.github.wolvie1975.tvdash.bridge.fetchScoreboardGames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal data class TodaySportsState(
    val games: List<ScoreboardGameInfo> = emptyList(),
    val fetchedAtMs: Long = 0L,
    val fetchedDayIso: String = "",
    val lastFetchFailed: Boolean = false
) {
    val liveCount: Int
        get() = games.count(SportsStore::isLive)

    val todayCount: Int
        get() = games.size
}

/** Live scoreboard store backed by tvdash-events (SQL Server on 192.168.1.100:1433 / WebScraper). */
internal object SportsStore {
    private val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE

    private val _games = MutableStateFlow<List<ScoreboardGameInfo>>(emptyList())
    val games = _games.asStateFlow()

    /** Today's games only, kept separate so browsing another day never affects Start or widget counts. */
    private val _today = MutableStateFlow(TodaySportsState())
    val today = _today.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun isLive(game: ScoreboardGameInfo): Boolean = game.status == "live" || game.groupIsLive

    val liveCount: Int
        get() = _games.value.count(::isLive)

    /** [todayOnly] leaves the list a Sports page is showing alone, in case it's on another day. */
    suspend fun refresh(dayOffset: Int = 0, todayOnly: Boolean = false) {
        val password = AppSettings.state.value.sportsDbUrl.trim()
        if (password.isEmpty()) {
            _games.value = emptyList()
            _today.value = TodaySportsState()
            _error.value = null
            return
        }
        val dayIso = LocalDate.now().plusDays(dayOffset.toLong()).format(isoFmt)
        _busy.value = true
        _error.value = null
        val res = withContext(Dispatchers.IO) {
            runCatching { fetchScoreboardGames(password, dayIso) }
        }
        res.onSuccess { list ->
            if (!todayOnly) _games.value = list
            if (dayOffset == 0) {
                _today.value = TodaySportsState(
                    games = list,
                    fetchedAtMs = System.currentTimeMillis(),
                    fetchedDayIso = dayIso,
                    lastFetchFailed = false
                )
            }
            _error.value = null
        }.onFailure { err ->
            if (dayOffset == 0) {
                _today.value = _today.value.copy(lastFetchFailed = true)
            }
            _error.value = "Could not load scores (${err.message ?: err.javaClass.simpleName})"
        }
        _busy.value = false
    }
}
