package kz.altyn.market.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kz.altyn.market.data.model.User
import kotlinx.coroutines.tasks.await

class UserRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {

    private val usersCollection = firestore.collection("users")

    suspend fun createUserProfile(user: User) {
        usersCollection
            .document(user.uid)
            .set(user)
            .await()
    }

    suspend fun getUserProfile(uid: String): User? {
        val document = usersCollection
            .document(uid)
            .get()
            .await()

        return document.toObject(User::class.java)
    }

    suspend fun updateUserProfile(user: User) {
        usersCollection
            .document(user.uid)
            .set(user)
            .await()
    }
}
