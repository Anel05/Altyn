package kz.altyn.market.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.data.repository.ProductRepository
import kz.altyn.market.data.repository.StoreRepository
import kz.altyn.market.data.repository.CartRepository
import kz.altyn.market.data.repository.OrderRepository
import kz.altyn.market.data.repository.FollowRepository
import kz.altyn.market.data.model.CartItem
import kz.altyn.market.data.model.Order
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class ShopViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProductRepository()
    private val storeRepository = StoreRepository()
    private val cartRepository = CartRepository()
    private val orderRepository = OrderRepository()
    private val followRepository = FollowRepository()
    private val auth = FirebaseAuth.getInstance()

    private val _buyerOrders = MutableStateFlow<List<Order>>(emptyList())
    val buyerOrders: StateFlow<List<Order>> = _buyerOrders

    private val _ordersLoading = MutableStateFlow(false)
    val ordersLoading: StateFlow<Boolean> = _ordersLoading

    private val _ordersError = MutableStateFlow<String?>(null)
    val ordersError: StateFlow<String?> = _ordersError

    // Подписки на магазины (users/{uid}/following). Пусто, если пользователь не вошёл.
    private val _followedStoreIds = MutableStateFlow<Set<String>>(emptySet())
    val followedStoreIds: StateFlow<Set<String>> = _followedStoreIds

    private val preferences = application.getSharedPreferences(
        "altyn_shopping",
        Application.MODE_PRIVATE
    )

    private val _products = MutableStateFlow<List<ShopProduct>>(emptyList())
    val productsFlow: StateFlow<List<ShopProduct>> = _products

    // Сохраняем совместимость с экранами, использующими model.products
    val products: List<ShopProduct>
        get() = _products.value

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    val cart = mutableListOf<ShopProduct>()
    private val cartQuantities = mutableMapOf<String, Int>()

    val favorites = mutableSetOf<Int>()
    val compared = mutableSetOf<Int>()

    /**
     * Ключ настроек для текущего аккаунта: корзина и избранное у каждого пользователя свои,
     * даже если на одном телефоне входят разные люди («favorites_<uid>», гость — «_guest»).
     */
    private fun userKey(base: String) = "${base}_${auth.currentUser?.uid ?: "guest"}"

    private fun restoreFavorites() {
        favorites.clear()
        favorites.addAll(
            preferences.getStringSet(userKey("favorites"), emptySet())
                .orEmpty()
                .mapNotNull(String::toIntOrNull)
        )
    }

    /**
     * Сменился аккаунт (вход или выход): подгружаем корзину, избранное, подписки и заказы
     * именно этого пользователя. Вызывать после входа и после выхода.
     */
    fun switchUser() {
        restoreFavorites()
        restoreCart()
        _buyerOrders.value = emptyList()
        loadFollowedStores()
    }

    init {
        restoreFavorites()

        compared.addAll(
            preferences.getStringSet("compared", emptySet())
                .orEmpty()
                .mapNotNull(String::toIntOrNull)
                .take(3)
        )

        restoreCart()
        loadProducts()
        loadFollowedStores()
    }

    // Загрузка активных товаров из Firestore
    fun loadProducts() {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null

            try {
                val firestoreProducts = repository.getActiveProducts()
                val stores = firestoreProducts.map { it.storeId }.filter(String::isNotBlank).distinct().associateWith { id ->
                    runCatching { storeRepository.getPublicStoreById(id) }.getOrNull()
                }

                val remoteProducts = firestoreProducts.mapNotNull { product ->
                    val store = stores[product.storeId]
                        ?.takeIf { it.name.isNotBlank() }
                        ?: return@mapNotNull null

                    ShopProduct(
                        id = product.productId.hashCode(),
                        brand = store.name,
                        name = product.name,
                        price = formatPrice(product.price),
                        emoji = categoryEmoji(categoryLabel(product.categoryId)),
                        category = categoryLabel(product.categoryId),
                        badge = if (product.oldPrice != null) "СКИДКА" else "",
                        palette = (product.categoryId.hashCode() and Int.MAX_VALUE) % 6,
                        firestoreId = product.productId,
                        imageUrl = product.images.firstOrNull(),
                        imageUrls = product.images,
                        storeId = product.storeId,
                        storeLogoUrl = store.logoUrl,
                        storeCoverUrl = store.coverUrl,
                        storeAccentColor = store.accentColor,
                        storeCountry = store.country,
                        storeVerified = store.isVerified,
                        storeStories = store.stories,
                        rating = product.rating,
                        reviewCount = product.reviewCount,
                        orderCount = product.orderCount,
                        createdAt = product.createdAt,
                        storeRating = store.rating,
                        storeReviewCount = store.reviewCount,
                        oldPrice = product.oldPrice?.let(::formatPrice),
                        description = product.description,
                        // Характеристики от продавца (а не заглушки по умолчанию)
                        features = product.specs.mapNotNull { spec ->
                            val name = spec["name"].orEmpty().trim()
                            val value = spec["value"].orEmpty().trim()
                            if (name.isEmpty() || value.isEmpty()) null else name to value
                        },
                        seller = store.name,
                        stock = product.stock,
                        isNew = product.createdAt > 0L && System.currentTimeMillis() - product.createdAt <= 30L * 24 * 60 * 60 * 1000
                    )
                }
                // Покупательский каталог содержит только товары из Firestore.
                _products.value = remoteProducts

                restoreCart()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.localizedMessage
                    ?: "Не удалось загрузить каталог"

                // При ошибке Firestore не подменяем реальные данные демокаталогом.
                _products.value = emptyList()
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun recommendedProducts(source: List<ShopProduct> = products): List<ShopProduct> {
        if (source.isEmpty()) return emptyList()

        val signedIn = auth.currentUser != null
        val history = if (signedIn) _buyerOrders.value else emptyList()
        val savedIds = if (signedIn) favorites.toSet() else emptySet()
        if (history.isEmpty() && savedIds.isEmpty()) return source.shuffled()

        val orderedIds = history.flatMap { order -> order.items.map { it.productId } }.toSet()
        val interacted = source.filter { it.firestoreId in orderedIds || it.id in savedIds }
        val categoryCounts = interacted.groupingBy { it.category }.eachCount()
        return source.sortedWith(
            compareByDescending<ShopProduct> { categoryCounts[it.category] ?: 0 }
                .thenByDescending { it.orderCount }
                .thenByDescending { it.createdAt }
        )
    }

    // Корзина
    fun addToCart(product: ShopProduct, quantity: Int = 1): Boolean {
        if (quantity <= 0 || product.stock <= 0) return false
        val key = cartKey(product)
        val current = cartQuantities[key] ?: if (isInCart(product)) 1 else 0
        if (current + quantity > product.stock) return false
        if (!isInCart(product)) cart.add(product)
        cartQuantities[key] = current + quantity
        saveCart()
        return true
    }

    fun isInCart(product: ShopProduct): Boolean = cart.any { cartKey(it) == cartKey(product) }
    fun getCartQuantity(product: ShopProduct): Int = cartQuantities[cartKey(product)] ?: 0
    fun getCartItemCount(): Int = cart.sumOf { getCartQuantity(it) }
    fun changeCartQuantity(product: ShopProduct, quantity: Int): Boolean {
        if (quantity < 1 || quantity > product.stock) return false
        cartQuantities[cartKey(product)] = quantity
        saveCart()
        return true
    }
    fun cartTotal(): Long = cart.sumOf { product ->
        val amount = product.price.filter { it.isDigit() }.toLongOrNull() ?: 0L
        amount * getCartQuantity(product)
    }
    fun checkout(address: String, delivery: String, payment: String): String? {
        if (cart.isEmpty() || address.isBlank() || cart.any { getCartQuantity(it) > it.stock }) return null
        val orders = preferences.getString("orders", "").orEmpty().split("\n").filter(String::isNotBlank).toMutableList()
        val id = "AL${System.currentTimeMillis().toString().takeLast(8)}"
        orders.add(0, listOf(id, System.currentTimeMillis(), cartTotal(), address, delivery, payment,
            cart.joinToString("; ") { "${it.name} ×${getCartQuantity(it)}" }, "Принят",
            cart.joinToString(",") { it.id.toString() }).joinToString("|"))
        preferences.edit().putString("orders", orders.joinToString("\n")).apply()
        cart.clear(); cartQuantities.clear(); saveCart()
        return id
    }
    // Оформление заказа: корзина синхронизируется в carts/{uid}, затем
    // OrderRepository.createOrders создаёт заказы транзакцией Firestore (тариф Spark, без Cloud Functions).
    /**
     * @param deliveryMethod "COURIER" или "PICKUP" (null — не указано, как раньше)
     * @param deliveryFee стоимость доставки в тенге (для PICKUP — 0)
     * @param paymentMethod "CARD" или "CASH_ON_DELIVERY" (null — не указано)
     * Итог заказа на сервере = товары + доставка.
     */
    suspend fun checkoutWithFirestore(
        address: String,
        deliveryMethod: String? = null,
        deliveryFee: Long = 0L,
        paymentMethod: String? = null
    ): List<Order> {
        require(address.isNotBlank()) { "Укажите адрес доставки" }
        val userId = auth.currentUser?.uid
            ?: throw IllegalStateException("Войдите в аккаунт")
        require(cart.isNotEmpty()) { "Корзина пуста" }

        val items = cart.map { product ->
            val quantity = getCartQuantity(product)
            require(product.firestoreId.isNotBlank()) {
                "Товар ${product.name} не найден в Firestore"
            }
            require(quantity > 0 && quantity <= product.stock) {
                "Недостаточно товара ${product.name} на складе"
            }
            CartItem(
                productId = product.firestoreId,
                sellerId = product.storeId,
                storeId = product.storeId,
                name = product.name,
                price = product.price.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0,
                quantity = quantity,
                imageUrl = product.imageUrl.orEmpty()
            )
        }

        // Перезаписываем корзину Firestore актуальным содержимым локальной корзины.
        cartRepository.clearCart(userId)
        items.forEach { cartRepository.addItem(userId, it) }

        val created = orderRepository.createOrders(
            userId,
            address.trim(),
            deliveryMethod = deliveryMethod,
            deliveryFee = deliveryFee.toDouble(),
            paymentMethod = paymentMethod
        )
        cart.clear()
        cartQuantities.clear()
        saveCart()
        loadBuyerOrders()
        loadProducts()
        return created
    }

    suspend fun loadBuyerOrders() {
        val userId = auth.currentUser?.uid
            ?: throw IllegalStateException("Войдите в аккаунт")
        _ordersLoading.value = true
        _ordersError.value = null
        _buyerOrders.value = emptyList()
        try {
            _buyerOrders.value = orderRepository.getBuyerOrders(userId)
                .sortedByDescending { it.createdAt }
        } catch (e: Exception) {
            _ordersError.value = e.localizedMessage ?: "Не удалось загрузить заказы"
            throw e
        } finally {
            _ordersLoading.value = false
        }
    }

    /** Загружает подписки текущего пользователя. Вызывать также после входа в аккаунт. */
    fun loadFollowedStores() {
        if (auth.currentUser == null) {
            _followedStoreIds.value = emptySet()
            return
        }
        viewModelScope.launch {
            try {
                _followedStoreIds.value = followRepository.getFollowedStoreIds()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Подписки не критичны для работы каталога
            }
        }
    }

    fun isFollowing(storeId: String): Boolean = storeId in _followedStoreIds.value

    /**
     * Подписаться или отписаться от магазина.
     * Возвращает true, если теперь подписан. Ошибки (например, «не вошёл») пробрасываются в UI.
     */
    suspend fun toggleFollow(storeId: String): Boolean {
        val following = storeId in _followedStoreIds.value
        if (following) {
            followRepository.unfollow(storeId)
            _followedStoreIds.value = _followedStoreIds.value - storeId
        } else {
            followRepository.follow(storeId)
            _followedStoreIds.value = _followedStoreIds.value + storeId
        }
        return !following
    }

    /**
     * Отмена заказа покупателем. Работает только для статуса PENDING,
     * остатки товаров возвращаются на склад. После отмены обновляет
     * «Мои заказы» и каталог. Ошибки пробрасываются в UI.
     */
    suspend fun cancelOrder(orderId: String) {
        orderRepository.cancelOrder(orderId)
        loadBuyerOrders()
        loadProducts()
    }

    fun savedOrders(): List<List<String>> = preferences.getString("orders", "").orEmpty()
        .split("\n").filter(String::isNotBlank).map { it.split('|') }

    fun markOrderCompleted(orderId: String) {
        val orders = savedOrders().map { fields ->
            if (fields.size >= 8 && fields[0] == orderId) fields.toMutableList().also { it[7] = "Доставлен" }
            else fields
        }
        preferences.edit().putString("orders", orders.joinToString("\n") { it.joinToString("|") }).apply()
    }

    fun removeFromCart(product: ShopProduct) {
        cart.removeAll { cartKey(it) == cartKey(product) }
        cartQuantities.remove(cartKey(product))
        saveCart()
    }

    private fun cartKey(product: ShopProduct): String =
        if (product.firestoreId.isBlank()) "local:${product.id}" else "firestore:${product.firestoreId}"

    private fun restoreCart() {
        val savedKeys = preferences.getStringSet(userKey("cart"), emptySet()).orEmpty()
        val savedQuantities = preferences.getStringSet(userKey("cart_quantities"), emptySet()).orEmpty()
            .mapNotNull { entry -> entry.substringBefore('=').takeIf(String::isNotBlank)?.let { it to entry.substringAfter('=').toIntOrNull() } }
            .filter { it.second != null }.associate { it.first to it.second!! }
        cart.clear()
        cart.addAll(_products.value.filter { cartKey(it) in savedKeys })
        cartQuantities.clear()
        cart.forEach { product ->
            val quantity = savedQuantities[cartKey(product)] ?: 1
            cartQuantities[cartKey(product)] = quantity.coerceIn(1, product.stock.coerceAtLeast(1))
        }
    }

    private fun saveCart() {
        preferences.edit()
            .putStringSet(userKey("cart"), cart.map(::cartKey).toSet())
            .putStringSet(userKey("cart_quantities"), cart.map { "${cartKey(it)}=${cartQuantities[cartKey(it)] ?: 1}" }.toSet())
            .apply()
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

        saveIds(userKey("favorites"), favorites)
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

    private fun categoryLabel(category: String): String {
        return when (category.trim().lowercase(Locale.ROOT)) {
            "cosmetics", "cosmetic", "beauty", "косметика", "красота", "бьюти" -> "Красота"
            "home", "household" -> "Дом"
            "style", "fashion", "clothing" -> "Стиль"
            "gift", "gifts" -> "Подарки"
            "jewelry", "jewellery", "accessories" -> "Украшения"
            "kids", "children" -> "Для детей"
            "sport", "sports" -> "Спорт"
            "food" -> "Еда"
            else -> category.trim()
        }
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
