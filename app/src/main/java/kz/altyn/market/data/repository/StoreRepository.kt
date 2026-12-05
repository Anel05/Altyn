package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Store
import kotlinx.coroutines.tasks.await

class StoreRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val storesCollection =
        firestore.collection("stores")

    // Создание магазина
    suspend fun createStore(store: Store): String {
        require(store.ownerId.isNotBlank()) {
            "Owner ID cannot be empty"
        }

        require(store.name.isNotBlank()) {
            "Store name cannot be empty"
        }

        val document = storesCollection.document()

        val newStore = store.copy(
            storeId = document.id
        )

        document.set(newStore).await()

        return document.id
    }

    // Получение магазина по ID
    suspend fun getStoreById(storeId: String): Store? {
        val document = storesCollection
            .document(storeId)
            .get()
            .await()

        return document.toObject(Store::class.java)
    }

    // Получение магазина конкретного продавца
    suspend fun getStoreByOwnerId(ownerId: String): Store? {
        val snapshot = storesCollection
            .whereEqualTo("ownerId", ownerId)
            .limit(1)
            .get()
            .await()

        return snapshot.documents.firstOrNull()
            ?.toObject(Store::class.java)
    }

    // Обновление профиля магазина
    suspend fun updateStore(store: Store) {
        require(store.storeId.isNotBlank()) {
            "Store ID cannot be empty"
        }

        require(store.ownerId.isNotBlank()) {
            "Owner ID cannot be empty"
        }

        storesCollection
            .document(store.storeId)
            .set(store)
            .await()
    }

    // Удаление магазина
    suspend fun deleteStore(storeId: String) {
        require(storeId.isNotBlank()) {
            "Store ID cannot be empty"
        }

        storesCollection
            .document(storeId)
            .delete()
            .await()
    }
}
