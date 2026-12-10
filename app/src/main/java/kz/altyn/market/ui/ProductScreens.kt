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


/** Подпись категории на языке интерфейса (данные категорий хранятся по-русски). */
private fun Fragment.categoryLabelL10n(label: String): String = when (label) {
    "Красота" -> getString(R.string.cat_beauty)
    "Дом" -> getString(R.string.cat_home)
    "Стиль" -> getString(R.string.cat_style)
    "Подарки" -> getString(R.string.cat_gifts)
    "Украшения" -> getString(R.string.cat_jewelry)
    "Для детей" -> getString(R.string.cat_kids)
    "Спорт" -> getString(R.string.cat_sport)
    "Еда" -> getString(R.string.cat_food)
    else -> label
}
