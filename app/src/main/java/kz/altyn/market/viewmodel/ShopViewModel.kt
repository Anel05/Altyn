package kz.altyn.market.viewmodel

import androidx.lifecycle.ViewModel
import kz.altyn.market.data.ShopData
import kz.altyn.market.data.ShopProduct

class ShopViewModel : ViewModel() {
    val products: List<ShopProduct> = ShopData.products
    val cart = mutableListOf<ShopProduct>()
    val favorites = mutableSetOf<Int>()

    fun addToCart(product: ShopProduct) {
        if (cart.none { it.id == product.id }) cart.add(product)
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
}
