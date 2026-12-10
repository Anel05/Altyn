package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.DocumentSnapshot
import kz.altyn.market.data.model.Product
import android.util.Log
class ProductRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private val productsCollection = firestore.collection("products")
    private val storesCollection = firestore.collection("stores")

    private fun getCurrentUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")
    }

    private suspend fun checkStoreOwnership(userId: String) {
        val store = storesCollection.document(userId)
            .get()
            .awaitHandled("checking store ownership")

        require(store.exists()) {
            "You must create a store before adding products"
        }

        require(store.getString("ownerId") == userId) {
            "Store ownership verification failed"
        }
    }

    private fun validateProduct(product: Product) {
        require(product.name.isNotBlank()) {
            "Product name cannot be empty"
        }

        require(product.price >= 0.0) {
            "Product price cannot be negative"
        }

        require(product.stock >= 0) {
            "Product stock cannot be negative"
        }
    }

    private fun productFromSnapshot(snapshot: DocumentSnapshot): Product? {
        val product = snapshot.toObject(Product::class.java) ?: return null
        val data = snapshot.data.orEmpty()
        val legacyImages = listOf("imageUrls", "photos", "images")
            .flatMap { key ->
                (data[key] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
            } + listOf("imageUrl", "photoUrl", "photo", "image")
            .mapNotNull { key -> data[key] as? String }

        return product.copy(
            images = (product.images + legacyImages)
                .filter(String::isNotBlank)
                .distinct()
        )
    }

    private suspend fun getOwnedProduct(productId: String): Product {
        val currentUserId = getCurrentUserId()

        val document = productsCollection.document(productId)
            .get()
            .awaitHandled("checking product ownership")

        val product = productFromSnapshot(document)
            ?: throw IllegalStateException("Product not found")

        require(product.sellerId == currentUserId) {
            "You can only manage your own products"
        }

        require(product.storeId == currentUserId) {
            "Product store ownership verification failed"
        }

        return product
    }

    // Добавление товара
    suspend fun addProduct(product: Product): String {
        val currentUserId = getCurrentUserId()

        require(product.sellerId == currentUserId) {
            "You can only add products to your own store"
        }

        require(product.storeId == currentUserId) {
            "Product store ID must match seller ID"
        }

        validateProduct(product)
        checkStoreOwnership(currentUserId)

        val document = productsCollection.document()

        val newProduct = product.copy(
            productId = document.id,
            sellerId = currentUserId,
            storeId = currentUserId,
            createdAt = System.currentTimeMillis()
        )

        Log.d(
            "ProductDebug",
            """
    UID: ${auth.currentUser?.uid}
    productId: ${newProduct.productId}
    sellerId: ${newProduct.sellerId}
    storeId: ${newProduct.storeId}
    name: ${newProduct.name}
    price: ${newProduct.price}
    stock: ${newProduct.stock}
    categoryId: ${newProduct.categoryId}
    isActive: ${newProduct.isActive}
    """.trimIndent()
        )

        Log.d("ProductDebug", "Images: ${newProduct.images}")
        Log.d("ProductDebug", "Old price: ${newProduct.oldPrice}")
        Log.d("ProductDebug", "Rating: ${newProduct.rating}")

        Log.d("ProductDebug", "Product object: $newProduct")
        Log.d("ProductDebug", "Document ID: ${document.id}")
        Log.d("ProductDebug", "Store exists and ownership verified")
        val productMap = com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.NONE

        Log.d("ProductDebug", "Product object: $newProduct")
        Log.d("ProductDebug", "Document ID: ${document.id}")

        val serializedData = hashMapOf(
            "productId" to newProduct.productId,
            "sellerId" to newProduct.sellerId,
            "storeId" to newProduct.storeId,
            "name" to newProduct.name,
            "description" to newProduct.description,
            "price" to newProduct.price,
            "oldPrice" to newProduct.oldPrice,
            "stock" to newProduct.stock,
            "categoryId" to newProduct.categoryId,
            "images" to newProduct.images,
            "rating" to newProduct.rating,
            "reviewCount" to newProduct.reviewCount,
            "orderCount" to newProduct.orderCount,
            "createdAt" to newProduct.createdAt,
            "isActive" to newProduct.isActive
        )
        // Характеристики пишем, только если продавец их заполнил (поле необязательное).
        if (newProduct.specs.isNotEmpty()) serializedData["specs"] = newProduct.specs

        Log.d("ProductDebug", "Serialized keys: ${serializedData.keys}")
        Log.d("ProductDebug", "Serialized data: $serializedData")

        document.set(serializedData)
            .awaitHandled("adding product")

        return document.id
    }

    // Получение активных товаров для покупателей
    suspend fun getActiveProducts(): List<Product> {
        val snapshot = productsCollection
            .whereEqualTo("isActive", true)
            .get()
            .awaitHandled("loading active products")

        return snapshot.documents.mapNotNull(::productFromSnapshot)
    }

    // Получение товара по ID
    suspend fun getProductById(productId: String): Product? {
        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        val document = productsCollection.document(productId)
            .get()
            .awaitHandled("loading product")

        val product = productFromSnapshot(document)
            ?: return null

        if (!product.isActive) {
            val currentUserId = auth.currentUser?.uid

            if (currentUserId != product.sellerId) {
                return null
            }
        }

        return product
    }

    // Получение товаров текущего продавца
    suspend fun getSellerProducts(sellerId: String): List<Product> {
        val currentUserId = getCurrentUserId()

        require(sellerId == currentUserId) {
            "You can only view your own products"
        }

        val snapshot = productsCollection
            .whereEqualTo("sellerId", currentUserId)
            .get()
            .awaitHandled("loading seller products")

        return snapshot.documents.mapNotNull(::productFromSnapshot)
    }

    // Обновление товара
    suspend fun updateProduct(product: Product) {
        val currentUserId = getCurrentUserId()

        require(product.productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        require(product.sellerId == currentUserId) {
            "You can only update your own products"
        }

        require(product.storeId == currentUserId) {
            "Product store ID must match seller ID"
        }

        validateProduct(product)

        val existingProduct = getOwnedProduct(product.productId)

        require(existingProduct.sellerId == product.sellerId) {
            "Seller ID cannot be changed"
        }

        productsCollection.document(product.productId)
            .update(
                buildMap<String, Any?> {
                    put("name", product.name)
                    put("description", product.description)
                    put("price", product.price)
                    put("oldPrice", product.oldPrice)
                    put("stock", product.stock)
                    put("categoryId", product.categoryId)
                    put("images", product.images)
                    put("isActive", product.isActive)
                    // Характеристики трогаем, только если они есть сейчас или были раньше.
                    if (product.specs.isNotEmpty() || existingProduct.specs.isNotEmpty()) put("specs", product.specs)
                }
            )
            .awaitHandled("updating product")
    }

    // Отдельное обновление остатка товара
    suspend fun updateStock(productId: String, newStock: Int) {
        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        require(newStock >= 0) {
            "Product stock cannot be negative"
        }

        // Проверяем, что товар принадлежит текущему продавцу
        getOwnedProduct(productId)

        productsCollection.document(productId)
            .update("stock", newStock)
            .awaitHandled("updating product stock")
    }

    // Удаление товара
    suspend fun deleteProduct(productId: String) {
        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        getOwnedProduct(productId)

        productsCollection.document(productId)
            .delete()
            .awaitHandled("deleting product")
    }

    // Изменение доступности товара
    suspend fun setProductActive(
        productId: String,
        isActive: Boolean
    ) {
        require(productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        getOwnedProduct(productId)

        productsCollection.document(productId)
            .update("isActive", isActive)
            .awaitHandled("changing product availability")
    }
}
