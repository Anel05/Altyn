package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.repository.FavoriteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class FavoriteUiState(
    val isLoading: Boolean = false,
    val productIds: List<String> = emptyList(),
    val error: String? = null
)

class FavoriteViewModel(
    private val repository: FavoriteRepository =
        FavoriteRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoriteUiState())
    val uiState: StateFlow<FavoriteUiState> = _uiState

    // Загрузка избранного
    fun loadFavorites(buyerId: String) {
        viewModelScope.launch {
            _uiState.value = FavoriteUiState(isLoading = true)

            try {
                val ids = repository.getFavoriteIds(buyerId)

                _uiState.value = FavoriteUiState(
                    productIds = ids
                )
            } catch (e: Exception) {
                setError(e, "Failed to load favorites")
            }
        }
    }

    // Добавление в избранное
    fun addFavorite(buyerId: String, productId: String) {
        viewModelScope.launch {
            try {
                repository.addFavorite(buyerId, productId)
                loadFavorites(buyerId)
            } catch (e: Exception) {
                setError(e, "Failed to add favorite")
            }
        }
    }

    // Удаление из избранного
    fun removeFavorite(buyerId: String, productId: String) {
        viewModelScope.launch {
            try {
                repository.removeFavorite(buyerId, productId)
                loadFavorites(buyerId)
            } catch (e: Exception) {
                setError(e, "Failed to remove favorite")
            }
        }
    }

    // Проверка наличия товара в избранном
    fun isFavorite(productId: String): Boolean {
        return productId in _uiState.value.productIds
    }

    // Очистка избранного
    fun clearFavorites(buyerId: String) {
        viewModelScope.launch {
            try {
                repository.clearFavorites(buyerId)
                loadFavorites(buyerId)
            } catch (e: Exception) {
                setError(e, "Failed to clear favorites")
            }
        }
    }

    private fun setError(
        exception: Exception,
        defaultMessage: String
    ) {
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            error = exception.localizedMessage ?: defaultMessage
        )
    }
}
