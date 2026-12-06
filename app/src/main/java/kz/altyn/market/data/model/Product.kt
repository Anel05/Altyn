package kz.altyn.market.data.model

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
    val isActive: Boolean = true
)
