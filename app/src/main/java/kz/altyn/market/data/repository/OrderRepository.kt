package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Cart
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.OrderItem
import kz.altyn.market.data.model.Product

class OrderRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private val cartsCollection = firestore.collection("carts")
    private val productsCollection = firestore.collection("products")
    private val ordersCollection = firestore.collection("orders")
    private val storesCollection = firestore.collection("stores")

    private fun getCurrentUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")
    }

    // Создание заказов из корзины через Firestore Transaction
    suspend fun createOrders(
        buyerId: String,
        address: String
    ): List<Order> {

        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only create orders for yourself"
        }

        require(address.isNotBlank()) {
            "Delivery address cannot be empty"
        }

        val cartReference = cartsCollection.document(currentUserId)

        return firestore.runTransaction { transaction ->

            // Получаем корзину
            val cartSnapshot = transaction.get(cartReference)

            val cart = cartSnapshot.toObject(Cart::class.java)
                ?: throw IllegalStateException("Cart not found")

            require(cart.buyerId == currentUserId) {
                "Cart ownership verification failed"
            }

            require(cart.items.isNotEmpty()) {
                "Cart is empty"
            }

            // Объединяем повторяющиеся товары
            val aggregatedItems = cart.items
                .groupBy { it.productId }
                .map { (productId, items) ->

                    require(productId.isNotBlank()) {
                        "Invalid product ID"
                    }

                    val quantity = items.sumOf { it.quantity }

                    require(quantity > 0) {
                        "Invalid product quantity"
                    }

                    items.first().copy(quantity = quantity)
                }

            // Получаем товары и проверяем наличие
            val productSnapshots = aggregatedItems.map { item ->

                val productReference =
                    productsCollection.document(item.productId)

                val snapshot = transaction.get(productReference)

                val product = snapshot.toObject(Product::class.java)
                    ?: throw IllegalStateException(
                        "Product ${item.productId} not found"
                    )

                require(product.productId == item.productId) {
                    "Invalid product ID"
                }

                require(product.isActive) {
                    "Product ${product.name} is unavailable"
                }

                require(product.stock >= item.quantity) {
                    "Not enough stock for ${product.name}"
                }

                require(product.sellerId.isNotBlank()) {
                    "Product seller ID cannot be empty"
                }

                require(product.storeId == product.sellerId) {
                    "Invalid product store ownership"
                }

                Triple(productReference, product, item.quantity)
            }

            // Проверяем магазины продавцов
            val sellerIds = productSnapshots
                .map { it.second.sellerId }
                .distinct()

            sellerIds.forEach { sellerId ->

                val storeReference = storesCollection.document(sellerId)
                val storeSnapshot = transaction.get(storeReference)

                require(storeSnapshot.exists()) {
                    "Store for seller $sellerId does not exist"
                }

                require(storeSnapshot.getString("ownerId") == sellerId) {
                    "Store ownership verification failed"
                }

                require(storeSnapshot.getString("storeId") == sellerId) {
                    "Invalid store ID"
                }
            }

            // Разделяем товары по продавцам
            val productsBySeller = productSnapshots.groupBy {
                it.second.sellerId
            }

            val createdOrders = mutableListOf<Order>()

            productsBySeller.forEach { (sellerId, sellerProducts) ->

                val orderItems = sellerProducts.map { (_, product, quantity) ->

                    OrderItem(
                        productId = product.productId,
                        name = product.name,
                        price = product.price,
                        quantity = quantity,
                        imageUrl = product.images.firstOrNull() ?: ""
                    )
                }

                val total = orderItems.sumOf {
                    it.price * it.quantity
                }

                require(total.isFinite() && total >= 0.0) {
                    "Invalid order total"
                }

                val orderReference = ordersCollection.document()

                createdOrders.add(
                    Order(
                        orderId = orderReference.id,
                        buyerId = currentUserId,
                        sellerId = sellerId,
                        items = orderItems,
                        total = total,
                        address = address.trim(),
                        status = "PENDING",
                        createdAt = System.currentTimeMillis()
                    )
                )
            }

            // Сохраняем заказы
            createdOrders.forEach { order ->

                transaction.set(
                    ordersCollection.document(order.orderId),
                    order
                )
            }

            // Очищаем корзину
            transaction.set(
                cartReference,
                Cart(
                    buyerId = currentUserId,
                    items = emptyList(),
                    updatedAt = System.currentTimeMillis()
                )
            )

            createdOrders

        }.awaitHandled("creating orders")
    }

    // Получение заказов покупателя
    suspend fun getBuyerOrders(buyerId: String): List<Order> {

        val currentUserId = getCurrentUserId()

        require(buyerId == currentUserId) {
            "You can only view your own orders"
        }

        val snapshot = ordersCollection
            .whereEqualTo("buyerId", currentUserId)
            .get()
            .awaitHandled("loading buyer orders")

        return snapshot.documents.mapNotNull {
            it.toObject(Order::class.java)
        }
    }

    // Получение заказов продавца
    suspend fun getSellerOrders(sellerId: String): List<Order> {

        val currentUserId = getCurrentUserId()

        require(sellerId == currentUserId) {
            "You can only view your own orders"
        }

        val storeSnapshot = storesCollection
            .document(currentUserId)
            .get()
            .awaitHandled("checking seller store")

        require(storeSnapshot.exists()) {
            "Store not found"
        }

        val snapshot = ordersCollection
            .whereEqualTo("sellerId", currentUserId)
            .get()
            .awaitHandled("loading seller orders")

        return snapshot.documents.mapNotNull {
            it.toObject(Order::class.java)
        }
    }

    // Получение заказа по ID
    suspend fun getOrderById(orderId: String): Order? {

        require(orderId.isNotBlank()) {
            "Order ID cannot be empty"
        }

        val currentUserId = getCurrentUserId()

        val document = ordersCollection
            .document(orderId)
            .get()
            .awaitHandled("loading order")

        val order = document.toObject(Order::class.java)
            ?: return null

        require(
            order.buyerId == currentUserId ||
                    order.sellerId == currentUserId
        ) {
            "You do not have access to this order"
        }

        return order
    }

    // Изменение статуса заказа продавцом
    suspend fun updateOrderStatus(
        orderId: String,
        status: String
    ) {

        require(orderId.isNotBlank()) {
            "Order ID cannot be empty"
        }

        val currentUserId = getCurrentUserId()

        val allowedStatuses = setOf(
            "PENDING",
            "PROCESSING",
            "SHIPPED",
            "DELIVERED",
            "CANCELLED"
        )

        require(status in allowedStatuses) {
            "Invalid order status"
        }

        val orderReference = ordersCollection.document(orderId)

        val snapshot = orderReference.get()
            .awaitHandled("checking order ownership")

        val order = snapshot.toObject(Order::class.java)
            ?: throw IllegalStateException("Order not found")

        require(order.sellerId == currentUserId) {
            "You can only update your own orders"
        }

        orderReference.update("status", status)
            .awaitHandled("updating order status")
    }
}
