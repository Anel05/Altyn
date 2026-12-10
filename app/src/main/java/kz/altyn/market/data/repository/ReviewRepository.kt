
package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Review

class ReviewRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val reviews = firestore.collection("reviews")

    private fun currentUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")

    /**
     * Отзыв (вариант B, без Cloud Functions). Одна транзакция:
     * проверяет, что заказ доставлен и содержит товар, создаёт reviews/{orderId}_{productId}
     * и пересчитывает rating и reviewCount у товара и магазина.
     * Правила Firestore проверяют то же самое.
     */
    suspend fun addReview(review: Review): String {
        val uid = currentUserId()
        require(review.buyerId == uid) { "You can only submit reviews for yourself" }
        require(review.productId.isNotBlank()) { "Product ID cannot be empty" }
        require(review.orderId.isNotBlank()) { "Order ID cannot be empty" }
        require(review.rating in 1..5) { "Rating must be between 1 and 5" }
        val text = review.text.trim()
        require(text.isNotEmpty()) { "Review text cannot be empty" }
        require(text.length <= 2000) { "Review text is too long" }

        val reviewId = "${review.orderId}_${review.productId}"
        val reviewRef = reviews.document(reviewId)
        val orderRef = firestore.collection("orders").document(review.orderId)
        val productRef = firestore.collection("products").document(review.productId)

        firestore.runTransaction { tx ->
            val order = tx.get(orderRef)
            check(order.exists() && order.getString("buyerId") == uid) {
                "This order does not belong to you"
            }
            check(order.getString("status") == "DELIVERED") {
                "You can review only delivered orders"
            }
            val inOrder = (order.get("items") as? List<*>).orEmpty().any {
                (it as? Map<*, *>)?.get("productId") == review.productId
            }
            check(inOrder) { "The product is not part of this order" }

            check(!tx.get(reviewRef).exists()) {
                "You already reviewed this product for this order"
            }

            val product = tx.get(productRef)
            check(product.exists()) { "Product not found" }
            val storeId = product.getString("storeId").orEmpty()
            check(storeId.isNotBlank()) { "Product has no valid store" }

            val storeRef = firestore.collection("stores").document(storeId)
            val store = tx.get(storeRef)
            check(store.exists()) { "Store not found" }

            val productCount = (product.getLong("reviewCount") ?: 0L).toInt()
            val productRating = product.getDouble("rating") ?: 0.0
            val newProductCount = productCount + 1
            val newProductRating =
                (productRating * productCount + review.rating) / newProductCount

            val storeCount = (store.getLong("reviewCount") ?: 0L).toInt()
            val storeRating = store.getDouble("rating") ?: 0.0
            val newStoreCount = storeCount + 1
            val newStoreRating =
                (storeRating * storeCount + review.rating) / newStoreCount

            tx.set(
                reviewRef,
                mapOf(
                    "reviewId" to reviewId,
                    "orderId" to review.orderId,
                    "productId" to review.productId,
                    "buyerId" to uid,
                    "rating" to review.rating,
                    "text" to text,
                    "createdAt" to System.currentTimeMillis()
                )
            )
            tx.update(
                productRef,
                mapOf(
                    "rating" to newProductRating,
                    "reviewCount" to newProductCount,
                    "lastReviewId" to reviewId
                )
            )
            tx.update(
                storeRef,
                mapOf(
                    "rating" to newStoreRating,
                    "reviewCount" to newStoreCount,
                    "lastReviewId" to reviewId
                )
            )
            null
        }.awaitHandled("submitting review")

        return reviewId
    }

    suspend fun getProductReviews(productId: String): List<Review> {
        require(productId.isNotBlank()) { "Product ID cannot be empty" }

        val snapshot = reviews
            .whereEqualTo("productId", productId)
            .get()
            .awaitHandled("loading product reviews")

        return snapshot.documents.mapNotNull {
            it.toObject(Review::class.java)
        }.sortedByDescending { it.createdAt }
    }

    suspend fun getBuyerReviews(buyerId: String): List<Review> {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(buyerId == currentUserId()) {
            "You can only view your own reviews"
        }

        val snapshot = reviews
            .whereEqualTo("buyerId", buyerId)
            .get()
            .awaitHandled("loading buyer reviews")

        return snapshot.documents.mapNotNull {
            it.toObject(Review::class.java)
        }.sortedByDescending { it.createdAt }
    }

    suspend fun calculateAverageRating(productId: String): Double {
        val productReviews = getProductReviews(productId)
        return if (productReviews.isEmpty()) {
            0.0
        } else {
            productReviews.map { it.rating }.average()
        }
    }
}
