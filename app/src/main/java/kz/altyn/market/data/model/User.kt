package kz.altyn.market.data.model

data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val role: String = "BUYER",
    val photoUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
