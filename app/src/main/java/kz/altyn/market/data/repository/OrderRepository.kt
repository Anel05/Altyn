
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
    private val carts = firestore.collection("carts")
    private val products = firestore.collection("products")
    private val orders = firestore.collection("orders")
    private val stores = firestore.collection("stores")

    private fun currentUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")

    suspend fun createOrders(
        buyerId: String,
        address: String
    ): List<Order> {
        val uid = currentUserId()
        require(buyerId == uid) { "You can only create orders for yourself" }
        require(address.isNotBlank()) { "Delivery address cannot be empty" }

        val cartRef = carts.document(uid)

        return firestore.runTransaction { tx ->
            // READS: all reads must happen before the first write.
            val cartSnapshot = tx.get(cartRef)
            val cart = cartSnapshot.toObject(Cart::class.java)
                ?: throw IllegalStateException("Cart not found")

            require(cart.buyerId == uid) { "Cart ownership verification failed" }
            require(cart.items.isNotEmpty()) { "Cart is empty" }

            val aggregated = cart.items
                .groupBy { it.productId }
                .map { (productId, items) ->
                    require(productId.isNotBlank()) { "Invalid product ID" }
                    val quantity = items.sumOf { it.quantity }
                    require(quantity > 0) { "Invalid product quantity" }
                    items.first().copy(quantity = quantity)
                }

            val productData = aggregated.map { item ->
                val ref = products.document(item.productId)
                val snapshot = tx.get(ref)
                val product = snapshot.toObject(Product::class.java)
                    ?: throw IllegalStateException("Product ${item.productId} not found")

                require(product.productId == item.productId) { "Invalid product ID" }
                require(product.isActive) { "${product.name} is unavailable" }
                require(product.stock >= item.quantity) {
                    "Not enough stock for ${product.name}"
                }
                require(product.sellerId.isNotBlank()) { "Product seller ID is empty" }
                require(product.storeId == product.sellerId) {
                    "Invalid product store ownership"
                }

                Triple(ref, product, item.quantity)
            }

            val sellerIds = productData.map { it.second.sellerId }.distinct()

            sellerIds.forEach { sellerId ->
                val storeSnapshot = tx.get(stores.document(sellerId))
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

            val createdOrders = productData
                .groupBy { it.second.sellerId }
                .map { (sellerId, sellerProducts) ->
                    val orderItems = sellerProducts.map { (_, product, quantity) ->
                        OrderItem(
                            productId = product.productId,
                            name = product.name,
                            price = product.price,
                            quantity = quantity,
                            imageUrl = product.images.firstOrNull() ?: ""
                        )
                    }

                    val total = orderItems.sumOf { it.price * it.quantity }
                    require(total.isFinite() && total >= 0.0) {
                        "Invalid order total"
                    }

                    val orderRef = orders.document()
                    Order(
                        orderId = orderRef.id,
                        buyerId = uid,
                        sellerId = sellerId,
                        items = orderItems,
                        total = total,
                        address = address.trim(),
                        status = "PENDING",
                        createdAt = System.currentTimeMillis()
                    )
                }

            // WRITES: decrease stock, create orders, clear cart.
            productData.forEach { (ref, product, quantity) ->
                tx.update(ref, "stock", product.stock - quantity)
            }

            createdOrders.forEach { order ->
                tx.set(orders.document(order.orderId), order)
            }

            tx.set(
                cartRef,
                Cart(
                    buyerId = uid,
                    items = emptyList(),
                    updatedAt = System.currentTimeMillis()
                )
            )

            createdOrders
        }.awaitHandled("creating orders")
    }

    suspend fun cancelOrder(orderId: String) {
        require(orderId.isNotBlank()) { "Order ID cannot be empty" }
        val uid = currentUserId()
        val orderRef = orders.document(orderId)

        firestore.runTransaction { tx ->
            // READS first.
            val orderSnapshot = tx.get(orderRef)
            val order = orderSnapshot.toObject(Order::class.java)
                ?: throw IllegalStateException("Order not found")

            require(order.buyerId == uid) {
                "You can only cancel your own orders"
            }
            require(order.status == "PENDING") {
                "Only pending orders can be cancelled"
            }

            val quantities = order.items
                .groupBy { it.productId }
                .mapValues { (_, items) -> items.sumOf { it.quantity } }

            val stockUpdates = quantities.map { (productId, quantity) ->
                require(productId.isNotBlank() && quantity > 0) {
                    "Invalid order item"
                }

                val ref = products.document(productId)
                val snapshot = tx.get(ref)
                val product = snapshot.toObject(Product::class.java)
                    ?: throw IllegalStateException("Product $productId not found")

                ref to (product.stock + quantity)
            }

            // WRITES after all reads.
            stockUpdates.forEach { (ref, newStock) ->
                tx.update(ref, "stock", newStock)
            }
            tx.update(orderRef, "status", "CANCELLED")
        }.awaitHandled("cancelling order")
    }

    suspend fun getBuyerOrders(buyerId: String): List<Order> {
        val uid = currentUserId()
        require(buyerId == uid) { "You can only view your own orders" }

        val snapshot = orders
            .whereEqualTo("buyerId", uid)
            .get()
            .awaitHandled("loading buyer orders")

        return snapshot.documents.mapNotNull {
            it.toObject(Order::class.java)
        }.sortedByDescending { it.createdAt }
    }

    suspend fun getSellerOrders(sellerId: String): List<Order> {
        val uid = currentUserId()
        require(sellerId == uid) { "You can only view your own orders" }

        val storeSnapshot = stores.document(uid)
            .get()
            .awaitHandled("checking seller store")

        require(storeSnapshot.exists()) { "Store not found" }
        require(storeSnapshot.getString("ownerId") == uid) {
            "You do not own this store"
        }

        val snapshot = orders
            .whereEqualTo("sellerId", uid)
            .get()
            .awaitHandled("loading seller orders")

        return snapshot.documents.mapNotNull {
            it.toObject(Order::class.java)
        }.sortedByDescending { it.createdAt }
    }

    suspend fun getOrderById(orderId: String): Order? {
        require(orderId.isNotBlank()) { "Order ID cannot be empty" }
        val uid = currentUserId()

        val snapshot = orders.document(orderId)
            .get()
            .awaitHandled("loading order")

        val order = snapshot.toObject(Order::class.java) ?: return null

        require(order.buyerId == uid || order.sellerId == uid) {
            "You do not have access to this order"
        }

        return order
    }

    suspend fun updateOrderStatus(orderId: String, status: String) {
        require(orderId.isNotBlank()) { "Order ID cannot be empty" }
        val uid = currentUserId()
        val orderRef = orders.document(orderId)

        val transitions = mapOf(
            "PENDING" to "PROCESSING",
            "PROCESSING" to "SHIPPED",
            "SHIPPED" to "DELIVERED"
        )

        firestore.runTransaction { tx ->
            val snapshot = tx.get(orderRef)
            val order = snapshot.toObject(Order::class.java)
                ?: throw IllegalStateException("Order not found")

            require(order.sellerId == uid) {
                "You can only update your own orders"
            }
            require(transitions[order.status] == status) {
                "Invalid status transition: ${order.status} -> $status"
            }

            tx.update(orderRef, "status", status)
        }.awaitHandled("updating order status")
    }
}
