package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.Review

class ReviewRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance("me-central2")
) {
    private val reviewsCollection = firestore.collection("reviews")
    private val ordersCollection = firestore.collection("orders")

    suspend fun addReview(review: Review): String {
        require(review.buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(review.productId.isNotBlank()) { "Product ID cannot be empty" }
        require(review.orderId.isNotBlank()) { "Order ID cannot be empty" }
        require(review.rating in 1..5) { "Rating must be between 1 and 5" }
        require(review.text.isNotBlank()) { "Review text cannot be empty" }

        val result = functions.getHttpsCallable("createReview").call(mapOf(
            "orderId" to review.orderId,
            "productId" to review.productId,
            "rating" to review.rating,
            "text" to review.text.trim()
        )).await()
        @Suppress("UNCHECKED_CAST")
        val payload = result.data as? Map<String, Any?>
        return payload?.get("reviewId") as? String ?: "${review.orderId}_${review.productId}"
    }

    suspend fun getProductReviews(productId: String): List<Review> {
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
        val snapshot = reviewsCollection.whereEqualTo("productId", productId)
            .get().awaitHandled("loading product reviews")
        return snapshot.documents.mapNotNull { it.toObject(Review::class.java) }
    }

    suspend fun getBuyerReviews(buyerId: String): List<Review> {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        val snapshot = reviewsCollection.whereEqualTo("buyerId", buyerId)
            .get().awaitHandled("loading buyer reviews")
        return snapshot.documents.mapNotNull { it.toObject(Review::class.java) }
    }

    suspend fun calculateAverageRating(productId: String): Double {
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
        val reviews = getProductReviews(productId)
        return if (reviews.isEmpty()) 0.0 else reviews.map { it.rating }.average()
    }
}
