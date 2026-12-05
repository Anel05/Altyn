package kz.altyn.market.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kz.altyn.market.data.model.User
import kotlinx.coroutines.tasks.await

class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val userRepository: UserRepository = UserRepository()
) {

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    fun isLoggedIn(): Boolean {
        return auth.currentUser != null
    }

    fun getCurrentUserId(): String? {
        return auth.currentUser?.uid
    }

    // Регистрация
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

        require(role == "BUYER" || role == "SELLER") {
            "Invalid user role"
        }

        val result = try {
            auth.createUserWithEmailAndPassword(
                email.trim(),
                password
            ).await()
        } catch (e: Exception) {
            throw IllegalStateException(
                getErrorMessage(e, "Registration failed"),
                e
            )
        }

        val firebaseUser = result.user
            ?: throw IllegalStateException("Registration failed")

        val profile = User(
            uid = firebaseUser.uid,
            name = name.trim(),
            email = email.trim(),
            role = role
        )

        try {
            userRepository.createUserProfile(profile)
        } catch (e: Exception) {
            try {
                firebaseUser.delete().await()
            } catch (deleteError: Exception) {
                e.addSuppressed(deleteError)
            }

            auth.signOut()

            throw IllegalStateException(
                getErrorMessage(e, "Failed to save user profile"),
                e
            )
        }

        return firebaseUser
    }

    // Вход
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
            val result = auth.signInWithEmailAndPassword(
                email.trim(),
                password
            ).await()

            result.user
                ?: throw IllegalStateException("Login failed")

        } catch (e: Exception) {
            throw IllegalStateException(
                getErrorMessage(e, "Login failed"),
                e
            )
        }
    }

    // Выход
    fun logout() {
        auth.signOut()
    }

    // Восстановление пароля
    suspend fun resetPassword(email: String) {
        require(email.isNotBlank()) {
            "Email cannot be empty"
        }

        try {
            auth.sendPasswordResetEmail(email.trim()).await()
        } catch (e: Exception) {
            throw IllegalStateException(
                getErrorMessage(e, "Password reset failed"),
                e
            )
        }
    }

    // Обработка ошибок
    private fun getErrorMessage(
        exception: Exception,
        defaultMessage: String
    ): String {

        return when (exception) {

            is FirebaseAuthException -> {
                when (exception.errorCode) {
                    "ERROR_INVALID_EMAIL" ->
                        "Invalid email address"

                    "ERROR_EMAIL_ALREADY_IN_USE" ->
                        "This email is already registered"

                    "ERROR_WEAK_PASSWORD" ->
                        "Password is too weak"

                    "ERROR_USER_NOT_FOUND",
                    "ERROR_INVALID_CREDENTIAL",
                    "ERROR_WRONG_PASSWORD" ->
                        "Invalid email or password"

                    "ERROR_TOO_MANY_REQUESTS" ->
                        "Too many attempts. Try again later"

                    "ERROR_USER_DISABLED" ->
                        "This account has been disabled"

                    else -> defaultMessage
                }
            }

            is FirebaseFirestoreException -> {
                when (exception.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                        "Access denied. Check Firestore Security Rules"

                    FirebaseFirestoreException.Code.UNAVAILABLE ->
                        "Firebase is temporarily unavailable"

                    else -> defaultMessage
                }
            }

            else -> exception.localizedMessage ?: defaultMessage
        }
    }
}
