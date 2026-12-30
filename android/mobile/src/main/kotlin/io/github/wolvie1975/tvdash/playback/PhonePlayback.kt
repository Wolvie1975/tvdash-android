package io.github.wolvie1975.tvdash.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import io.github.wolvie1975.tvdash.bridge.ProgressState
import io.github.wolvie1975.tvdash.bridge.StreamRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

@UnstableApi
internal class PhonePlayback(context: Context, onError: (String) -> Unit) {
    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(AudioAttributes.DEFAULT, true)
        setHandleAudioBecomingNoisy(true)
    }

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

    private val reports = Channel<Report>(Channel.UNLIMITED)
    private var active: Active? = null
    private var connectionCategory = "unknown"
    private var readyForReporting = false
    private var pendingPeriodicReport = false
    var progressReportFailed by mutableStateOf(false)
        private set

    init {
        // Serialize timeline writes. A stopped report must follow the last playing report.
        CoroutineScope(Dispatchers.Main.immediate).launch {
            for (report in reports) {
                progressReportFailed = !kotlinx.coroutines.withContext(Dispatchers.IO) {
                    runCatching {
                        report.active.session.reportProgress(
                            report.active.item.id, report.position, report.duration, report.state
                        )
                    }.isSuccess
                }
                if (report.periodic) pendingPeriodicReport = false
            }
        }
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    readyForReporting = true
                    report(ProgressState.PLAYING)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) report(ProgressState.PAUSED)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) updateProgress()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) report(ProgressState.STOPPED)
            }

            override fun onPlayerError(error: PlaybackException) {
                onError(playbackFailure(error))
            }
        })
    }

    fun start(
        session: PlexSession,
        item: ContinueItem,
        stream: StreamRequest,
        resumeMs: Long,
        clientId: String
    ) {
        stop()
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
        active = Active(session, item)
        player.setMediaSource(source, resumeMs)
        player.prepare()
        player.play()
    }

    fun updateProgress(periodic: Boolean = false) {
        if (periodic && pendingPeriodicReport) return
        report(if (player.isPlaying) ProgressState.PLAYING else ProgressState.PAUSED, periodic)
    }

    fun stop() {
        report(ProgressState.STOPPED)
        active = null
        readyForReporting = false
        player.stop()
        player.clearMediaItems()
    }

    fun release() {
        stop()
        reports.close()
        player.release()
    }

    private fun playbackFailure(error: PlaybackException): String {
        val response = generateSequence(error.cause) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (response == null) {
            Log.w("tvdash-playback", "Direct Play failed: code=${error.errorCodeName}, connection=$connectionCategory")
            return "This file could not play directly on the phone."
        }

        // Match a small set of known hints. The response can contain sensitive
        // file paths or credentials, so neither the body nor the URL is logged.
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

    private fun report(state: ProgressState, periodic: Boolean = false) {
        val playing = active ?: return
        if (!readyForReporting) return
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
}
