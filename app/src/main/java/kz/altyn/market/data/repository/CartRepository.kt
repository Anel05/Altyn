package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Cart
import kz.altyn.market.data.model.CartItem
import kz.altyn.market.data.model.Product

class CartRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private val cartsCollection = firestore.collection("carts")
    private val productsCollection = firestore.collection("products")

    private fun getCurrentUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")
    }

    // Получение корзины текущего пользователя
    suspend fun getCart(buyerId: String): Cart {
        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only access your own cart"
        }

        val document = cartsCollection.document(currentUserId)
            .get()
            .awaitHandled("loading shopping cart")

        return document.toObject(Cart::class.java)
            ?: Cart(buyerId = currentUserId)
    }

    // Добавление товара в корзину
    suspend fun addItem(buyerId: String, item: CartItem) {
        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only update your own cart"
        }

        require(item.productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        require(item.quantity > 0) {
            "Quantity must be greater than zero"
        }

        val productDocument = productsCollection
            .document(item.productId)
            .get()
            .awaitHandled("checking product")

        val product = productDocument.toObject(Product::class.java)
            ?: throw IllegalStateException("Product not found")

        require(product.isActive) {
            "Product is unavailable"
        }

        require(item.quantity <= product.stock) {
            "Not enough stock for ${product.name}"
        }

        // Берём актуальную цену из Firestore
        val verifiedItem = item.copy(
            price = product.price
        )

        updateCart(currentUserId) { items ->

            val existingItem = items.find {
                it.productId == verifiedItem.productId
            }

            if (existingItem != null) {
                val newQuantity =
                    existingItem.quantity + verifiedItem.quantity

                require(newQuantity <= product.stock) {
                    "Not enough stock for ${product.name}"
                }

                items.map {
                    if (it.productId == verifiedItem.productId) {
                        it.copy(
                            quantity = newQuantity,
                            price = product.price
                        )
                    } else {
                        it
                    }
                }
            } else {
                items + verifiedItem
            }
        }
    }

    // Изменение количества товара
    suspend fun updateQuantity(
        buyerId: String,
        productId: String,
        quantity: Int
    ) {
        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only update your own cart"
        }

        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        require(quantity >= 0) {
            "Quantity cannot be negative"
        }

        if (quantity > 0) {
            val document = productsCollection
                .document(productId)
                .get()
                .awaitHandled("checking product")

            val product = document.toObject(Product::class.java)
                ?: throw IllegalStateException("Product not found")

            require(product.isActive) {
                "Product is unavailable"
            }

            require(quantity <= product.stock) {
                "Not enough stock for ${product.name}"
            }
        }

        updateCart(currentUserId) { items ->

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
        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only update your own cart"
        }

        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        updateCart(currentUserId) { items ->
            items.filterNot {
                it.productId == productId
            }
        }
    }

    // Очистка корзины
    suspend fun clearCart(buyerId: String) {
        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only clear your own cart"
        }

        updateCart(currentUserId) {
            emptyList()
        }
    }

    // Подсчёт общей стоимости
    suspend fun calculateTotal(buyerId: String): Double {
        val cart = getCart(buyerId)

        return cart.items.sumOf {
            it.price * it.quantity
        }
    }

    // Обновление корзины через Firestore Transaction
    private suspend fun updateCart(
        buyerId: String,
        update: (List<CartItem>) -> List<CartItem>
    ) {
        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only update your own cart"
        }

        val cartReference = cartsCollection.document(currentUserId)

        firestore.runTransaction { transaction ->

            val snapshot = transaction.get(cartReference)

            val currentCart = snapshot.toObject(Cart::class.java)
                ?: Cart(buyerId = currentUserId)

            require(currentCart.buyerId == currentUserId) {
                "Cart ownership verification failed"
            }

            val updatedCart = currentCart.copy(
                buyerId = currentUserId,
                items = update(currentCart.items),
                updatedAt = System.currentTimeMillis()
            )

            transaction.set(cartReference, updatedCart)

        }.awaitHandled("updating shopping cart")
    }
}
