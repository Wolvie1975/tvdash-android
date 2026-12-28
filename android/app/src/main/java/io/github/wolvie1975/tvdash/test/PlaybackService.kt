package io.github.wolvie1975.tvdash.test

import android.net.Uri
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

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build()
        EventLog.playerCreated()
        session = MediaSession.Builder(this, player).build()
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                EventLog.record("video ${videoSize.width}x${videoSize.height}")
            }
            override fun onPlayerError(error: PlaybackException) {
                EventLog.record("playback error ${error.errorCodeName}: ${error.message}")
            }
        })
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://$packageName/${R.raw.test_video}")))
        player.prepare()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session.player.release()
        session.release()
        super.onDestroy()
    }
}
