package kz.altyn.market.data.model

data class Order(
    val orderId: String = "",
    val buyerId: String = "",
    val sellerId: String = "",
    val items: List<OrderItem> = emptyList(),
    val total: Double = 0.0,
    val address: String = "",
    val status: String = "PENDING",
    val createdAt: Long = System.currentTimeMillis()
)
