package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Cart
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.OrderItem
import kz.altyn.market.data.model.Product
import kotlinx.coroutines.tasks.await

class OrderRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val cartsCollection = firestore.collection("carts")
    private val productsCollection = firestore.collection("products")
    private val ordersCollection = firestore.collection("orders")

    // Создание заказов из корзины
    // Если товары принадлежат разным продавцам,
    // для каждого продавца создаётся отдельный заказ.
    suspend fun createOrders(
        buyerId: String,
        address: String
    ): List<Order> {

        require(buyerId.isNotBlank()) {
            "Buyer ID cannot be empty"
        }

        require(address.isNotBlank()) {
            "Delivery address cannot be empty"
        }

        val cartReference = cartsCollection.document(buyerId)

        return firestore.runTransaction { transaction ->

            // 1. Получаем корзину
            val cartSnapshot = transaction.get(cartReference)

            val cart = cartSnapshot.toObject(Cart::class.java)
                ?: throw IllegalStateException("Cart not found")

            if (cart.items.isEmpty()) {
                throw IllegalStateException("Cart is empty")
            }

            // 2. Получаем все товары до начала записи
            val productSnapshots = cart.items.map { item ->
                require(item.productId.isNotBlank()) {
                    "Invalid product ID"
                }

                require(item.quantity > 0) {
                    "Invalid product quantity"
                }

                val productReference =
                    productsCollection.document(item.productId)

                val snapshot = transaction.get(productReference)

                val product = snapshot.toObject(Product::class.java)
                    ?: throw IllegalStateException(
                        "Product ${item.productId} not found"
                    )

                if (!product.isActive) {
                    throw IllegalStateException(
                        "Product ${product.name} is unavailable"
                    )
                }

                if (product.stock < item.quantity) {
                    throw IllegalStateException(
                        "Not enough stock for ${product.name}"
                    )
                }

                Triple(productReference, product, item.quantity)
            }

            // 3. Группируем товары по продавцам
            val productsBySeller = productSnapshots.groupBy {
                it.second.sellerId
            }

            // 4. Создаём отдельный заказ для каждого продавца
            val createdOrders = mutableListOf<Order>()

            productsBySeller.forEach { (sellerId, sellerProducts) ->

                require(sellerId.isNotBlank()) {
                    "Seller ID cannot be empty"
                }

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

                val orderReference = ordersCollection.document()

                val order = Order(
                    orderId = orderReference.id,
                    buyerId = buyerId,
                    sellerId = sellerId,
                    items = orderItems,
                    total = total,
                    address = address,
                    status = "PENDING",
                    createdAt = System.currentTimeMillis()
                )

                createdOrders.add(order)
            }

            // 5. Списываем остатки
            productSnapshots.forEach { (productReference, product, quantity) ->

                transaction.update(
                    productReference,
                    "stock",
                    product.stock - quantity
                )
            }

            // 6. Сохраняем все созданные заказы
            createdOrders.forEach { order ->
                transaction.set(
                    ordersCollection.document(order.orderId),
                    order
                )
            }

            // 7. Очищаем корзину после успешного оформления
            transaction.set(
                cartReference,
                Cart(
                    buyerId = buyerId,
                    items = emptyList(),
                    updatedAt = System.currentTimeMillis()
                )
            )

            createdOrders
        }.await()
    }

    // Получение заказов покупателя
    suspend fun getBuyerOrders(buyerId: String): List<Order> {
        val snapshot = ordersCollection
            .whereEqualTo("buyerId", buyerId)
            .get()
            .await()

        return snapshot.documents.mapNotNull {
            it.toObject(Order::class.java)
        }
    }

    // Получение заказов продавца
    suspend fun getSellerOrders(sellerId: String): List<Order> {
        val snapshot = ordersCollection
            .whereEqualTo("sellerId", sellerId)
            .get()
            .await()

        return snapshot.documents.mapNotNull {
            it.toObject(Order::class.java)
        }
    }

    // Получение одного заказа
    suspend fun getOrderById(orderId: String): Order? {
        val document = ordersCollection
            .document(orderId)
            .get()
            .await()

        return document.toObject(Order::class.java)
    }

    // Изменение статуса заказа
    suspend fun updateOrderStatus(
        orderId: String,
        status: String
    ) {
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

        ordersCollection
            .document(orderId)
            .update("status", status)
            .await()
    }
}
