package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

class FavoriteRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val favoritesCollection =
        firestore.collection("favorites")

    // Получение списка ID избранных товаров
    suspend fun getFavoriteIds(buyerId: String): List<String> {
        require(buyerId.isNotBlank()) {
            "Buyer ID cannot be empty"
        }

        val document = favoritesCollection
            .document(buyerId)
            .get()
            .await()

        return document.get("productIds") as? List<String>
            ?: emptyList()
    }

    // Добавление товара в избранное
    suspend fun addFavorite(
        buyerId: String,
        productId: String
    ) {
        require(buyerId.isNotBlank()) {
            "Buyer ID cannot be empty"
        }

        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        val document = favoritesCollection.document(buyerId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)

            val currentIds = snapshot.get("productIds")
                    as? List<String> ?: emptyList()

            if (productId !in currentIds) {
                transaction.set(
                    document,
                    mapOf(
                        "buyerId" to buyerId,
                        "productIds" to (currentIds + productId)
                    )
                )
            }
        }.await()
    }

    // Удаление товара из избранного
    suspend fun removeFavorite(
        buyerId: String,
        productId: String
    ) {
        val document = favoritesCollection.document(buyerId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)

            val currentIds = snapshot.get("productIds")
                    as? List<String> ?: emptyList()

            transaction.set(
                document,
                mapOf(
                    "buyerId" to buyerId,
                    "productIds" to currentIds.filterNot {
                        it == productId
                    }
                )
            )
        }.await()
    }

    // Проверка: находится ли товар в избранном
    suspend fun isFavorite(
        buyerId: String,
        productId: String
    ): Boolean {
        return productId in getFavoriteIds(buyerId)
    }

    // Очистка избранного
    suspend fun clearFavorites(buyerId: String) {
        favoritesCollection
            .document(buyerId)
            .set(
                mapOf(
                    "buyerId" to buyerId,
                    "productIds" to emptyList<String>()
                )
            )
            .await()
    }
}
