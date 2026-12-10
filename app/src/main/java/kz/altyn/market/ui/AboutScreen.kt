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
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import kz.altyn.market.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * «О приложении»: по всему экрану цветёт луг — распускаются цветы, прыгают кролики,
 * кружатся лепестки. Поверх — карточка с иконкой, описанием и авторами.
 */
class AboutFragment : Fragment() {

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(res: Int) = ContextCompat.getColor(requireContext(), res)

    private fun TextView.inter(size: Float, weight: Int, colorRes: Int) {
        textSize = size
        typeface = ResourcesCompat.getFont(context, R.font.inter)
        setFontVariationSettings("'wght' $weight")
        setTextColor(ContextCompat.getColor(context, colorRes))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        val root = FrameLayout(context).apply { setBackgroundColor(color(R.color.altyn_warm_white)) }
        root.addView(MeadowView(context), FrameLayout.LayoutParams(-1, -1))

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(14), dp(20), dp(140))
        }
        root.addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(column)
        }, FrameLayout.LayoutParams(-1, -1))

        // Назад
        column.addView(FrameLayout(context).apply {
            setBackgroundResource(R.drawable.bg_home_circle)
            contentDescription = getString(R.string.back)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_line_chevron_left)
                setColorFilter(color(R.color.altyn_graphite))
            }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            setOnClickListener { parentFragmentManager.popBackStack() }
        }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { gravity = Gravity.START })

        // Иконка приложения
        val icon = ImageView(context).apply {
            setImageResource(R.mipmap.ic_launcher)
            elevation = dp(10).toFloat()
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            background = GradientDrawable().apply { cornerRadius = dp(30).toFloat(); setColor(color(R.color.altyn_forest_green)) }
            clipToOutline = true
        }
        column.addView(icon, LinearLayout.LayoutParams(dp(112), dp(112)).apply { topMargin = dp(16) })

        val title = TextView(context).apply {
            text = "Altyn"
            gravity = Gravity.CENTER
            letterSpacing = -0.02f
            inter(36f, 700, R.color.altyn_forest_green)
        }
        column.addView(title, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) })
        val tagline = TextView(context).apply {
            text = getString(R.string.about_tagline)
            gravity = Gravity.CENTER
            inter(16f, 500, R.color.altyn_graphite)
            setPadding(dp(12), 0, dp(12), 0)
        }
        column.addView(tagline, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
        val versionChip = TextView(context).apply {
            text = getString(R.string.about_version, version)
            inter(13f, 600, R.color.altyn_forest_green)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(ColorUtils.setAlphaComponent(color(R.color.altyn_forest_green), 0x1F))
            }
        }
        column.addView(versionChip, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })

        // Карточка «Авторы»
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(ColorUtils.setAlphaComponent(color(R.color.altyn_card_white), 0xEB))
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
            elevation = dp(4).toFloat()
        }
        card.addView(TextView(context).apply {
            text = getString(R.string.about_authors_title)
            inter(20f, 600, R.color.altyn_graphite)
        })
        val names = getString(R.string.about_authors).split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val roles = listOf(getString(R.string.about_role_1), getString(R.string.about_role_2))
        val tones = listOf(intArrayOf(0xFFC9A7EB.toInt(), 0xFFF2A1C4.toInt()), intArrayOf(0xFF8FCBB0.toInt(), 0xFFE8C77A.toInt()))
        names.forEachIndexed { i, name ->
            card.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(14), 0, dp(8))
                addView(TextView(context).apply {
                    text = name.split(" ").mapNotNull { it.firstOrNull()?.toString() }.take(2).joinToString("")
                    gravity = Gravity.CENTER
                    inter(17f, 700, R.color.altyn_graphite)
                    setTextColor(Color.WHITE)
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR, tones[i % tones.size]).apply { shape = GradientDrawable.OVAL }
                }, LinearLayout.LayoutParams(dp(52), dp(52)))
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), 0, 0, 0)
                    addView(TextView(context).apply { text = name; inter(17f, 600, R.color.altyn_graphite) })
                    addView(TextView(context).apply {
                        text = roles.getOrElse(i) { "" }
                        inter(14f, 400, R.color.altyn_field_hint)
                        setPadding(0, dp(2), 0, 0)
                    })
                }, LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
        column.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })

        // О проекте
        val about = TextView(context).apply {
            text = getString(R.string.about_description)
            inter(15f, 400, R.color.altyn_graphite)
            setLineSpacing(0f, 1.15f)
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(ColorUtils.setAlphaComponent(color(R.color.altyn_card_white), 0xE0))
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
        }
        column.addView(about, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        val footer = TextView(context).apply {
            text = getString(R.string.about_made_with)
            gravity = Gravity.CENTER
            inter(13f, 500, R.color.altyn_field_hint)
        }
        column.addView(footer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        // Появление: иконка «выпрыгивает», остальное поднимается по очереди
        icon.scaleX = 0.4f; icon.scaleY = 0.4f; icon.alpha = 0f
        icon.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(150).setDuration(600)
            .setInterpolator(OvershootInterpolator(2.2f)).start()
        listOf<View>(title, tagline, versionChip, card, about, footer).forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = dp(22).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(350L + i * 90L).setDuration(520)
                .setInterpolator(DecelerateInterpolator(2f)).start()
        }
        return root
    }
}

/** Анимированный луг на весь экран: цветы растут и распускаются, кролики прыгают, лепестки летят. */
private class MeadowView(context: Context) : View(context) {

    private class Flower(val x: Float, val y: Float, val height: Float, val size: Float, val delay: Float,
                         val kind: Int, val petal: Int, val center: Int, val phase: Float)
    private class Bunny(var x: Float, val lane: Float, val size: Float, val speed: Float, val hop: Float,
                        val dir: Int, val fur: Int, val shade: Int, val phase: Float)
    private class Petal(var x: Float, var y: Float, val size: Float, val color: Int, val spin: Float, val drift: Float, var angle: Float)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val oval = RectF()
    private val rnd = Random(7)
    private val start = SystemClock.uptimeMillis()
    private var last = 0L
    private val flowers = mutableListOf<Flower>()
    private val bunnies = mutableListOf<Bunny>()
    private val petals = mutableListOf<Petal>()
    private val density = resources.displayMetrics.density

    private val petalColors = intArrayOf(0xFFF6B8CF.toInt(), 0xFFD8C2F2.toInt(), 0xFFFFD6B8.toInt(), 0xFFFFFFFF.toInt(),
        0xFFF2A1C4.toInt(), 0xFFC9A7EB.toInt(), 0xFFFFE7A6.toInt())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        flowers.clear(); bunnies.clear(); petals.clear()
        // Цветы: плотная полоса внизу и редкие кустики по бокам экрана
        val bottom = h.toFloat()
        var i = 0
        var x = -10f * density
        while (x < w + 20 * density) {
            val row = i % 2
            flowers += Flower(x, bottom - row * 26 * density - rnd.nextFloat() * 10 * density,
                (60 + rnd.nextFloat() * 70) * density, (13 + rnd.nextFloat() * 9) * density,
                0.1f + i * 0.07f, rnd.nextInt(3), petalColors[rnd.nextInt(petalColors.size)],
                if (rnd.nextBoolean()) 0xFFF4C24A.toInt() else 0xFFE8A93C.toInt(), rnd.nextFloat() * 6.28f)
            x += (26 + rnd.nextFloat() * 22) * density
            i++
        }
        for (side in listOf(0f, 1f)) repeat(3) { k ->
            val fx = if (side == 0f) (8 + k * 18) * density else w - (8 + k * 18) * density
            val fy = h * (0.3f + k * 0.12f + rnd.nextFloat() * 0.05f)
            flowers += Flower(fx, fy, (34 + rnd.nextFloat() * 20) * density, (10 + rnd.nextFloat() * 5) * density,
                0.9f + k * 0.25f + side * 0.3f, rnd.nextInt(3), petalColors[rnd.nextInt(petalColors.size)], 0xFFF4C24A.toInt(), rnd.nextFloat() * 6.28f)
        }
        // Кролики на разных «дорожках»
        bunnies += Bunny(-40 * density, h - 52 * density, 15 * density, 62 * density, 26 * density, 1, 0xFFFFFFFF.toInt(), 0xFFDDD2C4.toInt(), 0f)
        bunnies += Bunny(w + 60 * density, h - 92 * density, 11 * density, 46 * density, 20 * density, -1, 0xFFF3E1CC.toInt(), 0xFFD9BFA2.toInt(), 0.4f)
        bunnies += Bunny(w * 0.35f, h * 0.19f, 9 * density, 38 * density, 16 * density, 1, 0xFFFFFFFF.toInt(), 0xFFE5DCEB.toInt(), 0.75f)
        repeat(22) {
            petals += Petal(rnd.nextFloat() * w, rnd.nextFloat() * h, (4 + rnd.nextFloat() * 5) * density,
                petalColors[rnd.nextInt(petalColors.size)], (rnd.nextFloat() - 0.5f) * 3f, 0.5f + rnd.nextFloat(), rnd.nextFloat() * 360f)
        }
    }

    private fun smooth(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun backOut(x: Float): Float {
        val t = x.coerceIn(0f, 1f) - 1f
        return 1f + t * t * (2.7f * t + 1.7f)
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0f else min(0.05f, (now - last) / 1000f)
        last = now
        val t = (now - start) / 1000f
        val w = width.toFloat()
        val h = height.toFloat()

        // Мягкое пастельное сияние
        p.shader = RadialGradient(w * 0.2f, h * 0.1f, w * 0.8f, intArrayOf(0x33F2A1C4, 0x00F2A1C4), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.9f, h * 0.55f, w * 0.7f, intArrayOf(0x33C9A7EB, 0x00C9A7EB), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = LinearGradient(0f, h - 140 * density, 0f, h, intArrayOf(0x00A8D5B8, 0x55A8D5B8), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, h - 140 * density, w, h, p)
        p.shader = null

        // Лепестки летят
        petals.forEach { pt ->
            pt.y += (18 + 22 * pt.drift) * density * dt
            pt.x += sin(t * pt.drift + pt.size) * 22 * density * dt + 10 * density * dt
            pt.angle += pt.spin * 60 * dt
            if (pt.y > h + 20 * density) { pt.y = -20 * density; pt.x = rnd.nextFloat() * w }
            if (pt.x > w + 20 * density) pt.x = -20 * density
            c.save()
            c.rotate(pt.angle, pt.x, pt.y)
            p.color = ColorUtils.setAlphaComponent(pt.color, 0xCC)
            oval.set(pt.x - pt.size, pt.y - pt.size * 0.55f, pt.x + pt.size, pt.y + pt.size * 0.55f)
            c.drawOval(oval, p)
            c.restore()
        }

        // Цветы
        flowers.forEach { drawFlower(c, it, t) }

        // Кролики
        bunnies.forEach { b ->
            b.x += b.speed * b.dir * dt
            if (b.dir > 0 && b.x > w + 60 * density) b.x = -60 * density
            if (b.dir < 0 && b.x < -60 * density) b.x = w + 60 * density
            drawBunny(c, b, t)
        }

        if (isAttachedToWindow) postInvalidateOnAnimation()
    }

    private fun drawFlower(c: Canvas, f: Flower, t: Float) {
        val grow = smooth((t - f.delay) / 1.1f)
        if (grow <= 0f) return
        val bloom = backOut((t - f.delay - 0.7f) / 0.7f).coerceAtLeast(0f)
        val sway = sin(t * 1.3f + f.phase) * 5f
        c.save()
        c.rotate(sway, f.x, f.y)
        val topY = f.y - f.height * grow
        // стебель и листик
        stroke.color = 0xFF7DB38F.toInt()
        stroke.strokeWidth = 2.6f * density
        path.reset()
        path.moveTo(f.x, f.y)
        path.quadTo(f.x + 6 * density, f.y - f.height * grow * 0.5f, f.x, topY)
        c.drawPath(path, stroke)
        if (grow > 0.4f) {
            p.color = 0xFF8FC6A0.toInt()
            c.save()
            c.rotate(-35f, f.x + 2 * density, f.y - f.height * 0.35f)
            oval.set(f.x + 2 * density, f.y - f.height * 0.35f - 4 * density, f.x + 2 * density + f.size * 1.2f * grow, f.y - f.height * 0.35f + 4 * density)
            c.drawOval(oval, p)
            c.restore()
        }
        if (bloom > 0f) {
            val s = f.size * bloom
            when (f.kind) {
                0 -> { // ромашка
                    p.color = f.petal
                    for (k in 0 until 8) {
                        c.save()
                        c.rotate(k * 45f + t * 6f, f.x, topY)
                        oval.set(f.x - s * 0.32f, topY - s * 1.05f, f.x + s * 0.32f, topY)
                        c.drawOval(oval, p)
                        c.restore()
                    }
                    p.color = f.center
                    c.drawCircle(f.x, topY, s * 0.38f, p)
                    p.color = 0x66FFFFFF
                    c.drawCircle(f.x - s * 0.1f, topY - s * 0.12f, s * 0.12f, p)
                }
                1 -> { // тюльпан
                    p.shader = LinearGradient(f.x, topY - s, f.x, topY + s * 0.4f,
                        intArrayOf(ColorUtils.blendARGB(f.petal, Color.WHITE, 0.35f), f.petal), null, Shader.TileMode.CLAMP)
                    path.reset()
                    path.moveTo(f.x - s * 0.7f, topY - s * 0.6f)
                    path.lineTo(f.x - s * 0.35f, topY - s * 0.15f)
                    path.lineTo(f.x, topY - s * 0.75f)
                    path.lineTo(f.x + s * 0.35f, topY - s * 0.15f)
                    path.lineTo(f.x + s * 0.7f, topY - s * 0.6f)
                    path.quadTo(f.x + s * 0.75f, topY + s * 0.45f, f.x, topY + s * 0.45f)
                    path.quadTo(f.x - s * 0.75f, topY + s * 0.45f, f.x - s * 0.7f, topY - s * 0.6f)
                    path.close()
                    c.drawPath(path, p)
                    p.shader = null
                }
                else -> { // круглый цветочек-«клевер» из 5 лепестков
                    p.color = f.petal
                    for (k in 0 until 5) {
                        val a = (k / 5f) * 2 * PI.toFloat() + t * 0.2f
                        c.drawCircle(f.x + cos(a) * s * 0.48f, topY + sin(a) * s * 0.48f, s * 0.42f, p)
                    }
                    p.color = Color.WHITE
                    c.drawCircle(f.x, topY, s * 0.3f, p)
                    p.color = f.center
                    c.drawCircle(f.x, topY, s * 0.18f, p)
                }
            }
        }
        c.restore()
    }

    private fun drawBunny(c: Canvas, b: Bunny, t: Float) {
        val s = b.size
        val hopT = ((t * 1.6f + b.phase) % 1f)
        val air = sin(PI.toFloat() * hopT)
        val lift = air * b.hop
        val squash = if (hopT < 0.12f) (1f - hopT / 0.12f) * 0.14f else 0f
        // тень
        p.color = Color.argb((50 * (1 - air * 0.6f)).toInt(), 40, 60, 50)
        oval.set(b.x - 1.6f * s * (1 - air * 0.3f), b.lane - 0.25f * s, b.x + 1.6f * s * (1 - air * 0.3f), b.lane + 0.25f * s)
        c.drawOval(oval, p)

        c.save()
        c.translate(b.x, b.lane - lift)
        c.scale(b.dir.toFloat() * (1 + squash), 1 - squash)
        c.rotate(-air * 8f * (if (hopT < 0.5f) 1f else -0.6f))

        fun fur(cx: Float, cy: Float, rx: Float, ry: Float) {
            p.shader = RadialGradient(cx - rx * 0.35f, cy - ry * 0.4f, max(rx, ry) * 1.4f,
                intArrayOf(Color.WHITE, b.fur, b.shade), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            oval.set(cx - rx, cy - ry, cx + rx, cy + ry)
            c.drawOval(oval, p)
            p.shader = null
        }
        // уши (развеваются в прыжке)
        val earBack = air * 18f + sin(t * 4f + b.phase * 9) * 3f
        for ((ex, base) in listOf(0.3f to -22f, 0.75f to -6f)) {
            c.save()
            c.rotate(base - earBack, ex * s, -2.6f * s)
            fur(ex * s, -3.55f * s, 0.3f * s, 1.0f * s)
            p.color = 0xFFF6BCC8.toInt()
            oval.set(ex * s - 0.13f * s, -4.25f * s, ex * s + 0.13f * s, -2.95f * s)
            c.drawOval(oval, p)
            c.restore()
        }
        fur(-1.45f * s, -1.25f * s, 0.48f * s, 0.48f * s)          // хвостик
        fur(-0.9f * s, -0.4f * s, 0.85f * s, 0.45f * s)            // задняя лапа
        fur(-0.3f * s, -1.2f * s, 1.38f * s, 1.08f * s)            // тело
        fur(0.6f * s, -0.28f * s, 0.38f * s, 0.24f * s)            // передняя лапка
        fur(0.9f * s, -2.1f * s, 0.9f * s, 0.85f * s)              // голова
        // мордочка
        p.color = 0x66F2A1B8
        c.drawCircle(1.25f * s, -1.8f * s, 0.24f * s, p)
        val blink = if ((t + b.phase * 3) % 3.4f < 0.12f) 0.15f else 1f
        p.color = 0xFF2B2320.toInt()
        oval.set(1.08f * s, -2.32f * s * 1f, 1.32f * s, (-2.32f + 0.3f * blink) * s)
        oval.offset(0f, 0.15f * s * (1 - blink))
        c.drawOval(oval, p)
        if (blink > 0.5f) { p.color = Color.WHITE; c.drawCircle(1.16f * s, -2.22f * s, 0.06f * s, p) }
        p.color = 0xFFE88A9C.toInt()
        c.drawCircle(1.72f * s, -1.98f * s, 0.11f * s, p)
        c.restore()
    }
}
