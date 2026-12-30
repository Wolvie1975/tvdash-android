package io.github.wolvie1975.tvdash.phone.metro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wolvie1975.tvdash.bridge.PlexSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private object PosterCache {
    val fetchSlots = Semaphore(4)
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
    fallback: Color = Metro.TileLight,
    alignment: Alignment = Alignment.Center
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
            PosterCache.fetchSlots.withPermit {
                runCatching {
                    val bytes = session.posterBytes(path, maxHeightPx.toUInt())
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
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
            alignment = alignment,
            modifier = modifier
        )
    } else {
        Box(modifier.background(fallback))
    }
}

@Composable
internal fun BackdropImage(
    session: PlexSession?,
    path: String?,
    widthPx: Int = 1920,
    heightPx: Int = 1080,
    modifier: Modifier = Modifier,
    fallback: Color = Color(0xFF0B1020),
    alignment: Alignment = Alignment.Center
) {
    val cacheKey = if (path != null) "bg:$path@${widthPx}x$heightPx" else null
    var bitmap by remember(cacheKey) { mutableStateOf(cacheKey?.let(PosterCache::get)) }

    LaunchedEffect(session, path, widthPx, heightPx) {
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
            PosterCache.fetchSlots.withPermit {
                runCatching {
                    val bytes = session.backdropBytes(path, widthPx.toUInt(), heightPx.toUInt())
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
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
            alignment = alignment,
            modifier = modifier
        )
    } else {
        Box(modifier.background(fallback))
    }
}

@Composable
internal fun AvatarImage(
    session: PlexSession?,
    path: String?,
    name: String,
    sizeDp: Int = 88,
    modifier: Modifier = Modifier
) {
    val cacheKey = if (path != null) "av:$path@$sizeDp" else null
    var bitmap by remember(cacheKey) { mutableStateOf(cacheKey?.let(PosterCache::get)) }

    LaunchedEffect(session, path, sizeDp) {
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
            PosterCache.fetchSlots.withPermit {
                runCatching {
                    val bytes = session.personThumbBytes(path, (sizeDp * 2).toUInt())
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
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
            contentDescription = name,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = modifier.size(sizeDp.dp).clip(CircleShape)
        )
    } else {
        val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
        Box(
            modifier.size(sizeDp.dp).clip(CircleShape).background(Color(0xFF33394A)),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                initials,
                style = TextStyle(color = Color(0xFFF1F3F7), fontSize = (sizeDp / 3).sp, fontWeight = FontWeight.SemiBold)
            )
        }
    }
}
