package kz.altyn.market.ui.seller

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kz.altyn.market.R
import kz.altyn.market.data.remote.CloudinaryUploader
import kz.altyn.market.data.repository.StoreRepository
import kz.altyn.market.ui.ProductImageLoader
import kz.altyn.market.ui.friendlyError
import kz.altyn.market.ui.isVideoUrl
import kz.altyn.market.ui.storyThumbUrl

/**
 * Seller Studio → «Истории бренда»: плитка «+ Добавить» (фото или видео до 30 секунд)
 * и превью опубликованных историй; долгое нажатие или «×» — удалить.
 * Истории хранятся в stores/{uid}.stories (до 20 ссылок), видео и фото — в Cloudinary.
 */
class SellerStoriesSection(
    private val fragment: Fragment,
    private val onPick: () -> Unit,
    private val onChanged: () -> Unit
) {
    private val context get() = fragment.requireContext()
    private var stories: List<String> = emptyList()
    private var uploading = false
    private val row = LinearLayout(fragment.requireContext()).apply { orientation = LinearLayout.HORIZONTAL }

    val view: View = LinearLayout(fragment.requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(22), 0, dp(6))
        addView(TextView(context).apply {
            text = context.getString(R.string.seller_stories_title)
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(color(R.color.altyn_graphite))
        })
        addView(TextView(context).apply {
            text = context.getString(R.string.seller_stories_hint)
            textSize = 13f
            setTextColor(color(R.color.altyn_field_hint))
            setPadding(0, dp(4), 0, dp(12))
        })
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
    }

    fun render(current: List<String>) {
        stories = current
        row.removeAllViews()
        row.addView(addTile(), LinearLayout.LayoutParams(dp(96), dp(156)).apply { marginEnd = dp(10) })
        stories.forEach { url -> row.addView(storyTile(url), LinearLayout.LayoutParams(dp(96), dp(156)).apply { marginEnd = dp(10) }) }
    }

    private fun addTile() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(color(R.color.altyn_card_white))
            setStroke(dp(2), color(R.color.altyn_gold), dp(6).toFloat(), dp(5).toFloat())
        }
        addView(TextView(context).apply {
            text = if (uploading) "…" else "+"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(color(R.color.altyn_gold))
        })
        addView(TextView(context).apply {
            text = context.getString(if (uploading) R.string.seller_story_uploading else R.string.seller_story_add)
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(color(R.color.altyn_graphite))
        })
        setOnClickListener {
            when {
                uploading -> Unit
                stories.size >= MAX_STORIES -> Toast.makeText(context, R.string.seller_story_limit, Toast.LENGTH_SHORT).show()
                else -> onPick()
            }
        }
    }

    private fun storyTile(url: String) = FrameLayout(context).apply {
        background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(color(R.color.altyn_tab_track)) }
        clipToOutline = true
        val photo = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        addView(photo, FrameLayout.LayoutParams(-1, -1))
        ProductImageLoader.load(photo, storyThumbUrl(url))
        if (isVideoUrl(url)) {
            addView(TextView(context).apply {
                text = "▶"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x66000000) }
            }, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
        }
        addView(TextView(context).apply {
            text = "×"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x88000000.toInt()) }
            contentDescription = context.getString(R.string.delete)
            setOnClickListener { confirmDelete(url) }
        }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
        setOnLongClickListener { confirmDelete(url); true }
    }

    /** Загрузить выбранное фото или видео и опубликовать как новую историю. */
    fun upload(uri: Uri) {
        val ctx = context.applicationContext
        val isVideo = ctx.contentResolver.getType(uri)?.startsWith("video/") == true
        uploading = true
        render(stories)
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            try {
                if (isVideo) {
                    val durationMs = withContext(Dispatchers.IO) {
                        val r = android.media.MediaMetadataRetriever()
                        try {
                            r.setDataSource(ctx, uri)
                            r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        } catch (e: Exception) {
                            0L
                        } finally {
                            r.release()
                        }
                    }
                    if (durationMs > MAX_VIDEO_MS) {
                        Toast.makeText(ctx, R.string.seller_story_too_long, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                }
                val url = if (isVideo) CloudinaryUploader.uploadVideo(ctx, uri) else CloudinaryUploader.uploadImage(ctx, uri)
                val updated = stories + url
                StoreRepository().updateStories(updated)
                stories = updated
                Toast.makeText(ctx, R.string.seller_story_added, Toast.LENGTH_SHORT).show()
                onChanged()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(ctx, ctx.friendlyError(e.message, R.string.seller_image_upload_failed), Toast.LENGTH_LONG).show()
            } finally {
                uploading = false
                if (fragment.view != null) render(stories)
            }
        }
    }

    private fun confirmDelete(url: String) {
        AlertDialog.Builder(context)
            .setTitle(R.string.seller_story_delete_q)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                fragment.viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val updated = stories - url
                        StoreRepository().updateStories(updated)
                        stories = updated
                        render(stories)
                        onChanged()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(context, context.friendlyError(e.message), Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun color(id: Int) = ContextCompat.getColor(context, id)
    private fun dp(v: Int) = (v * fragment.resources.displayMetrics.density).toInt()

    private companion object {
        const val MAX_STORIES = 20
        const val MAX_VIDEO_MS = 30_500L
    }
}
