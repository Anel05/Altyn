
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

    // Расширенные данные товара
    val rating: Double = 4.7,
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

    val products = listOf(
        ShopProduct(
            1, "ARU HOME", "Чашка ручной работы",
            "8 900 ₸", "☕", "Дом", "ХИТ", 0
        ),
        ShopProduct(
            2, "SÄULE BEAUTY", "Масло для лица, 30 мл",
            "12 500 ₸", "✿", "Красота", "−15%", 1,
            oldPrice = "14 700 ₸"
        ),
        ShopProduct(
            3, "QAZAQ JEWELRY", "Серьги-тұмар",
            "18 000 ₸", "♢", "Украшения", "НОВИНКА", 2
        ),
        ShopProduct(
            4, "KÖRPE", "Мягкий плед из хлопка",
            "16 900 ₸", "▤", "Дом", "ВЫБОР", 3
        ),
        ShopProduct(
            5, "JAS STYLE", "Шарф из шерсти мериноса",
            "21 500 ₸", "◈", "Стиль", "НОВИНКА", 4
        ),
        ShopProduct(
            6, "TAMYR", "Подарочный набор чая",
            "7 400 ₸", "❋", "Подарки", "−10%", 5,
            oldPrice = "8 200 ₸"
        ),
        ShopProduct(
            7, "AIMAI", "Крем для рук с облепихой",
            "4 800 ₸", "❀", "Красота", "ХИТ", 1
        ),
        ShopProduct(
            8, "OYU STUDIO", "Керамическая ваза",
            "14 200 ₸", "◉", "Дом", "ВЫБОР", 0
        ),
        ShopProduct(
            9, "KÖRPE", "Набор льняных салфеток",
            "6 900 ₸", "▧", "Дом", "НОВИНКА", 3,
            rating = 4.9,
            isNew = true
        ),
        ShopProduct(
            10, "TAMYR", "Алматинский сбор трав",
            "5 600 ₸", "❋", "Подарки", "ХИТ", 5,
            rating = 4.8
        ),
        ShopProduct(
            11, "SÄULE BEAUTY", "Бальзам для губ",
            "3 900 ₸", "✿", "Красота", "НОВИНКА", 1,
            rating = 4.6,
            isNew = true
        ),
        ShopProduct(
            12, "QAZAQ JEWELRY", "Кулон с орнаментом",
            "24 000 ₸", "♢", "Украшения", "ВЫБОР", 2,
            rating = 4.9
        ),
        ShopProduct(
            13, "JAS STYLE", "Шапка из мериноса",
            "11 500 ₸", "◈", "Стиль", "НОВИНКА", 4,
            rating = 4.7,
            isNew = true
        ),
        ShopProduct(
            14, "ARU HOME", "Поднос из дерева",
            "9 800 ₸", "⌂", "Дом", "ХИТ", 0,
            rating = 4.5
        ),
        ShopProduct(
            15, "BALAPAN", "Мягкая игрушка",
            "7 200 ₸", "☼", "Для детей", "НОВИНКА", 5,
            rating = 4.8,
            isNew = true
        )
    )
}
