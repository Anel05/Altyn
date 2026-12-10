
package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.OrderItem

class OrderRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val orders = firestore.collection("orders")
    private val stores = firestore.collection("stores")
    private val products = firestore.collection("products")
    private val carts = firestore.collection("carts")

    private class PreparedProduct(
        val reference: DocumentReference,
        val sellerId: String,
        val stock: Int,
        val orderCount: Int,
        val quantity: Int,
        val item: OrderItem
    )

    companion object {
        val DELIVERY_METHODS = setOf("COURIER", "PICKUP")
        val PAYMENT_METHODS = setOf("CARD", "CASH_ON_DELIVERY")
        const val MAX_DELIVERY_FEE = 10_000.0
    }

    private fun currentUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")

    /**
     * Оформление заказа (вариант B, тариф Spark, без Cloud Functions).
     *
     * Одна транзакция Firestore:
     * 1) читает корзину carts/{uid} и актуальные товары и магазины;
     * 2) проверяет активность и остатки, цены берёт из товаров, а не из корзины;
     * 3) создаёт по заказу на каждого продавца, списывает stock, увеличивает orderCount;
     * 4) очищает корзину.
     * Правила Firestore разрешают покупателю только такие изменения товаров.
     */
    suspend fun createOrders(
        buyerId: String,
        address: String,
        deliveryMethod: String? = null,
        deliveryFee: Double = 0.0,
        paymentMethod: String? = null
    ): List<Order> {
        require(deliveryMethod == null || deliveryMethod in DELIVERY_METHODS) {
            "Unknown delivery method: $deliveryMethod"
        }
        require(paymentMethod == null || paymentMethod in PAYMENT_METHODS) {
            "Unknown payment method: $paymentMethod"
        }
        require(deliveryFee in 0.0..MAX_DELIVERY_FEE) { "Invalid delivery fee" }
        require(deliveryMethod != "PICKUP" || deliveryFee == 0.0) { "Pickup must be free" }
        val uid = currentUserId()
        require(buyerId == uid) { "You can only create orders for yourself" }
        val trimmedAddress = address.trim()
        require(trimmedAddress.isNotEmpty()) { "Delivery address cannot be empty" }
        require(trimmedAddress.length <= 500) { "Delivery address is too long" }

        val cartRef = carts.document(uid)

        return firestore.runTransaction { tx ->
            // 1. Корзина
            val cartSnapshot = tx.get(cartRef)
            check(cartSnapshot.exists()) { "Shopping cart not found" }

            val quantities = linkedMapOf<String, Int>()
            (cartSnapshot.get("items") as? List<*>).orEmpty().forEach { raw ->
                val item = raw as? Map<*, *> ?: return@forEach
                val productId = item["productId"] as? String
                val quantity = (item["quantity"] as? Number)?.toInt() ?: 0
                require(!productId.isNullOrBlank() && quantity > 0) { "Invalid cart item" }
                quantities[productId] = (quantities[productId] ?: 0) + quantity
            }
            check(quantities.isNotEmpty()) { "Shopping cart is empty" }
            require(quantities.size <= 50) { "Too many different products in one order" }

            // 2. Товары
            val prepared = quantities.map { (productId, quantity) ->
                val reference = products.document(productId)
                val snapshot = tx.get(reference)
                check(snapshot.exists()) { "Product $productId not found" }

                val name = snapshot.getString("name").orEmpty()
                val sellerId = snapshot.getString("sellerId").orEmpty()
                val price = snapshot.getDouble("price")
                    ?: throw IllegalStateException("Product $name has no price")
                val stock = snapshot.getLong("stock")?.toInt() ?: 0
                val orderCount = snapshot.getLong("orderCount")?.toInt() ?: 0

                check(snapshot.getBoolean("isActive") == true) { "$name is unavailable" }
                check(sellerId.isNotBlank() && snapshot.getString("storeId") == sellerId) {
                    "Product $name has invalid data"
                }
                check(stock >= quantity) { "Not enough stock for $name" }

                PreparedProduct(
                    reference = reference,
                    sellerId = sellerId,
                    stock = stock,
                    orderCount = orderCount,
                    quantity = quantity,
                    item = OrderItem(
                        productId = productId,
                        name = name,
                        price = price,
                        quantity = quantity,
                        imageUrl = (snapshot.get("images") as? List<*>)
                            ?.firstOrNull() as? String ?: ""
                    )
                )
            }

            // 3. Магазины
            prepared.map { it.sellerId }.distinct().forEach { sellerId ->
                val store = tx.get(stores.document(sellerId))
                check(store.exists() && store.getString("ownerId") == sellerId) {
                    "Store for seller $sellerId does not exist"
                }
            }

            // 4. Записи: только после всех чтений
            val now = System.currentTimeMillis()
            // Доставка одна на всё оформление: её стоимость добавляем к первому заказу,
            // остальные заказы (другие продавцы) идут с доставкой 0.
            val created = prepared.groupBy { it.sellerId }.entries.mapIndexed { index, (sellerId, sellerItems) ->
                val orderRef = orders.document()
                val items = sellerItems.map { it.item }
                val itemsTotal = items.sumOf { it.price * it.quantity }
                val fee = if (index == 0) deliveryFee else 0.0
                val order = Order(
                    orderId = orderRef.id,
                    buyerId = uid,
                    sellerId = sellerId,
                    items = items,
                    total = itemsTotal + fee,
                    address = trimmedAddress,
                    status = "PENDING",
                    createdAt = now,
                    deliveryMethod = deliveryMethod.orEmpty(),
                    deliveryFee = fee,
                    paymentMethod = paymentMethod.orEmpty(),
                    itemsTotal = itemsTotal
                )
                val data = mutableMapOf<String, Any>(
                    "orderId" to order.orderId,
                    "buyerId" to order.buyerId,
                    "sellerId" to order.sellerId,
                    "items" to items,
                    "productIds" to items.map { it.productId },
                    "total" to order.total,
                    "address" to order.address,
                    "status" to order.status,
                    "createdAt" to order.createdAt,
                    "deliveryFee" to order.deliveryFee,
                    "itemsTotal" to order.itemsTotal
                )
                // Коды пишем, только если UI их передал (правила принимают только известные значения)
                deliveryMethod?.let { data["deliveryMethod"] = it }
                paymentMethod?.let { data["paymentMethod"] = it }
                tx.set(orderRef, data)
                order
            }

            prepared.forEach { product ->
                tx.update(
                    product.reference,
                    mapOf(
                        "stock" to product.stock - product.quantity,
                        "orderCount" to product.orderCount + product.quantity
                    )
                )
            }

            tx.set(
                cartRef,
                mapOf(
                    "buyerId" to uid,
                    "items" to emptyList<Any>(),
                    "updatedAt" to now
                )
            )

            created
        }.awaitHandled("creating orders")
    }

    /** Отмена заказа покупателем (только PENDING) с возвратом остатков. */
    suspend fun cancelOrder(orderId: String) {
        require(orderId.isNotBlank()) { "Order ID cannot be empty" }
        val uid = currentUserId()
        val orderRef = orders.document(orderId)

        firestore.runTransaction { tx ->
            val orderSnapshot = tx.get(orderRef)
            check(orderSnapshot.exists() && orderSnapshot.getString("buyerId") == uid) {
                "This order does not belong to you"
            }
            check(orderSnapshot.getString("status") == "PENDING") {
                "Only pending orders can be cancelled"
            }

            val quantities = linkedMapOf<String, Int>()
            (orderSnapshot.get("items") as? List<*>).orEmpty().forEach { raw ->
                val item = raw as? Map<*, *> ?: return@forEach
                val productId = item["productId"] as? String ?: return@forEach
                val quantity = (item["quantity"] as? Number)?.toInt() ?: 0
                if (productId.isNotBlank() && quantity > 0) {
                    quantities[productId] = (quantities[productId] ?: 0) + quantity
                }
            }

            val restocks = quantities.mapNotNull { (productId, quantity) ->
                val reference = products.document(productId)
                val snapshot = tx.get(reference)
                if (!snapshot.exists()) return@mapNotNull null
                val stock = snapshot.getLong("stock")?.toInt() ?: 0
                val orderCount = snapshot.getLong("orderCount")?.toInt() ?: 0
                // Правила: stock + orderCount не меняется
                val returned = minOf(quantity, orderCount)
                if (returned <= 0) null
                else Triple(reference, stock + returned, orderCount - returned)
            }

            restocks.forEach { (reference, stock, orderCount) ->
                tx.update(reference, mapOf("stock" to stock, "orderCount" to orderCount))
            }
            tx.update(orderRef, "status", "CANCELLED")
            null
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
