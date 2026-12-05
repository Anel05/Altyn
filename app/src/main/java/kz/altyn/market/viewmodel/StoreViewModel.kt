package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Store
import kz.altyn.market.data.repository.StoreRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class StoreUiState(
    val isLoading: Boolean = false,
    val store: Store? = null,
    val error: String? = null,
    val isSuccess: Boolean = false
)

class StoreViewModel(
    private val repository: StoreRepository = StoreRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(StoreUiState())
    val uiState: StateFlow<StoreUiState> = _uiState

    // Загрузка магазина продавца
    fun loadStore(ownerId: String) {
        viewModelScope.launch {
            _uiState.value = StoreUiState(isLoading = true)

            try {
                val store = repository.getStoreByOwnerId(ownerId)

                _uiState.value = StoreUiState(
                    store = store
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load store")
            }
        }
    }

    // Создание магазина
    fun createStore(store: Store) {
        viewModelScope.launch {
            _uiState.value = StoreUiState(isLoading = true)

            try {
                repository.createStore(store)

                val savedStore =
                    repository.getStoreByOwnerId(store.ownerId)

                _uiState.value = StoreUiState(
                    store = savedStore,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to create store")
            }
        }
    }

    // Обновление магазина
    fun updateStore(store: Store) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                repository.updateStore(store)

                _uiState.value = StoreUiState(
                    isLoading = false,
                    store = store,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to update store")
            }
        }
    }

    fun resetState() {
        _uiState.value = StoreUiState()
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
