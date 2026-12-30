package io.github.wolvie1975.tvdash.playback

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.ProgressState
import io.github.wolvie1975.tvdash.bridge.StreamRequest
import io.github.wolvie1975.tvdash.display.DisplayWatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
class PlaybackService : MediaSessionService() {
    private data class Active(
        val session: PlexSession,
        val item: ContinueItem
    )

    private data class Report(
        val active: Active,
        val position: ULong,
        val duration: ULong?,
        val state: ProgressState,
        val periodic: Boolean
    )

    private lateinit var session: MediaSession
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val reports = Channel<Report>(Channel.UNLIMITED)
    private var periodicJob: Job? = null
    private var output: SurfaceView? = null
    private var active: Active? = null
    private var connectionCategory = "unknown"
    private var readyForReporting = false
    private var pendingPeriodicReport = false

    companion object {
        private const val UNPLUG_BADGE_TTL_MS = 12L * 60L * 60L * 1000L
        private var instance: PlaybackService? = null

        private val _activeItem = MutableStateFlow<ContinueItem?>(null)
        val activeItem = _activeItem.asStateFlow()

        private val _isPlaying = MutableStateFlow(false)
        val isPlaying = _isPlaying.asStateFlow()

        private val _positionMs = MutableStateFlow(0L)
        val positionMs = _positionMs.asStateFlow()

        private val _videoSize = MutableStateFlow(VideoSize.UNKNOWN)
        val videoSize = _videoSize.asStateFlow()

        private val _playbackError = MutableStateFlow<String?>(null)
        val playbackError = _playbackError.asStateFlow()

        private val _progressReportFailed = MutableStateFlow(false)
        val progressReportFailed = _progressReportFailed.asStateFlow()

        private val _unpluggedPausedItemId = MutableStateFlow<String?>(null)
        val unpluggedPausedItemId = _unpluggedPausedItemId.asStateFlow()
        private var unpluggedPausedAtRealtimeMs: Long = 0L

        /** Shared Plex catalog snapshot so TvActivity and UnderTvScreen show the same list. */
        val serverName = MutableStateFlow<String?>(null)
        val titles = MutableStateFlow<List<ContinueItem>>(emptyList())
        var onRequestPlay: ((ContinueItem) -> Unit)? = null

        fun isUnpluggedBadgeVisible(itemId: String): Boolean {
            if (_unpluggedPausedItemId.value != itemId) return false
            if (SystemClock.elapsedRealtime() - unpluggedPausedAtRealtimeMs > UNPLUG_BADGE_TTL_MS) {
                _unpluggedPausedItemId.value = null
                return false
            }
            return true
        }

        fun attach(view: SurfaceView, displayId: Int) {
            val service = instance ?: return
            if (displayId != DisplayWatcher.outputId) return
            service.detachOutput()
            service.output = view
            service.player.setVideoSurfaceView(view)
            Log.i("tvdash-playback", "attached display $displayId at ${service.player.currentPosition} ms")
        }

        fun detach(view: SurfaceView) {
            val service = instance ?: return
            if (service.output === view) service.detachOutput()
        }

        fun startStream(
            plexSession: PlexSession,
            item: ContinueItem,
            stream: StreamRequest,
            resumeMs: Long,
            clientId: String
        ) {
            instance?.startInternal(plexSession, item, stream, resumeMs, clientId)
        }

        fun stopPlayback() {
            instance?.stopInternal()
        }

        fun pauseAndSave() {
            instance?.pauseAndSaveInternal(markUnplugged = false)
        }

        fun togglePlayPause() {
            val p = instance?.player ?: return
            if (p.playWhenReady) p.pause() else p.play()
        }

        fun seekBy(deltaMs: Long) {
            val p = instance?.player ?: return
            p.seekTo((p.currentPosition + deltaMs).coerceAtLeast(0))
        }

        fun currentPosition(): Long = instance?.player?.currentPosition?.coerceAtLeast(0) ?: 0L

        fun clearError() {
            _playbackError.value = null
        }
    }

    override fun onCreate() {
        super.onCreate()
        DisplayWatcher.start(this)
        player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
        }
        session = MediaSession.Builder(this, player).build()
        instance = this

        DisplayWatcher.beforeSwitch = { from, to ->
            if (from != Display.DEFAULT_DISPLAY && to == Display.DEFAULT_DISPLAY) {
                // TV disconnected: pause and save immediately.
                pauseAndSaveInternal(markUnplugged = active != null)
            }
            // When plugging in (DEFAULT -> TV), keep playing seamlessly; only detach old surface.
            detachOutput()
        }

        scope.launch {
            for (report in reports) {
                _progressReportFailed.value = !withContext(Dispatchers.IO) {
                    runCatching {
                        report.active.session.reportProgress(
                            report.active.item.id, report.position, report.duration, report.state
                        )
                    }.isSuccess
                }
                if (report.periodic) pendingPeriodicReport = false
            }
        }

        periodicJob = scope.launch {
            while (true) {
                if (_activeItem.value != null) {
                    _positionMs.value = player.currentPosition.coerceAtLeast(0)
                }
                delay(500)
            }
        }

        scope.launch {
            while (true) {
                delay(10_000)
                if (player.isPlaying) report(ProgressState.PLAYING, periodic = true)
            }
        }

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                _isPlaying.value = playing
                if (playing) {
                    readyForReporting = true
                    _unpluggedPausedItemId.value = null
                    report(ProgressState.PLAYING)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) report(ProgressState.PAUSED)
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                _videoSize.value = size
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    _positionMs.value = newPosition.positionMs.coerceAtLeast(0)
                    report(if (player.isPlaying) ProgressState.PLAYING else ProgressState.PAUSED)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) report(ProgressState.STOPPED)
            }

            override fun onPlayerError(error: PlaybackException) {
                _playbackError.value = playbackFailure(error)
            }
        })
    }

    private fun startInternal(
        plexSession: PlexSession,
        item: ContinueItem,
        stream: StreamRequest,
        resumeMs: Long,
        clientId: String
    ) {
        stopInternal()
        _playbackError.value = null
        _unpluggedPausedItemId.value = null
        val uri = Uri.parse(stream.url)
        val host = uri.host.orEmpty()
        connectionCategory = when {
            host.endsWith(".plex.direct", ignoreCase = true) -> "plex-direct"
            host.endsWith(".plex.tv", ignoreCase = true) || host.endsWith(".plexrelay.net", ignoreCase = true) ->
                "plex-hosted"
            else -> "other"
        }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("tvdash/0.1.0")
            .setAllowCrossProtocolRedirects(false)
            .setDefaultRequestProperties(mapOf(
                "X-Plex-Token" to stream.token,
                "X-Plex-Client-Identifier" to clientId,
                "X-Plex-Product" to "tvdash",
                "X-Plex-Version" to "0.1.0",
                "X-Plex-Platform" to "Android",
                "X-Plex-Device-Name" to "tvdash Android"
            ))
        val source = ProgressiveMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(uri))
        active = Active(plexSession, item)
        _activeItem.value = item
        _positionMs.value = resumeMs.coerceAtLeast(0)
        player.setMediaSource(source, resumeMs)
        player.prepare()
        player.play()
    }

    private fun pauseAndSaveInternal(markUnplugged: Boolean) {
        if (active == null) return
        val pos = player.currentPosition.coerceAtLeast(0)
        player.pause()
        _positionMs.value = pos
        report(ProgressState.PAUSED)
        if (markUnplugged) {
            _unpluggedPausedItemId.value = active?.item?.id
            unpluggedPausedAtRealtimeMs = SystemClock.elapsedRealtime()
        }
    }

    private fun stopInternal() {
        report(ProgressState.STOPPED)
        active = null
        _activeItem.value = null
        _isPlaying.value = false
        _positionMs.value = 0L
        readyForReporting = false
        player.stop()
        player.clearMediaItems()
    }

    private fun detachOutput() {
        val previous = output ?: return
        output = null
        player.clearVideoSurfaceView(previous)
    }

    private fun report(state: ProgressState, periodic: Boolean = false) {
        val playing = active ?: return
        if (!readyForReporting) return
        if (periodic && pendingPeriodicReport) return
        val actualDuration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.toULong()
        val enqueued = reports.trySend(Report(
            playing,
            player.currentPosition.coerceAtLeast(0).toULong(),
            actualDuration ?: playing.item.durationMs,
            state,
            periodic
        )).isSuccess
        if (enqueued && periodic) pendingPeriodicReport = true
    }

    private fun playbackFailure(error: PlaybackException): String {
        val response = generateSequence(error.cause) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (response == null) {
            Log.w("tvdash-playback", "Direct Play failed: code=${error.errorCodeName}, connection=$connectionCategory")
            return "This file could not play directly on the phone."
        }
        val body = response.responseBody.take(4_096).toByteArray().decodeToString()
        val reason = when {
            body.contains("bandwidth", ignoreCase = true) -> "bandwidth"
            body.contains("no such file", ignoreCase = true) ||
                body.contains("file does not exist", ignoreCase = true) -> "missing-file"
            else -> "unspecified"
        }
        Log.w("tvdash-playback", "Plex Direct Play HTTP ${response.responseCode}, reason=$reason, connection=$connectionCategory")
        return when (reason) {
            "bandwidth" -> "Plex rejected Direct Play because of a bandwidth limit."
            "missing-file" -> "Plex could not find the media file for this title."
            else -> "Plex could not serve this title for Direct Play (HTTP ${response.responseCode})."
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    override fun onDestroy() {
        DisplayWatcher.beforeSwitch = null
        if (instance === this) instance = null
        periodicJob?.cancel()
        detachOutput()
        stopInternal()
        reports.close()
        scope.cancel()
        player.release()
        session.release()
        super.onDestroy()
    }
}
