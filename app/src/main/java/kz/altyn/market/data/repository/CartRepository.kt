package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Cart
import kz.altyn.market.data.model.CartItem

class CartRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val cartsCollection = firestore.collection("carts")

    suspend fun getCart(buyerId: String): Cart {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        val document = cartsCollection.document(buyerId).get()
            .awaitHandled("loading shopping cart")
        return document.toObject(Cart::class.java) ?: Cart(buyerId = buyerId)
    }

    suspend fun addItem(buyerId: String, item: CartItem) {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(item.productId.isNotBlank()) { "Product ID cannot be empty" }
        require(item.quantity > 0) { "Quantity must be greater than zero" }
        require(item.price >= 0.0) { "Item price cannot be negative" }

        updateCart(buyerId) { items ->
            val existingItem = items.find { it.productId == item.productId }
            if (existingItem != null) {
                items.map {
                    if (it.productId == item.productId) it.copy(quantity = it.quantity + item.quantity) else it
                }
            } else items + item
        }
    }

    suspend fun updateQuantity(buyerId: String, productId: String, quantity: Int) {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
        require(quantity >= 0) { "Quantity cannot be negative" }
        updateCart(buyerId) { items ->
            if (quantity == 0) items.filterNot { it.productId == productId }
            else items.map { if (it.productId == productId) it.copy(quantity = quantity) else it }
        }
    }

    suspend fun removeItem(buyerId: String, productId: String) {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
        updateCart(buyerId) { items -> items.filterNot { it.productId == productId } }
    }

    suspend fun clearCart(buyerId: String) {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        updateCart(buyerId) { emptyList() }
    }

    suspend fun calculateTotal(buyerId: String): Double {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        val cart = getCart(buyerId)
        return cart.items.sumOf { it.price * it.quantity }
    }

    private suspend fun updateCart(
        buyerId: String,
        update: (List<CartItem>) -> List<CartItem>
    ) {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        val cartReference = cartsCollection.document(buyerId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(cartReference)
            val currentCart = snapshot.toObject(Cart::class.java) ?: Cart(buyerId = buyerId)
            val updatedCart = currentCart.copy(
                buyerId = buyerId,
                items = update(currentCart.items),
                updatedAt = System.currentTimeMillis()
            )
            transaction.set(cartReference, updatedCart)
        }.awaitHandled("updating shopping cart")
    }
}
