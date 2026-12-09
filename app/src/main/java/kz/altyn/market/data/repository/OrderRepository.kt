
package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.OrderItem

class OrderRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance("me-central2")
) {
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

        val result = functions.getHttpsCallable("createOrders").call(
            mapOf("address" to address.trim())
        ).awaitHandled("creating orders")
        val payload = result.data as? Map<*, *>
            ?: throw IllegalStateException("Order service returned an invalid response")
        val rawOrders = payload["orders"] as? List<*>
            ?: throw IllegalStateException("Order service did not return the created orders")

        return rawOrders.mapNotNull orderLoop@ { raw ->
            val data = raw as? Map<*, *> ?: return@orderLoop null
            val items = (data["items"] as? List<*>).orEmpty().mapNotNull itemLoop@ { rawItem ->
                val item = rawItem as? Map<*, *> ?: return@itemLoop null
                OrderItem(
                    productId = item["productId"] as? String ?: "",
                    name = item["name"] as? String ?: "",
                    price = (item["price"] as? Number)?.toDouble() ?: 0.0,
                    quantity = (item["quantity"] as? Number)?.toInt() ?: 0,
                    imageUrl = item["imageUrl"] as? String ?: ""
                )
            }
            Order(
                orderId = data["orderId"] as? String ?: "",
                buyerId = data["buyerId"] as? String ?: uid,
                sellerId = data["sellerId"] as? String ?: "",
                items = items,
                total = (data["total"] as? Number)?.toDouble() ?: 0.0,
                address = data["address"] as? String ?: address.trim(),
                status = data["status"] as? String ?: "PENDING",
                createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }
    }

    suspend fun cancelOrder(orderId: String) {
        require(orderId.isNotBlank()) { "Order ID cannot be empty" }
        currentUserId()

        functions.getHttpsCallable("cancelOrder").call(
            mapOf("orderId" to orderId)
        ).awaitHandled("cancelling order")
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
