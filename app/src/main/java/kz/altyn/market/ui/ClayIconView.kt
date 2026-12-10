package kz.altyn.market.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Объёмные «пластилиновые» иконки для подсказок ИИ-чата (подарок, сердце, цветок, кружка, звезда).
 * Рисуются кодом: мягкие градиенты дают эффект 3D, как у карточек в референсе. Картинки не нужны.
 */
class ClayIconView(context: Context, private val kind: Kind) : View(context) {

    enum class Kind { GIFT, HEART, FLOWER, CUP, STAR }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = min(width, height) / 100f
        canvas.save()
        canvas.translate((width - 100f * s) / 2f, (height - 100f * s) / 2f)
        canvas.scale(s, s)
        shadow(canvas)
        when (kind) {
            Kind.GIFT -> gift(canvas)
            Kind.HEART -> heart(canvas)
            Kind.FLOWER -> flower(canvas)
            Kind.CUP -> cup(canvas)
            Kind.STAR -> star(canvas)
        }
        canvas.restore()
    }

    /** Объём: светлое пятно сверху-слева, тень снизу-справа. */
    private fun clay(cx: Float, cy: Float, r: Float, base: Int) {
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx - r * 0.35f, cy - r * 0.45f, r * 1.5f,
            intArrayOf(mix(base, Color.WHITE, 0.55f), base, mix(base, Color.BLACK, 0.28f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    private fun gloss(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        paint.shader = null
        paint.color = 0x66FFFFFF
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(rect, paint)
    }

    private fun shadow(canvas: Canvas) {
        paint.shader = RadialGradient(50f, 90f, 34f, 0x33000000, 0x00000000, Shader.TileMode.CLAMP)
        rect.set(16f, 84f, 84f, 96f)
        canvas.drawOval(rect, paint)
        paint.shader = null
    }

    private fun gift(canvas: Canvas) {
        // Коробка
        clay(50f, 62f, 32f, 0xFFF2A7B8.toInt())
        canvas.drawRoundRect(20f, 42f, 80f, 86f, 9f, 9f, paint)
        // Крышка
        clay(50f, 40f, 34f, 0xFFF5B5C4.toInt())
        canvas.drawRoundRect(16f, 32f, 84f, 47f, 7f, 7f, paint)
        // Лента
        paint.shader = LinearGradient(44f, 0f, 56f, 0f, intArrayOf(0xFFE7C873.toInt(), 0xFFC9A24B.toInt()), null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(44f, 32f, 56f, 86f, 3f, 3f, paint)
        // Бант
        clay(38f, 26f, 11f, 0xFFD9B35A.toInt())
        rect.set(26f, 18f, 48f, 33f); canvas.drawOval(rect, paint)
        clay(62f, 26f, 11f, 0xFFD9B35A.toInt())
        rect.set(52f, 18f, 74f, 33f); canvas.drawOval(rect, paint)
        clay(50f, 29f, 6f, 0xFFC9A24B.toInt())
        canvas.drawCircle(50f, 29f, 6f, paint)
        gloss(canvas, 32f, 38f, 9f, 2.6f)
    }

    private fun heart(canvas: Canvas) {
        clay(50f, 54f, 36f, 0xFFF0788F.toInt())
        path.reset()
        path.moveTo(50f, 86f)
        path.cubicTo(8f, 60f, 14f, 18f, 38f, 20f)
        path.cubicTo(45f, 21f, 49f, 27f, 50f, 31f)
        path.cubicTo(51f, 27f, 55f, 21f, 62f, 20f)
        path.cubicTo(86f, 18f, 92f, 60f, 50f, 86f)
        path.close()
        canvas.drawPath(path, paint)
        gloss(canvas, 33f, 33f, 7f, 4f)
    }

    private fun flower(canvas: Canvas) {
        // Стебель и листик
        paint.shader = null
        paint.color = 0xFF7FA57B.toInt()
        canvas.drawRoundRect(47.5f, 52f, 52.5f, 88f, 3f, 3f, paint)
        clay(62f, 74f, 9f, 0xFF8FB98B.toInt())
        rect.set(52f, 68f, 72f, 80f); canvas.drawOval(rect, paint)
        // Лепестки
        for (i in 0 until 5) {
            val a = Math.toRadians(-90.0 + i * 72.0)
            val px = 50f + 15f * cos(a).toFloat()
            val py = 40f + 15f * sin(a).toFloat()
            clay(px, py, 13f, 0xFFF7B3C8.toInt())
            canvas.drawCircle(px, py, 13f, paint)
        }
        clay(50f, 40f, 9f, 0xFFF2C94C.toInt())
        canvas.drawCircle(50f, 40f, 9f, paint)
        gloss(canvas, 46f, 36f, 3f, 2f)
    }

    private fun cup(canvas: Canvas) {
        // Пар
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.5f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0x55A0A8A0
        for (x in listOf(40f, 52f)) {
            path.reset()
            path.moveTo(x, 30f)
            path.cubicTo(x - 5f, 24f, x + 5f, 18f, x, 12f)
            canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        // Ручка
        clay(74f, 58f, 12f, 0xFF9DBB99.toInt())
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 7f
        rect.set(62f, 46f, 84f, 70f)
        canvas.drawArc(rect, -80f, 160f, false, paint)
        paint.style = Paint.Style.FILL
        // Кружка
        clay(46f, 58f, 30f, 0xFFA9C7A5.toInt())
        canvas.drawRoundRect(22f, 36f, 70f, 86f, 12f, 12f, paint)
        // Кофе сверху
        paint.shader = null
        paint.color = 0xFF8A5A3C.toInt()
        rect.set(25f, 35f, 67f, 43f); canvas.drawOval(rect, paint)
        // Сердечко на кружке
        paint.color = 0xFFF3F7F1.toInt()
        path.reset()
        path.moveTo(46f, 70f)
        path.cubicTo(36f, 63f, 39f, 54f, 44f, 55f)
        path.cubicTo(45f, 55f, 46f, 57f, 46f, 58f)
        path.cubicTo(46f, 57f, 47f, 55f, 48f, 55f)
        path.cubicTo(53f, 54f, 56f, 63f, 46f, 70f)
        canvas.drawPath(path, paint)
        gloss(canvas, 30f, 50f, 3f, 8f)
    }

    private fun star(canvas: Canvas) {
        clay(50f, 52f, 36f, 0xFFF2CF63.toInt())
        path.reset()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) 38f else 17f
            val a = Math.toRadians(-90.0 + i * 36.0)
            val x = 50f + r * cos(a).toFloat()
            val y = 54f + r * sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.pathEffect = android.graphics.CornerPathEffect(7f)
        canvas.drawPath(path, paint)
        paint.pathEffect = null
        // Глазки, как у игрушки
        paint.shader = null
        paint.color = 0xFF2B2420.toInt()
        canvas.drawCircle(44f, 54f, 3f, paint)
        canvas.drawCircle(56f, 54f, 3f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(45f, 53f, 1f, paint)
        canvas.drawCircle(57f, 53f, 1f, paint)
        gloss(canvas, 42f, 38f, 4f, 2.5f)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        return Color.argb(Color.alpha(a), r, g, bl)
    }
}
