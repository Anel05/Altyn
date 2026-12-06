
package kz.altyn.market.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.ShopData
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.data.repository.ProductRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class ShopViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProductRepository()

    private val preferences = application.getSharedPreferences(
        "altyn_shopping",
        Application.MODE_PRIVATE
    )

    private val _products = MutableStateFlow(ShopData.products)
    val productsFlow: StateFlow<List<ShopProduct>> = _products

    // Сохраняем совместимость с экранами, использующими model.products
    val products: List<ShopProduct>
        get() = _products.value

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    val cart = mutableListOf<ShopProduct>()

    val favorites = mutableSetOf<Int>()
    val compared = mutableSetOf<Int>()

    init {
        favorites.addAll(
            preferences.getStringSet("favorites", emptySet())
                .orEmpty()
                .mapNotNull(String::toIntOrNull)
        )

        compared.addAll(
            preferences.getStringSet("compared", emptySet())
                .orEmpty()
                .mapNotNull(String::toIntOrNull)
                .take(3)
        )

        restoreCart()
        loadProducts()
    }

    // Загрузка активных товаров из Firestore
    fun loadProducts() {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null

            try {
                val firestoreProducts = repository.getActiveProducts()

                val remoteProducts = firestoreProducts.map { product ->
                    ShopProduct(
                        id = product.productId.hashCode(),
                        brand = "МАГАЗИН",
                        name = product.name,
                        price = formatPrice(product.price),
                        emoji = categoryEmoji(product.categoryId),
                        category = product.categoryId,
                        badge = if (product.oldPrice != null) "СКИДКА" else "",
                        palette = (product.categoryId.hashCode() and Int.MAX_VALUE) % 6,
                        firestoreId = product.productId,
                        imageUrl = product.images.firstOrNull(),
                        rating = product.rating.takeIf { it > 0.0 } ?: 4.7,
                        oldPrice = product.oldPrice?.let(::formatPrice),
                        description = product.description,
                        seller = "МАГАЗИН",
                        stock = product.stock
                    )
                }
                // Демокаталог frontend остаётся доступным рядом с реальными товарами Firestore.
                _products.value = (ShopData.products + remoteProducts).distinctBy {
                    if (it.firestoreId.isBlank()) "local:${it.id}" else "firestore:${it.firestoreId}"
                }
                restoreCart()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.localizedMessage
                    ?: "Не удалось загрузить каталог"

                // При ошибке Firestore оставляем локальный каталог
                if (_products.value.isEmpty()) {
                    _products.value = ShopData.products
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    // Корзина
    fun addToCart(product: ShopProduct) {
        val alreadyAdded = cart.any {
            if (product.firestoreId.isNotBlank()) {
                it.firestoreId == product.firestoreId
            } else {
                it.id == product.id
            }
        }

        if (!alreadyAdded) {
            cart.add(product)
        }
        saveCart()
    }

    fun removeFromCart(product: ShopProduct) {
        cart.removeAll { cartKey(it) == cartKey(product) }
        saveCart()
    }

    private fun cartKey(product: ShopProduct): String =
        if (product.firestoreId.isBlank()) "local:${product.id}" else "firestore:${product.firestoreId}"

    private fun restoreCart() {
        val savedKeys = preferences.getStringSet("cart", emptySet()).orEmpty()
        cart.clear()
        cart.addAll(_products.value.filter { cartKey(it) in savedKeys })
    }

    private fun saveCart() {
        preferences.edit().putStringSet("cart", cart.map(::cartKey).toSet()).apply()
    }

    // Избранное
    fun toggleFavorite(product: ShopProduct): Boolean {
        val added = if (product.id in favorites) {
            favorites.remove(product.id)
            false
        } else {
            favorites.add(product.id)
            true
        }

        saveIds("favorites", favorites)
        return added
    }

    // Сравнение: максимум 3 товара
    fun toggleCompare(product: ShopProduct): Boolean {
        if (product.id in compared) {
            compared.remove(product.id)
            saveIds("compared", compared)
            return false
        }

        if (compared.size >= 3) {
            return false
        }

        compared.add(product.id)
        saveIds("compared", compared)
        return true
    }

    fun removeFromCompare(product: ShopProduct) {
        compared.remove(product.id)
        saveIds("compared", compared)
    }

    private fun saveIds(key: String, values: Set<Int>) {
        preferences.edit()
            .putStringSet(key, values.map(Int::toString).toSet())
            .apply()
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
