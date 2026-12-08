package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Store

class StoreRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private val storesCollection = firestore.collection("stores")

    private fun getCurrentUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")
    }

    suspend fun createStore(store: Store): String {
        val currentUserId = getCurrentUserId()

        require(store.ownerId == currentUserId) {
            "You can only create your own store"
        }

        require(store.name.isNotBlank()) {
            "Store name cannot be empty"
        }

        val document = storesCollection.document(currentUserId)

        val existingStore = document.get()
            .awaitHandled("checking existing store")

        require(!existingStore.exists()) {
            "This user already has a store"
        }

        val newStore = store.copy(
            storeId = currentUserId,
            ownerId = currentUserId
        )

        document.set(newStore)
            .awaitHandled("creating store")

        return currentUserId
    }

    suspend fun getStoreById(storeId: String): Store? {
        val currentUserId = getCurrentUserId()

        require(storeId == currentUserId) {
            "You can only access your own store"
        }

        val document = storesCollection.document(storeId)
            .get()
            .awaitHandled("loading store")

        return document.toObject(Store::class.java)
    }

    /** Public store profile used to label products in the buyer catalog. */
    suspend fun getPublicStoreById(storeId: String): Store? {
        if (storeId.isBlank()) return null
        val document = storesCollection.document(storeId).get()
            .awaitHandled("loading public store")
        return document.toObject(Store::class.java)
    }

    suspend fun getPublicStores(): List<Store> = storesCollection.get()
        .awaitHandled("loading public stores")
        .documents.mapNotNull { it.toObject(Store::class.java) }
        .filter { it.name.isNotBlank() }

    suspend fun getStoreByOwnerId(ownerId: String): Store? {
        val currentUserId = getCurrentUserId()

        require(ownerId == currentUserId) {
            "You can only access your own store"
        }

        return getStoreById(ownerId)
    }

    suspend fun updateStore(store: Store) {
        val currentUserId = getCurrentUserId()

        require(store.ownerId == currentUserId) {
            "You can only update your own store"
        }

        require(store.storeId == currentUserId) {
            "Store ID must match owner ID"
        }

        require(store.name.isNotBlank()) {
            "Store name cannot be empty"
        }

        storesCollection.document(currentUserId)
            .update(
                mapOf(
                    "name" to store.name,
                    "description" to store.description,
                    "logoUrl" to store.logoUrl
                )
            )
            .awaitHandled("updating store")
    }

    suspend fun deleteStore(storeId: String) {
        val currentUserId = getCurrentUserId()

        require(storeId == currentUserId) {
            "You can only delete your own store"
        }

        storesCollection.document(currentUserId)
            .delete()
            .awaitHandled("deleting store")
    }
}
