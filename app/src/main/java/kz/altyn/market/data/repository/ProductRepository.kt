package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Product
import kotlinx.coroutines.tasks.await

class ProductRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val productsCollection =
        firestore.collection("products")

    // Добавление товара
    suspend fun addProduct(product: Product): String {
        val document = productsCollection.document()
        val newProduct = product.copy(
            productId = document.id
        )

        document.set(newProduct).await()

        return document.id
    }

    // Получение всех активных товаров для каталога
    suspend fun getActiveProducts(): List<Product> {
        val snapshot = productsCollection
            .whereEqualTo("isActive", true)
            .get()
            .await()

        return snapshot.documents.mapNotNull { document ->
            document.toObject(Product::class.java)
        }
    }

    // Получение товара по ID
    suspend fun getProductById(productId: String): Product? {
        val document = productsCollection
            .document(productId)
            .get()
            .await()

        return document.toObject(Product::class.java)
    }

    // Получение товаров конкретного продавца
    suspend fun getSellerProducts(sellerId: String): List<Product> {
        val snapshot = productsCollection
            .whereEqualTo("sellerId", sellerId)
            .get()
            .await()

        return snapshot.documents.mapNotNull { document ->
            document.toObject(Product::class.java)
        }
    }

    // Обновление товара
    suspend fun updateProduct(product: Product) {
        require(product.productId.isNotBlank()) {
            "Product ID cannot be empty"
        }

        productsCollection
            .document(product.productId)
            .set(product)
            .await()
    }

    // Удаление товара
    suspend fun deleteProduct(productId: String) {
        productsCollection
            .document(productId)
            .delete()
            .await()
    }

    // Изменение доступности товара
    suspend fun setProductActive(
        productId: String,
        isActive: Boolean
    ) {
        productsCollection
            .document(productId)
            .update("isActive", isActive)
            .await()
    }
}
