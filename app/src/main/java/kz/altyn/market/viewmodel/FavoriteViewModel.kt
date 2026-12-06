package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.repository.FavoriteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class FavoriteUiState(
    val isLoading: Boolean = false,
    val productIds: List<String> = emptyList(),
    val error: String? = null
)

class FavoriteViewModel(
    private val repository: FavoriteRepository = FavoriteRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoriteUiState())
    val uiState: StateFlow<FavoriteUiState> = _uiState

    fun loadFavorites(buyerId: String) {
        viewModelScope.launch {
            beginOperation()
            try {
                refreshFavorites(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load favorites")
            }
        }
    }

    fun addFavorite(buyerId: String, productId: String) {
        viewModelScope.launch {
            beginOperation()
            try {
                repository.addFavorite(buyerId, productId)
                refreshFavorites(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to add favorite")
            }
        }
    }

    fun removeFavorite(buyerId: String, productId: String) {
        viewModelScope.launch {
            beginOperation()
            try {
                repository.removeFavorite(buyerId, productId)
                refreshFavorites(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to remove favorite")
            }
        }
    }

    fun isFavorite(productId: String): Boolean =
        productId in _uiState.value.productIds

    fun clearFavorites(buyerId: String) {
        viewModelScope.launch {
            beginOperation()
            try {
                repository.clearFavorites(buyerId)
                refreshFavorites(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to clear favorites")
            }
        }
    }

    private suspend fun refreshFavorites(buyerId: String) {
        val ids = repository.getFavoriteIds(buyerId)
        _uiState.value = FavoriteUiState(productIds = ids)
    }

    private fun beginOperation() {
        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
    }

    private fun setError(exception: Exception, defaultMessage: String) {
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            error = exception.localizedMessage ?: defaultMessage
        )
    }
}
