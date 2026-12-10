package kz.altyn.market.data.model

data class Review(
    val reviewId: String = "",
    val productId: String = "",
    val buyerId: String = "",
    val orderId: String = "",
    val rating: Int = 5,
    val text: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
