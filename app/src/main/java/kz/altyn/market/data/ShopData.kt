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
    val firestoreId: String = "",
    val imageUrl: String? = null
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
        ShopProduct(1, "ARU HOME", "Чашка ручной работы", "8 900 ₸", "☕", "Дом", "ХИТ", 0),
        ShopProduct(2, "SÄULE BEAUTY", "Масло для лица, 30 мл", "12 500 ₸", "✿", "Красота", "−15%", 1),
        ShopProduct(3, "QAZAQ JEWELRY", "Серьги-тұмар", "18 000 ₸", "♢", "Украшения", "НОВИНКА", 2),
        ShopProduct(4, "KÖRPE", "Мягкий плед из хлопка", "16 900 ₸", "▤", "Дом", "ВЫБОР", 3),
        ShopProduct(5, "JAS STYLE", "Шарф из шерсти мериноса", "21 500 ₸", "◈", "Стиль", "НОВИНКА", 4),
        ShopProduct(6, "TAMYR", "Подарочный набор чая", "7 400 ₸", "❋", "Подарки", "−10%", 5),
        ShopProduct(7, "AIMAI", "Крем для рук с облепихой", "4 800 ₸", "❀", "Красота", "ХИТ", 1),
        ShopProduct(8, "OYU STUDIO", "Керамическая ваза", "14 200 ₸", "◉", "Дом", "ВЫБОР", 0)
    )
}
