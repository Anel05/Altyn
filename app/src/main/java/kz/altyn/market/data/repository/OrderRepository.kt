package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Cart
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.OrderItem
import kz.altyn.market.data.model.Product

class OrderRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val cartsCollection = firestore.collection("carts")
    private val productsCollection = firestore.collection("products")
    private val ordersCollection = firestore.collection("orders")

    suspend fun createOrders(buyerId: String, address: String): List<Order> {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        require(address.isNotBlank()) { "Delivery address cannot be empty" }

        val cartReference = cartsCollection.document(buyerId)

        return firestore.runTransaction { transaction ->
            val cartSnapshot = transaction.get(cartReference)
            val cart = cartSnapshot.toObject(Cart::class.java)
                ?: throw IllegalStateException("Cart not found")

            if (cart.items.isEmpty()) throw IllegalStateException("Cart is empty")

            // Объединяем повторяющиеся позиции одного товара, чтобы не списывать
            // остаток несколько раз на основе одного и того же старого значения.
            val aggregatedItems = cart.items
                .groupBy { it.productId }
                .map { (productId, items) ->
                    require(productId.isNotBlank()) { "Invalid product ID" }
                    val quantity = items.sumOf { it.quantity }
                    require(quantity > 0) { "Invalid product quantity" }
                    items.first().copy(quantity = quantity)
                }

            val productSnapshots = aggregatedItems.map { item ->
                val productReference = productsCollection.document(item.productId)
                val snapshot = transaction.get(productReference)
                val product = snapshot.toObject(Product::class.java)
                    ?: throw IllegalStateException("Product ${item.productId} not found")

                if (!product.isActive) {
                    throw IllegalStateException("Product ${product.name} is unavailable")
                }
                if (product.stock < item.quantity) {
                    throw IllegalStateException("Not enough stock for ${product.name}")
                }
                Triple(productReference, product, item.quantity)
            }

            val productsBySeller = productSnapshots.groupBy { it.second.sellerId }
            val createdOrders = mutableListOf<Order>()

            productsBySeller.forEach { (sellerId, sellerProducts) ->
                require(sellerId.isNotBlank()) { "Seller ID cannot be empty" }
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
                val orderReference = ordersCollection.document()
                createdOrders.add(
                    Order(
                        orderId = orderReference.id,
                        buyerId = buyerId,
                        sellerId = sellerId,
                        items = orderItems,
                        total = total,
                        address = address,
                        status = "PENDING",
                        createdAt = System.currentTimeMillis()
                    )
                )
            }

            productSnapshots.forEach { (productReference, product, quantity) ->
                transaction.update(productReference, "stock", product.stock - quantity)
            }
            createdOrders.forEach { order ->
                transaction.set(ordersCollection.document(order.orderId), order)
            }
            transaction.set(
                cartReference,
                Cart(buyerId = buyerId, items = emptyList(), updatedAt = System.currentTimeMillis())
            )
            createdOrders
        }.awaitHandled("creating orders")
    }

    suspend fun getBuyerOrders(buyerId: String): List<Order> {
        require(buyerId.isNotBlank()) { "Buyer ID cannot be empty" }
        val snapshot = ordersCollection.whereEqualTo("buyerId", buyerId)
            .get().awaitHandled("loading buyer orders")
        return snapshot.documents.mapNotNull { it.toObject(Order::class.java) }
    }

    suspend fun getSellerOrders(sellerId: String): List<Order> {
        require(sellerId.isNotBlank()) { "Seller ID cannot be empty" }
        val snapshot = ordersCollection.whereEqualTo("sellerId", sellerId)
            .get().awaitHandled("loading seller orders")
        return snapshot.documents.mapNotNull { it.toObject(Order::class.java) }
    }

    suspend fun getOrderById(orderId: String): Order? {
        require(orderId.isNotBlank()) { "Order ID cannot be empty" }
        val document = ordersCollection.document(orderId).get()
            .awaitHandled("loading order")
        return document.toObject(Order::class.java)
    }

    suspend fun updateOrderStatus(orderId: String, status: String) {
        require(orderId.isNotBlank()) { "Order ID cannot be empty" }
        val allowedStatuses = setOf("PENDING", "PROCESSING", "SHIPPED", "DELIVERED", "CANCELLED")
        require(status in allowedStatuses) { "Invalid order status" }
        ordersCollection.document(orderId).update("status", status)
            .awaitHandled("updating order status")
    }
}
