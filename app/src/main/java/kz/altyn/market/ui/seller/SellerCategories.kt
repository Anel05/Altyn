package kz.altyn.market.ui.seller

import android.content.Context
import kz.altyn.market.R

/**
 * Категории в Seller Studio.
 *
 * Продавец видит названия на языке интерфейса (cat_* из strings.xml),
 * а в Firestore сохраняется код: beauty, home, style, gifts, jewelry, kids, sport, food.
 * ShopViewModel.categoryLabel понимает и коды, и старые русские названия.
 */
object SellerCategories {

    private val options = listOf(
        "beauty" to R.string.cat_beauty,
        "home" to R.string.cat_home,
        "style" to R.string.cat_style,
        "gifts" to R.string.cat_gifts,
        "jewelry" to R.string.cat_jewelry,
        "kids" to R.string.cat_kids,
        "sport" to R.string.cat_sport,
        "food" to R.string.cat_food
    )

    // Товары, сохранённые раньше с русским названием категории
    private val legacyRussian = mapOf(
        "красота" to "beauty",
        "дом" to "home",
        "стиль" to "style",
        "подарки" to "gifts",
        "украшения" to "jewelry",
        "для детей" to "kids",
        "спорт" to "sport",
        "еда" to "food"
    )

    /** Код категории для categoryId (код или старое русское название), либо null. */
    fun normalize(categoryId: String): String? {
        val value = categoryId.trim().lowercase()
        return options.firstOrNull { it.first == value }?.first ?: legacyRussian[value]
    }

    /** Подписи для выпадающего списка, в порядке ShopData.categories. */
    fun labels(context: Context): List<String> = options.map { context.getString(it.second) }

    /** Подпись категории на языке интерфейса. Неизвестную категорию показываем как есть. */
    fun label(context: Context, categoryId: String): String {
        val code = normalize(categoryId) ?: return categoryId
        return context.getString(options.first { it.first == code }.second)
    }

    /** Код по подписи из списка (на любом языке интерфейса), либо null. */
    fun codeForLabel(context: Context, label: String): String? {
        val value = label.trim()
        if (value.isEmpty()) return null
        options.firstOrNull { context.getString(it.second).equals(value, ignoreCase = true) }
            ?.let { return it.first }
        return normalize(value)
    }
}
