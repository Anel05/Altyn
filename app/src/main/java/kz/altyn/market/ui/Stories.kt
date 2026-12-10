package kz.altyn.market.ui

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kotlin.math.abs

/** Бренд с историями (данные из ShopProduct.storeStories). */
data class StoryBrand(
    val storeId: String,
    val name: String,
    val logoUrl: String,
    val verified: Boolean,
    val stories: List<String>,
    /** Фирменный цвет бренда (#RRGGBB) — из него строится кольцо сторис. */
    val accent: String = ""
)

/** Готовые палитры колец для брендов без фирменного цвета. */
private val STORY_PALETTES = listOf(
    intArrayOf(0xFFC9A24B.toInt(), 0xFFF2D27E.toInt(), 0xFF8FAA8B.toInt()),   // золото и шалфей
    intArrayOf(0xFFE98FA4.toInt(), 0xFFF6C1A6.toInt(), 0xFFC9A24B.toInt()),   // пудровая роза
    intArrayOf(0xFF2E4A7D.toInt(), 0xFF6FA3C8.toInt(), 0xFFB9E0D9.toInt()),   // океан
    intArrayOf(0xFFF08A4B.toInt(), 0xFFF4C26B.toInt(), 0xFFD9536F.toInt()),   // закат
    intArrayOf(0xFF8E7CC3.toInt(), 0xFFD7A8E0.toInt(), 0xFFF2C6D0.toInt()),   // лаванда
    intArrayOf(0xFF1F4D3A.toInt(), 0xFF5FA37F.toInt(), 0xFFCDE6B8.toInt()),   // лес и мята
    intArrayOf(0xFF9C2F4F.toInt(), 0xFFE06C8C.toInt(), 0xFFF5B48E.toInt()),   // ягоды
    intArrayOf(0xFF1C7C7D.toInt(), 0xFF7ED0C0.toInt(), 0xFFE8C77A.toInt())    // бирюза и золото
)

/** Цвета кольца: из фирменного цвета бренда, иначе своя палитра у каждого бренда. */
fun storyRingColors(brand: StoryBrand): IntArray {
    val accent = accentColorOrNull(brand.accent)
    val base = if (accent != null) {
        intArrayOf(accent, androidx.core.graphics.ColorUtils.blendARGB(accent, Color.WHITE, 0.45f), 0xFFE8C77A.toInt())
    } else STORY_PALETTES[abs(brand.storeId.ifBlank { brand.name }.hashCode()) % STORY_PALETTES.size]
    return intArrayOf(base[0], base[1], base[2], base[1], base[0])
}

/** Бренды с историями из каталога, популярные первыми. */
fun storyBrands(products: List<ShopProduct>): List<StoryBrand> =
    products.filter { it.storeId.isNotBlank() && it.storeStories.isNotEmpty() }
        .groupBy { it.storeId }.values
        .sortedByDescending { items -> items.sumOf { it.orderCount } }
        .map { items ->
            val p = items.first()
            StoryBrand(p.storeId, p.seller, p.storeLogoUrl, p.storeVerified, p.storeStories, p.storeAccentColor)
        }

/** Видео ли это (Cloudinary video или файл видео-формата). */
fun isVideoUrl(url: String): Boolean {
    val u = url.lowercase()
    return "/video/upload/" in u || u.substringBefore('?').let { it.endsWith(".mp4") || it.endsWith(".mov") || it.endsWith(".webm") }
}

/** Превью кадра для видео Cloudinary (первая секунда, jpg); для фото — сама ссылка. */
fun storyThumbUrl(url: String): String {
    if (!isVideoUrl(url) || "/video/upload/" !in url) return url
    val withFrame = url.replace("/video/upload/", "/video/upload/so_1,w_480,c_fill/")
    val dot = withFrame.lastIndexOf('.')
    val slash = withFrame.lastIndexOf('/')
    return if (dot > slash) withFrame.substring(0, dot) + ".jpg" else "$withFrame.jpg"
}

/** Просмотренные истории — свои у каждого аккаунта. */
object StoriesSeen {
    private const val PREFS = "altyn_stories"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isSeen(context: Context, url: String) = url in prefs(context).getStringSet(userKey("seen"), emptySet()).orEmpty()
    fun allSeen(context: Context, brand: StoryBrand) = brand.stories.all { isSeen(context, it) }
    fun markSeen(context: Context, url: String) {
        val set = prefs(context).getStringSet(userKey("seen"), emptySet()).orEmpty().toMutableSet()
        if (set.add(url)) prefs(context).edit().putStringSet(userKey("seen"), set.toList().takeLast(300).toSet()).apply()
    }
}

private fun Context.px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

private fun TextView.interFont(size: Float, weight: Int, color: Int) {
    textSize = size
    typeface = ResourcesCompat.getFont(context, R.font.inter)
    setFontVariationSettings("'wght' $weight")
    setTextColor(color)
}

/** Круглая аватарка бренда с кольцом: золотое — есть непросмотренные истории, серое — всё просмотрено. */
private fun storyAvatar(context: Context, brand: StoryBrand, sizeDp: Int): FrameLayout {
    val seen = StoriesSeen.allSeen(context, brand)
    val ring = FrameLayout(context)
    // Кольцо — отдельный слой: у непросмотренных градиент бренда медленно вращается
    val ringColor = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (seen) setColor(ContextCompat.getColor(context, R.color.altyn_card_border))
            else {
                gradientType = GradientDrawable.SWEEP_GRADIENT
                colors = storyRingColors(brand)
            }
        }
    }
    ring.addView(ringColor, FrameLayout.LayoutParams(-1, -1))
    if (!seen) {
        val spin = android.animation.ObjectAnimator.ofFloat(ringColor, View.ROTATION, 0f, 360f).apply {
            duration = 7000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        }
        ring.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { spin.start() }
            override fun onViewDetachedFromWindow(v: View) { spin.cancel() }
        })
    }
    val gap = FrameLayout(context).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ContextCompat.getColor(context, R.color.altyn_warm_white)) }
    }
    ring.addView(gap, FrameLayout.LayoutParams(-1, -1).apply { setMargins(context.px(3), context.px(3), context.px(3), context.px(3)) })
    val photo = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ContextCompat.getColor(context, R.color.altyn_tab_track)) }
        clipToOutline = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    gap.addView(photo, FrameLayout.LayoutParams(-1, -1).apply { setMargins(context.px(3), context.px(3), context.px(3), context.px(3)) })
    ProductImageLoader.load(photo, brand.logoUrl.ifBlank { storyThumbUrl(brand.stories.first()) })
    ring.layoutParams = LinearLayout.LayoutParams(context.px(sizeDp), context.px(sizeDp))
    return ring
}

/** Лента «Истории брендов» для главной: кружки с кольцами и подписи. */
fun storiesRow(host: MainActivity, brands: List<StoryBrand>, onClosed: () -> Unit): View {
    val context: Context = host
    val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    box.addView(TextView(context).apply {
        text = context.getString(R.string.stories_title)
        interFont(19f, 600, ContextCompat.getColor(context, R.color.altyn_graphite))
        letterSpacing = -0.02f
        setPadding(0, 0, 0, context.px(10))
    })
    val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    brands.forEachIndexed { index, brand ->
        row.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(storyAvatar(context, brand, 72))
            addView(TextView(context).apply {
                text = brand.name
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                interFont(12f, 500, ContextCompat.getColor(context, R.color.altyn_graphite))
                setPadding(0, context.px(6), 0, 0)
            }, LinearLayout.LayoutParams(context.px(78), -2))
            contentDescription = brand.name
            setOnClickListener { StoryViewer(host, brands, index, 0, onClosed).show() }
        }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = context.px(10) })
    }
    box.addView(HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        addView(row)
    })
    return box
}

/** Истории на витрине бренда: высокие карточки-превью, нажатие открывает с этой истории. */
fun storeStoriesStrip(host: MainActivity, brand: StoryBrand, onClosed: () -> Unit): View {
    val context: Context = host
    val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    brand.stories.forEachIndexed { index, url ->
        val tile = FrameLayout(context).apply {
            background = GradientDrawable().apply { cornerRadius = context.px(20).toFloat(); setColor(ContextCompat.getColor(context, R.color.altyn_tab_track)) }
            clipToOutline = true
            setOnClickListener { StoryViewer(host, listOf(brand), 0, index, onClosed).show() }
        }
        val photo = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        tile.addView(photo, FrameLayout.LayoutParams(-1, -1))
        ProductImageLoader.load(photo, storyThumbUrl(url))
        if (isVideoUrl(url)) {
            tile.addView(TextView(context).apply {
                text = "▶"
                gravity = Gravity.CENTER
                interFont(14f, 600, Color.WHITE)
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x66000000) }
            }, FrameLayout.LayoutParams(context.px(34), context.px(34), Gravity.CENTER))
        }
        if (!StoriesSeen.isSeen(context, url)) {
            tile.foreground = GradientDrawable().apply {
                cornerRadius = context.px(20).toFloat()
                setStroke(context.px(3), storyRingColors(brand)[0])
            }
        }
        row.addView(tile, LinearLayout.LayoutParams(context.px(104), context.px(168)).apply { marginEnd = context.px(10) })
    }
    return HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        addView(row)
    }
}

/**
 * Полноэкранный просмотр историй, как в Instagram: полоски прогресса сверху, фото — 5 секунд,
 * видео — до конца. Тап справа — дальше, слева — назад, удержание — пауза, свайп вниз — закрыть.
 * Когда истории бренда закончились, начинаются истории следующего бренда.
 */
class StoryViewer(
    private val host: MainActivity,
    private val brands: List<StoryBrand>,
    private var brandIndex: Int,
    private var storyIndex: Int,
    private val onClosed: () -> Unit
) : Dialog(host, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    private val root = FrameLayout(host).apply { setBackgroundColor(Color.BLACK) }
    private val image = ImageView(host).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val video = VideoView(host)
    private val bars = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
    private val logo = ImageView(host).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x33FFFFFF) }
        clipToOutline = true
    }
    private val name = TextView(host).apply { interFont(15f, 600, Color.WHITE) }
    private var progress: ValueAnimator? = null
    private var downY = 0f
    private var downX = 0f
    private var downTime = 0L

    init {
        root.addView(FrameLayout(host).apply {
            addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(image, FrameLayout.LayoutParams(-1, -1))
        // Затемнение сверху и снизу, чтобы текст читался на любом фото
        root.addView(View(host).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x88000000.toInt(), 0x00000000, 0x00000000, 0x66000000))
        }, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(host.px(12), host.px(44), host.px(12), 0)
        }
        top.addView(bars, LinearLayout.LayoutParams(-1, host.px(3)))
        val header = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, host.px(12), 0, 0)
        }
        header.addView(logo, LinearLayout.LayoutParams(host.px(36), host.px(36)))
        header.addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = host.px(10) })
        header.addView(ImageView(host).apply {
            setImageResource(R.drawable.ic_line_close)
            setColorFilter(Color.WHITE)
            setPadding(host.px(8), host.px(8), host.px(8), host.px(8))
            contentDescription = host.getString(R.string.close)
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(host.px(40), host.px(40)))
        top.addView(header)
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        // «Открыть магазин» внизу
        root.addView(TextView(host).apply {
            text = host.getString(R.string.story_open_store)
            gravity = Gravity.CENTER
            interFont(15f, 600, Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = host.px(26).toFloat()
                setColor(0x33FFFFFF)
                setStroke(host.px(1), 0x66FFFFFF)
            }
            setOnClickListener {
                val storeId = brands[brandIndex].storeId
                dismiss()
                host.openStore(storeId)
            }
        }, FrameLayout.LayoutParams(-2, host.px(50), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = host.px(40)
        }.also { it.width = host.px(220) })

        root.setOnTouchListener { _, e -> onTouch(e) }
        setContentView(root)
        setOnDismissListener {
            progress?.cancel()
            video.stopPlayback()
            onClosed()
        }
        video.setOnCompletionListener { next() }
        video.setOnErrorListener { _, _, _ -> next(); true }
        open(brandIndex, storyIndex)
    }

    private fun open(brand: Int, story: Int) {
        brandIndex = brand
        storyIndex = story
        val b = brands[brandIndex]
        val url = b.stories[storyIndex]
        StoriesSeen.markSeen(context, url)
        name.text = b.name
        ProductImageLoader.load(logo, b.logoUrl.ifBlank { storyThumbUrl(b.stories.first()) })
        renderBars()
        progress?.cancel()
        video.stopPlayback()
        if (isVideoUrl(url)) {
            image.visibility = View.GONE
            video.visibility = View.VISIBLE
            video.setVideoURI(Uri.parse(url))
            video.setOnPreparedListener { player ->
                player.isLooping = false
                video.start()
                startProgress(player.duration.toLong().coerceIn(1_000L, 30_000L), advance = false)
            }
        } else {
            video.visibility = View.GONE
            image.visibility = View.VISIBLE
            ProductImageLoader.load(image, url)
            startProgress(IMAGE_MS, advance = true)
        }
    }

    private fun renderBars() {
        bars.removeAllViews()
        brands[brandIndex].stories.indices.forEach { i ->
            val track = FrameLayout(context).apply {
                background = GradientDrawable().apply { cornerRadius = context.px(2).toFloat(); setColor(0x55FFFFFF) }
            }
            track.addView(View(context).apply {
                background = GradientDrawable().apply { cornerRadius = context.px(2).toFloat(); setColor(Color.WHITE) }
                pivotX = 0f
                scaleX = if (i < storyIndex) 1f else 0f
            }, FrameLayout.LayoutParams(-1, -1))
            bars.addView(track, LinearLayout.LayoutParams(0, -1, 1f).apply { if (i > 0) marginStart = context.px(4) })
        }
    }

    private fun currentFill(): View? = (bars.getChildAt(storyIndex) as? ViewGroup)?.getChildAt(0)

    /** Полоска текущей истории; для фото по окончании — следующая история (видео переключает onCompletion). */
    private fun startProgress(duration: Long, advance: Boolean) {
        val fill = currentFill() ?: return
        progress = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            interpolator = LinearInterpolator()
            addUpdateListener { fill.scaleX = it.animatedValue as Float }
            if (advance) addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(animation: android.animation.Animator) { if (!cancelled) next() }
            })
            start()
        }
    }

    private fun next() {
        val b = brands[brandIndex]
        when {
            storyIndex < b.stories.lastIndex -> open(brandIndex, storyIndex + 1)
            brandIndex < brands.lastIndex -> open(brandIndex + 1, 0)
            else -> dismiss()
        }
    }

    private fun previous() {
        when {
            storyIndex > 0 -> open(brandIndex, storyIndex - 1)
            brandIndex > 0 -> open(brandIndex - 1, 0)
            else -> open(brandIndex, 0)
        }
    }

    private fun pause(paused: Boolean) {
        if (paused) { progress?.pause(); if (video.isPlaying) video.pause() }
        else { progress?.resume(); if (video.visibility == View.VISIBLE && !video.isPlaying) video.start() }
    }

    private fun onTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; downTime = e.eventTime
                pause(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = (e.y - downY).coerceAtLeast(0f)
                root.translationY = dy * 0.6f
                root.alpha = 1f - (dy / root.height).coerceIn(0f, 0.5f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dy = e.y - downY
                val dx = e.x - downX
                when {
                    dy > context.px(120) -> { dismiss(); return true }
                    e.eventTime - downTime < 250 && abs(dx) < context.px(12) && abs(dy) < context.px(12) -> {
                        root.translationY = 0f; root.alpha = 1f
                        if (e.x < root.width / 3f) previous() else next()
                        return true
                    }
                }
                root.animate().translationY(0f).alpha(1f).setDuration(180).start()
                pause(false)
            }
        }
        return true
    }

    private companion object {
        const val IMAGE_MS = 5_000L
    }
}
