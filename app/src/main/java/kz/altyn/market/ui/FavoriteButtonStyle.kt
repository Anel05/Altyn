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
    button.contentDescription = if (selected) "Убрать из избранного" else "В избранное"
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
