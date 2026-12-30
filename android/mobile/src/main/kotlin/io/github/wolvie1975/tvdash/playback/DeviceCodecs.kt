package io.github.wolvie1975.tvdash.playback

import android.media.MediaCodecList
import android.media.MediaFormat
import io.github.wolvie1975.tvdash.bridge.StreamCapabilities
import java.util.UUID

/** Reports video, audio, and text subtitle codecs supported by this device's decoders. */
internal object DeviceCodecs {
    private val videoMimeToPlex = mapOf(
        MediaFormat.MIMETYPE_VIDEO_AVC to "h264",
        MediaFormat.MIMETYPE_VIDEO_HEVC to "hevc",
        MediaFormat.MIMETYPE_VIDEO_VP9 to "vp9",
        MediaFormat.MIMETYPE_VIDEO_AV1 to "av1",
        MediaFormat.MIMETYPE_VIDEO_MPEG4 to "mpeg4",
        MediaFormat.MIMETYPE_VIDEO_MPEG2 to "mpeg2video"
    )

    private val audioMimeToPlex = mapOf(
        MediaFormat.MIMETYPE_AUDIO_AAC to "aac",
        MediaFormat.MIMETYPE_AUDIO_AC3 to "ac3",
        MediaFormat.MIMETYPE_AUDIO_EAC3 to "eac3",
        MediaFormat.MIMETYPE_AUDIO_EAC3_JOC to "eac3",
        MediaFormat.MIMETYPE_AUDIO_FLAC to "flac",
        MediaFormat.MIMETYPE_AUDIO_MPEG to "mp3",
        MediaFormat.MIMETYPE_AUDIO_OPUS to "opus",
        MediaFormat.MIMETYPE_AUDIO_VORBIS to "vorbis"
    )

    // Text subtitles ExoPlayer handles directly; picture formats (pgs/vobsub) are excluded
    // so Rust asks Plex to burn them in.
    private val textSubtitles = listOf("srt", "ass", "ssa", "webvtt", "vtt", "mov_text")

    fun capabilities(maxBitrateKbps: UInt? = null, forceTranscode: Boolean = false): StreamCapabilities {
        val video = mutableSetOf<String>()
        val audio = mutableSetOf<String>()
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in list.codecInfos) {
            if (info.isEncoder) continue
            for (type in info.supportedTypes) {
                val mime = type.lowercase()
                videoMimeToPlex[mime]?.let(video::add)
                audioMimeToPlex[mime]?.let(audio::add)
            }
        }
        return StreamCapabilities(
            videoCodecs = video.sorted(),
            audioCodecs = audio.sorted(),
            subtitleCodecs = textSubtitles,
            maxBitrateKbps = maxBitrateKbps,
            sessionId = UUID.randomUUID().toString(),
            forceTranscode = forceTranscode
        )
    }
}
