package kz.altyn.market.data.model

import com.google.firebase.firestore.PropertyName

data class Product(
    val productId: String = "",
    val sellerId: String = "",
    val storeId: String = "",
    val name: String = "",
    val description: String = "",
    val price: Double = 0.0,
    val oldPrice: Double? = null,
    val stock: Int = 0,
    val categoryId: String = "",
    val images: List<String> = emptyList(),
    val rating: Double = 0.0,
    val reviewCount: Int = 0,
    val orderCount: Int = 0,
    val createdAt: Long = 0L,
    // Характеристики, которые заполняет продавец: [{ "name": "Материал", "value": "Хлопок" }, …] (до 12).
    val specs: List<Map<String, String>> = emptyList(),

    @get:PropertyName("isActive")
    @set:PropertyName("isActive")
    var isActive: Boolean = true
)
