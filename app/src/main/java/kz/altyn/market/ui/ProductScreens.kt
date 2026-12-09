package kz.altyn.market.ui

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
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.viewmodel.ShopViewModel

private val ink = Color.rgb(43, 46, 44)
private val muted = Color.rgb(107, 113, 109)
private val forest = Color.rgb(31, 77, 58)
private val paper = Color.rgb(250, 247, 242)
private fun View.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
private fun android.content.Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
private fun Fragment.dp(value: Int) = requireContext().dp(value)

private class LegacyProductDetailFragment : Fragment() {
    private val model: ShopViewModel by activityViewModels()
    private val productId by lazy { requireArguments().getInt(ARG_ID) }

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val product = model.products.firstOrNull { it.id == productId } ?: model.products.first()
        val scroll = ScrollView(requireContext()).apply { setBackgroundColor(paper); clipToPadding = false }
        val page = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(30)) }
        scroll.addView(page)
        val top = row()
        top.addView(action("‹", 48) { parentFragmentManager.popBackStack() })
        top.addView(label("Товар", 19, true).apply { gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        val favorite = action(if (product.id in model.favorites) "♥" else "♡", 48) {}
        styleFavoriteButton(favorite, product.id in model.favorites)
        favorite.setOnClickListener { styleFavoriteButton(favorite, model.toggleFavorite(product)) }
        top.addView(favorite)
        page.addView(top)
        val gallery = FrameLayout(requireContext()).apply {
            background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(Color.WHITE) }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(-1, dp(340)).apply { topMargin = dp(16) }
        }
        val photo = ImageView(requireContext()).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = product.name }
        val galleryImages = product.imageUrls.filter(String::isNotBlank)
            .ifEmpty { listOfNotNull(product.imageUrl?.takeIf(String::isNotBlank)) }
        var galleryIndex = 0
        if (galleryImages.isNotEmpty()) ProductImageLoader.load(photo, galleryImages[galleryIndex])
        gallery.addView(photo, FrameLayout.LayoutParams(-1, -1))
        if (galleryImages.isEmpty()) {
            gallery.addView(label("Фото продавца появится здесь", 14, false).apply {
                gravity = Gravity.CENTER
                setTextColor(muted)
            }, FrameLayout.LayoutParams(-1, -1))
        }
        val galleryIndicator = if (galleryImages.size > 1) label("1 / ${galleryImages.size}", 12, true).apply {
            setTextColor(Color.WHITE); background = pill(); setPadding(dp(12), dp(7), dp(12), dp(7))
            layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(14) }
        } else null
        galleryIndicator?.let { gallery.addView(it) }
        val swipe = android.view.GestureDetector(requireContext(), object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: android.view.MotionEvent) = true
            override fun onFling(start: android.view.MotionEvent?, end: android.view.MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (start != null && galleryImages.size > 1 && kotlin.math.abs(start.x - end.x) > requireContext().dp(45) && kotlin.math.abs(velocityX) > kotlin.math.abs(velocityY)) {
                    galleryIndex = (galleryIndex + if (start.x > end.x) 1 else galleryImages.lastIndex).rem(galleryImages.size)
                    ProductImageLoader.load(photo, galleryImages[galleryIndex])
                    galleryIndicator?.text = "${galleryIndex + 1} / ${galleryImages.size}"
                    return true
                }
                return false
            }
        })
        gallery.setOnTouchListener { _, event -> swipe.onTouchEvent(event) }
        page.addView(gallery)
        page.addView(label(product.brand, 12, true).apply { setTextColor(muted); setPadding(0, dp(19), 0, dp(4)) })
        page.addView(label(product.name, 25, true))
        page.addView(label(productRatingSummary(product), 15, false).apply { setTextColor(if (product.reviewCount > 0) Color.rgb(185, 145, 40) else muted); setPadding(0, dp(8), 0, dp(13)) })
        val prices = row()
        prices.addView(label(product.price, 24, true).apply { setTextColor(forest) })
        product.oldPrice?.let { prices.addView(label("  $it", 15, false).apply { paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG; setTextColor(muted); gravity = Gravity.CENTER_VERTICAL }) }
        page.addView(prices)
        page.addView(label("Описание", 19, true).apply { setPadding(0, dp(22), 0, dp(7)) })
        page.addView(label(product.description, 15, false).apply { setTextColor(muted) })
        page.addView(label("Характеристики", 19, true).apply { setPadding(0, dp(22), 0, dp(8)) })
        product.features.forEach { (key, value) ->
            val line = row().apply { setPadding(0, dp(9), 0, dp(9)) }
            line.addView(label(key, 14, false).apply { setTextColor(muted); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            line.addView(label(value, 14, true)); page.addView(line)
        }
        page.addView(label("Продавец", 19, true).apply { setPadding(0, dp(18), 0, dp(6)) })
        page.addView(label("${product.seller}   ·   ★ ${product.rating}", 15, false).apply { setTextColor(muted) })
        page.addView(label("В наличии: ${product.stock} шт.", 14, true).apply { setTextColor(forest); setPadding(0, dp(14), 0, dp(12)) })
        val actions = row()
        val compare = MaterialButton(requireContext()).apply {
            text = if (product.id in model.compared) "В сравнении" else "Сравнить"
            setOnClickListener {
                val added = model.toggleCompare(product)
                if (!added && product.id !in model.compared) Toast.makeText(context, "Можно сравнить не больше 3 товаров", Toast.LENGTH_SHORT).show()
                else text = if (added) "В сравнении" else "Сравнить"
            }
        }
        actions.addView(compare, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) })
        val add = MaterialButton(requireContext()).apply {
            text = "В корзину"
            setBackgroundColor(forest); setTextColor(Color.WHITE)
            setOnClickListener { model.addToCart(product); (activity as? MainActivity)?.refreshCartBadge(); Toast.makeText(context, "Добавили в корзину", Toast.LENGTH_SHORT).show() }
        }
        actions.addView(add, LinearLayout.LayoutParams(0, dp(52), 1f))
        page.addView(actions)
        return scroll
    }

    companion object {
        private const val ARG_ID = "product_id"
        fun create(id: Int) = ProductDetailFragment().apply { arguments = Bundle().apply { putInt(ARG_ID, id) } }
    }
}

class SavedProductsFragment : Fragment() {
    private val model: ShopViewModel by activityViewModels()
    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val page = basePage("Избранное")
        val title = page.getChildAt(0) as? TextView
        val header = row()
        header.addView(action("‹", 44) { parentFragmentManager.popBackStack() })
        header.addView(label("Избранное", 26, true).apply { setPadding(dp(8), 0, 0, dp(16)) })
        page.removeView(title)
        page.addView(header, 0)
        val list = productListPage("", model.products.filter { it.id in model.favorites }, "Нажмите ♡ на карточке, чтобы сохранить понравившиеся товары.") { product -> model.toggleFavorite(product); (activity as? MainActivity)?.openFavorites() } as LinearLayout
        while (list.childCount > 0) { val child = list.getChildAt(0); list.removeViewAt(0); if (child !is TextView || child.text.isNotBlank()) page.addView(child) }
        return page
    }
}

class CompareProductsFragment : Fragment() {
    private val model: ShopViewModel by activityViewModels()
    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val page = basePage("Сравнение")
        val selected = model.products.filter { it.id in model.compared }
        if (selected.isEmpty()) page.addView(label("Добавьте товары кнопкой «Сравнить» в карточке товара. Можно выбрать до трёх.", 15, false).apply { setTextColor(muted) })
        else {
            val scroll = android.widget.HorizontalScrollView(requireContext()).apply { isHorizontalScrollBarEnabled = false }
            val columns = row()
            selected.forEach { product ->
                val col = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(8))
                    layoutParams = LinearLayout.LayoutParams(dp(190), -2)
                    background = rounded(Color.WHITE, 20)
                }
                val image = ImageView(requireContext()).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = product.name; layoutParams = LinearLayout.LayoutParams(-1, dp(155)) }
                product.imageUrl?.takeIf(String::isNotBlank)?.let { ProductImageLoader.load(image, it) }
                col.addView(image)
                listOf(product.name to true, "Цена   ${product.price}" to true, "Рейтинг   ${productRatingSummary(product)}" to false, "Категория   ${product.category}" to false, "Продавец   ${product.seller}" to false, "Остаток   ${product.stock} шт." to false).forEach { (value, bold) ->
                    col.addView(label(value, if (bold) 14 else 12, bold).apply { setPadding(0, dp(9), 0, dp(3)) })
                }
                col.addView(action("Убрать из сравнения", 42) { model.removeFromCompare(product); (activity as? MainActivity)?.openCompare() })
                columns.addView(col)
            }
            scroll.addView(columns); page.addView(scroll)
        }
        return page
    }
}

private fun Fragment.productListPage(title: String, products: List<ShopProduct>, empty: String, onFavorite: (ShopProduct) -> Unit): View {
    val page = basePage(title)
    if (products.isEmpty()) page.addView(label(empty, 15, false).apply { setTextColor(muted) })
    products.chunked(2).forEach { pair ->
        val gridRow = row()
        pair.forEach { product ->
            val card = layoutInflater.inflate(R.layout.item_product, gridRow, false)
            val art = card.findViewById<FrameLayout>(R.id.product_art)
            val photo = card.findViewById<ImageView>(R.id.product_photo)
            product.imageUrl?.takeIf(String::isNotBlank)?.let { ProductImageLoader.load(photo, it) }
            card.findViewById<TextView>(R.id.product_brand).text = product.brand
            card.findViewById<TextView>(R.id.product_name).text = product.name
            card.findViewById<TextView>(R.id.product_rating).apply {
                text = productRatingSummary(product)
                setTextColor(if (product.reviewCount > 0) ContextCompat.getColor(requireContext(), R.color.altyn_gold) else muted)
            }
            card.findViewById<TextView>(R.id.product_price).text = product.price
            card.findViewById<TextView>(R.id.product_favorite).apply {
                styleFavoriteButton(this, true)
                setOnClickListener { onFavorite(product) }
            }
            card.findViewById<MaterialButton>(R.id.product_add).apply { visibility = View.VISIBLE; text = "Подробнее"; setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) } }
            card.setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
            gridRow.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        }
        if (pair.size == 1) gridRow.addView(View(requireContext()), LinearLayout.LayoutParams(0, 1, 1f))
        page.addView(gridRow)
    }
    return page
}

private fun Fragment.basePage(title: String): LinearLayout = LinearLayout(requireContext()).apply {
    orientation = LinearLayout.VERTICAL; setBackgroundColor(paper)
    setPadding(dp(20), dp(22), dp(20), dp(100))
    addView(label(title, 28, true).apply { setPadding(0, 0, 0, dp(18)) })
}

private fun Fragment.label(value: String, size: Int, bold: Boolean) = TextView(requireContext()).apply {
    text = value; textSize = size.toFloat(); setTextColor(ink); typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
}
private fun Fragment.row() = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
private fun Fragment.action(textValue: String, height: Int, click: () -> Unit) = TextView(requireContext()).apply {
    text = textValue; textSize = 16f; gravity = Gravity.CENTER; setTextColor(forest)
    background = rounded(Color.WHITE, 24); setOnClickListener { click() }
    layoutParams = LinearLayout.LayoutParams(-2, dp(height)).apply { setMargins(0, 0, dp(6), 0) }
    setPadding(dp(12), 0, dp(12), 0)
}
private fun Fragment.rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
private fun Fragment.pill() = GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = dp(20).toFloat() }

