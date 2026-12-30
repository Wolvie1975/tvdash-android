package io.github.wolvie1975.tvdash.phone

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.LinkCode
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.checkLinkCode
import io.github.wolvie1975.tvdash.bridge.connectPlex
import io.github.wolvie1975.tvdash.bridge.createLinkCode
import io.github.wolvie1975.tvdash.data.PlexCredentials
import io.github.wolvie1975.tvdash.playback.PhonePlayback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@UnstableApi
internal class PhoneModel(application: Application) : AndroidViewModel(application) {
    private val credentials = PlexCredentials(application)
    private var clientId: String? = null
    private var accountToken: String? = null
    private var session: PlexSession? = null
    private var operation: Job? = null
    private var networkAllowed = false
    private val resumeOverrides = mutableMapOf<String, Long>()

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
    var playing by mutableStateOf<ContinueItem?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    val playback = PhonePlayback(application) { message -> error = message }

    init {
        viewModelScope.launch {
            while (true) {
                delay(10_000)
                if (playback.player.isPlaying) playback.updateProgress(periodic = true)
            }
        }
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
        playback.stop()
        playing = null
        withContext(Dispatchers.IO) { credentials.clearToken() }
        accountToken = null
        hasSavedSignIn = false
        session = null
        serverName = null
        titles = emptyList()
        resumeOverrides.clear()
    }

    fun refresh() = runOperation("Could not refresh Continue Watching.") {
        val connected = session ?: return@runOperation
        titles = withContext(Dispatchers.IO) { connected.continueWatching() }
    }

    fun play(item: ContinueItem) = openTitle(item, resumePosition(item))

    fun retryPlayback() {
        val item = playing ?: return
        openTitle(item, playback.player.currentPosition.coerceAtLeast(0))
    }

    private fun openTitle(item: ContinueItem, position: Long) =
        runOperation("Could not open this title for Direct Play.") {
            val connected = session ?: return@runOperation
            val id = getClientId()
            val stream = withContext(Dispatchers.IO) { connected.openStream(item.id) }
            playback.start(connected, item, stream, position, id)
            playing = item
        }

    fun returnToList() {
        if (playing != null) operation?.cancel()
        playing?.let {
            val position = playback.player.currentPosition
            if (position > 0) resumeOverrides[it.id] = position
        }
        playback.stop()
        playing = null
        error = null
    }

    fun resumePosition(item: ContinueItem): Long =
        resumeOverrides[item.id] ?: item.resumeMs.coerceAtMost(Long.MAX_VALUE.toULong()).toLong()

    private suspend fun getClientId(): String =
        clientId ?: withContext(Dispatchers.IO) { credentials.clientId() }.also { clientId = it }

    private suspend fun loadTitles(token: String) {
        val id = getClientId()
        val (connected, name, rows) = withContext(Dispatchers.IO) {
            val connection = connectPlex(id, token)
            Triple(connection, connection.serverName(), connection.continueWatching())
        }
        session = connected
        serverName = name
        titles = rows
    }

    private fun runOperation(failure: String, requireNetwork: Boolean = true, block: suspend () -> Unit) {
        if (requireNetwork && !networkAllowed) return
        val previous = operation
        previous?.cancel()
        error = null
        operation = viewModelScope.launch {
            previous?.join()
            if (requireNetwork && !networkAllowed) return@launch
            busy = true
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failure
            } finally {
                signInCode = null
                busy = false
            }
        }
    }

    override fun onCleared() {
        playback.release()
        super.onCleared()
    }
}
