package kz.altyn.market.data.model

data class Cart(
    val buyerId: String = "",
    val items: List<CartItem> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)
