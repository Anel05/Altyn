package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.repository.OrderRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    fun createOrders(buyerId: String, address: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                isSuccess = false
            )

            try {
                val created = repository.createOrders(buyerId, address)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    createdOrders = created,
                    isSuccess = true,
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось создать заказ")
            }
        }
    }

    fun loadBuyerOrders(buyerId: String) {
        loadOrders {
            repository.getBuyerOrders(buyerId)
        }
    }

    /**
     * Загружает только заказы, относящиеся к магазину текущего продавца.
     * sellerId здесь должен быть UID владельца магазина.
     */
    fun loadSellerOrders(sellerId: String) {
        loadOrders {
            repository.getSellerOrders(sellerId)
        }
    }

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
                    error = if (order == null) "Заказ не найден" else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось загрузить заказ")
            }
        }
    }

    /**
     * Меняет статус заказа и повторно загружает список продавца.
     */
    fun updateSellerOrderStatus(
        sellerId: String,
        orderId: String,
        newStatus: String
    ) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                isSuccess = false
            )

            try {
                val currentOrder = _uiState.value.orders.firstOrNull {
                    it.orderId == orderId
                } ?: repository.getOrderById(orderId)
                ?: throw IllegalStateException("Заказ не найден")

                val expectedNextStatus = when (currentOrder.status) {
                    "PENDING" -> "PROCESSING"
                    "PROCESSING" -> "SHIPPED"
                    "SHIPPED" -> "DELIVERED"
                    else -> null
                }

                require(expectedNextStatus == newStatus) {
                    "Недопустимый переход статуса: ${currentOrder.status} → $newStatus"
                }

                repository.updateOrderStatus(orderId, newStatus)
                val refreshedOrders = repository.getSellerOrders(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    orders = refreshedOrders,
                    error = null,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось изменить статус заказа")
            }
        }
    }

    fun resetState() {
        _uiState.value = OrderUiState()
    }

    private fun loadOrders(
        request: suspend () -> List<Order>
    ) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val orders = request().sortedByDescending { it.createdAt }
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    orders = orders,
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось загрузить заказы")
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
