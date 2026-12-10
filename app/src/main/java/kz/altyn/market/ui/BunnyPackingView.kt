package kz.altyn.market.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Экран «Заказ оформлен»: белый вислоухий кролик в цветочной шляпке упаковывает коробку —
 * закрывает створки, проклеивает золотым скотчем и клеит сердечко. Анимация повторяется.
 * Рисуется на Canvas, без картинок, в мягкой палитре Altyn.
 */
class BunnyPackingView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()
    private var t = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = LOOP_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            t = it.animatedValue as Float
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Сцена рисуется в условных координатах 160 × 100 и масштабируется под размер View.
        val scale = min(width / 160f, height / 100f)
        canvas.save()
        canvas.translate((width - 160f * scale) / 2f, (height - 100f * scale) / 2f)
        canvas.scale(scale, scale)
        canvas.translate(-6f, 0f) // центрируем композицию «кролик + коробка»

        // Фазы цикла: створки → скотч → сердечко → пауза → коробка «открывается» снова.
        val close = phase(0.05f, 0.32f)
        val tape = phase(0.36f, 0.58f)
        val sticker = phase(0.60f, 0.70f)
        val reset = phase(0.92f, 1f)
        val flaps = (close - reset).coerceIn(0f, 1f)
        val tapeShown = (tape * (1f - reset))
        val stickerShown = (sticker * (1f - reset))
        val bob = sin(t * 4f * PI.toFloat()) * 1.2f

        drawShadow(canvas)
        drawBox(canvas, flaps, tapeShown, stickerShown)
        drawHearts(canvas, stickerShown)
        // Кролик стоит вплотную к коробке
        canvas.save()
        canvas.translate(12f, 0f)
        drawBunny(canvas, bob, tape)
        canvas.restore()
        canvas.restore()
    }

    private fun phase(from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f).let { smooth(it) }
    private fun smooth(x: Float) = x * x * (3 - 2 * x)

    private fun fill(color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    private fun stroke(color: Int, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.strokeWidth = width
        paint.strokeCap = Paint.Cap.ROUND
    }

    private fun ellipse(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        oval.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(oval, paint)
    }

    private fun drawShadow(canvas: Canvas) {
        fill(0x1F3B2A1E)
        ellipse(canvas, 88f, 92f, 58f, 4.5f)
    }

    // ---------- Коробка ----------

    private fun drawBox(canvas: Canvas, flaps: Float, tape: Float, sticker: Float) {
        // Розовая бумага внутри видна, пока створки открыты.
        if (flaps < 0.95f) {
            fill(applyAlpha(PAPER, 1f - flaps))
            path.reset()
            path.moveTo(94f, 53f); path.lineTo(100f, 40f); path.lineTo(106f, 53f)
            path.moveTo(104f, 53f); path.lineTo(112f, 36f); path.lineTo(120f, 53f)
            path.moveTo(118f, 53f); path.lineTo(125f, 42f); path.lineTo(131f, 53f)
            canvas.drawPath(path, paint)
        }

        // Передняя стенка и тень сбоку
        fill(KRAFT)
        canvas.drawRoundRect(88f, 52f, 136f, 90f, 2.5f, 2.5f, paint)
        fill(KRAFT_DARK)
        canvas.drawRect(131f, 52f, 136f, 90f, paint)

        // Створки: открыты — смотрят вверх в стороны, закрыты — лежат горизонтально.
        drawFlap(canvas, hingeX = 88f, angle = -125f * (1f - flaps), toRight = true)
        drawFlap(canvas, hingeX = 136f, angle = 125f * (1f - flaps), toRight = false)

        // Скотч: сначала поперёк крышки, потом вниз по передней стенке.
        if (tape > 0f) {
            fill(GOLD)
            val across = (tape / 0.6f).coerceAtMost(1f)
            canvas.drawRect(88f, 50.5f, 88f + 48f * across, 54f, paint)
            val down = ((tape - 0.6f) / 0.4f).coerceIn(0f, 1f)
            if (down > 0f) canvas.drawRect(109f, 52f, 115f, 52f + 16f * down, paint)
        }

        // Наклейка-сердечко «с любовью»
        if (sticker > 0f) {
            val s = sticker * (1f + 0.25f * sin(sticker * PI.toFloat()))
            canvas.save()
            canvas.translate(112f, 76f)
            canvas.scale(s, s)
            fill(0xFFFFFFFF.toInt())
            canvas.drawCircle(0f, 0f, 7.5f, paint)
            heart(canvas, 0f, 0.6f, 5.2f, BLUSH_DEEP)
            canvas.restore()
        }
    }

    private fun drawFlap(canvas: Canvas, hingeX: Float, angle: Float, toRight: Boolean) {
        canvas.save()
        canvas.rotate(angle, hingeX, 52f)
        fill(KRAFT_LIGHT)
        if (toRight) canvas.drawRoundRect(hingeX, 49.5f, hingeX + 24f, 53f, 1.5f, 1.5f, paint)
        else canvas.drawRoundRect(hingeX - 24f, 49.5f, hingeX, 53f, 1.5f, 1.5f, paint)
        canvas.restore()
    }

    private fun drawHearts(canvas: Canvas, sticker: Float) {
        if (sticker <= 0f) return
        // Три сердечка поднимаются из коробки и тают.
        listOf(0f, 0.33f, 0.66f).forEachIndexed { i, offset ->
            val p = ((t * 3f + offset) % 1f)
            val alpha = (1f - p) * sticker
            val x = 104f + i * 9f + sin((p + i) * 6f) * 2f
            val y = 46f - p * 30f
            heart(canvas, x, y, 3f + i * 0.6f, applyAlpha(if (i == 1) GOLD else BLUSH_DEEP, alpha))
        }
    }

    // ---------- Кролик ----------

    private fun drawBunny(canvas: Canvas, bob: Float, tape: Float) {
        // Ножки и тело
        fill(FUR_SHADOW)
        ellipse(canvas, 41f, 89.5f, 8f, 4f)
        ellipse(canvas, 60f, 89.5f, 8f, 4f)
        fill(FUR)
        ellipse(canvas, 41f, 88.5f, 7.5f, 3.8f)
        ellipse(canvas, 60f, 88.5f, 7.5f, 3.8f)
        fill(FUR_SHADOW)
        ellipse(canvas, 50f, 72f + bob * 0.4f, 22.5f, 19.5f)
        fill(FUR)
        ellipse(canvas, 50f, 71.5f + bob * 0.4f, 21.5f, 18.8f)
        // Животик
        fill(0xFFFFF9F5.toInt())
        ellipse(canvas, 53f, 76f + bob * 0.4f, 11f, 10f)

        // Лапка: во время проклейки ведёт скотч, иначе лежит на коробке.
        val pawX = if (tape in 0.01f..0.99f) 78f + 20f * (tape / 0.6f).coerceAtMost(1f) else 76f
        val pawY = if (tape in 0.01f..0.99f) 53f else 64f + bob * 0.4f
        stroke(FUR, 7f)
        canvas.drawLine(62f, 66f + bob * 0.4f, pawX - 2f, pawY, paint)
        fill(FUR)
        ellipse(canvas, pawX, pawY, 5f, 4f)
        fill(BLUSH)
        ellipse(canvas, pawX + 1f, pawY + 0.5f, 1.6f, 1.2f)

        // Голова
        val hy = 44f + bob
        val earSway = sin(t * 4f * PI.toFloat() + 0.6f) * 4f
        drawEar(canvas, 37f, hy + 6f, 18f + earSway)
        drawEar(canvas, 67f, hy + 6f, -18f - earSway)
        fill(FUR_SHADOW)
        canvas.drawCircle(52f, hy, 17.5f, paint)
        fill(FUR)
        canvas.drawCircle(52f, hy - 0.4f, 17f, paint)

        // Мордочка: глаза (иногда моргают), носик, щёчки
        val blink = t in 0.80f..0.83f
        if (blink) {
            stroke(INK, 1.3f)
            canvas.drawLine(46.5f, hy - 1f, 50.5f, hy - 1f, paint)
            canvas.drawLine(57.5f, hy - 1f, 61.5f, hy - 1f, paint)
        } else {
            fill(INK)
            canvas.drawCircle(48.5f, hy - 1f, 2.3f, paint)
            canvas.drawCircle(59.5f, hy - 1f, 2.3f, paint)
            fill(0xFFFFFFFF.toInt())
            canvas.drawCircle(49.3f, hy - 1.8f, 0.8f, paint)
            canvas.drawCircle(60.3f, hy - 1.8f, 0.8f, paint)
        }
        fill(BLUSH)
        ellipse(canvas, 44.5f, hy + 4f, 3.2f, 2f)
        ellipse(canvas, 63.5f, hy + 4f, 3.2f, 2f)
        fill(NOSE)
        path.reset()
        path.moveTo(52.6f, hy + 3.2f); path.lineTo(55.6f, hy + 3.2f); path.lineTo(54.1f, hy + 5f); path.close()
        canvas.drawPath(path, paint)
        stroke(0xFFB08A86.toInt(), 0.7f)
        canvas.drawLine(54.1f, hy + 5f, 54.1f, hy + 6.4f, paint)

        drawFlowerHat(canvas, 52f, hy - 13f, earSway * 0.4f)
    }

    /** Вислоухое ухо: бежевое снаружи, светлое внутри, свисает по бокам головы. */
    private fun drawEar(canvas: Canvas, cx: Float, cy: Float, angle: Float) {
        canvas.save()
        canvas.rotate(angle, cx, cy - 10f)
        fill(EAR)
        ellipse(canvas, cx, cy, 6.5f, 15f)
        fill(EAR_INNER)
        ellipse(canvas, cx, cy + 1.5f, 3.8f, 11f)
        canvas.restore()
    }

    /** Розовый цветок-шляпка с зелёным стебельком, как у кролика на референсе. */
    private fun drawFlowerHat(canvas: Canvas, cx: Float, cy: Float, sway: Float) {
        canvas.save()
        canvas.rotate(sway, cx, cy + 6f)
        stroke(STEM, 1.8f)
        canvas.drawLine(cx, cy - 2f, cx + 2f, cy - 12f, paint)
        val angles = listOf(-168f, -128f, -90f, -52f, -12f)
        angles.forEach { a ->
            canvas.save()
            canvas.rotate(a + 90f, cx, cy)
            fill(PETAL)
            ellipse(canvas, cx, cy - 9f, 5f, 10f)
            stroke(PETAL_VEIN, 0.6f)
            canvas.drawLine(cx, cy - 2f, cx, cy - 16f, paint)
            canvas.restore()
        }
        fill(PETAL_VEIN)
        canvas.drawCircle(cx, cy, 2.4f, paint)
        canvas.restore()
    }

    private fun heart(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        fill(color)
        path.reset()
        path.moveTo(cx, cy + size * 0.9f)
        path.cubicTo(cx - size * 1.4f, cy - size * 0.1f, cx - size * 0.7f, cy - size * 1.2f, cx, cy - size * 0.45f)
        path.cubicTo(cx + size * 0.7f, cy - size * 1.2f, cx + size * 1.4f, cy - size * 0.1f, cx, cy + size * 0.9f)
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun applyAlpha(color: Int, alpha: Float): Int =
        (((color ushr 24) * alpha.coerceIn(0f, 1f)).toInt() shl 24) or (color and 0xFFFFFF)

    private companion object {
        const val LOOP_MS = 4200L
        val FUR = 0xFFFFFFFF.toInt()
        val FUR_SHADOW = 0xFFEDE4DC.toInt()
        val EAR = 0xFFD8BCA5.toInt()
        val EAR_INNER = 0xFFEBD6C6.toInt()
        val INK = 0xFF2B2420.toInt()
        val NOSE = 0xFFE7A1A7.toInt()
        val BLUSH = 0x66F2A7B5
        val BLUSH_DEEP = 0xFFE98FA4.toInt()
        val PETAL = 0xFFF5B9CB.toInt()
        val PETAL_VEIN = 0xFFE58CA9.toInt()
        val STEM = 0xFF8FAA8B.toInt()
        val KRAFT = 0xFFD9B88E.toInt()
        val KRAFT_DARK = 0xFFC7A077.toInt()
        val KRAFT_LIGHT = 0xFFE4C9A3.toInt()
        val GOLD = 0xFFC9A24B.toInt()
        val PAPER = 0xFFF6C9D3.toInt()
    }
}
