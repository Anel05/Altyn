package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kz.altyn.market.data.model.User

class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val userRepository: UserRepository = UserRepository()
) {

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    fun isLoggedIn(): Boolean = auth.currentUser != null

    fun getCurrentUserId(): String? = auth.currentUser?.uid

    suspend fun register(
        name: String,
        email: String,
        password: String,
        role: String
    ): FirebaseUser {

        require(name.isNotBlank()) {
            "Name cannot be empty"
        }

        require(email.isNotBlank()) {
            "Email cannot be empty"
        }

        require(password.length >= 6) {
            "Password must contain at least 6 characters"
        }

        require(role in listOf("BUYER", "SELLER")) {
            "Invalid user role"
        }

        val normalizedEmail = email.trim()

        val firebaseUser = try {
            RepositoryErrorHandler.execute("registration") {
                auth.createUserWithEmailAndPassword(
                    normalizedEmail,
                    password
                ).await().user
                    ?: throw IllegalStateException("Account creation failed")
            }
        } catch (e: RepositoryException) {
            throw IllegalStateException(e.message, e)
        }

        val profile = User(
            uid = firebaseUser.uid,
            name = name.trim(),
            email = normalizedEmail,
            role = role
        )

        try {
            userRepository.createUserProfile(profile)

        } catch (e: CancellationException) {
            rollbackRegistration(firebaseUser, e)
            throw e

        } catch (e: Exception) {
            rollbackRegistration(firebaseUser, e)

            if (e is RepositoryException) {
                throw IllegalStateException(e.message, e)
            }

            throw e
        }

        return firebaseUser
    }

    suspend fun login(
        email: String,
        password: String
    ): FirebaseUser {

        require(email.isNotBlank()) {
            "Email cannot be empty"
        }

        require(password.isNotBlank()) {
            "Password cannot be empty"
        }

        return try {
            RepositoryErrorHandler.execute("login") {
                auth.signInWithEmailAndPassword(
                    email.trim(),
                    password
                ).await().user
                    ?: throw IllegalStateException("Login failed")
            }
        } catch (e: RepositoryException) {
            throw IllegalStateException(e.message, e)
        }
    }

    fun logout() {
        auth.signOut()
    }

    suspend fun resetPassword(email: String) {
        require(email.isNotBlank()) {
            "Email cannot be empty"
        }

        RepositoryErrorHandler.execute("sending password reset email") {
            auth.sendPasswordResetEmail(email.trim()).await()
        }
    }

    private suspend fun rollbackRegistration(
        user: FirebaseUser,
        originalError: Throwable
    ) {
        try {
            user.delete().await()
        } catch (rollbackError: CancellationException) {
            originalError.addSuppressed(rollbackError)
        } catch (rollbackError: Exception) {
            originalError.addSuppressed(rollbackError)
        } finally {
            auth.signOut()
        }
    }
}
