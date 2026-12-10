package kz.altyn.market.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import kz.altyn.market.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Новогодний приветственный экран (~3 секунды) при запуске приложения.
 * Ночное небо со снегом и ёлками, сверху падает объёмный «пластилиновый» кролик в колпаке
 * с подарком Altyn — приземляется с пружинкой, поворачивается в 3D, моргает; затем
 * появляется золотая надпись ALTYN с переливом. Нажатие — пропустить.
 *
 * Показывается поверх главного экрана, поэтому лента успевает загрузиться под ним.
 * Всё нарисовано кодом на Canvas — без картинок и библиотек.
 */
object WelcomeSplash {

    private const val SHOW_MS = 2650L
    private const val FADE_MS = 380L

    fun show(activity: Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val context: Context = activity
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        // На тёмном фоне — светлые значки статус-бара (потом вернём как было)
        val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val lightStatus = insets.isAppearanceLightStatusBars
        val lightNav = insets.isAppearanceLightNavigationBars
        insets.isAppearanceLightStatusBars = false
        insets.isAppearanceLightNavigationBars = false

        val root = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            elevation = dp(50).toFloat()
        }
        root.addView(SnowSkyView(context), FrameLayout.LayoutParams(-1, -1))
        val bunny = NewYearBunnyView(context)
        root.addView(bunny, FrameLayout.LayoutParams(-1, -1))

        val inter = ResourcesCompat.getFont(context, R.font.inter)
        val word = TextView(context).apply {
            text = "ALTYN"
            textSize = 46f
            letterSpacing = 0.24f
            typeface = inter
            setFontVariationSettings("'wght' 700")
            setTextColor(0xFFE8C77A.toInt())
            gravity = Gravity.CENTER
            maxLines = 1
            includeFontPadding = false
            alpha = 0f
        }
        val tagline = TextView(context).apply {
            text = context.getString(R.string.splash_new_year)
            textSize = 16f
            letterSpacing = 0.06f
            typeface = inter
            setFontVariationSettings("'wght' 500")
            setTextColor(0xE6FAF7F2.toInt())
            gravity = Gravity.CENTER
            alpha = 0f
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            // во всю ширину — буквы с разрядкой не обрезаются
            addView(word, LinearLayout.LayoutParams(-1, -2))
            addView(tagline, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        val screenH = context.resources.displayMetrics.heightPixels
        root.addView(texts, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = (screenH * 0.15f).toInt()
        })

        // Перелив по золотой надписи
        val shimmer = Matrix()
        var shader: LinearGradient? = null
        var shimmerW = 0f
        word.addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ ->
            val w = (r - l).toFloat()
            if (w > 0 && shader == null) {
                // перелив только по ширине самой надписи, а не всей строки
                val textW = (v as TextView).paint.measureText("ALTYN") + v.paint.letterSpacing * v.textSize * 5
                val x0 = (w - textW) / 2f
                shimmerW = textW
                shader = LinearGradient(x0, 0f, x0 + textW, 0f,
                    intArrayOf(0xFFC9A24B.toInt(), 0xFFFFF1C4.toInt(), 0xFFC9A24B.toInt(), 0xFFE8C77A.toInt()),
                    floatArrayOf(0f, 0.18f, 0.36f, 1f), Shader.TileMode.CLAMP)
                v.paint.shader = shader
            }
        }
        val start = SystemClock.uptimeMillis()
        val shimmerTick = object : Runnable {
            override fun run() {
                val s = shader ?: run {
                    if (root.parent != null || SystemClock.uptimeMillis() - start < 1000L) word.postOnAnimation(this)
                    return
                }
                val t = ((SystemClock.uptimeMillis() - start - 1100L) % 1600L) / 1600f
                shimmer.setTranslate((t * 2.2f - 0.8f) * shimmerW, 0f)
                s.setLocalMatrix(shimmer)
                word.invalidate()
                if (root.isAttachedToWindow) word.postOnAnimation(this)
            }
        }
        word.postOnAnimation(shimmerTick)

        content.addView(root, FrameLayout.LayoutParams(-1, -1))

        // Надпись выезжает после приземления кролика
        word.translationY = dp(26).toFloat()
        word.animate().alpha(1f).translationY(0f).setStartDelay(850).setDuration(650)
            .setInterpolator(DecelerateInterpolator(2f)).start()
        tagline.translationY = dp(16).toFloat()
        tagline.animate().alpha(1f).translationY(0f).setStartDelay(1150).setDuration(600)
            .setInterpolator(DecelerateInterpolator(2f)).start()

        var finished = false
        fun finish() {
            if (finished) return
            finished = true
            bunny.animate().scaleX(1.06f).scaleY(1.06f).setDuration(FADE_MS).start()
            root.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                content.removeView(root)
                insets.isAppearanceLightStatusBars = lightStatus
                insets.isAppearanceLightNavigationBars = lightNav
            }.start()
        }
        root.setOnClickListener { finish() }
        root.postDelayed({ finish() }, SHOW_MS)
    }
}

/** Ночное небо: градиент, размытые ёлки, сугроб, золотое сияние, мерцающие звёзды и падающий снег. */
private class SnowSkyView(context: Context) : View(context) {

    private class Flake(var x: Float, var y: Float, val depth: Float, val phase: Float)
    private class Star(val x: Float, val y: Float, val size: Float, val phase: Float, val speed: Float)

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val random = Random(2026)
    private var backdrop: Bitmap? = null
    private val sprite: Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { bmp ->
        Canvas(bmp).drawCircle(32f, 32f, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(32f, 32f, 32f, intArrayOf(Color.WHITE, 0xCCFFFFFF.toInt(), 0x00FFFFFF),
                floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        })
    }
    private val spriteSrc = Rect(0, 0, 64, 64)
    private val dst = RectF()
    private val flakes = mutableListOf<Flake>()
    private val stars = mutableListOf<Star>()
    private val starPath = Path()
    private var lastFrame = 0L
    private val start = SystemClock.uptimeMillis()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        backdrop?.recycle()
        backdrop = drawBackdrop(w, h)
        flakes.clear()
        repeat(120) {
            flakes += Flake(random.nextFloat() * w, random.nextFloat() * h, 0.25f + random.nextFloat() * 0.75f, random.nextFloat() * 6.28f)
        }
        stars.clear()
        repeat(14) {
            stars += Star(random.nextFloat() * w, random.nextFloat() * h * 0.55f, (5 + random.nextFloat() * 9) * density,
                random.nextFloat() * 6.28f, 1.5f + random.nextFloat() * 2.5f)
        }
    }

    private fun drawBackdrop(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Небо: глубокая ночь, к низу — лесная зелень Altyn
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF071425.toInt(), 0xFF0E2A3C.toInt(), 0xFF153F44.toInt(), 0xFF1F4D3A.toInt()),
            floatArrayOf(0f, 0.45f, 0.75f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        // Тёплое золотое сияние за кроликом
        p.shader = RadialGradient(w / 2f, h * 0.52f, w * 0.75f, intArrayOf(0x55C9A24B, 0x22C9A24B, 0x00C9A24B),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        // Ёлки двумя рядами, размытые — как фон «не в фокусе»
        fun tree(x: Float, baseY: Float, height: Float, color: Int, snow: Int, blur: Float) {
            p.maskFilter = if (blur > 0) BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) else null
            val tiers = 4
            for (i in 0 until tiers) {
                val top = baseY - height + i * height * 0.2f
                val bottom = top + height * 0.36f
                val half = height * (0.14f + i * 0.07f)
                val path = Path().apply {
                    moveTo(x, top); lineTo(x - half, bottom); quadTo(x, bottom - height * 0.04f, x + half, bottom); close()
                }
                p.color = color
                c.drawPath(path, p)
                p.color = snow
                val cap = Path().apply {
                    moveTo(x, top); lineTo(x - half * 0.55f, top + height * 0.2f)
                    quadTo(x, top + height * 0.15f, x + half * 0.55f, top + height * 0.2f); close()
                }
                c.drawPath(cap, p)
            }
        }
        val farBase = h * 0.72f
        var x = -w * 0.05f
        while (x < w * 1.05f) {
            tree(x, farBase + random.nextFloat() * h * 0.03f, h * (0.2f + random.nextFloat() * 0.08f), 0xFF14394A.toInt(), 0x55DDE9F2, 9 * density)
            x += w * (0.12f + random.nextFloat() * 0.08f)
        }
        x = -w * 0.08f
        while (x < w * 1.08f) {
            if (abs(x - w / 2f) > w * 0.22f) {
                tree(x, h * 0.79f, h * (0.3f + random.nextFloat() * 0.08f), 0xFF0F2E33.toInt(), 0x88E8F0F4.toInt(), 5 * density)
            }
            x += w * (0.17f + random.nextFloat() * 0.1f)
        }
        // Сугроб
        p.maskFilter = BlurMaskFilter(14 * density, BlurMaskFilter.Blur.NORMAL)
        p.shader = LinearGradient(0f, h * 0.66f, 0f, h.toFloat(), intArrayOf(0xFFF1F5F8.toInt(), 0xFFD5E0E7.toInt(), 0xFFB9C9D3.toInt()), null, Shader.TileMode.CLAMP)
        c.drawOval(-w * 0.5f, h * 0.66f, w * 1.5f, h * 1.35f, p)
        p.shader = null
        p.maskFilter = null
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        backdrop?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else min(0.05f, (now - lastFrame) / 1000f)
        lastFrame = now
        val t = (now - start) / 1000f

        // Звёздочки-искры
        stars.forEach { s ->
            val a = (0.35f + 0.65f * (0.5f + 0.5f * sin(t * s.speed + s.phase)))
            drawSparkle(canvas, s.x, s.y, s.size * (0.8f + 0.3f * a), (a * 255).toInt(), Color.WHITE)
        }
        // Снег: дальние — мелкие и медленные, ближние — крупные, размытые, быстрые
        flakes.forEach { f ->
            val speed = (28 + 95 * f.depth) * density
            f.y += speed * dt
            f.x += sin(t * 0.9f + f.phase) * 14 * density * f.depth * dt
            if (f.y > height + 20 * density) { f.y = -20 * density; f.x = random.nextFloat() * width }
            val r = (1.2f + f.depth * f.depth * 6.5f) * density
            paint.alpha = (110 + 120 * (1 - abs(f.depth - 0.55f))).toInt().coerceIn(60, 230)
            dst.set(f.x - r, f.y - r, f.x + r, f.y + r)
            canvas.drawBitmap(sprite, spriteSrc, dst, paint)
        }
        if (isAttachedToWindow) postInvalidateOnAnimation()
    }

    private fun drawSparkle(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Int, color: Int) {
        paint.alpha = (alpha * 0.55f).toInt()
        dst.set(x - size * 0.9f, y - size * 0.9f, x + size * 0.9f, y + size * 0.9f)
        canvas.drawBitmap(sprite, spriteSrc, dst, paint)
        starPath.reset()
        val k = size * 0.16f
        starPath.moveTo(x, y - size)
        starPath.quadTo(x + k, y - k, x + size, y)
        starPath.quadTo(x + k, y + k, x, y + size)
        starPath.quadTo(x - k, y + k, x - size, y)
        starPath.quadTo(x - k, y - k, x, y - size)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; this.alpha = alpha }
        canvas.drawPath(starPath, fill)
        paint.alpha = 255
    }
}

/**
 * Объёмный кролик: каждая часть — «пластилиновый» шар с бликом (радиальный градиент от источника
 * света), поворот головы сдвигает мордочку, свет и уши (параллакс), а весь кролик поворачивается
 * через Camera — получается живой 3D. Колпак с помпоном качается, уши шевелятся, глазки моргают.
 */
private class NewYearBunnyView(context: Context) : View(context) {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val oval = RectF()
    private val camera = Camera()
    private val matrix3d = Matrix()
    private val start = SystemClock.uptimeMillis()

    // свет: слева сверху, «едет» при повороте
    private var lx = -0.45f
    private val ly = -0.55f

    private fun clay(cx: Float, cy: Float, rx: Float, ry: Float, light: Int, mid: Int, shade: Int) {
        p.alpha = 255
        p.shader = RadialGradient(cx + lx * rx * 0.55f, cy + ly * ry * 0.55f, max(rx, ry) * 1.45f,
            intArrayOf(light, mid, shade), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        oval.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas?.drawOval(oval, p)
        p.shader = null
    }

    private fun gloss(cx: Float, cy: Float, r: Float, alpha: Int) {
        p.alpha = 255
        p.shader = RadialGradient(cx, cy, r, intArrayOf(Color.argb(alpha, 255, 255, 255), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        canvas?.drawCircle(cx, cy, r, p)
        p.shader = null
    }

    private var canvas: Canvas? = null

    private fun white(cx: Float, cy: Float, rx: Float, ry: Float) =
        clay(cx, cy, rx, ry, 0xFFFFFFFF.toInt(), 0xFFF4EFE8.toInt(), 0xFFC9BFB3.toInt())

    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    override fun onDraw(c: Canvas) {
        canvas = c
        val w = width.toFloat()
        val h = height.toFloat()
        val u = min(w * 0.074f, h * 0.036f)
        val cx = w / 2f
        val base = h * 0.69f
        val e = (SystemClock.uptimeMillis() - start) / 1000f

        // ---- Тайминг: падение с пружинкой, поворот, покачивание ----
        val spring = -9.5f * exp(-2.6f * e) * cos(6.5f * e)
        val drop = min(spring, 0f) * u                       // вверх — отрицательно
        val squash = (max(spring, 0f) * 0.07f).coerceAtMost(0.17f) // «приплюснулся» при касании
        val falling = if (e < 0.24f) 1f - e / 0.24f else 0f
        val sy = 1f - squash + falling * 0.08f
        val sx = 1f + squash * 0.8f - falling * 0.05f
        val yaw = (-0.9f * exp(-2.8f * e) * cos(4.6f * e)) + 0.38f * sin(1.35f * (e - 0.9f)) * smooth(0.7f, 1.5f, e)
        lx = -0.45f + yaw * 0.3f
        val fx = yaw * 0.5f * u            // мордочка
        val earShift = -yaw * 0.28f * u   // уши — в другую сторону (параллакс)
        val wiggle = sin(e * 3.1f) * 4f + if (e in 0.3f..0.7f) sin(e * 28f) * 9f * (0.7f - e) / 0.4f else 0f
        val blinkPhase = listOf(1.75f, 2.55f).minOf { abs(e - it) }
        val blink = if (blinkPhase < 0.08f) max(0.12f, blinkPhase / 0.08f) else 1f
        val swing = sin(e * 2.3f) * 0.28f * u

        // Тень на снегу: меньше и светлее, пока кролик в воздухе
        val air = (-drop / (9.5f * u)).coerceIn(0f, 1f)
        p.shader = RadialGradient(cx + yaw * 0.3f * u, base + 0.15f * u, 2.8f * u * (1 - air * 0.55f),
            intArrayOf(Color.argb((110 * (1 - air * 0.7f)).toInt(), 0, 10, 20), 0x00000A14), null, Shader.TileMode.CLAMP)
        oval.set(cx - 2.8f * u, base - 0.4f * u, cx + 2.8f * u, base + 0.7f * u)
        c.save()
        c.scale(1f, 0.28f, cx, base + 0.15f * u)
        c.drawCircle(cx + yaw * 0.3f * u, base + 0.15f * u, 2.8f * u * (1 - air * 0.55f), p)
        c.restore()
        p.shader = null

        c.save()
        c.translate(0f, drop)
        c.scale(sx, sy, cx, base)
        // настоящий 3D-поворот всего кролика
        camera.save()
        camera.setLocation(0f, 0f, -14f)
        camera.rotateY(yaw * 16f)
        camera.getMatrix(matrix3d)
        camera.restore()
        val pivotY = base - 4f * u
        matrix3d.preTranslate(-cx, -pivotY)
        matrix3d.postTranslate(cx, pivotY)
        c.concat(matrix3d)

        val hx = cx + yaw * 0.25f * u
        val hy = base - 5.1f * u

        // ---- Уши (за головой) ----
        fun ear(pivotX: Float, pivotY: Float, angle: Float, inner: Boolean) {
            c.save()
            c.rotate(angle, pivotX, pivotY)
            white(pivotX, pivotY - 1.55f * u, 0.64f * u, 1.75f * u)
            if (inner) clay(pivotX + 0.02f * u, pivotY - 1.45f * u, 0.32f * u, 1.25f * u,
                0xFFFBD3DA.toInt(), 0xFFF2AEBB.toInt(), 0xFFDF8E9E.toInt())
            c.restore()
        }
        ear(hx - 0.85f * u + earShift, hy - 1.15f * u, -20f + wiggle, true)
        ear(hx + 0.85f * u + earShift, hy - 1.15f * u, 24f - wiggle * 0.8f, true)

        // ---- Тело, животик, лапки ----
        val bx = cx + yaw * 0.12f * u
        val by = base - 2.05f * u
        white(bx, by, 2.25f * u, 2.05f * u)
        gloss(bx + yaw * 0.3f * u, by + 0.25f * u, 1.4f * u, 120)
        for (side in listOf(-1f, 1f)) {
            val fxp = bx + side * 1.2f * u + yaw * 0.2f * u
            white(fxp, base - 0.32f * u, 0.85f * u, 0.45f * u)
            clay(fxp + yaw * 0.1f * u, base - 0.3f * u, 0.38f * u, 0.2f * u, 0xFFFBD3DA.toInt(), 0xFFF2AEBB.toInt(), 0xFFE39CAA.toInt())
        }

        // ---- Золотой шарф ----
        val scarfY = base - 3.45f * u
        clay(cx + yaw * 0.2f * u, scarfY, 1.75f * u, 0.45f * u, 0xFFFFE7A6.toInt(), 0xFFD9B05A.toInt(), 0xFF9C7A2E.toInt())
        c.save()
        c.rotate(10f + sin(e * 2f) * 3f, cx + 0.75f * u + fx * 0.6f, scarfY)
        p.shader = LinearGradient(cx + 0.5f * u, 0f, cx + 1.1f * u, 0f,
            intArrayOf(0xFFF2D27E.toInt(), 0xFFC9A24B.toInt(), 0xFF9C7A2E.toInt()), null, Shader.TileMode.CLAMP)
        oval.set(cx + 0.5f * u + fx * 0.6f, scarfY, cx + 1.1f * u + fx * 0.6f, scarfY + 1.6f * u)
        c.drawRoundRect(oval, 0.25f * u, 0.25f * u, p)
        p.shader = null
        p.color = 0xFF1F4D3A.toInt()
        c.drawRect(oval.left, oval.top + 0.6f * u, oval.right, oval.top + 0.78f * u, p)
        c.drawRect(oval.left, oval.top + 1.0f * u, oval.right, oval.top + 1.18f * u, p)
        c.restore()

        // ---- Голова и мордочка ----
        white(hx, hy, 2.05f * u, 1.8f * u)
        gloss(hx - 0.75f * u + yaw * 0.4f * u, hy - 0.7f * u, 0.7f * u, 150)
        for (side in listOf(-1f, 1f)) {
            p.shader = RadialGradient(hx + side * 1.18f * u + fx, hy + 0.5f * u, 0.55f * u,
                intArrayOf(0x88F29AAE.toInt(), 0x00F29AAE), null, Shader.TileMode.CLAMP)
            c.drawCircle(hx + side * 1.18f * u + fx, hy + 0.5f * u, 0.55f * u, p)
            p.shader = null
            // глазки
            val ex = hx + side * 0.72f * u + fx * (1f + side * yaw * 0.15f)
            val ey = hy + 0.02f * u
            p.color = 0xFF2A2522.toInt()
            oval.set(ex - 0.21f * u, ey - 0.28f * u * blink, ex + 0.21f * u, ey + 0.28f * u * blink)
            c.drawOval(oval, p)
            if (blink > 0.6f) {
                p.color = Color.WHITE
                c.drawCircle(ex - 0.07f * u, ey - 0.11f * u, 0.075f * u, p)
                c.drawCircle(ex + 0.07f * u, ey + 0.08f * u, 0.035f * u, p)
            }
        }
        clay(hx + fx, hy + 0.4f * u, 0.18f * u, 0.13f * u, 0xFFF7A9B6.toInt(), 0xFFE07A8A.toInt(), 0xFFB95566.toInt())
        stroke.color = 0xFF8A5A55.toInt()
        stroke.strokeWidth = 0.065f * u
        path.reset()
        path.moveTo(hx + fx - 0.32f * u, hy + 0.58f * u)
        path.quadTo(hx + fx - 0.16f * u, hy + 0.78f * u, hx + fx, hy + 0.56f * u)
        path.quadTo(hx + fx + 0.16f * u, hy + 0.78f * u, hx + fx + 0.32f * u, hy + 0.58f * u)
        c.drawPath(path, stroke)

        // ---- Новогодний колпак с помпоном ----
        val trimY = hy - 1.35f * u
        val tx = hx + 2.15f * u + swing + fx * 0.4f
        val ty = hy - 3.0f * u + abs(swing) * 0.3f
        path.reset()
        path.moveTo(hx - 1.45f * u + fx * 0.5f, trimY)
        path.cubicTo(hx - 1.1f * u, hy - 3.6f * u, hx + 0.6f * u, hy - 4.1f * u, tx, ty)
        path.cubicTo(hx + 1.0f * u, hy - 2.6f * u, hx + 1.5f * u, hy - 2.0f * u, hx + 1.45f * u + fx * 0.5f, trimY)
        path.close()
        p.shader = LinearGradient(hx - 1.4f * u, hy - 3.8f * u, hx + 1.6f * u, trimY,
            intArrayOf(0xFFEF6A6F.toInt(), 0xFFC7333D.toInt(), 0xFF7E1F28.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null
        // складка-блик на колпаке
        stroke.color = 0x55FFFFFF
        stroke.strokeWidth = 0.14f * u
        path.reset()
        path.moveTo(hx - 0.7f * u, trimY - 0.4f * u)
        path.quadTo(hx - 0.4f * u, hy - 3.3f * u, hx + 0.6f * u, hy - 3.55f * u)
        c.drawPath(path, stroke)
        // меховая опушка
        clay(hx + fx * 0.5f, trimY, 1.62f * u, 0.46f * u, 0xFFFFFFFF.toInt(), 0xFFF1ECE4.toInt(), 0xFFC4BBAF.toInt())
        p.color = 0x22FFFFFF
        for (i in -3..3) c.drawCircle(hx + fx * 0.5f + i * 0.45f * u, trimY - 0.08f * u + (i % 2) * 0.1f * u, 0.18f * u, p)
        p.color = Color.WHITE
        // помпон
        white(tx, ty, 0.48f * u, 0.48f * u)
        gloss(tx - 0.15f * u, ty - 0.17f * u, 0.22f * u, 200)

        // ---- Подарок Altyn в лапках (объёмная коробка) ----
        val gx = cx + yaw * 0.55f * u
        val gTop = base - 2.55f * u
        val bw = 1.0f * u          // половина ширины
        val bh = 1.5f * u
        val depth = 0.42f * u
        val side = yaw * 0.38f * u
        // верхняя грань
        path.reset()
        path.moveTo(gx - bw, gTop); path.lineTo(gx + bw, gTop)
        path.lineTo(gx + bw + side, gTop - depth); path.lineTo(gx - bw + side, gTop - depth); path.close()
        p.color = 0xFF3E7D61.toInt(); c.drawPath(path, p)
        // боковая грань (видна при повороте)
        if (abs(side) > 0.02f * u) {
            val edge = if (side > 0) gx + bw else gx - bw
            path.reset()
            path.moveTo(edge, gTop); path.lineTo(edge + side, gTop - depth)
            path.lineTo(edge + side, gTop - depth + bh); path.lineTo(edge, gTop + bh); path.close()
            p.color = 0xFF143629.toInt(); c.drawPath(path, p)
        }
        // передняя грань
        p.shader = LinearGradient(gx - bw, gTop, gx + bw, gTop + bh,
            intArrayOf(0xFF2F6E53.toInt(), 0xFF1F4D3A.toInt(), 0xFF173D2E.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(gx - bw, gTop, gx + bw, gTop + bh, p)
        p.shader = null
        // золотая лента
        p.color = 0xFFD9B05A.toInt()
        c.drawRect(gx - 0.14f * u, gTop, gx + 0.14f * u, gTop + bh, p)
        path.reset()
        path.moveTo(gx - 0.14f * u, gTop); path.lineTo(gx + 0.14f * u, gTop)
        path.lineTo(gx + 0.14f * u + side, gTop - depth); path.lineTo(gx - 0.14f * u + side, gTop - depth); path.close()
        c.drawPath(path, p)
        // бант
        val knotX = gx + side * 0.5f
        val knotY = gTop - depth * 0.5f
        for (s in listOf(-1f, 1f)) {
            c.save()
            c.rotate(s * 28f, knotX, knotY)
            clay(knotX + s * 0.42f * u, knotY - 0.1f * u, 0.42f * u, 0.24f * u, 0xFFFFE7A6.toInt(), 0xFFD9B05A.toInt(), 0xFF9C7A2E.toInt())
            c.restore()
        }
        clay(knotX, knotY, 0.17f * u, 0.15f * u, 0xFFFFF1C4.toInt(), 0xFFE0B862.toInt(), 0xFFA9853A.toInt())
        // лапки держат коробку
        for (s in listOf(-1f, 1f)) white(gx + s * 0.95f * u, gTop + 0.35f * u, 0.42f * u, 0.38f * u)

        c.restore()

        // ---- Вспышка золотых искр при приземлении ----
        val burst = ((e - 0.22f) / 0.8f)
        if (burst in 0f..1f) {
            val radius = (2.6f + 2.2f * burst) * u
            val alpha = ((1 - burst) * 255).toInt()
            for (i in 0 until 9) {
                val a = (i / 9f) * 2 * PI.toFloat() + 0.3f
                val sxp = cx + cos(a) * radius
                val syp = base - 3.4f * u + sin(a) * radius * 0.85f
                sparkle(c, sxp, syp, (0.28f + 0.18f * ((i % 3) / 2f)) * u * (1 - burst * 0.4f), alpha)
            }
        }

        if (isAttachedToWindow) postInvalidateOnAnimation()
    }

    private fun sparkle(c: Canvas, x: Float, y: Float, size: Float, alpha: Int) {
        path.reset()
        val k = size * 0.18f
        path.moveTo(x, y - size)
        path.quadTo(x + k, y - k, x + size, y)
        path.quadTo(x + k, y + k, x, y + size)
        path.quadTo(x - k, y + k, x - size, y)
        path.quadTo(x - k, y - k, x, y - size)
        p.color = 0xFFF2D27E.toInt()
        p.alpha = alpha
        c.drawPath(path, p)
        p.alpha = 255
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        canvas = null
    }
}
