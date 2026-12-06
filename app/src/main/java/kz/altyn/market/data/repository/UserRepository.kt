package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.User

class UserRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val usersCollection = firestore.collection("users")

    suspend fun createUserProfile(user: User) {
        require(user.uid.isNotBlank()) { "User ID cannot be empty" }
        require(user.name.isNotBlank()) { "Name cannot be empty" }
        require(user.email.isNotBlank()) { "Email cannot be empty" }
        require(user.role == "BUYER") {
            "New accounts must have BUYER role"
        }

        usersCollection.document(user.uid).set(user)
            .awaitHandled("creating user profile")
    }

    suspend fun getUserProfile(uid: String): User? {
        require(uid.isNotBlank()) { "User ID cannot be empty" }

        val snapshot = usersCollection.document(uid).get()
            .awaitHandled("loading user profile")

        return snapshot.toObject(User::class.java)
    }

    suspend fun updateUserProfile(user: User) {
        require(user.uid.isNotBlank()) { "User ID cannot be empty" }
        require(user.name.isNotBlank()) { "Name cannot be empty" }

        usersCollection.document(user.uid).update(
            mapOf(
                "name" to user.name,
                "photoUrl" to user.photoUrl
            )
        ).awaitHandled("updating user profile")
    }
}
