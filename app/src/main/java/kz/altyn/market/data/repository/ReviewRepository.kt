package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.Review

class ReviewRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val reviewsCollection = firestore.collection("reviews")
    private val ordersCollection = firestore.collection("orders")

    suspend fun addReview(review: Review): String {
        require(review.buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(review.productId.isNotBlank()) { "Product ID cannot be empty" }
        require(review.orderId.isNotBlank()) { "Order ID cannot be empty" }
        require(review.rating in 1..5) { "Rating must be between 1 and 5" }
        require(review.text.isNotBlank()) { "Review text cannot be empty" }

        val reviewId = "${review.orderId}_${review.productId}"
        val reviewReference = reviewsCollection.document(reviewId)
        val orderReference = ordersCollection.document(review.orderId)

        return firestore.runTransaction { transaction ->
            val orderSnapshot = transaction.get(orderReference)
            val order = orderSnapshot.toObject(Order::class.java)
                ?: throw IllegalStateException("Order not found")

            if (order.buyerId != review.buyerId) {
                throw IllegalStateException("You cannot review another user's order")
            }
            if (order.status != "DELIVERED") {
                throw IllegalStateException("You can review only delivered orders")
            }
            if (order.items.none { it.productId == review.productId }) {
                throw IllegalStateException("This product does not belong to the order")
            }
            if (transaction.get(reviewReference).exists()) {
                throw IllegalStateException("You have already reviewed this product")
            }

            transaction.set(
                reviewReference,
                review.copy(reviewId = reviewId, createdAt = System.currentTimeMillis())
            )
            reviewId
        }.awaitHandled("adding product review")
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
