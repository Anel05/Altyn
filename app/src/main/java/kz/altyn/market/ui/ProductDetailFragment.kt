package kz.altyn.market.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.viewmodel.ShopViewModel

class ProductDetailFragment : Fragment() {
    private val model: ShopViewModel by activityViewModels()
    private val productId by lazy { requireArguments().getInt(ARG_ID) }
    private val ctx get() = requireContext()

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val product = model.products.firstOrNull { it.id == productId } ?: model.products.first()
        val surface = ContextCompat.getColor(ctx, R.color.altyn_warm_white)
        val card = ContextCompat.getColor(ctx, R.color.altyn_card_white)
        val ink = ContextCompat.getColor(ctx, R.color.altyn_graphite)
        val muted = ContextCompat.getColor(ctx, R.color.altyn_field_hint)
        val forest = ContextCompat.getColor(ctx, R.color.altyn_forest_green)
        val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(18), ctx.dp(12), ctx.dp(18), ctx.dp(104)); setBackgroundColor(surface) }
        val scroll = ScrollView(ctx).apply { clipToPadding = false; setBackgroundColor(surface); addView(page) }

        // Seller header, matching the reference placement above the image gallery.
        val sellerHeader = horizontal()
        sellerHeader.addView(action("‹", 44) { parentFragmentManager.popBackStack() })
        val storeAvatar = FrameLayout(ctx).apply {
            background = oval(card, ContextCompat.getColor(ctx, R.color.altyn_card_border))
            layoutParams = LinearLayout.LayoutParams(ctx.dp(54), ctx.dp(54)).apply { marginStart = ctx.dp(8); marginEnd = ctx.dp(11) }
        }
        val storeInitial = label(product.seller.take(1).ifBlank { "М" }, 18, true).apply { gravity = Gravity.CENTER; setTextColor(ContextCompat.getColor(ctx, R.color.altyn_forest_green)) }
        storeAvatar.addView(storeInitial, FrameLayout.LayoutParams(-1, -1))
        if (product.storeLogoUrl.isNotBlank()) {
            val logo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = "Логотип ${product.seller}"; setBackground(oval(card, ContextCompat.getColor(ctx, R.color.altyn_card_border))) }
            storeAvatar.addView(logo, FrameLayout.LayoutParams(-1, -1))
            ProductImageLoader.load(logo, product.storeLogoUrl)
        }
        sellerHeader.addView(storeAvatar)
        val sellerCopy = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        sellerCopy.addView(label(product.seller, 17, true))
        sellerCopy.addView(label("${product.rating} ★  ·  ${if (product.rating >= 4.8) "630K" else "148"} отзывов", 13, true).apply { setTextColor(muted); setPadding(0, ctx.dp(2), 0, 0) })
        sellerHeader.addView(sellerCopy)
        sellerHeader.addView(label("•••", 20, true).apply { setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(3), ctx.dp(8)) })
        page.addView(sellerHeader)

        // Large, swipeable image area with a discreet page indicator.
        val gallery = FrameLayout(ctx).apply {
            background = rounded(card, 25)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(250)).apply { topMargin = ctx.dp(13) }
        }
        val image = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = product.name }
        val nextImage = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = product.name; visibility = View.GONE }
        val photos = product.imageUrls.filter(String::isNotBlank).ifEmpty { listOfNotNull(product.imageUrl?.takeIf(String::isNotBlank)) }
        val hasSellerPhotos = photos.isNotEmpty()
        val galleryItems: List<String?> = if (hasSellerPhotos) photos else listOf(detailProductImage(product.category).toString())
        var photoIndex = 0
        var animating = false
        fun showPhoto(index: Int, animate: Boolean = false, direction: Float = 1f) {
            val target = if (image.visibility == View.VISIBLE) nextImage else image
            target.animate().cancel()
            target.translationX = if (animate) direction * ctx.dp(24).toFloat() else 0f
            target.alpha = if (animate) 0.65f else 1f
            fun finish(loaded: Boolean) {
                if (!loaded || !animate) {
                    target.visibility = View.VISIBLE
                    target.alpha = 1f
                    target.translationX = 0f
                    if (animate) {
                        val outgoing = if (target === image) nextImage else image
                        target.visibility = View.GONE
                        outgoing.visibility = View.VISIBLE
                        animating = false
                    }
                    return
                }
                target.visibility = View.VISIBLE
                val outgoing = if (target === image) nextImage else image
                target.animate().translationX(0f).alpha(1f).setDuration(230).withEndAction {
                    outgoing.visibility = View.GONE
                    outgoing.translationX = 0f
                    outgoing.alpha = 1f
                    animating = false
                }.start()
                outgoing.animate().translationX(-direction * ctx.dp(20).toFloat()).alpha(0.55f).setDuration(190).start()
            }
            if (hasSellerPhotos) {
                ProductImageLoader.load(target, galleryItems[index], resizeParentToPhoto = true, maxParentHeightDp = 420) { loaded ->
                    finish(loaded)
                }
            } else {
                CatalogImageLoader.into(target, galleryItems[index]?.toIntOrNull() ?: detailProductImage(product.category))
                finish(true)
            }
        }
        gallery.addView(image, FrameLayout.LayoutParams(-1, -1))
        gallery.addView(nextImage, FrameLayout.LayoutParams(-1, -1))
        showPhoto(photoIndex)
        val indicator = label("1 / ${galleryItems.size}", 12, true).apply {
            setTextColor(Color.WHITE); background = pill(); setPadding(ctx.dp(12), ctx.dp(7), ctx.dp(12), ctx.dp(7))
            layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ctx.dp(13) }
        }
        gallery.addView(indicator)
        val gesture = android.view.GestureDetector(ctx, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent) = true
            override fun onFling(a: android.view.MotionEvent?, b: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
                if (a != null && kotlin.math.abs(a.x - b.x) > ctx.dp(45) && kotlin.math.abs(vx) > kotlin.math.abs(vy)) {
                    if (animating || galleryItems.size < 2) return false
                    animating = true
                    val direction = if (a.x > b.x) 1f else -1f
                    photoIndex = (photoIndex + if (a.x > b.x) 1 else galleryItems.lastIndex) % galleryItems.size
                    showPhoto(photoIndex, animate = true, direction = direction); indicator.text = "${photoIndex + 1} / ${galleryItems.size}"
                    return true
                }
                return false
            }
        })
        gallery.setOnTouchListener { _, event -> gesture.onTouchEvent(event) }
        page.addView(gallery)

        // Name, save/share actions, rating and social proof.
        val titleRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, ctx.dp(15), 0, 0) }
        titleRow.addView(label(product.name, 23, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        val favorite = action(if (product.id in model.favorites) "♥" else "♡", 46) {}
        favorite.setOnClickListener { favorite.text = if (model.toggleFavorite(product)) "♥" else "♡" }
        titleRow.addView(favorite)
        titleRow.addView(action("↗", 46) { Toast.makeText(ctx, "Поделиться товаром", Toast.LENGTH_SHORT).show() })
        page.addView(titleRow)
        page.addView(label("★★★★★  ${product.rating}   ·   ${if (product.rating >= 4.8) "148" else "24"} отзывов   ›", 15, true).apply {
            setTextColor(Color.rgb(214, 177, 43)); setPadding(0, ctx.dp(5), 0, ctx.dp(11))
        })
        page.addView(label("1K+ покупок за последний месяц", 13, true).apply {
            background = rounded(card, 18, ContextCompat.getColor(ctx, R.color.altyn_card_border))
            setPadding(ctx.dp(12), ctx.dp(7), ctx.dp(12), ctx.dp(7))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = ctx.dp(15) }
        })

        // Current and previous price, variant selector and quantity.
        val prices = horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, ctx.dp(15)) }
        prices.addView(label(product.price, 27, true))
        product.oldPrice?.let { old ->
            prices.addView(label("  $old", 15, false).apply { paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG; setTextColor(muted) })
            prices.addView(label("  ${product.badge}", 13, true).apply { setTextColor(muted) })
        }
        page.addView(prices)
        page.addView(label("Вариант", 15, true).apply { setPadding(0, 0, 0, ctx.dp(8)) })
        val variants = horizontal().apply { setPadding(0, 0, 0, ctx.dp(16)) }
        variants.addView(action("Стандартный", 43) {})
        page.addView(variants)
        page.addView(label("Количество", 15, true).apply { setPadding(0, 0, 0, ctx.dp(7)) })
        var quantity = 1
        val availableToAdd = (product.stock - model.getCartQuantity(product)).coerceAtLeast(0)
        val amount = label("1", 18, true).apply { gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        val quantityBox = horizontal().apply {
            background = rounded(card, 25, ContextCompat.getColor(ctx, R.color.altyn_card_border)); setPadding(ctx.dp(9), ctx.dp(3), ctx.dp(9), ctx.dp(3))
            layoutParams = LinearLayout.LayoutParams(ctx.dp(150), ctx.dp(49)).apply { bottomMargin = ctx.dp(19) }
        }
        quantityBox.addView(action("−", 40) { if (quantity > 1) amount.text = (--quantity).toString() })
        quantityBox.addView(amount)
        quantityBox.addView(action("+", 40) { if (quantity < availableToAdd) amount.text = (++quantity).toString() })
        page.addView(quantityBox)

        // Primary purchase actions.
        val cartButton = MaterialButton(ctx).apply {
            cornerRadius = ctx.dp(40)
            layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(58)).apply { bottomMargin = ctx.dp(9) }
        }
        fun updateCartButton() {
            val inCart = model.isInCart(product)
            cartButton.text = when { inCart -> "Убрать из корзины"; product.stock <= 0 -> "Нет в наличии"; else -> "Добавить в корзину" }
            cartButton.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, when { inCart -> R.color.altyn_warning; product.stock <= 0 -> R.color.altyn_card_border; else -> R.color.altyn_forest_green }))
            cartButton.setTextColor(ContextCompat.getColor(ctx, if (product.stock <= 0 && !inCart) R.color.altyn_graphite else R.color.altyn_on_forest))
            cartButton.isEnabled = inCart || product.stock > 0
        }
        updateCartButton()
        cartButton.setOnClickListener {
            if (model.isInCart(product)) {
                model.removeFromCart(product)
            } else if (!model.addToCart(product, quantity)) {
                Toast.makeText(ctx, "Доступно на складе: $availableToAdd шт.", Toast.LENGTH_SHORT).show()
            }
            updateCartButton()
            (activity as? MainActivity)?.refreshCartBadge()
            if (model.isInCart(product)) Toast.makeText(ctx, "Добавили в корзину", Toast.LENGTH_SHORT).show()
        }
        page.addView(cartButton)
        page.addView(MaterialButton(ctx).apply {
            text = "Купить сейчас"; backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.altyn_forest_green)); setTextColor(ContextCompat.getColor(ctx, R.color.altyn_on_forest)); cornerRadius = ctx.dp(40)
            layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(58)).apply { bottomMargin = ctx.dp(23) }
            setOnClickListener {
                if (!model.addToCart(product, quantity)) {
                    Toast.makeText(ctx, "Доступно на складе: $availableToAdd шт.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                (activity as? MainActivity)?.refreshCartBadge()
                (activity as? MainActivity)?.openCheckout()
            }
        })

        page.addView(label("Описание", 22, true).apply { setPadding(0, 0, 0, ctx.dp(7)) })
        page.addView(label(product.description, 16, false).apply { maxLines = 5; setTextColor(ink) })
        page.addView(label("Характеристики", 22, true).apply { setPadding(0, ctx.dp(20), 0, ctx.dp(7)) })
        product.features.forEach { (key, value) ->
            val spec = horizontal().apply { setPadding(0, ctx.dp(10), 0, ctx.dp(10)) }
            spec.addView(label(key, 15, false).apply { setTextColor(muted); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            spec.addView(label(value, 15, true)); page.addView(spec)
        }

        page.addView(label("Отзывы", 22, true).apply { setPadding(0, ctx.dp(20), 0, ctx.dp(9)) })
        val reviews = cardContainer()
        val reviewRow = horizontal().apply { setPadding(ctx.dp(16), ctx.dp(15), ctx.dp(16), ctx.dp(15)) }
        val ratingBlock = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(ctx.dp(100), -2) }
        ratingBlock.addView(label(product.rating.toString(), 40, true))
        ratingBlock.addView(label("★★★★★", 18, true).apply { setTextColor(Color.rgb(214, 177, 43)) })
        ratingBlock.addView(label("148 оценок", 12, false).apply { setTextColor(muted) })
        reviewRow.addView(ratingBlock)
        val bars = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        listOf(0.9f, 0.15f, 0.06f, 0.03f, 0.02f).forEachIndexed { index, fill ->
            val line = horizontal().apply { setPadding(0, ctx.dp(3), 0, ctx.dp(3)) }
            line.addView(label("${5 - index}", 12, true).apply { layoutParams = LinearLayout.LayoutParams(ctx.dp(18), -2) })
            val track = FrameLayout(ctx).apply { background = rounded(ContextCompat.getColor(ctx, R.color.altyn_card_border), 8); layoutParams = LinearLayout.LayoutParams(0, ctx.dp(9), 1f).apply { gravity = Gravity.CENTER_VERTICAL } }
            track.addView(View(ctx).apply { background = rounded(ContextCompat.getColor(ctx, R.color.altyn_forest_green), 8); layoutParams = FrameLayout.LayoutParams((ctx.resources.displayMetrics.widthPixels * 0.42f * fill).toInt(), -1) })
            line.addView(track); bars.addView(line)
        }
        reviewRow.addView(bars); reviews.addView(reviewRow); page.addView(reviews)

        page.addView(label("Доставка и возврат", 22, true).apply { setPadding(0, ctx.dp(20), 0, ctx.dp(9)) })
        val delivery = cardContainer()
        val deliveryCopy = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(17), ctx.dp(16), ctx.dp(17), ctx.dp(16)) }
        deliveryCopy.addView(label("Возврат и обмен          Доставка", 15, true))
        deliveryCopy.addView(label("Бесплатная доставка от 20 000 ₸\nСрок и условия зависят от региона.", 14, false).apply { setTextColor(muted); setPadding(0, ctx.dp(12), 0, 0) })
        deliveryCopy.addView(label("↗  Посетить магазин ${product.seller}", 15, true).apply { setPadding(0, ctx.dp(15), 0, 0) })
        delivery.addView(deliveryCopy); page.addView(delivery)
        page.addView(label("В наличии: ${product.stock} шт.", 14, true).apply { setTextColor(forest); setPadding(0, ctx.dp(14), 0, ctx.dp(8)) })
        page.addView(MaterialButton(ctx).apply {
            text = if (product.id in model.compared) "Убрать из сравнения" else "Добавить к сравнению"
            setOnClickListener {
                val added = model.toggleCompare(product)
                if (!added && product.id !in model.compared) Toast.makeText(ctx, "Можно сравнить не больше 3 товаров", Toast.LENGTH_SHORT).show()
                else text = if (added) "Убрать из сравнения" else "Добавить к сравнению"
            }
        }, LinearLayout.LayoutParams(-1, ctx.dp(50)).apply { topMargin = ctx.dp(10) })

        page.addView(label("Вам также понравится", 22, true).apply { setPadding(0, ctx.dp(23), 0, ctx.dp(10)) })
        val relatedScroll = android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false }
        val related = horizontal()
        model.products.filter { it.id != product.id }.take(5).forEach { suggested ->
            val item = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(9))
                background = rounded(card, 19, ContextCompat.getColor(ctx, R.color.altyn_card_border))
                layoutParams = LinearLayout.LayoutParams(ctx.dp(164), -2).apply { marginEnd = ctx.dp(10) }
                setOnClickListener { (activity as? MainActivity)?.openProduct(suggested.id) }
            }
            val thumb = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = suggested.name; layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(128)) }
            CatalogImageLoader.into(thumb, detailProductImage(suggested.category)); item.addView(thumb)
            item.addView(label(suggested.name, 13, true).apply { maxLines = 2; setPadding(0, ctx.dp(8), 0, ctx.dp(3)) })
            item.addView(label(suggested.price, 14, true)); related.addView(item)
        }
        relatedScroll.addView(related); page.addView(relatedScroll)
        return scroll
    }

    private fun horizontal() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun label(value: String, size: Int, bold: Boolean) = TextView(ctx).apply {
        text = value; textSize = size.toFloat(); setTextColor(ContextCompat.getColor(ctx, R.color.altyn_graphite)); typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    private fun action(value: String, height: Int, onClick: () -> Unit) = TextView(ctx).apply {
        text = value; textSize = 20f; gravity = Gravity.CENTER; setTextColor(ContextCompat.getColor(ctx, R.color.altyn_graphite))
        background = rounded(ContextCompat.getColor(ctx, R.color.altyn_card_white), 30, ContextCompat.getColor(ctx, R.color.altyn_card_border)); setPadding(ctx.dp(10), 0, ctx.dp(10), 0)
        layoutParams = LinearLayout.LayoutParams(-2, ctx.dp(height)).apply { marginEnd = ctx.dp(7) }
        setOnClickListener { onClick() }
    }
    private fun cardContainer() = MaterialCardView(ctx).apply {
        radius = ctx.dp(23).toFloat(); cardElevation = ctx.dp(1).toFloat(); strokeWidth = ctx.dp(1); strokeColor = ContextCompat.getColor(ctx, R.color.altyn_card_border)
        setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.altyn_card_white)); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ctx.dp(4) }
    }
    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = ctx.dp(radius).toFloat(); stroke?.let { setStroke(ctx.dp(1), it) }
    }
    private fun oval(color: Int, stroke: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(ctx.dp(1), stroke) }
    private fun pill() = GradientDrawable().apply { setColor(0x99000000.toInt()); cornerRadius = ctx.dp(20).toFloat() }

    companion object {
        private const val ARG_ID = "product_id"
        fun create(id: Int) = ProductDetailFragment().apply { arguments = Bundle().apply { putInt(ARG_ID, id) } }
    }
}

private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
private fun detailProductImage(category: String): Int = when (category) {
    "Красота" -> R.drawable.category_beauty
    "Дом", "Еда", "Для детей" -> R.drawable.category_home
    "Стиль", "Украшения", "Спорт" -> R.drawable.category_style
    else -> R.drawable.category_gifts
}
