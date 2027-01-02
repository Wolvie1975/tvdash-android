package io.github.wolvie1975.tvdash.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.wolvie1975.tvdash.bridge.ContinueItem
import io.github.wolvie1975.tvdash.bridge.PlexSession
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One poster in the widget's keep watching row. */
internal data class WidgetTitle(
    val id: String,
    val kind: String,
    val title: String,
    val posterPath: String?,
    val progressPct: Int
) {
    companion object {
        fun from(item: ContinueItem, resumeMs: Long): WidgetTitle {
            val length = item.durationMs?.toLong()?.takeIf { it > 0L }
            return WidgetTitle(
                id = item.id,
                kind = item.kind,
                title = item.title,
                posterPath = item.poster?.takeIf { it.isNotBlank() },
                progressPct = if (length == null) 0 else (resumeMs * 100L / length).toInt().coerceIn(0, 100)
            )
        }

        fun toJson(titles: List<WidgetTitle>): String = JSONArray(
            titles.map {
                JSONObject()
                    .put("id", it.id)
                    .put("kind", it.kind)
                    .put("title", it.title)
                    .putOpt("poster", it.posterPath)
                    .put("progress", it.progressPct)
            }
        ).toString()

        fun fromJson(json: String?): List<WidgetTitle> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val rows = JSONArray(json)
                List(rows.length()) { i ->
                    val row = rows.getJSONObject(i)
                    WidgetTitle(
                        id = row.getString("id"),
                        kind = row.getString("kind"),
                        title = row.getString("title"),
                        posterPath = if (row.has("poster")) row.getString("poster") else null,
                        progressPct = row.getInt("progress")
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}

/** Posters saved on the phone, so the widget can draw them with tvdash closed. */
internal object WidgetPosters {
    const val COUNT = 3
    private const val HEIGHT_PX = 480u

    private fun dir(context: Context) = File(context.filesDir, "widget_posters")

    // Named after the Plex path, which changes with the art, so a tile never gets another title's poster.
    private fun file(context: Context, path: String) =
        File(dir(context), "${Integer.toHexString(path.hashCode())}.jpg")

    fun load(context: Context, title: WidgetTitle): Bitmap? {
        val file = title.posterPath?.let { file(context, it) }?.takeIf { it.isFile } ?: return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    /** Downloads the posters that aren't saved yet and drops the rest. Blocking. Returns true if one is new. */
    fun sync(context: Context, session: PlexSession, titles: List<WidgetTitle>): Boolean {
        val wanted = titles.mapNotNull { it.posterPath }.associateBy { file(context, it) }
        dir(context).mkdirs()
        var added = false
        wanted.forEach { (file, path) ->
            if (file.isFile) return@forEach
            runCatching {
                val bytes = session.posterBytes(path, HEIGHT_PX)
                if (bytes.isNotEmpty()) {
                    // Whole or not at all: the widget may be reading at the same time.
                    val part = File(file.path + ".part")
                    part.writeBytes(bytes)
                    added = part.renameTo(file) || added
                }
            }
        }
        dir(context).listFiles()?.forEach { if (it !in wanted) it.delete() }
        return added
    }
}
