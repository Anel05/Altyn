package kz.altyn.market.ui

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator

/**
 * Плавающая «таблетка» под выбранной вкладкой: при переключении она мягко переезжает
 * и растягивается под ширину новой вкладки (как в iOS segmented control).
 * Рисуется поверх прежнего фона контейнера (дорожки), разметку менять не нужно.
 */
class TabIndicator(
    private val container: ViewGroup,
    pillColor: Int,
    radiusPx: Float,
    shadowColor: Int = 0x1A000000
) {
    private val pill = PillDrawable(container.background, pillColor, radiusPx, shadowColor)
    private var animator: ValueAnimator? = null

    init {
        container.background = pill
        // Тень таблетки рисуется программно — нужен слой без аппаратных ограничений на старых Android.
        container.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    /** Переместить таблетку под вкладку tab (дочерний View контейнера). */
    fun select(tab: View, animate: Boolean = true) {
        if (tab.width == 0) {
            tab.post { select(tab, animate = false) }
            return
        }
        val target = RectF(tab.left.toFloat(), tab.top.toFloat(), tab.right.toFloat(), tab.bottom.toFloat())
        animator?.cancel()
        if (!animate || pill.rect.isEmpty) {
            pill.rect.set(target)
            pill.invalidateSelf()
            return
        }
        val start = RectF(pill.rect)
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320
            interpolator = PathInterpolator(0.2f, 0.9f, 0.25f, 1.05f)
            addUpdateListener {
                val f = it.animatedValue as Float
                pill.rect.set(
                    start.left + (target.left - start.left) * f,
                    target.top,
                    start.right + (target.right - start.right) * f,
                    target.bottom
                )
                pill.invalidateSelf()
            }
            start()
        }
    }

    private class PillDrawable(
        private val track: Drawable?,
        pillColor: Int,
        private val radius: Float,
        shadowColor: Int
    ) : Drawable() {
        val rect = RectF()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pillColor
            setShadowLayer(radius * 0.25f, 0f, radius * 0.08f, shadowColor)
        }

        override fun onBoundsChange(bounds: android.graphics.Rect) {
            track?.bounds = bounds
        }

        override fun draw(canvas: Canvas) {
            track?.draw(canvas)
            if (!rect.isEmpty) canvas.drawRoundRect(rect, radius, radius, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}

/**
 * Смена содержимого вкладки: старое уезжает и тает, новое въезжает с той стороны,
 * куда переключились (direction = +1 — вправо по вкладкам, −1 — влево).
 */
fun View.slideSwap(direction: Int, change: () -> Unit) {
    val shift = 28 * resources.displayMetrics.density * direction
    animate().cancel()
    // withLayer: анимация рисуется одной картинкой на видеокарте — без рывков на длинной ленте.
    animate().alpha(0f).translationX(-shift).setDuration(110).withLayer().withEndAction {
        change()
        translationX = shift
        animate().alpha(1f).translationX(0f).setDuration(240).withLayer()
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
    }.start()
}
