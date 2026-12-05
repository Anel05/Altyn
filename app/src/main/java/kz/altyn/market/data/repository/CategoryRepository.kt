package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Category
import kotlinx.coroutines.tasks.await

class CategoryRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val categoriesCollection =
        firestore.collection("categories")

    // Добавление категории
    suspend fun addCategory(category: Category): String {
        val document = categoriesCollection.document()

        val newCategory = category.copy(
            categoryId = document.id
        )

        document.set(newCategory).await()

        return document.id
    }

    // Получение всех категорий
    suspend fun getCategories(): List<Category> {
        val snapshot = categoriesCollection
            .get()
            .await()

        return snapshot.documents.mapNotNull { document ->
            document.toObject(Category::class.java)
        }
    }

    // Получение категории по ID
    suspend fun getCategoryById(
        categoryId: String
    ): Category? {
        val document = categoriesCollection
            .document(categoryId)
            .get()
            .await()

        return document.toObject(Category::class.java)
    }

    // Обновление категории
    suspend fun updateCategory(category: Category) {
        require(category.categoryId.isNotBlank()) {
            "Category ID cannot be empty"
        }

        categoriesCollection
            .document(category.categoryId)
            .set(category)
            .await()
    }

    // Удаление категории
    suspend fun deleteCategory(categoryId: String) {
        categoriesCollection
            .document(categoryId)
            .delete()
            .await()
    }
}
