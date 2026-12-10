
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
            ?: throw IllegalStateException("Пользователь не авторизован")
    }

    private fun checkOwner(buyerId: String): String {
        val uid = getCurrentUserId()

        require(buyerId == uid) {
            "Можно изменять только собственную корзину"
        }

        return uid
    }

    // Получение корзины текущего пользователя
    suspend fun getCart(buyerId: String): Cart {
        val uid = checkOwner(buyerId)

        val snapshot = cartsCollection
            .document(uid)
            .get()
            .awaitHandled("loading shopping cart")

        return snapshot.toObject(Cart::class.java)
            ?: Cart(buyerId = uid)
    }

    /**
     * Первичная синхронизация локальной корзины с Firestore.
     *
     * Если товар уже есть в обеих корзинах,
     * берём большее количество, а не складываем его.
     * Повторная синхронизация не удваивает товары.
     */
    suspend fun mergeLocalCart(
        buyerId: String,
        localItems: List<CartItem>
    ): Cart {
        val uid = checkOwner(buyerId)
        val remoteCart = getCart(uid)

        val quantities = mutableMapOf<String, Int>()

        remoteCart.items.forEach { item ->
            if (item.productId.isNotBlank() && item.quantity > 0) {
                quantities[item.productId] = maxOf(
                    quantities[item.productId] ?: 0,
                    item.quantity
                )
            }
        }

        localItems.forEach { item ->
            require(item.productId.isNotBlank()) {
                "Product ID cannot be empty"
            }

            require(item.quantity > 0) {
                "Quantity must be greater than zero"
            }

            quantities[item.productId] = maxOf(
                quantities[item.productId] ?: 0,
                item.quantity
            )
        }

        val verifiedItems = quantities.map { (productId, quantity) ->
            createVerifiedCartItem(productId, quantity)
        }

        return saveCart(uid, verifiedItems)
    }

    /**
     * Полная замена содержимого корзины.
     * Используется после добавления, изменения количества
     * или удаления товара.
     */
    suspend fun replaceCart(
        buyerId: String,
        items: List<CartItem>
    ): Cart {
        val uid = checkOwner(buyerId)

        val aggregatedItems = items
            .groupBy { it.productId }
            .map { (productId, groupedItems) ->
                require(productId.isNotBlank()) {
                    "Product ID cannot be empty"
                }

                val quantity = groupedItems.sumOf { it.quantity }

                require(quantity > 0) {
                    "Quantity must be greater than zero"
                }

                productId to quantity
            }

        val verifiedItems = aggregatedItems.map { (productId, quantity) ->
            createVerifiedCartItem(productId, quantity)
        }

        return saveCart(uid, verifiedItems)
    }

    // Проверка товара и получение актуальных данных из Firestore
    private suspend fun createVerifiedCartItem(
        productId: String,
        quantity: Int
    ): CartItem {
        val snapshot = productsCollection
            .document(productId)
            .get()
            .awaitHandled("checking product")

        val product = snapshot.toObject(Product::class.java)
            ?: throw IllegalStateException("Товар $productId не найден")

        require(product.isActive) {
            "Товар ${product.name} недоступен"
        }

        require(quantity <= product.stock) {
            "Недостаточно товара ${product.name} на складе"
        }

        return CartItem(
            productId = productId,
            sellerId = product.sellerId,
            storeId = product.storeId,
            name = product.name,
            price = product.price,
            quantity = quantity,
            imageUrl = product.images.firstOrNull().orEmpty()
        )
    }

    // Сохранение корзины в Firestore
    private suspend fun saveCart(
        buyerId: String,
        items: List<CartItem>
    ): Cart {
        val uid = checkOwner(buyerId)

        val cart = Cart(
            buyerId = uid,
            items = items,
            updatedAt = System.currentTimeMillis()
        )

        cartsCollection
            .document(uid)
            .set(cart)
            .awaitHandled("saving shopping cart")

        return cart
    }

    // Добавление товара
    suspend fun addItem(
        buyerId: String,
        item: CartItem
    ) {
        val uid = checkOwner(buyerId)

        require(item.productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        require(item.quantity > 0) {
            "Quantity must be greater than zero"
        }

        val currentCart = getCart(uid)

        val existingItem = currentCart.items.find {
            it.productId == item.productId
        }

        val newQuantity = (existingItem?.quantity ?: 0) + item.quantity

        val verifiedItem = createVerifiedCartItem(
            item.productId,
            newQuantity
        )

        val updatedItems = currentCart.items
            .filterNot { it.productId == item.productId } + verifiedItem

        saveCart(uid, updatedItems)
    }

    // Изменение количества товара. Ноль означает удаление.
    suspend fun updateQuantity(
        buyerId: String,
        productId: String,
        quantity: Int
    ) {
        val uid = checkOwner(buyerId)

        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        require(quantity >= 0) {
            "Quantity cannot be negative"
        }

        val currentCart = getCart(uid)

        val updatedItems = if (quantity == 0) {
            currentCart.items.filterNot {
                it.productId == productId
            }
        } else {
            val verifiedItem = createVerifiedCartItem(
                productId,
                quantity
            )

            currentCart.items
                .filterNot { it.productId == productId } + verifiedItem
        }

        saveCart(uid, updatedItems)
    }

    // Удаление товара
    suspend fun removeItem(
        buyerId: String,
        productId: String
    ) {
        val uid = checkOwner(buyerId)

        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        val currentCart = getCart(uid)

        val updatedItems = currentCart.items.filterNot {
            it.productId == productId
        }

        saveCart(uid, updatedItems)
    }

    // Очистка корзины
    suspend fun clearCart(buyerId: String) {
        val uid = checkOwner(buyerId)
        saveCart(uid, emptyList())
    }

    // Подсчёт общей стоимости по данным Firestore
    suspend fun calculateTotal(buyerId: String): Double {
        val currentCart = getCart(buyerId)

        return currentCart.items.sumOf {
            it.price * it.quantity
        }
    }
}
