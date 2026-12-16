package dev.echo.data.local

import android.content.Context
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.*
import coil.request.Options
import coil.size.Dimension
import kotlinx.coroutines.*

data class Artwork(val uri: String, val fallback: String?, val stamp: String)

val Track.art
    get() = Artwork(uri, cover, stamp)
private val decodePool = Dispatchers.IO.limitedParallelism(3)

suspend fun Artwork.bitmap(context: Context, size: Int): Bitmap? =
    withContext(decodePool) {
        val bytes =
            runCatching {
                    val m = MediaMetadataRetriever()
                    try {
                        m.setDataSource(context, Uri.parse(uri))
                        m.embeddedPicture
                    } finally {
                        m.release()
                    }
                }
                .getOrNull()
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        fun decode(): Bitmap? =
            if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            else
                fallback?.let {
                    context.contentResolver.openInputStream(Uri.parse(it))?.use { s ->
                        BitmapFactory.decodeStream(s, null, options)
                    }
                }
        runCatching {
                decode()
                while (
                    maxOf(options.outWidth, options.outHeight) / options.inSampleSize > size * 2
                ) options.inSampleSize *= 2
                options.inJustDecodeBounds = false
                decode()
            }
            .getOrNull()
    }

class ArtworkFetcher : Fetcher.Factory<Artwork> {
    override fun create(data: Artwork, options: Options, imageLoader: ImageLoader) =
        object : Fetcher {
            override suspend fun fetch(): FetchResult? {
                val size = (options.size.width as? Dimension.Pixels)?.px?.coerceIn(64, 1440) ?: 768
                val bitmap = data.bitmap(options.context, size) ?: return null
                return DrawableResult(
                    BitmapDrawable(options.context.resources, bitmap),
                    true,
                    DataSource.DISK,
                )
            }
        }
}
