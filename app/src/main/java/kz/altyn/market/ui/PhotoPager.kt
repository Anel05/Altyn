package kz.altyn.market.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Листалка фото товара: свайп влево/вправо, точки-индикатор, нажатие — как обычный клик по карточке.
 *
 * Горизонтальный жест забираем у родительского ScrollView сразу, как только понятно, что палец
 * идёт вбок, — поэтому фото листается с первого раза, а вертикальная прокрутка ленты не ломается.
 */
class PhotoPager(context: Context) : FrameLayout(context) {

    /** Вызывается после перелистывания (номер фото с нуля). */
    var onPageChanged: ((Int) -> Unit)? = null

    /** Подстроить высоту под пропорции первого фото (для карточки товара). */
    var resizeToFirstPhoto = false
    var maxHeightDp = 420
    var scaleType: ImageView.ScaleType = ImageView.ScaleType.CENTER_CROP
        set(value) {
            field = value
            current.scaleType = value
            neighbor.scaleType = value
        }

    var position = 0
        private set

    private var urls: List<String> = emptyList()
    private var current = newImage()
    private var neighbor = newImage().apply { visibility = View.INVISIBLE }
    private var neighborIndex = -1
    private val dots = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity * 4
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var settling = false
    private var velocity: VelocityTracker? = null

    init {
        addView(neighbor, LayoutParams(-1, -1))
        addView(current, LayoutParams(-1, -1))
        addView(dots, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(10)
        })
    }

    /** Показать фото; onFirstLoaded сообщает, загрузилось ли первое фото (для заглушки). */
    fun setPhotos(photos: List<String>, startAt: Int = 0, showDots: Boolean = true, onFirstLoaded: ((Boolean) -> Unit)? = null) {
        urls = photos.filter(String::isNotBlank)
        position = startAt.coerceIn(0, (urls.size - 1).coerceAtLeast(0))
        current.translationX = 0f
        neighbor.visibility = View.INVISIBLE
        neighborIndex = -1
        ProductImageLoader.load(current, urls.getOrNull(position), resizeParentToPhoto = resizeToFirstPhoto, maxParentHeightDp = maxHeightDp) { loaded ->
            onFirstLoaded?.invoke(loaded)
        }
        dots.visibility = if (showDots && urls.size > 1) View.VISIBLE else View.GONE
        renderDots()
    }

    val pageCount: Int get() = urls.size

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (settling) return true
        if (velocity == null) velocity = VelocityTracker.obtain()
        velocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (!dragging && urls.size > 1 && abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) drag(dx)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                if (dragging) {
                    velocity?.computeCurrentVelocity(1000)
                    settle(dx, velocity?.xVelocity ?: 0f)
                } else if (abs(dx) < touchSlop && abs(event.y - downY) < touchSlop) {
                    performClick()
                }
                recycle()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) settle(0f, 0f)
                recycle()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** Нажатие на фото = нажатие на карточку товара (ближайший родитель со слушателем клика). */
    override fun performClick(): Boolean {
        super.performClick()
        var view = parent as? View
        while (view != null) {
            if (view.hasOnClickListeners()) return view.performClick()
            view = view.parent as? View
        }
        return false
    }

    private fun drag(dx: Float) {
        val target = if (dx < 0) position + 1 else position - 1
        // У крайних фото тянется с сопротивлением.
        val offset = if (target !in urls.indices) dx * 0.3f else dx
        current.translationX = offset
        if (target in urls.indices) {
            if (neighborIndex != target) {
                neighborIndex = target
                ProductImageLoader.load(neighbor, urls[target])
            }
            neighbor.visibility = View.VISIBLE
            neighbor.translationX = offset + if (dx < 0) width else -width
        } else {
            neighbor.visibility = View.INVISIBLE
        }
    }

    private fun settle(dx: Float, vx: Float) {
        dragging = false
        val target = if (dx < 0) position + 1 else position - 1
        val flung = abs(vx) > minFlingVelocity && (vx < 0) == (dx < 0)
        val commit = target in urls.indices && neighborIndex == target && (abs(dx) > width * 0.22f || flung)
        val interpolator = DecelerateInterpolator()
        if (!commit) {
            current.animate().translationX(0f).setDuration(180).setInterpolator(interpolator).start()
            if (neighbor.visibility == View.VISIBLE) {
                neighbor.animate().translationX(if (dx < 0) width.toFloat() else -width.toFloat())
                    .setDuration(180).setInterpolator(interpolator)
                    .withEndAction { neighbor.visibility = View.INVISIBLE }.start()
            }
            return
        }
        settling = true
        val exit = if (dx < 0) -width.toFloat() else width.toFloat()
        current.animate().translationX(exit).setDuration(200).setInterpolator(interpolator).start()
        neighbor.animate().translationX(0f).setDuration(200).setInterpolator(interpolator).withEndAction {
            // Меняем роли: соседнее фото становится текущим.
            val old = current
            current = neighbor
            neighbor = old
            neighbor.visibility = View.INVISIBLE
            neighbor.translationX = 0f
            current.bringToFront()
            dots.bringToFront()
            neighborIndex = -1
            position = target
            renderDots()
            settling = false
            onPageChanged?.invoke(position)
        }.start()
    }

    private fun renderDots() {
        dots.removeAllViews()
        if (urls.size < 2) return
        urls.indices.take(8).forEach { i ->
            dots.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == position) 0xFFFFFFFF.toInt() else 0x8CFFFFFF.toInt())
                }
            }, LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginStart = dp(2); marginEnd = dp(2) })
        }
        dots.background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(0x33000000)
        }
        dots.setPadding(dp(5), dp(4), dp(5), dp(4))
    }

    private fun recycle() {
        velocity?.recycle()
        velocity = null
    }

    private fun newImage() = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
