package kz.altyn.market.data.model

data class Order(
    val orderId: String = "",
    val buyerId: String = "",
    val sellerId: String = "",
    val items: List<OrderItem> = emptyList(),
    val total: Double = 0.0,
    val address: String = "",
    val status: String = "PENDING",
    val createdAt: Long = System.currentTimeMillis(),
    // Доставка и оплата (коды, а не русские строки). Пусто у старых заказов.
    val deliveryMethod: String = "",   // COURIER | PICKUP
    val deliveryFee: Double = 0.0,
    val paymentMethod: String = "",    // CARD | CASH_ON_DELIVERY
    val itemsTotal: Double = 0.0       // сумма товаров без доставки; total = itemsTotal + deliveryFee
)
