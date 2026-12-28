package io.github.wolvie1975.tvdash.test

import android.net.Uri
import android.view.SurfaceView
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime

object EventLog {
    val lines = MutableStateFlow<List<String>>(emptyList())
    var creations = 0
        private set

    fun playerCreated() {
        record("player created ${++creations}")
    }

    fun record(message: String) {
        Log.i("tvtest", message)
        val entry = "${LocalTime.now().withNano(0)} $message"
        lines.update { (it + entry).takeLast(200) }
    }
}

class PlaybackService : MediaSessionService() {
    private lateinit var session: MediaSession
    private var output: SurfaceView? = null
    private var savedPosition: Long? = null

    // Both activities run in this process. Keep surface changes synchronous with
    // display events instead of racing two controllers' asynchronous commands.
    companion object {
        private var active: PlaybackService? = null

        fun attach(view: SurfaceView, displayId: Int) {
            val service = active ?: return
            if (displayId != DisplayWatcher.outputId) return
            service.detachOutput()
            service.output = view
            val player = service.session.player
            player.setVideoSurfaceView(view)
            EventLog.record("attached display $displayId at ${player.currentPosition} ms, saved=${service.savedPosition}")
            service.savedPosition = null
        }

        fun detach(view: SurfaceView) {
            val service = active ?: return
            if (service.output === view) service.detachOutput()
        }
    }

    private fun detachOutput() {
        val previous = output ?: return
        output = null
        session.player.clearVideoSurfaceView(previous)
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build()
        EventLog.playerCreated()
        session = MediaSession.Builder(this, player).build()
        active = this
        DisplayWatcher.beforeSwitch = { from, to ->
            player.pause()
            savedPosition = player.currentPosition
            EventLog.record("move $from to $to paused at $savedPosition ms")
            detachOutput()
        }
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                EventLog.record("video ${videoSize.width}x${videoSize.height}")
            }
            override fun onRenderedFirstFrame() {
                EventLog.record("first frame on display ${output?.display?.displayId} at ${player.currentPosition} ms")
            }
            override fun onPlayerError(error: PlaybackException) {
                EventLog.record("playback error ${error.errorCodeName}: ${error.message} ${error.cause}")
            }
        })
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://$packageName/${R.raw.test_video}")))
        player.prepare()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        DisplayWatcher.beforeSwitch = null
        active = null
        detachOutput()
        session.player.release()
        session.release()
        super.onDestroy()
    }
}
