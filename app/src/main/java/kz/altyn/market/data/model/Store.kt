package kz.altyn.market.data.model

import com.google.firebase.firestore.PropertyName

data class Store(
    val storeId: String = "",
    val ownerId: String = "",
    val name: String = "",
    val description: String = "",
    val logoUrl: String = "",
    val rating: Double = 0.0,
    val reviewCount: Int = 0,
    val coverUrl: String = "",       // обложка магазина (Cloudinary URL)
    val accentColor: String = "",    // HEX, например "#1F4D3A"
    val country: String = "",        // ISO-код страны: "KZ", "TR", "KR"…
    val stories: List<String> = emptyList(), // URL фото или видео для сторис магазина (до 20)

    // «Проверенный бренд». Ставится вручную в консоли Firebase, продавец менять не может.
    @get:PropertyName("isVerified")
    @set:PropertyName("isVerified")
    var isVerified: Boolean = false
)
