package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.Store

class StoreRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val storesCollection = firestore.collection("stores")

    suspend fun createStore(store: Store): String {
        require(store.ownerId.isNotBlank()) { "Owner ID cannot be empty" }
        require(store.name.isNotBlank()) { "Store name cannot be empty" }
        val document = storesCollection.document()
        val newStore = store.copy(storeId = document.id)
        document.set(newStore).awaitHandled("creating store")
        return document.id
    }

    suspend fun getStoreById(storeId: String): Store? {
        require(storeId.isNotBlank()) { "Store ID cannot be empty" }
        val document = storesCollection.document(storeId).get()
            .awaitHandled("loading store")
        return document.toObject(Store::class.java)
    }

    suspend fun getStoreByOwnerId(ownerId: String): Store? {
        require(ownerId.isNotBlank()) { "Owner ID cannot be empty" }
        val snapshot = storesCollection.whereEqualTo("ownerId", ownerId).limit(1)
            .get().awaitHandled("loading seller store")
        return snapshot.documents.firstOrNull()?.toObject(Store::class.java)
    }

    suspend fun updateStore(store: Store) {
        require(store.storeId.isNotBlank()) { "Store ID cannot be empty" }
        require(store.ownerId.isNotBlank()) { "Owner ID cannot be empty" }
        require(store.name.isNotBlank()) { "Store name cannot be empty" }
        storesCollection.document(store.storeId).set(store)
            .awaitHandled("updating store")
    }

    suspend fun deleteStore(storeId: String) {
        require(storeId.isNotBlank()) { "Store ID cannot be empty" }
        storesCollection.document(storeId).delete().awaitHandled("deleting store")
    }
}
