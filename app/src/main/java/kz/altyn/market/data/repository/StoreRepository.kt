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
            ownerId = currentUserId,
            rating = 0.0,
            reviewCount = 0,
            isVerified = false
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

        val accentColor = store.accentColor.trim()
        require(accentColor.isEmpty() || HEX_COLOR.matches(accentColor)) {
            "Accent color must be a HEX value like #1F4D3A"
        }

        val country = store.country.trim().uppercase()
        require(country.isEmpty() || COUNTRY_CODE.matches(country)) {
            "Country must be a two-letter ISO code like KZ"
        }

        // isVerified, rating и reviewCount отсюда не пишем: правила это запрещают.
        storesCollection.document(currentUserId)
            .update(
                mapOf(
                    "name" to store.name,
                    "description" to store.description,
                    "logoUrl" to store.logoUrl,
                    "coverUrl" to store.coverUrl.trim(),
                    "accentColor" to accentColor,
                    "country" to country
                )
            )
            .awaitHandled("updating store")
    }

    /** Сторис магазина: список URL фото или видео (Cloudinary), до 20 штук. */
    suspend fun updateStories(stories: List<String>) {
        val currentUserId = getCurrentUserId()
        val cleaned = stories.map(String::trim).filter(String::isNotEmpty).distinct()
        require(cleaned.size <= 20) { "A store can have at most 20 stories" }
        require(cleaned.all { it.startsWith("https://") }) { "Stories must be https URLs" }

        storesCollection.document(currentUserId)
            .update("stories", cleaned)
            .awaitHandled("updating store stories")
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

    private companion object {
        val HEX_COLOR = Regex("^#[0-9A-Fa-f]{6}$")
        val COUNTRY_CODE = Regex("^[A-Z]{2}$")
    }
}
