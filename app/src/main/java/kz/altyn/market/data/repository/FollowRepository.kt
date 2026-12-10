package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/** Подписки покупателя на магазины: users/{uid}/following/{storeId}. */
class FollowRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    private fun followingOf(uid: String) =
        firestore.collection("users").document(uid).collection("following")

    private fun currentUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User is not authenticated")

    suspend fun getFollowedStoreIds(): Set<String> {
        val uid = currentUserId()
        return followingOf(uid).get()
            .awaitHandled("loading followed stores")
            .documents.map { it.id }.toSet()
    }

    suspend fun follow(storeId: String) {
        require(storeId.isNotBlank()) { "Store ID cannot be empty" }
        val uid = currentUserId()
        followingOf(uid).document(storeId)
            .set(mapOf("storeId" to storeId, "createdAt" to System.currentTimeMillis()))
            .awaitHandled("following store")
    }

    suspend fun unfollow(storeId: String) {
        require(storeId.isNotBlank()) { "Store ID cannot be empty" }
        val uid = currentUserId()
        followingOf(uid).document(storeId).delete()
            .awaitHandled("unfollowing store")
    }
}
