package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.model.Product
import kz.altyn.market.data.model.Store
import kz.altyn.market.data.repository.OrderRepository
import kz.altyn.market.data.repository.ProductRepository
import kz.altyn.market.data.repository.StoreRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class SellerUiState(
    val isLoading: Boolean = false,
    val store: Store? = null,
    val products: List<Product> = emptyList(),
    val orders: List<Order> = emptyList(),
    val error: String? = null,
    val message: String? = null
)

class SellerViewModel(
    private val storeRepository: StoreRepository = StoreRepository(),
    private val productRepository: ProductRepository = ProductRepository(),
    private val orderRepository: OrderRepository = OrderRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(SellerUiState())
    val uiState: StateFlow<SellerUiState> = _uiState

    // Загрузка магазина продавца
    fun loadStore(ownerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val store = storeRepository.getStoreByOwnerId(ownerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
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
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                storeRepository.createStore(store)

                val savedStore =
                    storeRepository.getStoreByOwnerId(store.ownerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    store = savedStore,
                    message = "Store created successfully"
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
                error = null,
                message = null
            )
            try {
                storeRepository.updateStore(store)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    store = store,
                    message = "Store updated successfully",
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to update store")
            }
        }
    }

    // Загрузка товаров продавца
    fun loadProducts(sellerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val products =
                    productRepository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to load products")
            }
        }
    }

    // Добавление товара
    fun addProduct(product: Product) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                message = null
            )
            try {
                productRepository.addProduct(product)

                val products =
                    productRepository.getSellerProducts(product.sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    message = "Product added successfully",
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to add product")
            }
        }
    }

    // Обновление товара
    fun updateProduct(product: Product) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                message = null
            )
            try {
                productRepository.updateProduct(product)

                val products =
                    productRepository.getSellerProducts(product.sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    message = "Product updated successfully",
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to update product")
            }
        }
    }

    // Удаление товара
    fun deleteProduct(productId: String, sellerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                message = null
            )
            try {
                productRepository.deleteProduct(productId)

                val products =
                    productRepository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    message = "Product deleted successfully",
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to delete product")
            }
        }
    }

    // Изменение доступности товара
    fun setProductActive(
        productId: String,
        sellerId: String,
        isActive: Boolean
    ) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                message = null
            )
            try {
                productRepository.setProductActive(
                    productId,
                    isActive
                )

                val products =
                    productRepository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    message = "Product availability updated",
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to update product availability")
            }
        }
    }

    // Загрузка заказов продавца
    fun loadOrders(sellerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val orders =
                    orderRepository.getSellerOrders(sellerId)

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

    // Изменение статуса заказа
    fun updateOrderStatus(
        orderId: String,
        sellerId: String,
        status: String
    ) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                message = null
            )
            try {
                orderRepository.updateOrderStatus(orderId, status)

                val orders =
                    orderRepository.getSellerOrders(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    orders = orders,
                    message = "Order status updated",
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Failed to update order status")
            }
        }
    }

    // Очистка сообщений
    fun clearMessage() {
        _uiState.value = _uiState.value.copy(
            message = null,
            error = null
        )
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
