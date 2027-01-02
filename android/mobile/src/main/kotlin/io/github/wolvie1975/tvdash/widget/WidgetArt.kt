package io.github.wolvie1975.tvdash.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.wolvie1975.tvdash.bridge.PlexSession
import java.io.File

/** The up next title's pictures, saved on the phone so the widgets can draw them with tvdash closed. */
internal object WidgetArt {
    private const val WIDE = "widget_bg.jpg"
    private const val POSTER = "widget_poster.jpg"

    /** Reads the pictures from Plex. A title with no wide picture uses its poster, big enough to fill the width. */
    fun save(context: Context, session: PlexSession, backdrop: String?, poster: String?) {
        val posterPath = poster?.takeIf { it.isNotBlank() }
        val backdropPath = backdrop?.takeIf { it.isNotBlank() }
        write(context, WIDE) {
            when {
                backdropPath != null -> session.backdropBytes(backdropPath, 1080u, 608u)
                posterPath != null -> session.posterBytes(posterPath, 1620u)
                else -> null
            }
        }
        write(context, POSTER) { posterPath?.let { session.posterBytes(it, 480u) } }
    }

    private fun write(context: Context, name: String, read: () -> ByteArray?) {
        val bytes = runCatching(read).getOrNull()?.takeIf { it.isNotEmpty() } ?: return
        // Whole or not at all: a widget may be reading at the same time.
        val part = File(context.filesDir, "$name.part")
        part.writeBytes(bytes)
        part.renameTo(File(context.filesDir, name))
    }

    /** Cut to [ratio] (height over width). From a poster, the cut starts a little down, where faces are. */
    fun wide(context: Context, ratio: Float): Bitmap? {
        val picture = load(context, WIDE) ?: return null
        val height = (picture.width * ratio).toInt().coerceIn(1, picture.height)
        if (height == picture.height) return picture
        val top = if (picture.height > picture.width) ((picture.height - height) * 0.18f).toInt() else 0
        return Bitmap.createBitmap(picture, 0, top, picture.width, height)
    }

    fun poster(context: Context): Bitmap? = load(context, POSTER)

    private fun load(context: Context, name: String): Bitmap? =
        File(context.filesDir, name).takeIf { it.isFile }
            ?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
}
