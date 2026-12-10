package kz.altyn.market.ui

import android.graphics.Bitmap
import kz.altyn.market.R
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object ProductImageLoader {

    private val executor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val cache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount / 1024
        }
    }

    fun load(
        imageView: ImageView,
        imageUrl: String?,
        resizeParentToPhoto: Boolean = false,
        maxParentHeightDp: Int = 420,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        imageView.setImageDrawable(null)
        imageView.tag = imageUrl

        if (imageUrl.isNullOrBlank()) {
            onComplete?.invoke(false)
            return
        }

        cache.get(imageUrl)?.let {
            imageView.setImageBitmap(it)
            if (resizeParentToPhoto) resizeParent(imageView, it.width, it.height, maxParentHeightDp)
            onComplete?.invoke(true)
            return
        }

        val target = WeakReference(imageView)

        executor.execute {
            var connection: HttpURLConnection? = null

            val bitmap = try {
                connection = URL(imageUrl).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.requestMethod = "GET"

                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    connection.inputStream.use {
                        BitmapFactory.decodeStream(it)
                    }
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            } finally {
                connection?.disconnect()
            }

            if (bitmap != null) {
                cache.put(imageUrl, bitmap)
            }

            mainHandler.post {
                target.get()?.let { view ->
                    if (view.tag == imageUrl) {
                        if (bitmap != null) {
                            view.setImageBitmap(bitmap)
                            // Фото из сети появляется мягко, а не «щелчком» (из кэша — сразу).
                            // Запоминаем «задуманную» прозрачность (обложки бывают полупрозрачными) один раз.
                            val target = (view.getTag(R.id.image_target_alpha) as? Float)
                                ?: view.alpha.takeIf { it > 0f }?.also { view.setTag(R.id.image_target_alpha, it) } ?: 1f
                            view.animate().cancel()
                            view.alpha = 0f
                            view.animate().alpha(target).setDuration(220).start()
                            if (resizeParentToPhoto) resizeParent(view, bitmap.width, bitmap.height, maxParentHeightDp)
                        }
                        onComplete?.invoke(bitmap != null)
                    }
                }
            }
        }
    }

    private fun resizeParent(imageView: ImageView, width: Int, height: Int, maxHeightDp: Int) {
        val frame = imageView.parent as? android.view.View ?: return
        if (frame.width <= 0) {
            frame.post { if (frame.width > 0) resizeParent(imageView, width, height, maxHeightDp) }
            return
        }
        val density = imageView.resources.displayMetrics.density
        val availableWidth = frame.width
        val targetHeight = (availableWidth.toFloat() * height / width.coerceAtLeast(1))
            .coerceIn(140f * density, maxHeightDp * density).toInt()
        frame.layoutParams = frame.layoutParams.apply { this.height = targetHeight }
    }
}
