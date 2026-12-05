package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.repository.OrderRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class OrderUiState(
    val isLoading: Boolean = false,
    val orders: List<Order> = emptyList(),
    val selectedOrder: Order? = null,
    val createdOrders: List<Order> = emptyList(),
    val error: String? = null,
    val isSuccess: Boolean = false
)

class OrderViewModel(
    private val repository: OrderRepository = OrderRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(OrderUiState())
    val uiState: StateFlow<OrderUiState> = _uiState

    // Оформление заказа
    fun createOrders(buyerId: String, address: String) {
        viewModelScope.launch {
            _uiState.value = OrderUiState(isLoading = true)

            try {
                val orders = repository.createOrders(
                    buyerId = buyerId,
                    address = address
                )

                _uiState.value = OrderUiState(
                    createdOrders = orders,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = OrderUiState(
                    error = e.localizedMessage
                        ?: "Failed to create order"
                )
            }
        }
    }

    // История заказов покупателя
    fun loadBuyerOrders(buyerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val orders = repository.getBuyerOrders(buyerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    orders = orders
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load orders")
            }
        }
    }

    // Детали заказа
    fun loadOrder(orderId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val order = repository.getOrderById(orderId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    selectedOrder = order,
                    error = if (order == null) {
                        "Order not found"
                    } else {
                        null
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load order")
            }
        }
    }

    fun resetState() {
        _uiState.value = OrderUiState()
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
