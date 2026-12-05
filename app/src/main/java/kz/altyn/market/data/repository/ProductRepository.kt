package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Product

class ProductRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val productsCollection = firestore.collection("products")

    suspend fun addProduct(product: Product): String {
        require(product.name.isNotBlank()) { "Product name cannot be empty" }
        require(product.sellerId.isNotBlank()) { "Seller ID cannot be empty" }
        require(product.price >= 0.0) { "Product price cannot be negative" }
        require(product.stock >= 0) { "Product stock cannot be negative" }

        val document = productsCollection.document()
        val newProduct = product.copy(productId = document.id)
        document.set(newProduct).awaitHandled("adding product")
        return document.id
    }

    suspend fun getActiveProducts(): List<Product> {
        val snapshot = productsCollection.whereEqualTo("isActive", true)
            .get().awaitHandled("loading active products")
        return snapshot.documents.mapNotNull { it.toObject(Product::class.java) }
    }

    suspend fun getProductById(productId: String): Product? {
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
        val document = productsCollection.document(productId)
            .get().awaitHandled("loading product")
        return document.toObject(Product::class.java)
    }

    suspend fun getSellerProducts(sellerId: String): List<Product> {
        require(sellerId.isNotBlank()) { "Seller ID cannot be empty" }
        val snapshot = productsCollection.whereEqualTo("sellerId", sellerId)
            .get().awaitHandled("loading seller products")
        return snapshot.documents.mapNotNull { it.toObject(Product::class.java) }
    }

    suspend fun updateProduct(product: Product) {
        require(product.productId.isNotBlank()) { "Product ID cannot be empty" }
        require(product.name.isNotBlank()) { "Product name cannot be empty" }
        require(product.sellerId.isNotBlank()) { "Seller ID cannot be empty" }
        require(product.price >= 0.0) { "Product price cannot be negative" }
        require(product.stock >= 0) { "Product stock cannot be negative" }
        productsCollection.document(product.productId).set(product)
            .awaitHandled("updating product")
    }

    suspend fun deleteProduct(productId: String) {
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
        productsCollection.document(productId).delete()
            .awaitHandled("deleting product")
    }

    suspend fun setProductActive(productId: String, isActive: Boolean) {
        require(productId.isNotBlank()) { "Product ID cannot be empty" }
        productsCollection.document(productId).update("isActive", isActive)
            .awaitHandled("changing product availability")
    }
}
