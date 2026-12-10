package kz.altyn.market.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kz.altyn.market.R

/**
 * Заглушка «скелетон»: серая скруглённая плашка, по которой пробегает мягкий блик.
 * Показывается, пока грузится каталог, вместо текста «Загружаем…».
 */
class ShimmerBlock(context: Context, private val radiusPx: Float) : View(context) {

    private val base = ContextCompat.getColor(context, R.color.altyn_tab_track)
    private val highlight = ColorUtils.blendARGB(base, ContextCompat.getColor(context, R.color.altyn_card_white), 0.7f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val shaderMatrix = Matrix()
    private var shift = 0f

    private val animator = ValueAnimator.ofFloat(-1f, 2f).apply {
        duration = 1300
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            shift = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        paint.shader = LinearGradient(0f, 0f, w * 0.6f, 0f, intArrayOf(base, highlight, base), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        shaderMatrix.setTranslate(width * shift - width * 0.3f, 0f)
        paint.shader?.setLocalMatrix(shaderMatrix)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
    }
}

/** Скелетон ленты: карточка бренда (логотип + строки + плитки товаров) и сетка «идей». */
fun skeletonFeed(context: Context): View {
    val d = context.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    fun block(w: Int, h: Int, r: Int) = ShimmerBlock(context, r * d).apply {
        layoutParams = LinearLayout.LayoutParams(w, h)
    }
    val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    repeat(2) { index ->
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 28 * d
                setColor(ContextCompat.getColor(context, R.color.altyn_card_white))
                setStroke(dp(1), ContextCompat.getColor(context, R.color.altyn_card_border))
            }
        }
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(block(dp(48), dp(48), 24))
        header.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), 0, 0)
            addView(block(dp(140), dp(16), 8))
            addView(block(dp(90), dp(12), 6).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8) })
        })
        card.addView(header)
        val tiles = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(14), 0, 0) }
        repeat(2) { i ->
            tiles.addView(ShimmerBlock(context, 20 * d), LinearLayout.LayoutParams(0, dp(if (index == 0) 170 else 150), 1f).apply {
                if (i == 0) marginEnd = dp(5) else marginStart = dp(5)
            })
        }
        card.addView(tiles)
        column.addView(card, LinearLayout.LayoutParams(-1, -2).apply { if (index > 0) topMargin = dp(16) })
    }
    return column
}

/** Скелетон горизонтальной ленты товаров (страница категории, витрина). */
fun skeletonRail(context: Context): View {
    val d = context.resources.displayMetrics.density
    val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    repeat(3) {
        row.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(ShimmerBlock(context, 26 * d), LinearLayout.LayoutParams((200 * d).toInt(), (200 * d).toInt()))
            addView(ShimmerBlock(context, 7 * d), LinearLayout.LayoutParams((140 * d).toInt(), (14 * d).toInt()).apply { topMargin = (12 * d).toInt() })
            addView(ShimmerBlock(context, 7 * d), LinearLayout.LayoutParams((90 * d).toInt(), (14 * d).toInt()).apply { topMargin = (8 * d).toInt() })
        }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = (12 * d).toInt() })
    }
    return row
}
