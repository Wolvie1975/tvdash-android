package io.github.wolvie1975.tvdash.phone.metro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.wolvie1975.tvdash.bridge.PlexSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object PosterCache {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

@Composable
internal fun PosterImage(
    session: PlexSession?,
    path: String?,
    maxHeightPx: Int = 360,
    modifier: Modifier = Modifier,
    fallback: Color = Metro.TileLight
) {
    val cacheKey = if (path != null) "$path@$maxHeightPx" else null
    var bitmap by remember(cacheKey) { mutableStateOf(cacheKey?.let(PosterCache::get)) }

    LaunchedEffect(session, path, maxHeightPx) {
        if (session == null || path == null || cacheKey == null) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = PosterCache.get(cacheKey)
        if (cached != null) {
            bitmap = cached
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = session.posterBytes(path, maxHeightPx.toUInt())
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        if (loaded != null) {
            PosterCache.put(cacheKey, loaded)
            bitmap = loaded
        }
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(modifier.background(fallback))
    }
}
