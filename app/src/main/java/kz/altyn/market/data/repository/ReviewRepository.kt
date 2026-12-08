
package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.Review

class ReviewRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val reviews = firestore.collection("reviews")
    private val orders = firestore.collection("orders")

    private fun currentUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")

    suspend fun addReview(review: Review): String {
        val uid = currentUserId()

        require(review.buyerId == uid) {
            "You can only submit reviews for yourself"
        }
        require(review.productId.isNotBlank()) { "Product ID cannot be empty" }
        require(review.orderId.isNotBlank()) { "Order ID cannot be empty" }
        require(review.rating in 1..5) { "Rating must be between 1 and 5" }
        require(review.text.isNotBlank()) { "Review text cannot be empty" }
        require(review.text.trim().length <= 2000) {
            "Review text is too long"
        }

        val orderSnapshot = orders.document(review.orderId)
            .get()
            .awaitHandled("checking order for review")

        val order = orderSnapshot.toObject(Order::class.java)
            ?: throw IllegalStateException("Order not found")

        require(order.buyerId == uid) {
            "This order does not belong to you"
        }
        require(order.status == "DELIVERED") {
            "You can review only delivered orders"
        }
        require(order.items.any { it.productId == review.productId }) {
            "This product is not included in the order"
        }

        val reviewId = "${review.orderId}_${review.productId}"
        val reviewRef = reviews.document(reviewId)

        firestore.runTransaction { tx ->
            val existing = tx.get(reviewRef)
            require(!existing.exists()) {
                "You have already reviewed this product in this order"
            }

            val savedReview = review.copy(
                reviewId = reviewId,
                buyerId = uid,
                text = review.text.trim(),
                createdAt = System.currentTimeMillis()
            )

            tx.set(reviewRef, savedReview)
        }.awaitHandled("creating review")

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
