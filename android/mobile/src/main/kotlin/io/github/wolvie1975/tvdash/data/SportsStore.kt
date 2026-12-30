package io.github.wolvie1975.tvdash.data

import io.github.wolvie1975.tvdash.bridge.ScoreboardGameInfo
import io.github.wolvie1975.tvdash.bridge.fetchScoreboardGames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Live scoreboard store backed by tvdash-events (SQL Server on 192.168.1.100:1433 / WebScraper). */
internal object SportsStore {
    private val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE

    private val _games = MutableStateFlow<List<ScoreboardGameInfo>>(emptyList())
    val games = _games.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    val liveCount: Int
        get() = _games.value.count { it.status == "live" || it.groupIsLive }

    suspend fun refresh(dayOffset: Int = 0) {
        val password = AppSettings.state.value.sportsDbUrl.trim()
        if (password.isEmpty()) {
            _games.value = emptyList()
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
            _games.value = list
            _error.value = null
        }.onFailure { err ->
            _error.value = "Could not load scores (${err.message ?: err.javaClass.simpleName})"
        }
        _busy.value = false
    }
}
