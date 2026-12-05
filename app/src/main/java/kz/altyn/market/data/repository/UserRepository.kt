package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.User
import kotlinx.coroutines.tasks.await

class UserRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val usersCollection =
        firestore.collection("users")

    suspend fun createUserProfile(user: User) {
        require(user.uid.isNotBlank()) {
            "User ID cannot be empty"
        }

        require(user.role in listOf("BUYER", "SELLER")) {
            "Invalid user role"
        }

        usersCollection
            .document(user.uid)
            .set(user)
            .await()
    }

    suspend fun getUserProfile(uid: String): User? {
        require(uid.isNotBlank()) {
            "User ID cannot be empty"
        }

        val snapshot = usersCollection
            .document(uid)
            .get()
            .await()

        return snapshot.toObject(User::class.java)
    }

    suspend fun updateUserProfile(user: User) {
        require(user.uid.isNotBlank()) {
            "User ID cannot be empty"
        }

        usersCollection
            .document(user.uid)
            .update(
                mapOf(
                    "name" to user.name,
                    "photoUrl" to user.photoUrl
                )
            )
            .await()
    }
}
