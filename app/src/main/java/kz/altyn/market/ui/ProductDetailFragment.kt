package kz.altyn.market.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.viewmodel.ShopViewModel

class ProductDetailFragment : Fragment() {
    private val model: ShopViewModel by activityViewModels()
    private val productId by lazy { requireArguments().getInt(ARG_ID) }
    private val ctx get() = requireContext()

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val product = model.products.firstOrNull { it.id == productId } ?: model.products.first()
        val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(18), ctx.dp(12), ctx.dp(18), ctx.dp(32)); setBackgroundColor(Color.WHITE) }
        val scroll = ScrollView(ctx).apply { clipToPadding = false; setBackgroundColor(Color.WHITE); addView(page) }

        // Seller header, matching the reference placement above the image gallery.
        val sellerHeader = horizontal()
        sellerHeader.addView(action("‹", 44) { parentFragmentManager.popBackStack() })
        sellerHeader.addView(label(product.seller.take(1), 18, true).apply {
            gravity = Gravity.CENTER
            background = oval(Color.rgb(248, 248, 248), Color.rgb(222, 222, 222))
            layoutParams = LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48)).apply { marginStart = ctx.dp(8); marginEnd = ctx.dp(11) }
        })
        val sellerCopy = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        sellerCopy.addView(label(product.seller, 17, true))
        sellerCopy.addView(label("${product.rating} ★  ·  ${if (product.rating >= 4.8) "630K" else "148"} отзывов", 13, true).apply { setTextColor(detailMuted); setPadding(0, ctx.dp(2), 0, 0) })
        sellerHeader.addView(sellerCopy)
        sellerHeader.addView(label("•••", 20, true).apply { setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(3), ctx.dp(8)) })
        page.addView(sellerHeader)

        // Large, swipeable image area with a discreet page indicator.
        val gallery = FrameLayout(ctx).apply {
            background = rounded(Color.rgb(247, 247, 247), 25, Color.rgb(225, 225, 225))
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(365)).apply { topMargin = ctx.dp(13) }
        }
        val image = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE; contentDescription = product.name; setPadding(ctx.dp(10), ctx.dp(10), ctx.dp(10), ctx.dp(10)) }
        val photos = listOf(detailProductImage(product.category), R.drawable.category_style, R.drawable.category_home)
        var photoIndex = 0
        CatalogImageLoader.into(image, photos[photoIndex])
        gallery.addView(image, FrameLayout.LayoutParams(-1, -1))
        val indicator = label("1 / ${photos.size}", 12, true).apply {
            setTextColor(Color.WHITE); background = pill(); setPadding(ctx.dp(12), ctx.dp(7), ctx.dp(12), ctx.dp(7))
            layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ctx.dp(13) }
        }
        gallery.addView(indicator)
        val gesture = android.view.GestureDetector(ctx, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent) = true
            override fun onFling(a: android.view.MotionEvent?, b: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
                if (a != null && kotlin.math.abs(a.x - b.x) > ctx.dp(45) && kotlin.math.abs(vx) > kotlin.math.abs(vy)) {
                    photoIndex = (photoIndex + if (a.x > b.x) 1 else photos.lastIndex) % photos.size
                    CatalogImageLoader.into(image, photos[photoIndex]); indicator.text = "${photoIndex + 1} / ${photos.size}"
                    return true
                }
                return false
            }
        })
        gallery.setOnTouchListener { _, event -> gesture.onTouchEvent(event) }
        page.addView(gallery)

        // Name, save/share actions, rating and social proof.
        val titleRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, ctx.dp(15), 0, 0) }
        titleRow.addView(label(product.name, 23, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        val favorite = action(if (product.id in model.favorites) "♥" else "♡", 46) {}
        favorite.setOnClickListener { favorite.text = if (model.toggleFavorite(product)) "♥" else "♡" }
        titleRow.addView(favorite)
        titleRow.addView(action("↗", 46) { Toast.makeText(ctx, "Поделиться товаром", Toast.LENGTH_SHORT).show() })
        page.addView(titleRow)
        page.addView(label("★★★★★  ${product.rating}   ·   ${if (product.rating >= 4.8) "148" else "24"} отзывов   ›", 15, true).apply {
            setTextColor(Color.rgb(214, 177, 43)); setPadding(0, ctx.dp(5), 0, ctx.dp(11))
        })
        page.addView(label("1K+ покупок за последний месяц", 13, true).apply {
            background = rounded(Color.rgb(244, 244, 245), 18)
            setPadding(ctx.dp(12), ctx.dp(7), ctx.dp(12), ctx.dp(7))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = ctx.dp(15) }
        })

        // Current and previous price, variant selector and quantity.
        val prices = horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, ctx.dp(15)) }
        prices.addView(label(product.price, 27, true))
        product.oldPrice?.let { old ->
            prices.addView(label("  $old", 15, false).apply { paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG; setTextColor(detailMuted) })
            prices.addView(label("  ${product.badge}", 13, true).apply { setTextColor(detailMuted) })
        }
        page.addView(prices)
        page.addView(label("Вариант", 15, true).apply { setPadding(0, 0, 0, ctx.dp(8)) })
        val variants = horizontal().apply { setPadding(0, 0, 0, ctx.dp(16)) }
        variants.addView(action("Стандартный", 43) {})
        page.addView(variants)
        page.addView(label("Количество", 15, true).apply { setPadding(0, 0, 0, ctx.dp(7)) })
        var quantity = 1
        val amount = label("1", 18, true).apply { gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        val quantityBox = horizontal().apply {
            background = rounded(Color.WHITE, 25, Color.rgb(226, 226, 226)); setPadding(ctx.dp(9), ctx.dp(3), ctx.dp(9), ctx.dp(3))
            layoutParams = LinearLayout.LayoutParams(ctx.dp(150), ctx.dp(49)).apply { bottomMargin = ctx.dp(19) }
        }
        quantityBox.addView(action("−", 40) { if (quantity > 1) amount.text = (--quantity).toString() })
        quantityBox.addView(amount)
        quantityBox.addView(action("+", 40) { if (quantity < product.stock) amount.text = (++quantity).toString() })
        page.addView(quantityBox)

        // Primary purchase actions.
        page.addView(MaterialButton(ctx).apply {
            text = "Добавить в корзину"; setBackgroundColor(Color.rgb(91, 54, 231)); setTextColor(Color.WHITE); cornerRadius = ctx.dp(40)
            layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(58)).apply { bottomMargin = ctx.dp(9) }
            setOnClickListener {
                repeat(quantity) { model.addToCart(product) }
                (activity as? MainActivity)?.refreshCartBadge()
                Toast.makeText(ctx, "Добавили в корзину", Toast.LENGTH_SHORT).show()
            }
        })
        page.addView(MaterialButton(ctx).apply {
            text = "Купить сейчас"; setBackgroundColor(Color.rgb(17, 17, 17)); setTextColor(Color.WHITE); cornerRadius = ctx.dp(40)
            layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(58)).apply { bottomMargin = ctx.dp(23) }
            setOnClickListener { Toast.makeText(ctx, "Оформление заказа будет доступно позже", Toast.LENGTH_SHORT).show() }
        })

        page.addView(label("Описание", 22, true).apply { setPadding(0, 0, 0, ctx.dp(7)) })
        page.addView(label(product.description, 16, false).apply { maxLines = 5; setTextColor(Color.rgb(69, 69, 69)) })
        page.addView(label("Характеристики", 22, true).apply { setPadding(0, ctx.dp(20), 0, ctx.dp(7)) })
        product.features.forEach { (key, value) ->
            val spec = horizontal().apply { setPadding(0, ctx.dp(10), 0, ctx.dp(10)) }
            spec.addView(label(key, 15, false).apply { setTextColor(detailMuted); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            spec.addView(label(value, 15, true)); page.addView(spec)
        }

        page.addView(label("Отзывы", 22, true).apply { setPadding(0, ctx.dp(20), 0, ctx.dp(9)) })
        val reviews = cardContainer()
        val reviewRow = horizontal().apply { setPadding(ctx.dp(16), ctx.dp(15), ctx.dp(16), ctx.dp(15)) }
        val ratingBlock = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(ctx.dp(100), -2) }
        ratingBlock.addView(label(product.rating.toString(), 40, true))
        ratingBlock.addView(label("★★★★★", 18, true).apply { setTextColor(Color.rgb(214, 177, 43)) })
        ratingBlock.addView(label("148 оценок", 12, false).apply { setTextColor(detailMuted) })
        reviewRow.addView(ratingBlock)
        val bars = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        listOf(0.9f, 0.15f, 0.06f, 0.03f, 0.02f).forEachIndexed { index, fill ->
            val line = horizontal().apply { setPadding(0, ctx.dp(3), 0, ctx.dp(3)) }
            line.addView(label("${5 - index}", 12, true).apply { layoutParams = LinearLayout.LayoutParams(ctx.dp(18), -2) })
            val track = FrameLayout(ctx).apply { background = rounded(Color.rgb(242, 242, 244), 8); layoutParams = LinearLayout.LayoutParams(0, ctx.dp(9), 1f).apply { gravity = Gravity.CENTER_VERTICAL } }
            track.addView(View(ctx).apply { background = rounded(Color.BLACK, 8); layoutParams = FrameLayout.LayoutParams((ctx.resources.displayMetrics.widthPixels * 0.42f * fill).toInt(), -1) })
            line.addView(track); bars.addView(line)
        }
        reviewRow.addView(bars); reviews.addView(reviewRow); page.addView(reviews)

        page.addView(label("Доставка и возврат", 22, true).apply { setPadding(0, ctx.dp(20), 0, ctx.dp(9)) })
        val delivery = cardContainer()
        val deliveryCopy = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(17), ctx.dp(16), ctx.dp(17), ctx.dp(16)) }
        deliveryCopy.addView(label("Возврат и обмен          Доставка", 15, true))
        deliveryCopy.addView(label("Бесплатная доставка от 20 000 ₸\nСрок и условия зависят от региона.", 14, false).apply { setTextColor(detailMuted); setPadding(0, ctx.dp(12), 0, 0) })
        deliveryCopy.addView(label("↗  Посетить магазин ${product.seller}", 15, true).apply { setPadding(0, ctx.dp(15), 0, 0) })
        delivery.addView(deliveryCopy); page.addView(delivery)
        page.addView(label("В наличии: ${product.stock} шт.", 14, true).apply { setTextColor(detailForest); setPadding(0, ctx.dp(14), 0, ctx.dp(8)) })
        page.addView(MaterialButton(ctx).apply {
            text = if (product.id in model.compared) "Убрать из сравнения" else "Добавить к сравнению"
            setOnClickListener {
                val added = model.toggleCompare(product)
                if (!added && product.id !in model.compared) Toast.makeText(ctx, "Можно сравнить не больше 3 товаров", Toast.LENGTH_SHORT).show()
                else text = if (added) "Убрать из сравнения" else "Добавить к сравнению"
            }
        }, LinearLayout.LayoutParams(-1, ctx.dp(50)).apply { topMargin = ctx.dp(10) })

        page.addView(label("Вам также понравится", 22, true).apply { setPadding(0, ctx.dp(23), 0, ctx.dp(10)) })
        val relatedScroll = android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false }
        val related = horizontal()
        model.products.filter { it.id != product.id }.take(5).forEach { suggested ->
            val item = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(9))
                background = rounded(Color.rgb(247, 247, 247), 19)
                layoutParams = LinearLayout.LayoutParams(ctx.dp(164), -2).apply { marginEnd = ctx.dp(10) }
                setOnClickListener { (activity as? MainActivity)?.openProduct(suggested.id) }
            }
            val thumb = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = suggested.name; layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(128)) }
            CatalogImageLoader.into(thumb, detailProductImage(suggested.category)); item.addView(thumb)
            item.addView(label(suggested.name, 13, true).apply { maxLines = 2; setPadding(0, ctx.dp(8), 0, ctx.dp(3)) })
            item.addView(label(suggested.price, 14, true)); related.addView(item)
        }
        relatedScroll.addView(related); page.addView(relatedScroll)
        return scroll
    }

    private fun horizontal() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun label(value: String, size: Int, bold: Boolean) = TextView(ctx).apply {
        text = value; textSize = size.toFloat(); setTextColor(Color.rgb(54, 54, 54)); typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    private fun action(value: String, height: Int, onClick: () -> Unit) = TextView(ctx).apply {
        text = value; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.BLACK)
        background = rounded(Color.WHITE, 30, Color.rgb(230, 230, 230)); setPadding(ctx.dp(10), 0, ctx.dp(10), 0)
        layoutParams = LinearLayout.LayoutParams(-2, ctx.dp(height)).apply { marginEnd = ctx.dp(7) }
        setOnClickListener { onClick() }
    }
    private fun cardContainer() = MaterialCardView(ctx).apply {
        radius = ctx.dp(23).toFloat(); cardElevation = ctx.dp(1).toFloat(); strokeWidth = ctx.dp(1); strokeColor = Color.rgb(229, 229, 229)
        setCardBackgroundColor(Color.WHITE); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ctx.dp(4) }
    }
    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = ctx.dp(radius).toFloat(); stroke?.let { setStroke(ctx.dp(1), it) }
    }
    private fun oval(color: Int, stroke: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(ctx.dp(1), stroke) }
    private fun pill() = GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = ctx.dp(20).toFloat() }

    companion object {
        private const val ARG_ID = "product_id"
        fun create(id: Int) = ProductDetailFragment().apply { arguments = Bundle().apply { putInt(ARG_ID, id) } }
    }
}

private val detailMuted = Color.rgb(111, 111, 111)
private val detailForest = Color.rgb(31, 77, 58)
private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
private fun detailProductImage(category: String): Int = when (category) {
    "Красота" -> R.drawable.category_beauty
    "Дом", "Еда", "Для детей" -> R.drawable.category_home
    "Стиль", "Украшения", "Спорт" -> R.drawable.category_style
    else -> R.drawable.category_gifts
}
