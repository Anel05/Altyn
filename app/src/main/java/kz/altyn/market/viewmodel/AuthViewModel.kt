package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.User
import kz.altyn.market.data.repository.AuthRepository
import kz.altyn.market.data.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null,
    val user: User? = null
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
                    name = name,
                    email = email,
                    password = password,
                    role = role
                )

                val user = userRepository.getUserProfile(firebaseUser.uid)

                _uiState.value = AuthUiState(
                    isSuccess = true,
                    user = user
                )

            } catch (e: Exception) {
                _uiState.value = AuthUiState(
                    error = e.localizedMessage ?: "Registration failed"
                )
            }
        }
    }

    // Авторизация
    fun login(email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)

            try {
                val firebaseUser = repository.login(email, password)
                val user = userRepository.getUserProfile(firebaseUser.uid)

                if (user == null) {
                    _uiState.value = AuthUiState(
                        error = "User profile not found"
                    )
                    return@launch
                }

                _uiState.value = AuthUiState(
                    isSuccess = true,
                    user = user
                )

            } catch (e: Exception) {
                _uiState.value = AuthUiState(
                    error = e.localizedMessage ?: "Login failed"
                )
            }
        }
    }

    // Получение профиля пользователя
    fun loadUserProfile(uid: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)

            try {
                val user = userRepository.getUserProfile(uid)

                if (user == null) {
                    _uiState.value = AuthUiState(
                        error = "User profile not found"
                    )
                    return@launch
                }

                _uiState.value = AuthUiState(
                    isSuccess = true,
                    user = user
                )

            } catch (e: Exception) {
                _uiState.value = AuthUiState(
                    error = e.localizedMessage ?: "Failed to load profile"
                )
            }
        }
    }

    // Сброс состояния
    fun resetState() {
        _uiState.value = AuthUiState()
    }

    // Выход из аккаунта
    fun logout() {
        repository.logout()
        resetState()
    }
}
