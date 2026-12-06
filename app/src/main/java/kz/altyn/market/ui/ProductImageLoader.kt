package kz.altyn.market.ui

import android.graphics.Bitmap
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

    fun load(imageView: ImageView, imageUrl: String?) {
        imageView.setImageDrawable(null)
        imageView.tag = imageUrl

        if (imageUrl.isNullOrBlank()) return

        cache.get(imageUrl)?.let {
            imageView.setImageBitmap(it)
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
                    if (view.tag == imageUrl && bitmap != null) {
                        view.setImageBitmap(bitmap)
                    }
                }
            }
        }
    }
}
