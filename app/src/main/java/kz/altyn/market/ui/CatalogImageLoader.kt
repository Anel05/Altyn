package kz.altyn.market.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.DrawableRes
import kz.altyn.market.R
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** Decodes the bundled catalog art off the UI thread and reuses small in-memory thumbnails. */
object CatalogImageLoader {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val decoder = Executors.newSingleThreadExecutor()
    private val bitmaps = object : LruCache<Int, Bitmap>(12 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount / 1024
    }

    fun into(imageView: ImageView, @DrawableRes resourceId: Int, onLoaded: (() -> Unit)? = null) {
        imageView.setTag(R.id.image_resource_tag, resourceId)
        imageView.setImageDrawable(null)
        bitmaps.get(resourceId)?.let { bitmap ->
            imageView.setImageBitmap(bitmap)
            onLoaded?.invoke()
            return
        }

        val target = WeakReference(imageView)
        val resources = imageView.resources
        decoder.execute {
            val bitmap = bitmaps.get(resourceId) ?: BitmapFactory.decodeResource(
                resources,
                resourceId,
                BitmapFactory.Options().apply {
                    inSampleSize = 2
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
            )?.also { bitmaps.put(resourceId, it) }

            if (bitmap != null) mainHandler.post {
                target.get()?.takeIf { it.getTag(R.id.image_resource_tag) == resourceId }?.let { view ->
                    view.setImageBitmap(bitmap)
                    onLoaded?.invoke()
                }
            }
        }
    }
}
