package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kz.altyn.market.data.ShopData
import kz.altyn.market.data.ShopProduct

class ShopViewModel(application: Application) : AndroidViewModel(application) {
    val products: List<ShopProduct> = ShopData.products
    val cart = mutableListOf<ShopProduct>()
    val favorites = mutableSetOf<Int>()
    val compared = mutableSetOf<Int>()
    private val preferences = application.getSharedPreferences("altyn_shopping", Application.MODE_PRIVATE)

    init {
        favorites.addAll(preferences.getStringSet("favorites", emptySet()).orEmpty().mapNotNull(String::toIntOrNull))
        compared.addAll(preferences.getStringSet("compared", emptySet()).orEmpty().mapNotNull(String::toIntOrNull).take(3))
    }

    private fun saveIds(key: String, values: Set<Int>) {
        preferences.edit().putStringSet(key, values.map(Int::toString).toSet()).apply()
    }

    fun toggleCompare(product: ShopProduct): Boolean {
        if (product.id in compared) {
            compared.remove(product.id)
            saveIds("compared", compared)
            return false
        }
        if (compared.size >= 3) return false
        compared.add(product.id)
        saveIds("compared", compared)
        return true
    }

    fun removeFromCompare(product: ShopProduct) {
        compared.remove(product.id)
        saveIds("compared", compared)
    }

    fun addToCart(product: ShopProduct) {
        if (cart.none { it.id == product.id }) cart.add(product)
    }

    fun toggleFavorite(product: ShopProduct): Boolean {
        return if (favorites.contains(product.id)) {
            favorites.remove(product.id)
            saveIds("favorites", favorites)
            false
        } else {
            favorites.add(product.id)
            saveIds("favorites", favorites)
            true
        }
    }
}
