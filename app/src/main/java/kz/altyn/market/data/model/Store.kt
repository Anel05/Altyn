package kz.altyn.market.data.model

data class Store(
    val storeId: String = "",
    val ownerId: String = "",
    val name: String = "",
    val description: String = "",
    val logoUrl: String = "",
    val rating: Double = 0.0,
    val reviewCount: Int = 0
)
