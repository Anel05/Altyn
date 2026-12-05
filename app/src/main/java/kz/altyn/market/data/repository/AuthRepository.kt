package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kz.altyn.market.data.model.User
import kotlinx.coroutines.tasks.await

class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val userRepository: UserRepository = UserRepository()
) {

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    suspend fun register(
        name: String,
        email: String,
        password: String,
        role: String = "BUYER"
    ): FirebaseUser {

        require(role == "BUYER" || role == "SELLER") {
            "Invalid user role"
        }

        val result = auth.createUserWithEmailAndPassword(
            email.trim(),
            password
        ).await()

        val firebaseUser = result.user
            ?: throw IllegalStateException("Registration failed")

        val userProfile = User(
            uid = firebaseUser.uid,
            name = name.trim(),
            email = email.trim(),
            role = role
        )

        try {
            userRepository.createUserProfile(userProfile)
        } catch (e: Exception) {
            auth.signOut()
            throw e
        }

        return firebaseUser
    }

    suspend fun login(
        email: String,
        password: String
    ): FirebaseUser {
        val result = auth.signInWithEmailAndPassword(
            email.trim(),
            password
        ).await()

        return result.user
            ?: throw IllegalStateException("Login failed")
    }

    fun logout() {
        auth.signOut()
    }

    suspend fun resetPassword(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }
}

