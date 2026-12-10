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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kz.altyn.market.data.model.Review
import kz.altyn.market.data.repository.ReviewRepository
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
    /** Сюда подгружаются публичные отзывы товара (в onViewCreated). */
    private var reviewList: LinearLayout? = null
    /** Полоски распределения оценок 5…1 (заполняются после загрузки отзывов). */
    private var ratingBars: LinearLayout? = null

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val product = model.products.firstOrNull { it.id == productId } ?: model.products.first()
        val surface = ContextCompat.getColor(ctx, R.color.altyn_warm_white)
        val card = ContextCompat.getColor(ctx, R.color.altyn_card_white)
        val ink = ContextCompat.getColor(ctx, R.color.altyn_graphite)
        val muted = ContextCompat.getColor(ctx, R.color.altyn_field_hint)
        val forest = ContextCompat.getColor(ctx, R.color.altyn_forest_green)
        val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(18), ctx.dp(12), ctx.dp(18), ctx.dp(110)); setBackgroundColor(surface) }
        val scroll = ScrollView(ctx).apply { clipToPadding = false; setBackgroundColor(surface); addView(page) }
        // Корень: прокрутка + закреплённая снизу панель «цена · Купить · В корзину» (над навбаром).
        val root = FrameLayout(ctx).apply { setBackgroundColor(surface) }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        // Seller header, matching the reference placement above the image gallery.
        val sellerHeader = horizontal()
        sellerHeader.addView(iconButton(R.drawable.ic_line_chevron_left, ctx.getString(R.string.back)) { parentFragmentManager.popBackStack() })
        val storeAvatar = FrameLayout(ctx).apply {
            background = oval(card, ContextCompat.getColor(ctx, R.color.altyn_card_border))
            layoutParams = LinearLayout.LayoutParams(ctx.dp(54), ctx.dp(54)).apply { marginStart = ctx.dp(8); marginEnd = ctx.dp(11) }
        }
        val storeInitial = label(product.seller.take(1).ifBlank { "М" }, 18, true).apply { gravity = Gravity.CENTER; setTextColor(ContextCompat.getColor(ctx, R.color.altyn_forest_green)) }
        storeAvatar.clipToOutline = true // логотип обрезается по кругу
        storeAvatar.addView(storeInitial, FrameLayout.LayoutParams(-1, -1))
        if (product.storeLogoUrl.isNotBlank()) {
            val logo = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = ctx.getString(R.string.logo_of, product.seller); setBackground(oval(card, ContextCompat.getColor(ctx, R.color.altyn_card_border))); visibility = View.GONE }
            storeAvatar.addView(logo, FrameLayout.LayoutParams(-1, -1))
            ProductImageLoader.load(logo, product.storeLogoUrl) { loaded ->
                logo.visibility = if (loaded) View.VISIBLE else View.GONE
            }
        }
        val openStore = View.OnClickListener { (activity as? MainActivity)?.openStore(product.storeId) }
        storeAvatar.setOnClickListener(openStore)
        sellerHeader.addView(storeAvatar)
        val sellerCopy = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f); setOnClickListener(openStore) }
        sellerCopy.addView(label(product.seller, 17, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setVerifiedBadge(product.storeVerified) })
        sellerCopy.addView(label(productRatingSummary(ctx, product), 13, true).apply { setTextColor(muted); setPadding(0, ctx.dp(2), 0, 0) })
        sellerHeader.addView(sellerCopy)
        sellerHeader.addView(iconButton(R.drawable.ic_line_more, ctx.getString(R.string.open_brand, product.seller)) { openStore.onClick(it) })
        page.addView(sellerHeader)

        // Large, swipeable image area with a discreet page indicator.
        val gallery = FrameLayout(ctx).apply {
            background = rounded(card, 25)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(13) }
        }
        val galleryItems = product.imageUrls.filter(String::isNotBlank).distinct()
            .ifEmpty { listOfNotNull(product.imageUrl?.takeIf(String::isNotBlank)) }
        val hasSellerPhotos = galleryItems.isNotEmpty()
        val placeholder = label(ctx.getString(R.string.seller_photo_placeholder), 14, false).apply {
            gravity = Gravity.CENTER
            setTextColor(muted)
            visibility = if (hasSellerPhotos) View.GONE else View.VISIBLE
        }
        // Листалка: свайп забирается у прокрутки страницы сразу, поэтому фото листаются с первого раза.
        val pager = PhotoPager(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            resizeToFirstPhoto = true
            maxHeightDp = 420
            contentDescription = product.name
        }
        gallery.addView(pager, FrameLayout.LayoutParams(-1, ctx.dp(250)))
        gallery.addView(placeholder, FrameLayout.LayoutParams(-1, ctx.dp(250)))
        val indicator = if (galleryItems.size > 1) label("1 / ${galleryItems.size}", 12, true).apply {
            setTextColor(Color.WHITE); background = pill(); setPadding(ctx.dp(12), ctx.dp(7), ctx.dp(12), ctx.dp(7))
            layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ctx.dp(13) }
        } else null
        indicator?.let { gallery.addView(it) }
        pager.onPageChanged = { index -> indicator?.text = "${index + 1} / ${galleryItems.size}" }
        if (hasSellerPhotos) {
            pager.setPhotos(galleryItems, showDots = false) { loaded ->
                placeholder.visibility = if (loaded) View.GONE else View.VISIBLE
            }
        }
        page.addView(gallery)

        // Name, save/share actions, rating and social proof.
        val titleRow = horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, ctx.dp(15), 0, 0) }
        titleRow.addView(label(product.name, 23, true).apply { letterSpacing = -0.02f; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        // Сердечко с «пружинкой» и вибрацией
        lateinit var favorite: ImageView
        favorite = iconButton(if (product.id in model.favorites) R.drawable.ic_fill_heart else R.drawable.ic_line_heart, ctx.getString(R.string.save_item)) {
            val saved = model.toggleFavorite(product)
            favorite.setImageResource(if (saved) R.drawable.ic_fill_heart else R.drawable.ic_line_heart)
            favorite.setColorFilter(if (saved) forest else ink)
            favorite.pop()
        }
        if (product.id in model.favorites) favorite.setColorFilter(forest)
        titleRow.addView(favorite)
        // Поделиться: системное окно Android (мессенджеры, заметки, почта)
        titleRow.addView(iconButton(R.drawable.ic_line_share, ctx.getString(R.string.share_product)) {
            val text = ctx.getString(R.string.share_text, product.name, product.price, product.seller)
            startActivity(android.content.Intent.createChooser(
                android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, text) },
                ctx.getString(R.string.share_product)
            ))
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = ctx.dp(8) })
        page.addView(titleRow)
        page.addView(label(productRatingSummary(ctx, product), 15, true).apply {
            setTextColor(if (product.reviewCount > 0) GOLD else muted); setPadding(0, ctx.dp(6), 0, ctx.dp(14))
        })

        // Current and previous price, variant selector and quantity.
        val prices = horizontal().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, ctx.dp(15)) }
        prices.addView(label(product.price, 27, true))
        product.oldPrice?.let { old ->
            prices.addView(label("  $old", 15, false).apply { paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG; setTextColor(muted) })
            prices.addView(label("  ${product.badge}", 13, true).apply { setTextColor(muted) })
        }
        page.addView(prices)
        if (product.stock in 1..5) {
            page.addView(label(ctx.getString(R.string.stock_low, product.stock), 14, true).apply {
                setTextColor(ContextCompat.getColor(ctx, R.color.altyn_low_stock)); setPadding(0, 0, 0, ctx.dp(14))
            })
        }
        page.addView(label(ctx.getString(R.string.quantity), 15, true).apply { setPadding(0, 0, 0, ctx.dp(7)) })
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

        // ---------- Закреплённая панель покупки ----------
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(18), ctx.dp(12), ctx.dp(14), ctx.dp(12))
            background = GradientDrawable().apply {
                cornerRadius = ctx.dp(26).toFloat()
                setColor(card)
                setStroke(ctx.dp(1), ContextCompat.getColor(ctx, R.color.altyn_card_border))
            }
            elevation = ctx.dp(6).toFloat()
        }
        bar.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(product.price, 20, true))
            product.oldPrice?.let { old ->
                addView(label(old, 13, false).apply { paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG; setTextColor(muted) })
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val buyButton = pillButton(ctx.getString(R.string.buy), filled = false)
        val cartButton = pillButton("", filled = true)
        fun updateCartButton() {
            val inCart = model.isInCart(product)
            cartButton.text = ctx.getString(when { inCart -> R.string.in_cart_check; product.stock <= 0 -> R.string.out_of_stock; else -> R.string.add_to_cart })
            cartButton.isEnabled = inCart || product.stock > 0
            cartButton.alpha = if (cartButton.isEnabled) 1f else 0.5f
            buyButton.visibility = if (product.stock > 0) View.VISIBLE else View.GONE
        }
        updateCartButton()
        cartButton.setOnClickListener {
            val host = activity as? MainActivity
            if (model.isInCart(product)) {
                // Уже в корзине — переходим в неё
                host?.navigateToTab(R.id.nav_bag)
                return@setOnClickListener
            }
            if (!model.addToCart(product, quantity)) {
                Toast.makeText(ctx, ctx.getString(R.string.stock_left_n, availableToAdd), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            cartButton.pop()
            updateCartButton()
            host?.refreshCartBadge()
            // Окно «Ещё для вас»: похожие товары, итог корзины и кнопка оформления.
            host?.let { showAddedToCartSheet(it, model, product) }
        }
        buyButton.setOnClickListener {
            if (!model.isInCart(product) && !model.addToCart(product, quantity)) {
                Toast.makeText(ctx, ctx.getString(R.string.stock_left_n, availableToAdd), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            (activity as? MainActivity)?.refreshCartBadge()
            (activity as? MainActivity)?.openCheckout()
        }
        bar.addView(buyButton, LinearLayout.LayoutParams(-2, ctx.dp(48)).apply { marginEnd = ctx.dp(8) })
        bar.addView(cartButton, LinearLayout.LayoutParams(-2, ctx.dp(48)))
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(ctx.dp(12), 0, ctx.dp(12), ctx.dp(8)) })

        // ---------- Раскрывающиеся разделы: описание, характеристики, отзывы, доставка ----------
        page.addView(divider())
        page.addView(section(ctx.getString(R.string.description), expanded = true) { body ->
            body.addView(label(product.description.ifBlank { "—" }, 16, false).apply {
                setTextColor(ink)
                setLineSpacing(0f, 1.15f)
            })
        })
        page.addView(divider())
        page.addView(section(ctx.getString(R.string.specs), expanded = true) { body ->
            // Бренд, страна и категория — из данных магазина; дальше то, что заполнил продавец.
            val rows = buildList {
                add(ctx.getString(R.string.spec_brand) to product.seller)
                countryLabel(ctx, product.storeCountry).takeIf(String::isNotBlank)?.let { add(ctx.getString(R.string.spec_country) to it) }
                add(ctx.getString(R.string.spec_category) to productCategoryName(product.category))
                addAll(product.features)
            }
            rows.forEachIndexed { index, (key, value) ->
                if (index > 0) body.addView(View(ctx).apply { setBackgroundColor(ContextCompat.getColor(ctx, R.color.altyn_card_border)) }, LinearLayout.LayoutParams(-1, ctx.dp(1)))
                val spec = horizontal().apply { setPadding(0, ctx.dp(11), 0, ctx.dp(11)) }
                spec.addView(label(key, 15, false).apply { setTextColor(muted); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
                spec.addView(label(value, 15, true).apply { gravity = Gravity.END; layoutParams = LinearLayout.LayoutParams(0, -2, 1.2f) })
                body.addView(spec)
            }
        })
        page.addView(divider())
        page.addView(section(ctx.getString(R.string.reviews_title), expanded = true) { body ->
            val summary = horizontal().apply { gravity = Gravity.TOP }
            val ratingBlock = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            if (product.reviewCount > 0) {
                ratingBlock.addView(label("%.1f".format(java.util.Locale.forLanguageTag("ru"), product.rating), 40, true))
                ratingBlock.addView(label(ratingStars(product.rating), 20, true).apply { setTextColor(GOLD) })
                ratingBlock.addView(label(ctx.resources.getQuantityString(R.plurals.reviews, product.reviewCount, product.reviewCount), 14, false).apply { setTextColor(muted); setPadding(0, ctx.dp(4), 0, 0) })
            } else {
                ratingBlock.addView(label(ctx.getString(R.string.no_ratings), 20, true).apply { setTextColor(muted) })
                ratingBlock.addView(label(ctx.getString(R.string.no_reviews_yet), 14, false).apply { setTextColor(muted) })
            }
            summary.addView(ratingBlock, LinearLayout.LayoutParams(ctx.dp(130), -2))
            ratingBars = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(8), ctx.dp(6), 0, 0) }
            summary.addView(ratingBars, LinearLayout.LayoutParams(0, -2, 1f))
            body.addView(summary)
            reviewList = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            body.addView(reviewList)
        })
        page.addView(divider())
        page.addView(section(ctx.getString(R.string.delivery_returns), expanded = true) { body ->
            fun infoRow(icon: Int, text: String) = body.addView(horizontal().apply {
                setPadding(0, ctx.dp(8), 0, ctx.dp(8))
                addView(ImageView(ctx).apply { setImageResource(icon); setColorFilter(forest) }, LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)))
                addView(label(text, 15, false).apply { setTextColor(ink); setPadding(ctx.dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            })
            infoRow(R.drawable.ic_line_store, ctx.getString(R.string.delivery_pickup_row))
            infoRow(R.drawable.ic_line_package, ctx.getString(R.string.delivery_courier_row))
            infoRow(R.drawable.ic_line_info, ctx.getString(R.string.returns_row))
            body.addView(label(ctx.getString(R.string.delivery_region_note), 13, false).apply { setTextColor(muted); setPadding(0, ctx.dp(4), 0, 0) })
            body.addView(label(ctx.getString(R.string.visit_store, product.seller), 15, true).apply {
                setPadding(0, ctx.dp(14), 0, ctx.dp(4))
                setTextColor(forest)
                setOnClickListener(openStore)
            })
        })
        page.addView(divider())

        page.addView(label(ctx.getString(R.string.you_may_like), 22, true).apply { setPadding(0, ctx.dp(23), 0, ctx.dp(10)) })
        val relatedScroll = android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false }
        val related = horizontal()
        model.products.filter { it.id != product.id }.take(5).forEach { suggested ->
            val item = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(9))
                background = rounded(card, 19, ContextCompat.getColor(ctx, R.color.altyn_card_border))
                layoutParams = LinearLayout.LayoutParams(ctx.dp(164), -2).apply { marginEnd = ctx.dp(10) }
                setOnClickListener { (activity as? MainActivity)?.openProduct(suggested.id) }
            }
            val thumb = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = suggested.name; background = rounded(ContextCompat.getColor(ctx, R.color.altyn_warm_white), 14); layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(128)) }
            suggested.imageUrl?.takeIf(String::isNotBlank)?.let { ProductImageLoader.load(thumb, it) }
            item.addView(thumb)
            item.addView(label(suggested.name, 13, true).apply { maxLines = 2; setPadding(0, ctx.dp(8), 0, ctx.dp(3)) })
            item.addView(label(suggested.price, 14, true)); related.addView(item)
        }
        relatedScroll.addView(related); page.addView(relatedScroll)
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val product = model.products.firstOrNull { it.id == productId } ?: return
        if (product.firestoreId.isBlank() || product.reviewCount <= 0) return
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = try {
                ReviewRepository().getProductReviews(product.firestoreId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            ratingBars?.let { renderRatingBars(it, loaded) }
            reviewList?.let { renderReviews(it, loaded) }
        }
    }

    override fun onDestroyView() {
        reviewList = null
        ratingBars = null
        super.onDestroyView()
    }

    /** Сколько отзывов с каждой оценкой — полоски 5…1, как в референсе. */
    private fun renderRatingBars(bars: LinearLayout, reviews: List<Review>) {
        bars.removeAllViews()
        if (reviews.isEmpty()) return
        val counts = (1..5).associateWith { star -> reviews.count { it.rating == star } }
        val max = counts.values.maxOrNull()?.coerceAtLeast(1) ?: 1
        val track = ContextCompat.getColor(ctx, R.color.altyn_tab_track)
        val fill = ContextCompat.getColor(ctx, R.color.altyn_graphite)
        (5 downTo 1).forEach { star ->
            val row = horizontal().apply { setPadding(0, ctx.dp(3), 0, ctx.dp(3)) }
            row.addView(label(star.toString(), 14, false).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(ctx.dp(18), -2))
            val bar = FrameLayout(ctx).apply { background = rounded(track, 6) }
            val share = counts.getValue(star).toFloat() / max
            bar.addView(View(ctx).apply { background = rounded(fill, 6); visibility = if (share > 0f) View.VISIBLE else View.GONE },
                FrameLayout.LayoutParams(0, -1))
            bar.post { bar.getChildAt(0)?.layoutParams = FrameLayout.LayoutParams((bar.width * share).toInt().coerceAtLeast(ctx.dp(10)), -1) }
            row.addView(bar, LinearLayout.LayoutParams(0, ctx.dp(9), 1f).apply { marginStart = ctx.dp(8) })
            bars.addView(row)
        }
    }

    /** Отзывы карточками в ленте вбок и кнопка «Показать все» (открывает список целиком). */
    private fun renderReviews(list: LinearLayout, reviews: List<Review>) {
        list.removeAllViews()
        if (reviews.isEmpty()) return
        val strip = horizontal().apply { gravity = Gravity.TOP }
        reviews.take(10).forEach { review ->
            strip.addView(reviewCard(review, compact = true), LinearLayout.LayoutParams(ctx.dp(280), -2).apply { marginEnd = ctx.dp(12) })
        }
        list.addView(android.widget.HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, ctx.dp(16), 0, 0)
            addView(strip)
        })
        list.addView(MaterialButton(ctx).apply {
            text = "${ctx.getString(R.string.show_all_reviews)} (${reviews.size})"
            isAllCaps = false
            textSize = 16f
            cornerRadius = ctx.dp(28)
            backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.altyn_tab_track))
            setTextColor(ContextCompat.getColor(ctx, R.color.altyn_graphite))
            setOnClickListener { showAllReviews(reviews) }
        }, LinearLayout.LayoutParams(-1, ctx.dp(54)).apply { topMargin = ctx.dp(14) })
    }

    private fun showAllReviews(reviews: List<Review>) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(18), ctx.dp(18), ctx.dp(18), ctx.dp(28))
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.altyn_warm_white))
        }
        column.addView(label(ctx.getString(R.string.reviews_title), 22, true).apply { setPadding(0, 0, 0, ctx.dp(8)) })
        reviews.forEach { review ->
            column.addView(reviewCard(review, compact = false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(10) })
        }
        dialog.setContentView(ScrollView(ctx).apply { addView(column) })
        dialog.show()
    }

    /** Карточка отзыва: звёзды, текст, кружок с буквой, «Покупатель Altyn · дата». */
    private fun reviewCard(review: Review, compact: Boolean): View {
        val muted = ContextCompat.getColor(ctx, R.color.altyn_field_hint)
        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        val author = ctx.getString(if (review.buyerId == uid) R.string.your_review_badge else R.string.buyer_name)
        val date = java.text.SimpleDateFormat("d MMM yyyy", resources.configuration.locales[0]).format(java.util.Date(review.createdAt))
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(18), ctx.dp(16), ctx.dp(18), ctx.dp(16))
            background = rounded(ContextCompat.getColor(ctx, R.color.altyn_card_white), 22, ContextCompat.getColor(ctx, R.color.altyn_card_border))
        }
        card.addView(label(ratingStars(review.rating.toDouble()), 17, true).apply { setTextColor(GOLD) })
        if (review.text.isNotBlank()) {
            card.addView(label(review.text, 15, false).apply {
                setPadding(0, ctx.dp(6), 0, 0)
                if (compact) { maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END; minLines = 4 }
            })
        }
        val footer = horizontal().apply { setPadding(0, ctx.dp(12), 0, 0) }
        footer.addView(label(author.take(1), 15, true).apply {
            gravity = Gravity.CENTER
            setTextColor(muted)
            background = oval(ContextCompat.getColor(ctx, R.color.altyn_tab_track), ContextCompat.getColor(ctx, R.color.altyn_card_border))
        }, LinearLayout.LayoutParams(ctx.dp(34), ctx.dp(34)))
        footer.addView(label("$author · $date", 14, false).apply { setTextColor(muted); setPadding(ctx.dp(10), 0, 0, 0); maxLines = 1 })
        card.addView(footer)
        return card
    }

    /** Раздел с заголовком и стрелкой: нажатие сворачивает и разворачивает содержимое. */
    private fun section(title: String, expanded: Boolean, content: (LinearLayout) -> Unit): View {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val chevron = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_line_chevron_right)
            setColorFilter(ContextCompat.getColor(ctx, R.color.altyn_graphite))
            rotation = if (expanded) -90f else 90f
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, ctx.dp(18))
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        val header = horizontal().apply {
            setPadding(0, ctx.dp(18), 0, ctx.dp(14))
            addView(label(title, 22, true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(chevron, LinearLayout.LayoutParams(ctx.dp(24), ctx.dp(24)))
            setOnClickListener {
                val open = body.visibility != View.VISIBLE
                body.visibility = if (open) View.VISIBLE else View.GONE
                chevron.animate().rotation(if (open) -90f else 90f).setDuration(180).start()
            }
        }
        content(body)
        box.addView(header)
        box.addView(body)
        return box
    }

    private fun divider() = View(ctx).apply {
        setBackgroundColor(ContextCompat.getColor(ctx, R.color.altyn_card_border))
        layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(1))
    }

    /** Название категории на языке интерфейса (в данных оно по-русски). */
    private fun productCategoryName(label: String): String = when (label) {
        "Красота" -> ctx.getString(R.string.cat_beauty)
        "Дом" -> ctx.getString(R.string.cat_home)
        "Стиль" -> ctx.getString(R.string.cat_style)
        "Подарки" -> ctx.getString(R.string.cat_gifts)
        "Украшения" -> ctx.getString(R.string.cat_jewelry)
        "Для детей" -> ctx.getString(R.string.cat_kids)
        "Спорт" -> ctx.getString(R.string.cat_sport)
        "Еда" -> ctx.getString(R.string.cat_food)
        else -> label
    }

    private fun horizontal() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    /** Текст шрифтом Inter, как на остальных экранах (жирный = 600). */
    private fun label(value: String, size: Int, bold: Boolean) = TextView(ctx).apply {
        text = value; textSize = size.toFloat(); setTextColor(ContextCompat.getColor(ctx, R.color.altyn_graphite))
        typeface = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.inter)
        setFontVariationSettings("'wght' ${if (bold) 600 else 400}")
    }

    /** Круглая кнопка-иконка 46dp (назад, ещё, сердечко, поделиться). */
    private fun iconButton(icon: Int, description: String, onClick: (View) -> Unit) = ImageView(ctx).apply {
        setImageResource(icon)
        setColorFilter(ContextCompat.getColor(ctx, R.color.altyn_graphite))
        setBackgroundResource(R.drawable.bg_home_circle)
        val pad = ctx.dp(12)
        setPadding(pad, pad, pad, pad)
        contentDescription = description
        layoutParams = LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(46))
        setOnClickListener { onClick(it) }
    }

    /** Кнопка-таблетка: зелёная (filled) или с контуром. */
    private fun pillButton(text: String, filled: Boolean) = TextView(ctx).apply {
        this.text = text
        gravity = Gravity.CENTER
        textSize = 15f
        typeface = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.inter)
        setFontVariationSettings("'wght' 600")
        val forest = ContextCompat.getColor(ctx, R.color.altyn_forest_green)
        setTextColor(if (filled) ContextCompat.getColor(ctx, R.color.altyn_on_forest) else forest)
        background = GradientDrawable().apply {
            cornerRadius = ctx.dp(24).toFloat()
            if (filled) setColor(forest) else setStroke(ctx.dp(1), forest)
        }
        setPadding(ctx.dp(20), 0, ctx.dp(20), 0)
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
        private val GOLD = Color.rgb(214, 177, 43)
        fun create(id: Int) = ProductDetailFragment().apply { arguments = Bundle().apply { putInt(ARG_ID, id) } }
    }
}

private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
