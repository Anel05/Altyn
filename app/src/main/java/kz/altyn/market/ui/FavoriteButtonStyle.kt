package kz.altyn.market.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import androidx.core.content.ContextCompat
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct

fun styleFavoriteButton(button: TextView, selected: Boolean) {
    val density = button.resources.displayMetrics.density
    button.text = if (selected) "♥" else "♡"
    button.textSize = 21f
    button.gravity = android.view.Gravity.CENTER
    button.layoutParams?.let { params ->
        if (params.height > 0) params.width = params.height
        button.layoutParams = params
    }
    button.setTextColor(ContextCompat.getColor(button.context, if (selected) R.color.altyn_forest_green else R.color.altyn_graphite))
    button.contentDescription = button.context.getString(if (selected) R.string.fav_remove else R.string.fav_add)
    button.background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.WHITE)
        setStroke((density).toInt().coerceAtLeast(1), ContextCompat.getColor(button.context, R.color.altyn_card_border))
    }
}

fun ratingStars(rating: Double): String {
    val filled = kotlin.math.round(rating).toInt().coerceIn(0, 5)
    return "★".repeat(filled) + "☆".repeat(5 - filled)
}

fun productRatingSummary(product: ShopProduct): String =
    if (product.reviewCount <= 0) "Нет оценок"
    else "${ratingStars(product.rating)}  ${"%.1f".format(java.util.Locale.forLanguageTag("ru"), product.rating)} · ${product.reviewCount} ${reviewWord(product.reviewCount)}"

/** Рейтинг товара на языке интерфейса: «★★★★☆  4,5 · 12 отзывов» / «… 12 пікір» / «… 12 reviews». */
fun productRatingSummary(context: android.content.Context, product: ShopProduct): String =
    if (product.reviewCount <= 0) context.getString(R.string.no_ratings)
    else "${ratingStars(product.rating)}  ${"%.1f".format(java.util.Locale.forLanguageTag("ru"), product.rating)} · " +
        context.resources.getQuantityString(R.plurals.reviews, product.reviewCount, product.reviewCount)

fun reviewWord(count: Int): String {
    val mod100 = count % 100
    val mod10 = count % 10
    return when {
        mod100 in 11..14 -> "отзывов"
        mod10 == 1 -> "отзыв"
        mod10 in 2..4 -> "отзыва"
        else -> "отзывов"
    }
}
