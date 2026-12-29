package com.snaix.gitmark

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import kotlin.math.roundToInt

/** A bounded, in-memory cache. Documents and their images never go into preferences. */
class Pictures {
    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 9).coerceAtMost(48L * 1024 * 1024).toInt(),
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    fun cached(url: HttpUrl): Bitmap? = cache[url.toString()]

    suspend fun load(api: GitHub, url: HttpUrl): Bitmap {
        cached(url)?.let { return it }
        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty())
        val bytes = api.image(url)
        return withContext(Dispatchers.Default) {
            val header = bytes.decodeToString(endIndex = minOf(bytes.size, 1024))
            val bitmap = if (header.contains("<svg", true)) {
                require(bytes.size <= 2 * 1024 * 1024)
                svg(bytes.decodeToString(), 1024)
            } else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                require(options.outWidth > 0 && options.outHeight > 0)
                options.inJustDecodeBounds = false
                options.inSampleSize = 1
                val pixels = options.outWidth.toLong() * options.outHeight
                while (pixels / options.inSampleSize / options.inSampleSize > 3_600_000L ||
                    maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 4096) {
                    options.inSampleSize *= 2
                }
                requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
            }
            cache.put(url.toString(), bitmap)
            bitmap
        }
    }

    fun guide(context: Context): Bitmap {
        cache["guide"]?.let { return it }
        val xml = context.resources.openRawResource(R.raw.guide_cover).bufferedReader().use { it.readText() }
        return svg(xml, 448).also { cache.put("guide", it) }
    }

    private fun svg(xml: String, width: Int): Bitmap {
        require(!xml.contains("<!ENTITY", ignoreCase = true))
        val vector = SVG.getFromString(xml)
        val ratio = vector.documentAspectRatio.takeIf { it.isFinite() && it > 0 } ?: 1f
        val height = (width / ratio).roundToInt().coerceIn(1, 2048)
        val bitmap = createBitmap(width, height)
        vector.renderToCanvas(Canvas(bitmap))
        return bitmap
    }
}
