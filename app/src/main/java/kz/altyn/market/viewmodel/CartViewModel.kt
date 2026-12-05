package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Cart
import kz.altyn.market.data.model.CartItem
import kz.altyn.market.data.repository.CartRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class CartUiState(
    val isLoading: Boolean = false,
    val cart: Cart? = null,
    val total: Double = 0.0,
    val error: String? = null
)

class CartViewModel(
    private val repository: CartRepository = CartRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(CartUiState())
    val uiState: StateFlow<CartUiState> = _uiState

    fun loadCart(buyerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                refreshCart(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load cart")
            }
        }
    }

    fun addItem(buyerId: String, item: CartItem) {
        viewModelScope.launch {
            beginOperation()
            try {
                repository.addItem(buyerId, item)
                refreshCart(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to add item")
            }
        }
    }

    fun updateQuantity(buyerId: String, productId: String, quantity: Int) {
        viewModelScope.launch {
            beginOperation()
            try {
                repository.updateQuantity(buyerId, productId, quantity)
                refreshCart(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to update quantity")
            }
        }
    }

    fun removeItem(buyerId: String, productId: String) {
        viewModelScope.launch {
            beginOperation()
            try {
                repository.removeItem(buyerId, productId)
                refreshCart(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to remove item")
            }
        }
    }

    fun clearCart(buyerId: String) {
        viewModelScope.launch {
            beginOperation()
            try {
                repository.clearCart(buyerId)
                refreshCart(buyerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to clear cart")
            }
        }
    }

    private suspend fun refreshCart(buyerId: String) {
        val cart = repository.getCart(buyerId)
        val total = cart.items.sumOf { it.price * it.quantity }
        _uiState.value = CartUiState(cart = cart, total = total)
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
