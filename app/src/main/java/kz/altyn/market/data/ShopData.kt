
package kz.altyn.market.data

data class ShopProduct(
    val id: Int,
    val brand: String,
    val name: String,
    val price: String,
    val emoji: String,
    val category: String,
    val badge: String,
    val palette: Int,

    // Firebase / Firestore
    val firestoreId: String = "",
    val imageUrl: String? = null,
    val imageUrls: List<String> = emptyList(),
    val storeId: String = "",
    val storeLogoUrl: String = "",
    val storeCoverUrl: String = "",
    val storeAccentColor: String = "",
    val storeCountry: String = "",
    val storeVerified: Boolean = false,
    val storeStories: List<String> = emptyList(),

    // Расширенные данные товара
    val rating: Double = 0.0,
    val reviewCount: Int = 0,
    val orderCount: Int = 0,
    val createdAt: Long = 0L,
    val storeRating: Double = 0.0,
    val storeReviewCount: Int = 0,
    val oldPrice: String? = null,
    val description: String =
        "Создано с заботой казахстанским брендом. Подробности о составе и уходе можно уточнить у продавца.",
    val features: List<Pair<String, String>> = listOf(
        "Бренд" to "Локальный",
        "Происхождение" to "Казахстан",
        "Материал" to "Натуральный"
    ),
    val seller: String = brand,
    val stock: Int = 8,
    val isNew: Boolean = false
)

object ShopData {

    val categories = listOf(
        Triple("Красота", "✿", "#E8B9AD"),
        Triple("Дом", "⌂", "#C9D6BE"),
        Triple("Стиль", "◇", "#DDC9B0"),
        Triple("Подарки", "✧", "#D9C9DD"),
        Triple("Украшения", "♢", "#E9D8A8"),
        Triple("Для детей", "☼", "#BFD6D5"),
        Triple("Спорт", "✦", "#CCD4E8"),
        Triple("Еда", "❋", "#E7C7A9")
    )

}
