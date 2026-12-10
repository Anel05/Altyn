package kz.altyn.market.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.IOException

class RepositoryException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

object RepositoryErrorHandler {

    suspend fun <T> execute(
        operation: String,
        block: suspend () -> T
    ): T {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: RepositoryException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: FirebaseAuthException) {
            throw RepositoryException(authMessage(e.errorCode), e)
        } catch (e: FirebaseFirestoreException) {
            throw RepositoryException(firestoreMessage(e.code), e)
        } catch (e: IOException) {
            throw RepositoryException("Check your internet connection", e)
        } catch (e: FirebaseException) {
            throw RepositoryException("Firebase service is temporarily unavailable", e)
        } catch (e: Exception) {
            throw RepositoryException("Operation failed: $operation", e)
        }
    }

    private fun authMessage(code: String): String = when (code) {
        "ERROR_INVALID_EMAIL" -> "Invalid email address"
        "ERROR_EMAIL_ALREADY_IN_USE" -> "This email is already registered"
        "ERROR_WEAK_PASSWORD" -> "Password is too weak"
        "ERROR_USER_NOT_FOUND",
        "ERROR_INVALID_CREDENTIAL",
        "ERROR_WRONG_PASSWORD" -> "Invalid email or password"
        "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Try again later"
        "ERROR_USER_DISABLED" -> "This account has been disabled"
        else -> "Authentication error"
    }

    private fun firestoreMessage(code: FirebaseFirestoreException.Code): String = when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Permission denied"
        FirebaseFirestoreException.Code.UNAVAILABLE -> "Service temporarily unavailable"
        FirebaseFirestoreException.Code.NOT_FOUND -> "Requested data was not found"
        FirebaseFirestoreException.Code.ALREADY_EXISTS -> "This record already exists"
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> "Request timed out"
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "Request limit exceeded"
        else -> "Database error"
    }
}

suspend fun <T> Task<T>.awaitHandled(operation: String): T =
    RepositoryErrorHandler.execute(operation) { this@awaitHandled.await() }
