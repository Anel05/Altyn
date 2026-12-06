package kz.altyn.market

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import kz.altyn.market.data.repository.AuthRepository
import kz.altyn.market.data.repository.UserRepository
import kz.altyn.market.viewmodel.AuthViewModel

@RunWith(AndroidJUnit4::class)
class AuthRepositoryTest {

    @Test
    fun register_createsAuthenticationUserAndFirestoreProfile() = runBlocking {
        val authRepository = AuthRepository()
        val userRepository = UserRepository()

        val email = "altyn.test.${System.currentTimeMillis()}@gmail.com"
        val password = "AltynTest123!"
        val name = "Altyn Test"

        val firebaseUser = authRepository.register(
            name = name,
            email = email,
            password = password
        )

        assertNotNull(firebaseUser)
        assertEquals(email, firebaseUser.email)

        val profile = userRepository.getUserProfile(firebaseUser.uid)

        assertNotNull("Firestore profile must exist", profile)
        assertEquals(firebaseUser.uid, profile?.uid)
        assertEquals(name, profile?.name)
        assertEquals(email, profile?.email)
        assertEquals("BUYER", profile?.role)

        authRepository.logout()
    }

    @Test
    fun loginAndLogout_workCorrectly() = runBlocking {
        val authRepository = AuthRepository()

        val email = "altyn.login.${System.currentTimeMillis()}@gmail.com"
        val password = "AltynTest123!"

        authRepository.register(
            name = "Login Test",
            email = email,
            password = password
        )

        assertEquals(true, authRepository.isLoggedIn())

        authRepository.logout()
        assertEquals(false, authRepository.isLoggedIn())

        val firebaseUser = authRepository.login(
            email = email,
            password = password
        )

        assertNotNull(firebaseUser)
        assertEquals(email, firebaseUser.email)
        assertEquals(true, authRepository.isLoggedIn())

        authRepository.logout()
        assertEquals(false, authRepository.isLoggedIn())
    }

    @Test
    fun checkSession_restoresUserProfile() = runBlocking {
        val authRepository = AuthRepository()
        val userRepository = UserRepository()

        val email = "altyn.session.${System.currentTimeMillis()}@gmail.com"
        val password = "AltynTest123!"

        val firebaseUser = authRepository.register(
            name = "Session Test",
            email = email,
            password = password
        )

        val uid = firebaseUser.uid

        val viewModel = AuthViewModel(
            repository = authRepository,
            userRepository = userRepository
        )

        viewModel.checkSession()

        kotlinx.coroutines.delay(3000)

        val state = viewModel.uiState.value

        assertEquals(true, state.isLoggedIn)
        assertEquals(uid, state.user?.uid)
        assertEquals("Session Test", state.user?.name)
        assertEquals("BUYER", state.user?.role)

        authRepository.logout()
    }

    @Test
    fun resetPassword_sendsResetEmail() = runBlocking {
        val authRepository = AuthRepository()

        val email = "altyn.reset.${System.currentTimeMillis()}@gmail.com"
        val password = "AltynTest123!"

        authRepository.register(
            name = "Reset Test",
            email = email,
            password = password
        )

        authRepository.resetPassword(email)

        authRepository.logout()
    }

    @Test
    fun register_rejectsShortPassword() = runBlocking {
        val authRepository = AuthRepository()

        try {
            authRepository.register(
                name = "Test",
                email = "invalid.test@example.com",
                password = "123"
            )

            throw AssertionError("Registration should have failed")
        } catch (e: IllegalArgumentException) {
            assertEquals(
                "Password must contain at least 6 characters",
                e.message
            )
        }
    }

    @Test
    fun login_rejectsEmptyEmail() = runBlocking {
        val authRepository = AuthRepository()

        try {
            authRepository.login(
                email = "",
                password = "AltynTest123!"
            )

            throw AssertionError("Login should have failed")
        } catch (e: IllegalArgumentException) {
            assertEquals("Email cannot be empty", e.message)
        }
    }

    @Test
    fun register_rejectsExistingEmail() = runBlocking {
        val authRepository = AuthRepository()

        val email = "altyn.duplicate.${System.currentTimeMillis()}@gmail.com"
        val password = "AltynTest123!"

        authRepository.register(
            name = "First User",
            email = email,
            password = password
        )

        authRepository.logout()

        try {
            authRepository.register(
                name = "Second User",
                email = email,
                password = password
            )

            throw AssertionError("Duplicate registration should fail")
        } catch (e: IllegalStateException) {
            assertEquals("This email is already registered", e.message)
        } finally {
            authRepository.logout()
        }
    }

    @Test
    fun login_rejectsWrongPassword() = runBlocking {
        val authRepository = AuthRepository()

        val email = "altyn.wrongpass.${System.currentTimeMillis()}@gmail.com"
        val correctPassword = "AltynTest123!"

        authRepository.register(
            name = "Wrong Password Test",
            email = email,
            password = correctPassword
        )

        authRepository.logout()

        try {
            authRepository.login(
                email = email,
                password = "WrongPassword123!"
            )

            throw AssertionError("Login should fail with wrong password")
        } catch (e: IllegalStateException) {
            assertEquals("Invalid email or password", e.message)
        } finally {
            authRepository.logout()
        }
    }

    @Test
    fun register_alwaysSavesBuyerRole() = runBlocking {
        val authRepository = AuthRepository()
        val userRepository = UserRepository()

        val email = "altyn.seller.${System.currentTimeMillis()}@gmail.com"

        val firebaseUser = authRepository.register(
            name = "Seller Test",
            email = email,
            password = "AltynTest123!"
        )

        val profile = userRepository.getUserProfile(firebaseUser.uid)

        assertNotNull(profile)
        assertEquals("BUYER", profile?.role)
        assertEquals("Seller Test", profile?.name)

        authRepository.logout()
    }
}
