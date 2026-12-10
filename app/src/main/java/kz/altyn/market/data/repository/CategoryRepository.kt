package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Category

class CategoryRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val categoriesCollection = firestore.collection("categories")

    suspend fun addCategory(category: Category): String {
        val document = categoriesCollection.document()
        val newCategory = category.copy(categoryId = document.id)
        document.set(newCategory).awaitHandled("adding category")
        return document.id
    }

    suspend fun getCategories(): List<Category> {
        val snapshot = categoriesCollection.get().awaitHandled("loading categories")
        return snapshot.documents.mapNotNull { it.toObject(Category::class.java) }
    }

    suspend fun getCategoryById(categoryId: String): Category? {
        require(categoryId.isNotBlank()) { "Category ID cannot be empty" }
        val document = categoriesCollection.document(categoryId)
            .get().awaitHandled("loading category")
        return document.toObject(Category::class.java)
    }

    suspend fun updateCategory(category: Category) {
        require(category.categoryId.isNotBlank()) { "Category ID cannot be empty" }
        categoriesCollection.document(category.categoryId).set(category)
            .awaitHandled("updating category")
    }

    suspend fun deleteCategory(categoryId: String) {
        require(categoryId.isNotBlank()) { "Category ID cannot be empty" }
        categoriesCollection.document(categoryId).delete()
            .awaitHandled("deleting category")
    }
}
