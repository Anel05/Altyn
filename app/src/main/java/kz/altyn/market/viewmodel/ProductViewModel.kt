package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.model.Product
import kz.altyn.market.data.repository.ProductRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class ProductUiState(
    val isLoading: Boolean = false,
    val products: List<Product> = emptyList(),
    val selectedProduct: Product? = null,
    val error: String? = null
)

class ProductViewModel(
    private val repository: ProductRepository = ProductRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProductUiState())
    val uiState: StateFlow<ProductUiState> = _uiState

    // Загрузка активных товаров каталога
    fun loadProducts() {
        viewModelScope.launch {
            _uiState.value = ProductUiState(isLoading = true)

            try {
                val products = repository.getActiveProducts()

                _uiState.value = ProductUiState(
                    products = products
                )
            } catch (e: Exception) {
                setError(e, "Failed to load products")
            }
        }
    }

    // Получение товара по ID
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
                    error = if (product == null) {
                        "Product not found"
                    } else {
                        null
                    }
                )
            } catch (e: Exception) {
                setError(e, "Failed to load product")
            }
        }
    }

    // Поиск по названию товара
    fun searchProducts(query: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val products = repository.getActiveProducts()

                val filteredProducts = products.filter {
                    it.name.contains(query.trim(), ignoreCase = true)
                }

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    products = filteredProducts
                )
            } catch (e: Exception) {
                setError(e, "Failed to search products")
            }
        }
    }

    // Сброс поиска
    fun resetSearch() {
        loadProducts()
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
