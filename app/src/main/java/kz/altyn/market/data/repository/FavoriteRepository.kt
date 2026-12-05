package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore

class FavoriteRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val favoritesCollection = firestore.collection("favorites")

    suspend fun getFavoriteIds(buyerId: String): List<String> {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }

        val document = favoritesCollection.document(buyerId)
            .get()
            .awaitHandled("loading favorite products")

        return (document.get("productIds") as? List<*>)
            ?.filterIsInstance<String>()
            ?: emptyList()
    }

    suspend fun addFavorite(buyerId: String, productId: String) {
        validateIds(buyerId, productId)
        val document = favoritesCollection.document(buyerId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)
            val currentIds = (snapshot.get("productIds") as? List<*>)
                ?.filterIsInstance<String>()
                ?: emptyList()

            if (productId !in currentIds) {
                transaction.set(
                    document,
                    mapOf("buyerId" to buyerId, "productIds" to (currentIds + productId))
                )
            }
        }.awaitHandled("adding a favorite product")
    }

    suspend fun removeFavorite(buyerId: String, productId: String) {
        validateIds(buyerId, productId)
        val document = favoritesCollection.document(buyerId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)
            val currentIds = (snapshot.get("productIds") as? List<*>)
                ?.filterIsInstance<String>()
                ?: emptyList()

            transaction.set(
                document,
                mapOf(
                    "buyerId" to buyerId,
                    "productIds" to currentIds.filterNot { it == productId }
                )
            )
        }.awaitHandled("removing a favorite product")
    }

    suspend fun isFavorite(buyerId: String, productId: String): Boolean {
        validateIds(buyerId, productId)
        return productId in getFavoriteIds(buyerId)
    }

    suspend fun clearFavorites(buyerId: String) {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        favoritesCollection.document(buyerId)
            .set(mapOf("buyerId" to buyerId, "productIds" to emptyList<String>()))
            .awaitHandled("clearing favorite products")
    }

    private fun validateIds(buyerId: String, productId: String) {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
    }
}
