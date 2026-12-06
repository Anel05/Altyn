package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kz.altyn.market.data.model.Product
import kz.altyn.market.data.repository.ProductRepository

data class ProductUiState(
    val isLoading: Boolean = false,
    val products: List<Product> = emptyList(),
    val selectedProduct: Product? = null,
    val error: String? = null,
    val isSuccess: Boolean = false
)

class ProductViewModel(
    private val repository: ProductRepository = ProductRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProductUiState())
    val uiState: StateFlow<ProductUiState> = _uiState

    // Загрузка активных товаров для покупателей
    fun loadProducts() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val products = repository.getActiveProducts()

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось загрузить товары")
            }
        }
    }

    // Загрузка товаров текущего продавца
    fun loadSellerProducts(sellerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                isSuccess = false
            )

            try {
                val products = repository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось загрузить товары магазина")
            }
        }
    }

    // Добавление нового товара
    fun addProduct(product: Product) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                isSuccess = false
            )

            try {
                repository.addProduct(product)

                val sellerId = FirebaseAuth.getInstance()
                    .currentUser?.uid
                    ?: throw IllegalStateException("Пользователь не авторизован")

                val products = repository.getSellerProducts(sellerId)

                _uiState.value = ProductUiState(
                    isLoading = false,
                    products = products,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось добавить товар")
            }
        }
    }

    // Загрузка одного товара
    fun loadProduct(productId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val product = repository.getProductById(productId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    selectedProduct = product,
                    error = if (product == null) "Товар не найден" else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось загрузить товар")
            }
        }
    }

    // Поиск товаров
    fun searchProducts(query: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val products = repository.getActiveProducts()
                    .filter {
                        it.name.contains(query.trim(), ignoreCase = true)
                    }

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось выполнить поиск")
            }
        }
    }

    fun resetSearch() {
        loadProducts()
    }


    // Редактирование товара
    fun updateProduct(product: Product) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                repository.updateProduct(product)

                val sellerId = FirebaseAuth.getInstance()
                    .currentUser?.uid
                    ?: throw IllegalStateException("Пользователь не авторизован")

                val products = repository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось обновить товар")
            }
        }
    }

    // Отдельное обновление остатка товара
    fun updateStock(productId: String, newStock: Int) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                isSuccess = false
            )

            try {
                repository.updateStock(productId, newStock)

                val sellerId = FirebaseAuth.getInstance()
                    .currentUser?.uid
                    ?: throw IllegalStateException("Пользователь не авторизован")

                val products = repository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    error = null,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось обновить остаток товара")
            }
        }
    }

    // Удаление товара
    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                repository.deleteProduct(productId)

                val sellerId = FirebaseAuth.getInstance()
                    .currentUser?.uid
                    ?: throw IllegalStateException("Пользователь не авторизован")

                val products = repository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось удалить товар")
            }
        }
    }

    // Активация и деактивация товара
    fun setProductActive(productId: String, isActive: Boolean) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                repository.setProductActive(productId, isActive)

                val sellerId = FirebaseAuth.getInstance()
                    .currentUser?.uid
                    ?: throw IllegalStateException("Пользователь не авторизован")

                val products = repository.getSellerProducts(sellerId)

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = products,
                    isSuccess = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e, "Не удалось изменить статус товара")
            }
        }
    }

    // Сброс флага успешного добавления
    fun resetSuccess() {
        _uiState.value = _uiState.value.copy(
            isSuccess = false
        )
    }

    private fun setError(
        exception: Exception,
        defaultMessage: String
    ) {
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            error = exception.localizedMessage ?: defaultMessage,
            isSuccess = false
        )
    }
}
