package io.github.wolvie1975.tvdash.phone

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LibrarySection
import io.github.wolvie1975.tvdash.bridge.LinkCode
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.checkLinkCode
import io.github.wolvie1975.tvdash.bridge.connectPlex
import io.github.wolvie1975.tvdash.bridge.createLinkCode
import io.github.wolvie1975.tvdash.data.PlexCredentials
import io.github.wolvie1975.tvdash.data.TileCounts
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import io.github.wolvie1975.tvdash.display.TvState
import io.github.wolvie1975.tvdash.playback.DeviceCodecs
import io.github.wolvie1975.tvdash.playback.PlaybackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
internal class PhoneModel(application: Application) : AndroidViewModel(application) {
    private val credentials = PlexCredentials(application)
    private val tilePrefs = application.getSharedPreferences("tvdash_tile_cache", 0)
    private var clientId: String? = null
    private var accountToken: String? = null
    private var session: PlexSession? = null
    private var operation: Job? = null
    private var operationId = 0L
    private var networkAllowed = false
    private val resumeOverrides = mutableMapOf<String, Long>()
    private var lastLibraryCountFetchMs = 0L

    var libraryNewCount by mutableStateOf(0)
        private set

    var busy by mutableStateOf(false)
        private set
    var hasSavedSignIn by mutableStateOf(false)
        private set
    var signInCode by mutableStateOf<LinkCode?>(null)
        private set
    var serverName by mutableStateOf<String?>(null)
        private set
    var titles by mutableStateOf<List<ContinueItem>>(emptyList())
        private set
    var sections by mutableStateOf<List<LibrarySection>>(emptyList())
        private set
    var plexSession by mutableStateOf<PlexSession?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        libraryNewCount = tilePrefs.getInt(TileCounts.LIBRARY_COUNT_KEY, 0)
        lastLibraryCountFetchMs = tilePrefs.getLong(TileCounts.LIBRARY_COUNT_AT_KEY, 0L)
        // Hydrate immediately from PlaybackService if a live session already exists.
        val existingSession = PlaybackService.plexSession.value
        val existingServer = PlaybackService.serverName.value
        if (existingSession != null && existingServer != null) {
            session = existingSession
            plexSession = existingSession
            serverName = existingServer
            titles = PlaybackService.titles.value
            sections = PlaybackService.sections.value
            hasSavedSignIn = true
        }
        PlaybackService.onRequestPlay = { item -> play(item) }
        PlaybackService.onRequestPlayAt = { item, pos -> playAt(item, pos) }
        PlaybackService.onFallbackToHls = { item, pos -> openTitle(item, pos, forceTranscode = true) }
        PlaybackService.onRequestRetry = { retry() }
    }

    fun setNetworkAccess(allowed: Boolean) {
        if (networkAllowed == allowed) return
        networkAllowed = allowed
        if (allowed) retry() else {
            operation?.cancel()
            returnToList()
        }
    }

    fun retry() = runOperation("Could not reach Plex. Check the network or sign in again.") {
        val token = accountToken ?: withContext(Dispatchers.IO) { credentials.readToken() }
        if (token == null) return@runOperation
        accountToken = token
        hasSavedSignIn = true
        loadTitles(token)
    }

    fun beginSignIn() = runOperation("Could not finish connecting to Plex.") {
        val id = getClientId()
        val code = withContext(Dispatchers.IO) { createLinkCode(id) }
        signInCode = code
        val deadline = SystemClock.elapsedRealtime() + code.expiresInSeconds.coerceAtMost(900UL).toLong() * 1000
        while (SystemClock.elapsedRealtime() < deadline) {
            delay(2_000)
            val token = withContext(Dispatchers.IO) { checkLinkCode(id, code.id) } ?: continue
            withContext(Dispatchers.IO) { credentials.saveToken(token) }
            accountToken = token
            hasSavedSignIn = true
            signInCode = null
            loadTitles(token)
            return@runOperation
        }
        error = "The Plex code expired. Request a new code."
    }

    fun cancelSignIn() {
        operation?.cancel()
        signInCode = null
    }

    fun signOut() = runOperation("Could not clear Plex credentials.", requireNetwork = false) {
        PlaybackService.stopPlayback()
        withContext(Dispatchers.IO) { credentials.clearToken() }
        accountToken = null
        hasSavedSignIn = false
        session = null
        plexSession = null
        PlaybackService.plexSession.value = null
        serverName = null
        titles = emptyList()
        sections = emptyList()
        PlaybackService.serverName.value = null
        PlaybackService.titles.value = emptyList()
        PlaybackService.sections.value = emptyList()
        PlaybackService.recentlyAdded.value = emptyList()
        PlaybackService.newestRelease.value = null
        resumeOverrides.clear()
    }

    fun refresh() = runOperation("Could not refresh Continue Watching.") {
        val connected = session ?: return@runOperation
        val rows = withContext(Dispatchers.IO) { connected.continueWatching() }
        titles = rows
        PlaybackService.titles.value = rows
    }

    fun play(item: ContinueItem) = openTitle(item, resumePosition(item))

    fun playAt(item: ContinueItem, positionMs: Long) = openTitle(item, positionMs.coerceAtLeast(0))

    fun retryPlayback() {
        val item = PlaybackService.activeItem.value ?: return
        openTitle(item, PlaybackService.currentPosition())
    }

    private fun openTitle(item: ContinueItem, position: Long, forceTranscode: Boolean = false) =
        runOperation("Could not open this title for playback.") {
            val connected = session ?: return@runOperation
            val id = getClientId()
            val maxBitrate = if (DisplayWatcher.state.value is TvState.Connected) 12_000u else 8_000u
            val caps = DeviceCodecs.capabilities(maxBitrateKbps = maxBitrate, forceTranscode = forceTranscode)
            val stream = withContext(Dispatchers.IO) { connected.planStream(item.id, caps) }
            PlaybackService.startStream(connected, item, stream, position, id)
        }

    fun returnToList() {
        val active = PlaybackService.activeItem.value
        if (active != null) {
            operation?.cancel()
            val position = PlaybackService.currentPosition()
            if (position > 0) resumeOverrides[active.id] = position
        }
        operationId++
        busy = false
        PlaybackService.plexBusy.value = false
        PlaybackService.stopPlayback()
        PlaybackService.clearError()
        error = null
        PlaybackService.plexError.value = null
    }

    fun resumePosition(item: ContinueItem): Long =
        resumeOverrides[item.id] ?: item.resumeMs.coerceAtMost(Long.MAX_VALUE.toULong()).toLong()

    private suspend fun getClientId(): String =
        clientId ?: withContext(Dispatchers.IO) { credentials.clientId() }.also { clientId = it }

    fun refreshLibraryCountIfStale(force: Boolean = false) {
        val connected = session ?: return
        if (!networkAllowed) return
        val now = System.currentTimeMillis()
        if (!force && lastLibraryCountFetchMs > 0L && now - lastLibraryCountFetchMs < TileCounts.LIBRARY_REFRESH_INTERVAL_MS) {
            return
        }
        viewModelScope.launch {
            val (releases, added) = withContext(Dispatchers.IO) {
                val releases = runCatching { TileCounts.newReleases(connected) }.getOrNull()
                releases to runCatching { connected.recentlyAdded(2u) }.getOrNull()
            }
            if (session !== connected) return@launch
            if (added != null) PlaybackService.recentlyAdded.value = added
            if (releases == null) return@launch
            PlaybackService.newestRelease.value = releases.newest
            val value = releases.count.toInt().coerceAtLeast(0)
            libraryNewCount = value
            lastLibraryCountFetchMs = now
            tilePrefs.edit()
                .putInt(TileCounts.LIBRARY_COUNT_KEY, value)
                .putLong(TileCounts.LIBRARY_COUNT_AT_KEY, now)
                .apply()
        }
    }

    private suspend fun loadTitles(token: String) {
        val id = getClientId()
        val now = System.currentTimeMillis()
        val (connected, name, rows, secs, added, releases) = withContext(Dispatchers.IO) {
            val connection = connectPlex(id, token)
            val cw = connection.continueWatching()
            val lib = runCatching { connection.sections() }.getOrDefault(emptyList())
            val recent = runCatching { connection.recentlyAdded(2u) }.getOrDefault(emptyList())
            val released = runCatching { TileCounts.newReleases(connection) }.getOrNull()
            Hexa(connection, connection.serverName(), cw, lib, recent, released)
        }
        session = connected
        plexSession = connected
        PlaybackService.plexSession.value = connected
        serverName = name
        titles = rows
        sections = secs
        PlaybackService.serverName.value = name
        PlaybackService.titles.value = rows
        PlaybackService.sections.value = secs
        PlaybackService.recentlyAdded.value = added
        if (releases != null) {
            PlaybackService.newestRelease.value = releases.newest
            val value = releases.count.toInt().coerceAtLeast(0)
            libraryNewCount = value
            lastLibraryCountFetchMs = now
            tilePrefs.edit()
                .putInt(TileCounts.LIBRARY_COUNT_KEY, value)
                .putLong(TileCounts.LIBRARY_COUNT_AT_KEY, now)
                .apply()
        }
    }

    private fun runOperation(failure: String, requireNetwork: Boolean = true, block: suspend () -> Unit) {
        if (requireNetwork && !networkAllowed) return
        operation?.cancel()
        val id = ++operationId
        error = null
        busy = true
        PlaybackService.plexError.value = null
        PlaybackService.plexBusy.value = true
        operation = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: Exception) {
                Log.w("tvdash-plex", "operation failed: ${ex.javaClass.simpleName}: ${ex.message}")
                if (id == operationId) {
                    error = failure
                    PlaybackService.plexError.value = failure
                }
            } finally {
                if (id == operationId) {
                    signInCode = null
                    busy = false
                    PlaybackService.plexBusy.value = false
                }
            }
        }
    }

    override fun onCleared() {
        PlaybackService.onRequestPlay = null
        PlaybackService.onRequestPlayAt = null
        PlaybackService.onFallbackToHls = null
        PlaybackService.onRequestRetry = null
        super.onCleared()
    }

    private data class Hexa<A, B, C, D, E, F>(
        val first: A, val second: B, val third: C, val fourth: D, val fifth: E, val sixth: F
    )
}
