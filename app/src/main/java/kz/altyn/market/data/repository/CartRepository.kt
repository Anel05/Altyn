package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Cart
import kz.altyn.market.data.model.CartItem
import kotlinx.coroutines.tasks.await

class CartRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val cartsCollection = firestore.collection("carts")

    // Получение корзины покупателя
    suspend fun getCart(buyerId: String): Cart {
        require(buyerId.isNotBlank()) {
            "Buyer ID cannot be empty"
        }

        val document = cartsCollection
            .document(buyerId)
            .get()
            .await()

        return document.toObject(Cart::class.java)
            ?: Cart(buyerId = buyerId)
    }

    // Добавление товара в корзину
    suspend fun addItem(
        buyerId: String,
        item: CartItem
    ) {
        require(item.quantity > 0) {
            "Quantity must be greater than zero"
        }

        updateCart(buyerId) { items ->
            val existingItem = items.find {
                it.productId == item.productId
            }

            if (existingItem != null) {
                items.map {
                    if (it.productId == item.productId) {
                        it.copy(
                            quantity = it.quantity + item.quantity
                        )
                    } else {
                        it
                    }
                }
            } else {
                items + item
            }
        }
    }

    // Изменение количества товара
    suspend fun updateQuantity(
        buyerId: String,
        productId: String,
        quantity: Int
    ) {
        require(quantity >= 0) {
            "Quantity cannot be negative"
        }

        updateCart(buyerId) { items ->
            if (quantity == 0) {
                items.filterNot {
                    it.productId == productId
                }
            } else {
                items.map {
                    if (it.productId == productId) {
                        it.copy(quantity = quantity)
                    } else {
                        it
                    }
                }
            }
        }
    }

    // Удаление товара из корзины
    suspend fun removeItem(
        buyerId: String,
        productId: String
    ) {
        updateCart(buyerId) { items ->
            items.filterNot {
                it.productId == productId
            }
        }
    }

    // Очистка корзины
    suspend fun clearCart(buyerId: String) {
        updateCart(buyerId) {
            emptyList()
        }
    }

    // Расчёт общей стоимости корзины
    suspend fun calculateTotal(buyerId: String): Double {
        val cart = getCart(buyerId)

        return cart.items.sumOf { item ->
            item.price * item.quantity
        }
    }

    // Обновление корзины через Firestore Transaction
    private suspend fun updateCart(
        buyerId: String,
        update: (List<CartItem>) -> List<CartItem>
    ) {
        require(buyerId.isNotBlank()) {
            "Buyer ID cannot be empty"
        }

        val cartReference = cartsCollection.document(buyerId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(cartReference)

            val currentCart = snapshot.toObject(Cart::class.java)
                ?: Cart(buyerId = buyerId)

            val updatedCart = currentCart.copy(
                buyerId = buyerId,
                items = update(currentCart.items),
                updatedAt = System.currentTimeMillis()
            )

            transaction.set(cartReference, updatedCart)
        }.await()
    }
}
