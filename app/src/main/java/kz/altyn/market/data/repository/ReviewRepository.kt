package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.Review
import kotlinx.coroutines.tasks.await

class ReviewRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val reviewsCollection =
        firestore.collection("reviews")

    private val ordersCollection =
        firestore.collection("orders")

    // Добавление отзыва
    suspend fun addReview(review: Review): String {

        require(review.buyerId.isNotBlank()) {
            "Buyer ID cannot be empty"
        }

        require(review.productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        require(review.orderId.isNotBlank()) {
            "Order ID cannot be empty"
        }

        require(review.rating in 1..5) {
            "Rating must be between 1 and 5"
        }

        require(review.text.isNotBlank()) {
            "Review text cannot be empty"
        }

        // Один отзыв на товар в рамках одного заказа
        val reviewId = "${review.orderId}_${review.productId}"

        val reviewReference =
            reviewsCollection.document(reviewId)

        val orderReference =
            ordersCollection.document(review.orderId)

        return firestore.runTransaction { transaction ->

            // Проверяем заказ
            val orderSnapshot =
                transaction.get(orderReference)

            val order = orderSnapshot.toObject(Order::class.java)
                ?: throw IllegalStateException("Order not found")

            // Проверяем владельца заказа
            if (order.buyerId != review.buyerId) {
                throw IllegalStateException(
                    "You cannot review another user's order"
                )
            }

            // Проверяем статус заказа
            if (order.status != "DELIVERED") {
                throw IllegalStateException(
                    "You can review only delivered orders"
                )
            }

            // Проверяем наличие товара в заказе
            val productExists = order.items.any {
                it.productId == review.productId
            }

            if (!productExists) {
                throw IllegalStateException(
                    "This product does not belong to the order"
                )
            }

            // Проверяем, не оставлен ли отзыв ранее
            val existingReview =
                transaction.get(reviewReference)

            if (existingReview.exists()) {
                throw IllegalStateException(
                    "You have already reviewed this product"
                )
            }

            val newReview = review.copy(
                reviewId = reviewId,
                createdAt = System.currentTimeMillis()
            )

            transaction.set(reviewReference, newReview)

            reviewId
        }.await()
    }

    // Получение отзывов о товаре
    suspend fun getProductReviews(
        productId: String
    ): List<Review> {

        val snapshot = reviewsCollection
            .whereEqualTo("productId", productId)
            .get()
            .await()

        return snapshot.documents.mapNotNull {
            it.toObject(Review::class.java)
        }
    }

    // Получение отзывов конкретного покупателя
    suspend fun getBuyerReviews(
        buyerId: String
    ): List<Review> {

        val snapshot = reviewsCollection
            .whereEqualTo("buyerId", buyerId)
            .get()
            .await()

        return snapshot.documents.mapNotNull {
            it.toObject(Review::class.java)
        }
    }

    // Расчёт среднего рейтинга товара
    suspend fun calculateAverageRating(
        productId: String
    ): Double {

        val reviews = getProductReviews(productId)

        if (reviews.isEmpty()) {
            return 0.0
        }

        return reviews.map { it.rating }.average()
    }
}
