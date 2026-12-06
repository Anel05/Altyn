package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.data.repository.ProductRepository

class ShopViewModel(
    private val repository: ProductRepository = ProductRepository()
) : ViewModel() {

    private val _products = MutableStateFlow<List<ShopProduct>>(emptyList())
    val productsFlow: StateFlow<List<ShopProduct>> = _products

    // Сохраняем прежний интерфейс для существующих экранов
    val products: List<ShopProduct>
        get() = _products.value

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    val cart = mutableListOf<ShopProduct>()
    val favorites = mutableSetOf<Int>()

    init {
        loadProducts()
    }

    // Загружает только активные товары из Firestore
    fun loadProducts() {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null

            try {
                val firestoreProducts = repository.getActiveProducts()

                _products.value = firestoreProducts.map { product ->
                    ShopProduct(
                        id = product.productId.hashCode(),
                        brand = "МАГАЗИН",
                        name = product.name,
                        price = formatPrice(product.price),
                        emoji = categoryEmoji(product.categoryId),
                        category = product.categoryId,
                        badge = "",
                        palette = product.categoryId.hashCode().let {
                            (it and Int.MAX_VALUE) % 6
                        },
                        firestoreId = product.productId,
                        imageUrl = product.images.firstOrNull()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.localizedMessage ?: "Не удалось загрузить каталог"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun addToCart(product: ShopProduct) {
        if (cart.none { it.firestoreId == product.firestoreId }) {
            cart.add(product)
        }
    }

    fun toggleFavorite(product: ShopProduct): Boolean {
        return if (favorites.contains(product.id)) {
            favorites.remove(product.id)
            false
        } else {
            favorites.add(product.id)
            true
        }
    }

    private fun formatPrice(price: Double): String {
        return String.format(Locale.US, "%,.0f ₸", price)
            .replace(',', ' ')
    }

    private fun categoryEmoji(category: String): String {
        return when (category) {
            "Красота" -> "✿"
            "Дом" -> "⌂"
            "Стиль" -> "◇"
            "Подарки" -> "✧"
            "Украшения" -> "♢"
            "Для детей" -> "☼"
            "Спорт" -> "✦"
            "Еда" -> "❋"
            else -> "✦"
        }
    }
}
