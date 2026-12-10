package kz.altyn.market.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.viewmodel.ShopViewModel
import java.util.Locale
import kotlin.random.Random

/**
 * Окно после добавления в корзину (как в Shop): «Ещё для вас» — товары того же бренда
 * и категории, внизу «В корзине N · сумма» и кнопка оформления.
 */
fun showAddedToCartSheet(host: MainActivity, model: ShopViewModel, added: ShopProduct) {
    val context: Context = host
    val density = context.resources.displayMetrics.density
    fun dp(v: Int) = (v * density).toInt()
    fun color(id: Int) = ContextCompat.getColor(context, id)
    fun TextView.font(size: Float, weight: Int, colorRes: Int) {
        textSize = size
        typeface = ResourcesCompat.getFont(context, R.font.inter)
        setFontVariationSettings("'wght' $weight")
        setTextColor(color(colorRes))
    }

    val dialog = BottomSheetDialog(context)
    val sheet = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            val r = dp(28).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(color(R.color.altyn_card_white))
        }
    }

    // Шапка: заголовок и крестик
    val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(24), dp(22), dp(18), dp(16))
    }
    header.addView(TextView(context).apply {
        text = context.getString(R.string.more_for_you)
        font(22f, 600, R.color.altyn_graphite)
    }, LinearLayout.LayoutParams(0, -2, 1f))
    header.addView(FrameLayout(context).apply {
        setBackgroundResource(R.drawable.bg_soft_circle)
        contentDescription = context.getString(R.string.close)
        addView(TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            font(16f, 600, R.color.altyn_graphite)
        }, FrameLayout.LayoutParams(-1, -1))
        setOnClickListener { dialog.dismiss() }
    }, LinearLayout.LayoutParams(dp(44), dp(44)))
    sheet.addView(header)
    sheet.addView(View(context).apply { setBackgroundColor(color(R.color.altyn_card_border)) }, LinearLayout.LayoutParams(-1, dp(1)))

    // Подборка: сначала тот же бренд, потом та же категория, без товаров из корзины.
    val candidates = model.products.filter { it.id != added.id && !model.isInCart(it) && it.stock > 0 }
    val suggestions = (candidates.filter { it.storeId == added.storeId && added.storeId.isNotBlank() } +
        candidates.filter { it.category == added.category } +
        model.recommendedProducts(candidates))
        .distinctBy { it.id }
        .take(6)

    if (suggestions.isNotEmpty()) {
        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(8))
        }
        val cell = (context.resources.displayMetrics.widthPixels - dp(40) - dp(14)) / 2
        suggestions.chunked(2).forEachIndexed { rowIndex, pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { i, product ->
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setOnClickListener {
                        dialog.dismiss()
                        host.openProduct(product.id)
                    }
                }
                val photo = FrameLayout(context).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(22).toFloat()
                        setColor(color(R.color.altyn_tab_track))
                    }
                    clipToOutline = true
                    contentDescription = product.name
                }
                photo.addView(TextView(context).apply {
                    text = product.emoji
                    gravity = Gravity.CENTER
                    textSize = 30f
                    setTextColor(color(R.color.altyn_sage_green))
                }, FrameLayout.LayoutParams(-1, -1))
                product.imageUrl?.takeIf(String::isNotBlank)?.let { url ->
                    val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                    photo.addView(image, FrameLayout.LayoutParams(-1, -1))
                    ProductImageLoader.load(image, url)
                }
                photo.addView(ImageView(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color(R.color.altyn_icon_scrim))
                    }
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setColorFilter(Color.WHITE)
                    fun render(saved: Boolean) {
                        setImageResource(if (saved) R.drawable.ic_fill_heart else R.drawable.ic_line_heart)
                        contentDescription = context.getString(if (saved) R.string.unsave_item else R.string.save_item)
                    }
                    render(product.id in model.favorites)
                    setOnClickListener { render(model.toggleFavorite(product)) }
                }, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(10), dp(10)) })
                card.addView(photo, LinearLayout.LayoutParams(-1, cell))
                card.addView(TextView(context).apply {
                    text = product.name
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    font(15f, 500, R.color.altyn_graphite)
                    setPadding(dp(4), dp(10), dp(4), 0)
                })
                card.addView(TextView(context).apply {
                    text = product.price
                    font(15f, 600, R.color.altyn_graphite)
                    setPadding(dp(4), dp(2), dp(4), 0)
                })
                row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i == 0) marginEnd = dp(7) else marginStart = dp(7)
                })
            }
            if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(7) })
            grid.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (rowIndex > 0) topMargin = dp(18) })
        }
        val maxHeight = (context.resources.displayMetrics.heightPixels * 0.5f).toInt()
        sheet.addView(object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            addView(grid)
        }, LinearLayout.LayoutParams(-1, -2))
        sheet.addView(View(context).apply { setBackgroundColor(color(R.color.altyn_card_border)) }, LinearLayout.LayoutParams(-1, dp(1)))
    }

    // Низ: что в корзине и кнопка оформления
    val footer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(24), dp(18), dp(24), 0)
    }
    val summary = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    val titleRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    titleRow.addView(TextView(context).apply {
        text = context.getString(R.string.in_your_cart)
        font(19f, 600, R.color.altyn_graphite)
    })
    titleRow.addView(TextView(context).apply {
        text = model.getCartItemCount().toString()
        gravity = Gravity.CENTER
        font(13f, 600, R.color.altyn_graphite)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color(R.color.altyn_tab_track))
        }
    }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(8) })
    summary.addView(titleRow)
    summary.addView(TextView(context).apply {
        text = "%,d".format(Locale.US, model.cartTotal()).replace(',', ' ') + " ₸"
        font(17f, 400, R.color.altyn_field_hint)
        setPadding(0, dp(2), 0, 0)
    })
    footer.addView(summary, LinearLayout.LayoutParams(0, -2, 1f))
    footer.addView(FrameLayout(context).apply {
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(color(R.color.altyn_tab_track))
        }
        clipToOutline = true
        contentDescription = added.name
        added.imageUrl?.takeIf(String::isNotBlank)?.let { url ->
            val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            addView(image, FrameLayout.LayoutParams(-1, -1))
            ProductImageLoader.load(image, url)
        }
    }, LinearLayout.LayoutParams(dp(64), dp(64)))
    sheet.addView(footer)

    sheet.addView(MaterialButton(context).apply {
        text = context.getString(R.string.to_checkout)
        isAllCaps = false
        textSize = 17f
        insetTop = 0
        insetBottom = 0
        cornerRadius = dp(30)
        setTextColor(Color.WHITE)
        backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF1F4D3A.toInt())
        setOnClickListener {
            dialog.dismiss()
            host.openCheckout()
        }
    }, LinearLayout.LayoutParams(-1, dp(58)).apply { setMargins(dp(24), dp(18), dp(24), dp(10)) })
    sheet.addView(TextView(context).apply {
        text = context.getString(R.string.open_cart)
        gravity = Gravity.CENTER
        font(15f, 500, R.color.altyn_forest_green)
        setPadding(0, dp(8), 0, dp(22))
        setOnClickListener {
            dialog.dismiss()
            host.navigateToTab(R.id.nav_bag)
        }
    }, LinearLayout.LayoutParams(-1, -2))

    dialog.setContentView(sheet)
    // Прозрачный фон контейнера, чтобы были видны скруглённые углы.
    dialog.setOnShowListener {
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.setBackgroundColor(Color.TRANSPARENT)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
    }
    dialog.show()
}

/**
 * Падающий снег для фона корзины. Рисуется сам, без библиотек;
 * анимация останавливается, когда экран закрыт.
 */
class SnowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Flake(var x: Float, var y: Float, val radius: Float, val speed: Float, val drift: Float, var phase: Float, val alpha: Int)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.altyn_snow)
    }
    private val baseAlpha = Color.alpha(paint.color)
    private val flakes = mutableListOf<Flake>()
    private var lastFrame = 0L

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w == 0 || h == 0) return
        val density = resources.displayMetrics.density
        flakes.clear()
        repeat(FLAKES) {
            flakes += Flake(
                x = Random.nextFloat() * w,
                y = Random.nextFloat() * h,
                radius = (1.2f + Random.nextFloat() * 2.8f) * density,
                speed = (18f + Random.nextFloat() * 42f) * density,
                drift = (6f + Random.nextFloat() * 14f) * density,
                phase = Random.nextFloat() * 6.28f,
                alpha = (baseAlpha * (0.45f + Random.nextFloat() * 0.55f)).toInt()
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)
        lastFrame = now
        flakes.forEach { f ->
            f.y += f.speed * dt
            f.phase += dt * 1.2f
            if (f.y - f.radius > height) {
                f.y = -f.radius
                f.x = Random.nextFloat() * width
            }
            paint.alpha = f.alpha
            canvas.drawCircle(f.x + kotlin.math.sin(f.phase) * f.drift, f.y, f.radius, paint)
        }
        if (isAttachedToWindow && windowVisibility == VISIBLE) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrame = 0L
        postInvalidateOnAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            lastFrame = 0L
            postInvalidateOnAnimation()
        }
    }

    companion object {
        private const val FLAKES = 70
    }
}
