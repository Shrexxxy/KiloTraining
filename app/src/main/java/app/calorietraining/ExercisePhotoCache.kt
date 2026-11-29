package app.calorietraining

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Общий кэш уменьшенных фото упражнений для списков: ключ - ресурс и размер места на экране. */
internal object ExercisePhotoCache {
    private data class Key(val resource: Int, val width: Int, val height: Int)

    private val decodeCounter = AtomicInteger()
    private val cache = object : LruCache<Key, Bitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }

    /** Сколько раз ресурс реально декодировался. */
    val decodes: Int get() = decodeCounter.get()

    fun clear() = cache.evictAll()

    /** Фото из кэша или null, если его ещё не декодировали. */
    fun cached(resource: Int, width: Int, height: Int): Bitmap? = cache.get(Key(resource, width, height))

    /** Декодирует ресурс в размер не больше двух целей по стороне и кладёт в кэш; null, если ресурс не картинка. */
    fun load(context: Context, resource: Int, width: Int, height: Int): Bitmap? {
        val key = Key(resource, width, height)
        cache.get(key)?.let { return it }
        val resources = context.resources
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(resources, resource, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Фото показывается с ContentScale.Fit, поэтому нужный масштаб - по большей из пропорций.
        val scale = minOf(width.toFloat() / bounds.outWidth, height.toFloat() / bounds.outHeight)
        var sample = 1
        while (scale > 0f && sample * 2 <= 1f / scale) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeResource(resources, resource, options) ?: return null
        decodeCounter.incrementAndGet()
        cache.put(key, bitmap)
        return bitmap
    }
}

/** Фото упражнения для списков: декодируется в фоне, до загрузки занимает то же место заглушкой. */
@Composable
internal fun ExerciseListPhoto(resource: Int, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val (widthPx, heightPx) = with(density) { width.roundToPx() to height.roundToPx() }
    var bitmap by remember(resource, widthPx, heightPx) { mutableStateOf(ExercisePhotoCache.cached(resource, widthPx, heightPx)) }
    LaunchedEffect(resource, widthPx, heightPx) {
        if (bitmap == null) bitmap = withContext(Dispatchers.IO) { ExercisePhotoCache.load(context, resource, widthPx, heightPx) }
    }
    val loaded = bitmap
    if (loaded == null) {
        Box(modifier.size(width, height).background(MaterialTheme.colorScheme.surface).testTag("photoPlaceholder"))
    } else {
        Image(loaded.asImageBitmap(), null, modifier.size(width, height).testTag("exercisePhoto"),
            contentScale = ContentScale.Fit)
    }
}
