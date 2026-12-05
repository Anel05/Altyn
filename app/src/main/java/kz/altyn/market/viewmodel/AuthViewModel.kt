package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.User
import kz.altyn.market.data.repository.AuthRepository
import kz.altyn.market.data.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val isLoggedIn: Boolean = false,
    val user: User? = null,
    val message: String? = null,
    val error: String? = null
)

class AuthViewModel(
    private val repository: AuthRepository = AuthRepository(),
    private val userRepository: UserRepository = UserRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState

    // Регистрация
    fun register(
        name: String,
        email: String,
        password: String,
        role: String
    ) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)

            try {
                val firebaseUser = repository.register(
                    name,
                    email,
                    password,
                    role
                )

                val user = userRepository.getUserProfile(
                    firebaseUser.uid
                ) ?: throw IllegalStateException(
                    "User profile not found"
                )

                _uiState.value = AuthUiState(
                    isSuccess = true,
                    isLoggedIn = true,
                    user = user,
                    message = "Registration successful"
                )

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = AuthUiState(
                    error = e.localizedMessage ?: "Registration failed"
                )
            }
        }
    }

    // Вход
    fun login(email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)

            try {
                val firebaseUser = repository.login(email, password)

                val user = userRepository.getUserProfile(
                    firebaseUser.uid
                ) ?: throw IllegalStateException(
                    "User profile not found"
                )

                _uiState.value = AuthUiState(
                    isSuccess = true,
                    isLoggedIn = true,
                    user = user,
                    message = "Login successful"
                )

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = AuthUiState(
                    error = e.localizedMessage ?: "Login failed"
                )
            }
        }
    }

    // Восстановление сессии
    fun checkSession() {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)

            try {
                val uid = repository.getCurrentUserId()

                if (uid == null) {
                    _uiState.value = AuthUiState()
                    return@launch
                }

                val user = userRepository.getUserProfile(uid)

                if (user == null) {
                    repository.logout()

                    _uiState.value = AuthUiState(
                        error = "User profile not found"
                    )
                    return@launch
                }

                _uiState.value = AuthUiState(
                    isSuccess = true,
                    isLoggedIn = true,
                    user = user,
                    message = "Session restored"
                )

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = AuthUiState(
                    error = e.localizedMessage
                        ?: "Session check failed"
                )
            }
        }
    }

    // Восстановление пароля
    fun resetPassword(email: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)

            try {
                repository.resetPassword(email)

                _uiState.value = AuthUiState(
                    isSuccess = true,
                    message = "Password reset email sent"
                )

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = AuthUiState(
                    error = e.localizedMessage
                        ?: "Password reset failed"
                )
            }
        }
    }

    // Выход
    fun logout() {
        repository.logout()

        _uiState.value = AuthUiState(
            message = "Logged out successfully"
        )
    }

    // Очистка сообщений
    fun resetState() {
        _uiState.value = AuthUiState()
    }
}
