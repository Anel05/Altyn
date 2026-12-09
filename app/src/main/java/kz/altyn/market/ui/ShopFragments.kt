package kz.altyn.market.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.setPadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopData
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.data.repository.UserRepository
import kz.altyn.market.viewmodel.ShopViewModel

private fun normalizeSearchText(value: String): String =
    value.lowercase(java.util.Locale.ROOT)
        .replace('ё', 'е')
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

private fun searchStem(token: String): String {
    val endings = listOf(
        "иями", "ями", "ами", "ого", "ему", "ому", "ыми", "ими",
        "его", "ей", "ий", "ый", "ой", "ая", "яя", "ое", "ее",
        "ые", "ие", "ам", "ям", "ах", "ях", "ов", "ев", "ом", "ем",
        "ую", "юю", "а", "я", "ы", "и", "е", "у", "ю"
    )
    val ending = endings.firstOrNull { token.length - it.length >= 3 && token.endsWith(it) }
    return if (ending == null) token else token.dropLast(ending.length)
}

private fun productMatchesSearch(product: ShopProduct, query: String): Boolean {
    val queryTokens = normalizeSearchText(query).split(' ').filter(String::isNotBlank)
    if (queryTokens.isEmpty()) return true

    val searchableText = normalizeSearchText(
        listOf(product.name, product.brand, product.category).joinToString(" ")
    )
    val productTokens = searchableText.split(' ').filter(String::isNotBlank)
    return queryTokens.all { queryToken ->
        val queryStem = searchStem(queryToken)
        productTokens.any { productToken ->
            val productStem = searchStem(productToken)
            productToken.contains(queryToken) ||
                productStem == queryStem ||
                (minOf(productStem.length, queryStem.length) >= 3 &&
                    (productStem.startsWith(queryStem) || queryStem.startsWith(productStem)))
        }
    }
}

private data class ExploreCategory(
    val name: String,
    val query: String,
    val imageResourceName: String,
    val backgroundResource: Int
)
class HomeFragment : Fragment(R.layout.fragment_home) {

    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val host = activity as? MainActivity ?: return

        renderProfileAvatar(view)
        view.findViewById<View>(R.id.shortcut_profile)
            .setOnClickListener {
                openProfileOrAuth(host)
            }

        view.findViewById<View>(R.id.shortcut_gifts)
            .setOnClickListener {
                host.openSearch("Подарки")
            }

        view.findViewById<View>(R.id.shortcut_following)
            .setOnClickListener {
                host.navigateToTab(R.id.nav_explore)
            }

        view.findViewById<View>(R.id.shortcut_saved)
            .setOnClickListener {
                host.openFavorites()
            }

        view.findViewById<View>(R.id.open_home_search)
            .setOnClickListener {
                host.openSearch()
            }

        view.findViewById<View>(R.id.open_all_categories)
            .setOnClickListener {
                host.navigateToTab(R.id.nav_explore)
            }

        populateHomeCategories(view, host)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.productsFlow.collect { products ->
                    renderHomeProducts(view, products)
                }
            }
        }
        if (FirebaseAuth.getInstance().currentUser != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { model.loadBuyerOrders() }
                if (viewLifecycleOwner.lifecycle.currentState != Lifecycle.State.DESTROYED) {
                    renderHomeProducts(view, model.products)
                }
            }
        }
    }

    private fun renderProfileAvatar(root: View) {
        val guest = root.findViewById<ImageView>(R.id.home_profile_guest)
        val initial = root.findViewById<TextView>(R.id.home_profile_initial)
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            guest.visibility = View.VISIBLE
            initial.visibility = View.GONE
            return
        }

        guest.visibility = View.GONE
        initial.visibility = View.VISIBLE
        initial.text = user.displayName?.trim()?.firstOrNull()?.uppercaseChar()?.toString() ?: "•"
        val uid = user.uid
        viewLifecycleOwner.lifecycleScope.launch {
            val name = runCatching { UserRepository().getUserProfile(uid)?.name }.getOrNull()
            if (FirebaseAuth.getInstance().currentUser?.uid == uid && !name.isNullOrBlank()) {
                initial.text = name.trim().first().uppercaseChar().toString()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        view?.let(::renderProfileAvatar)
    }

    private fun openProfileOrAuth(host: MainActivity) {
        if (FirebaseAuth.getInstance().currentUser != null) {
            host.openProfile()
        } else {
            host.openAuth()
        }
    }

    private fun renderHomeProducts(
        root: View,
        products: List<ShopProduct>
    ) {
        root.findViewById<LinearLayout>(R.id.store_collections)
            .removeAllViews()

        root.findViewById<LinearLayout>(R.id.section_popular)
            .removeAllViews()

        root.findViewById<LinearLayout>(R.id.section_recommended)
            .removeAllViews()

        root.findViewById<LinearLayout>(R.id.section_new)
            .removeAllViews()

        populateStoreCollections(root, products)

        populateSection(
            root,
            R.id.section_popular,
            "Популярное",
            products.filter { it.orderCount > 0 }
                .sortedWith(compareByDescending<ShopProduct> { it.orderCount }.thenByDescending { it.rating })
                .take(4)
        )

        val forYou = model.recommendedProducts(products).take(4)
        populateSection(root, R.id.section_recommended, "Для вас", forYou)

        populateSection(
            root,
            R.id.section_new,
            "Новинки",
            products.filter { it.createdAt > 0L }
                .sortedByDescending { it.createdAt }
                .take(4)
        )
    }

    private fun populateHomeCategories(
        root: View,
        host: MainActivity
    ) {
        val row = root.findViewById<LinearLayout>(R.id.home_categories)
        row.removeAllViews()

        ShopData.categories.take(6).forEach { (name, emoji, _) ->
            val item = layoutInflater.inflate(
                R.layout.item_category,
                row,
                false
            )

            item.findViewById<TextView>(R.id.category_emoji).apply {
                text = emoji
                setTextColor(color(R.color.altyn_sage_green))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(22).toFloat()
                    setColor(ContextCompat.getColor(requireContext(), R.color.altyn_card_white))
                    setStroke(dp(1), ContextCompat.getColor(requireContext(), R.color.altyn_card_border))
                }
            }

            item.findViewById<TextView>(R.id.category_name).text = name

            item.setOnClickListener {
                host.openSearch(name)
            }

            row.addView(item)
        }
    }

    private fun populateSection(
        root: View,
        id: Int,
        title: String,
        products: List<ShopProduct>
    ) {
        val section = root.findViewById<LinearLayout>(id)
        section.visibility = if (products.isEmpty()) View.GONE else View.VISIBLE
        if (products.isEmpty()) return

        val header = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }

        header.addView(TextView(requireContext()).apply {
            text = title
            textSize = 20f
            setTextColor(color(R.color.altyn_graphite))
            typeface = android.graphics.Typeface.create(
                "sans-serif",
                android.graphics.Typeface.BOLD
            )
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })

        header.addView(TextView(requireContext()).apply {
            text = "Все  →"
            textSize = 13f
            setTextColor(color(R.color.altyn_forest_green))
            typeface = android.graphics.Typeface.DEFAULT_BOLD

            setOnClickListener {
                (activity as? MainActivity)
                    ?.navigateToTab(R.id.nav_explore)
            }
        })

        section.addView(header)

        val scroller = HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(22), dp(12), dp(22), dp(3))
        }

        val cards = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        products.forEach { product ->
            cards.addView(productCard(product, showAddToCart = false))
        }

        scroller.addView(cards)
        section.addView(scroller)
    }

    private fun populateStoreCollections(
        root: View,
        products: List<ShopProduct>
    ) {
        val holder = root.findViewById<LinearLayout>(
            R.id.store_collections
        )

        val collections = products
            .filter { it.storeId.isNotBlank() }
            .groupBy { it.storeId }
            .values
            .map { storeProducts ->
                val store = storeProducts.first()
                val count = storeProducts.size
                val lastTwoDigits = count % 100
                val lastDigit = count % 10
                val countWord = when {
                    lastTwoDigits in 11..14 -> "товаров"
                    lastDigit == 1 -> "товар"
                    lastDigit in 2..4 -> "товара"
                    else -> "товаров"
                }
                Triple(
                    store.seller,
                    "$count $countWord",
                    storeProducts
                ) to color(R.color.altyn_card_white)
            }

        holder.visibility = if (collections.isEmpty()) View.GONE else View.VISIBLE
        if (collections.isEmpty()) return

        holder.addView(TextView(requireContext()).apply {
            text = "Магазины продавцов"
            textSize = 20f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.altyn_graphite))
            setPadding(dp(22), dp(20), dp(22), dp(2))
        })

        collections.forEach { (details, backgroundColor) ->
            val (brand, productCountLabel, storeProducts) = details

            val store = MaterialCardView(requireContext()).apply {
                radius = dp(28).toFloat()
                cardElevation = dp(7).toFloat()
                strokeWidth = dp(1)
                strokeColor = color(R.color.altyn_card_border)
                setCardBackgroundColor(backgroundColor)

                layoutParams = LinearLayout.LayoutParams(
                    -1,
                    -2
                ).apply {
                    setMargins(dp(18), dp(18), dp(18), 0)
                }
            }

            val content = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(15), dp(16), dp(15))
            }

            val top = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            val avatar = FrameLayout(requireContext()).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xFFE6EEE5.toInt())
                }
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply {
                    marginEnd = dp(12)
                }
            }
            avatar.addView(TextView(requireContext()).apply {
                text = brand.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
                textSize = 23f
                gravity = android.view.Gravity.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(color(R.color.altyn_forest_green))
            }, FrameLayout.LayoutParams(-1, -1))
            storeProducts.first().storeLogoUrl.takeIf(String::isNotBlank)?.let { logoUrl ->
                val logo = ImageView(requireContext()).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = avatar.background
                    contentDescription = "Логотип $brand"
                    visibility = View.GONE
                }
                avatar.addView(logo, FrameLayout.LayoutParams(-1, -1))
                ProductImageLoader.load(logo, logoUrl) { loaded ->
                    logo.visibility = if (loaded) View.VISIBLE else View.GONE
                }
            }
            top.addView(avatar)

            val textGroup = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL

                setOnClickListener {
                    (activity as? MainActivity)?.openSearch(brand)
                }
            }

            textGroup.addView(TextView(requireContext()).apply {
                text = brand
                textSize = 17f
                setTextColor(color(R.color.altyn_graphite))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })

            textGroup.addView(TextView(requireContext()).apply {
                text = productCountLabel
                textSize = 13f
                setTextColor(color(R.color.altyn_field_hint))
                setPadding(0, dp(3), 0, 0)
            })

            val productReviewCount = storeProducts.sumOf { it.reviewCount }
            val productRating = if (productReviewCount > 0) {
                storeProducts.sumOf { it.rating * it.reviewCount } / productReviewCount
            } else 0.0
            val storedStore = storeProducts.first()
            val storeReviewCount = maxOf(productReviewCount, storedStore.storeReviewCount)
            val storeRating = if (storedStore.storeReviewCount >= productReviewCount && storedStore.storeReviewCount > 0) {
                storedStore.storeRating
            } else productRating
            textGroup.addView(TextView(requireContext()).apply {
                text = if (storeReviewCount > 0) {
                    "★ ${"%.1f".format(java.util.Locale.forLanguageTag("ru"), storeRating)} · $storeReviewCount ${reviewWord(storeReviewCount)}"
                } else "Нет оценок"
                textSize = 12f
                setTextColor(color(if (storeReviewCount > 0) R.color.altyn_gold else R.color.altyn_field_hint))
                setPadding(0, dp(3), 0, 0)
            })

            top.addView(
                textGroup,
                LinearLayout.LayoutParams(0, -2, 1f)
            )

            top.addView(TextView(requireContext()).apply {
                text = "•••"
                textSize = 18f
                setTextColor(color(R.color.altyn_graphite))
                setPadding(dp(8), dp(8), dp(2), dp(8))
            })

            content.addView(top)
            store.setOnClickListener { (activity as? MainActivity)?.openSearch(brand) }
            top.setOnClickListener { (activity as? MainActivity)?.openSearch(brand) }

            val strip = HorizontalScrollView(requireContext()).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(0, dp(15), 0, dp(6))
            }

            val tiles = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            storeProducts.take(3).forEach { product ->
                tiles.addView(collectionProduct(product))
            }

            strip.addView(tiles)
            content.addView(strip)

            store.addView(content)
            holder.addView(store)
        }
    }

    private fun collectionProduct(product: ShopProduct): View {
        val context = requireContext()

        val frame = FrameLayout(context).apply {
            background = GradientDrawable().apply {
            setColor(color(R.color.altyn_card_white))
                cornerRadius = dp(23).toFloat()
            }

            clipToOutline = true
            isClickable = true
            isFocusable = true

            layoutParams = LinearLayout.LayoutParams(
                dp(144),
                dp(144)
            ).apply {
                marginEnd = dp(11)
            }

            setOnClickListener {
                (activity as? MainActivity)?.openProduct(product.id)
            }
        }

        val photo = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = product.name
        }
        val placeholder = TextView(context).apply {
            text = product.emoji
            textSize = 38f
            gravity = android.view.Gravity.CENTER
            setTextColor(color(R.color.altyn_forest_green))
        }
        frame.addView(placeholder, FrameLayout.LayoutParams(-1, -1))

        if (!product.imageUrl.isNullOrBlank()) {
            frame.addView(photo, FrameLayout.LayoutParams(-1, -1))
            photo.visibility = View.GONE
            ProductImageLoader.load(photo, product.imageUrl) { loaded ->
                photo.visibility = if (loaded) View.VISIBLE else View.GONE
                placeholder.visibility = if (loaded) View.GONE else View.VISIBLE
            }
        }

        frame.addView(TextView(context).apply {
            text = product.price
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = ContextCompat.getDrawable(
                context,
                R.drawable.bg_pill_dark
            )

            setPadding(dp(9), dp(5), dp(9), dp(5))

            layoutParams = FrameLayout.LayoutParams(
                -2,
                -2,
                android.view.Gravity.TOP or android.view.Gravity.START
            ).apply {
                setMargins(dp(9), dp(9), 0, 0)
            }
        })

        val favorite = TextView(context).apply {
            gravity = android.view.Gravity.CENTER
            styleFavoriteButton(this, product.id in model.favorites)

            layoutParams = FrameLayout.LayoutParams(
                dp(42),
                dp(42),
                android.view.Gravity.BOTTOM or android.view.Gravity.END
            ).apply {
                setMargins(0, 0, dp(9), dp(9))
            }

            setOnClickListener {
                val added = model.toggleFavorite(product)
                styleFavoriteButton(this, added)
            }
        }

        frame.addView(favorite)

        return frame
    }

    private fun productCard(product: ShopProduct, showAddToCart: Boolean = true): View {
        val card = layoutInflater.inflate(
            R.layout.item_product,
            null,
            false
        )

        bindProduct(card, product, model, showAddToCart)

        return card
    }
}

class ExploreFragment : Fragment(R.layout.fragment_explore) {

    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val host = activity as? MainActivity ?: return

        val grid = view.findViewById<GridLayout>(
            R.id.explore_categories
        )
        val scroll = view.findViewById<ScrollView>(R.id.explore_scroll)
        val forYouSection = view.findViewById<LinearLayout>(R.id.explore_for_you)
        view.findViewById<FrameLayout>(R.id.explore_ideas_banner).setOnClickListener {
            scroll.post { scroll.smoothScrollTo(0, forYouSection.top) }
        }

        val categories = listOf(
            ExploreCategory("Подарки", "Подарки", "category_gifts", R.drawable.bg_category_gifts),
            ExploreCategory("Красота", "Красота", "category_beauty", R.drawable.bg_category_beauty),
            ExploreCategory("Для неё", "Стиль", "category_for_her", R.drawable.bg_category_style),
            ExploreCategory("Для него", "Стиль", "category_for_him", R.drawable.bg_category_style),
            ExploreCategory("Дом", "Дом", "category_home", R.drawable.bg_category_home),
            ExploreCategory("Спорт и здоровье", "Спорт", "category_sport", R.drawable.bg_category_home)
        )
        populateCategories(grid, categories)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.productsFlow.collect { products ->
                    populateCategories(grid, categories)
                    renderExploreRails(view, products)
                }
            }
        }
        if (FirebaseAuth.getInstance().currentUser != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { model.loadBuyerOrders() }
                if (viewLifecycleOwner.lifecycle.currentState != Lifecycle.State.DESTROYED) {
                    renderExploreRails(view, model.products)
                }
            }
        }
    }

    private fun renderExploreRails(root: View, products: List<ShopProduct>) {
        listOf(R.id.explore_for_you, R.id.explore_popular, R.id.explore_new).forEach { id ->
            root.findViewById<LinearLayout>(id).apply {
                removeAllViews()
                visibility = View.VISIBLE
            }
        }
        populateRail(root, R.id.explore_for_you, "Для вас", model.recommendedProducts(products).take(6))
        populateRail(
            root, R.id.explore_popular, "Популярное",
            products.filter { it.orderCount > 0 }.sortedByDescending { it.orderCount }.take(6)
        )
        populateRail(
            root, R.id.explore_new, "Новинки",
            products.filter { it.createdAt > 0L }.sortedByDescending { it.createdAt }.take(6)
        )
    }

    private fun populateCategories(
        grid: GridLayout,
        categories: List<ExploreCategory>
    ) {
        grid.removeAllViews()
        categories.forEach { category ->
            val tile = layoutInflater.inflate(
                R.layout.item_explore_category,
                grid,
                false
            )

            tile.background = ContextCompat.getDrawable(
                requireContext(),
                category.backgroundResource
            )

            tile.findViewById<TextView>(R.id.explore_category_name).apply {
                text = category.name
                setTextColor(color(R.color.altyn_graphite))
            }
            tile.findViewById<TextView>(R.id.explore_category_emoji).apply {
                text = ShopData.categories
                    .firstOrNull { it.first == category.query }?.second.orEmpty()
                visibility = View.VISIBLE
            }
            val photo = tile.findViewById<ImageView>(R.id.explore_category_photo)
            val scrim = tile.findViewById<View>(R.id.explore_category_scrim)
            val imageResource = resources.getIdentifier(
                category.imageResourceName,
                "drawable",
                requireContext().packageName
            )
            if (imageResource != 0) {
                photo.setImageResource(imageResource)
                photo.visibility = View.VISIBLE
                scrim.visibility = View.VISIBLE
                tile.findViewById<TextView>(R.id.explore_category_emoji).visibility = View.GONE
                tile.findViewById<TextView>(R.id.explore_category_name)
                    .setTextColor(color(R.color.altyn_on_forest))
            }
            tile.setOnClickListener {
                (activity as? MainActivity)?.openSearch(category.query)
            }

            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                height = dp(178)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }

            tile.layoutParams = params
            grid.addView(tile)
        }
    }

    private fun populateRail(
        root: View,
        id: Int,
        title: String,
        products: List<ShopProduct>
    ) {
        val section = root.findViewById<LinearLayout>(id)
        section.visibility = if (products.isEmpty()) View.GONE else View.VISIBLE
        if (products.isEmpty()) return

        val heading = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }

        heading.addView(TextView(requireContext()).apply {
            text = title
            textSize = 21f
            setTextColor(color(R.color.altyn_graphite))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })

        heading.addView(TextView(requireContext()).apply {
            text = "Все  →"
            textSize = 13f
            setTextColor(color(R.color.altyn_forest_green))

            setOnClickListener {
                (activity as? MainActivity)?.openSearch(title)
            }
        })

        section.addView(heading)

        val strip = HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(18), dp(11), dp(18), dp(4))
        }

        val cards = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        products.forEach { product ->
            val card = layoutInflater.inflate(
                R.layout.item_product,
                cards,
                false
            )

            bindProduct(card, product, model, showAddToCart = false)

            cards.addView(card)
        }

        strip.addView(cards)
        section.addView(strip)
    }
}

class SearchFragment : Fragment(R.layout.fragment_search) {

    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val edit = view.findViewById<EditText>(R.id.search_input)
        val suggestions = view.findViewById<LinearLayout>(
            R.id.search_suggestions
        )
        val results = view.findViewById<LinearLayout>(
            R.id.search_results
        )
        val caption = view.findViewById<TextView>(
            R.id.search_caption
        )
        val controls = view.findViewById<LinearLayout>(
            R.id.search_controls
        )
        val searchTitle = view.findViewById<TextView>(R.id.search_title)
        val historyIcon = view.findViewById<View>(R.id.search_history)
        var keyboardVisible = false

        var minPrice = 0
        var maxPrice = Int.MAX_VALUE
        var minRating = 0.0
        var sortMode = 0

        val terms = listOf(
            "Уютные вещи для дома" to "Дом",
            "Идеи подарков для близких" to "Подарки",
            "Красота в маленьких ритуалах" to "Красота"
        )

        terms.forEach { (label, query) ->
            val suggestion = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL

                background = ContextCompat.getDrawable(
                    requireContext(),
                    R.drawable.bg_search_suggestion
                )

                setPadding(dp(15), dp(7), dp(15), dp(7))

                layoutParams = LinearLayout.LayoutParams(
                    -1,
                    dp(54)
                ).apply {
                    bottomMargin = dp(8)
                }
            }

            suggestion.addView(TextView(requireContext()).apply {
                text = "↓"
                textSize = 22f
                setTextColor(color(R.color.altyn_field_hint))
                layoutParams = LinearLayout.LayoutParams(dp(34), -2)
            })

            suggestion.addView(TextView(requireContext()).apply {
                text = label
                textSize = 15f
                maxLines = 2
                setTextColor(color(R.color.altyn_graphite))
            })

            suggestion.setOnClickListener {
                edit.setText(query)
                edit.setSelection(query.length)
            }

            suggestions.addView(suggestion)
        }

        fun render(query: String) {
            val cleaned = query.trim()

            results.removeAllViews()

            suggestions.visibility =
                if (cleaned.isEmpty() && !keyboardVisible) View.VISIBLE else View.GONE

            controls.visibility =
                if (cleaned.isEmpty()) View.GONE else View.VISIBLE
            searchTitle.text = when {
                keyboardVisible -> if (cleaned.isEmpty()) "Что ищете?" else "Результаты поиска"
                cleaned.isEmpty() -> "Что вы\nищете?"
                else -> "Результаты поиска"
            }
            searchTitle.textSize = if (cleaned.isEmpty() && !keyboardVisible) 34f else 23f
            searchTitle.maxLines = if (keyboardVisible) 1 else 2
            historyIcon.visibility = if (cleaned.isEmpty() && !keyboardVisible) View.VISIBLE else View.GONE
            caption.visibility = if (keyboardVisible && cleaned.isEmpty()) View.GONE else View.VISIBLE

            if (cleaned.isEmpty()) {
                caption.text = when {
                    model.isLoading.value -> "Загружаем каталог…"
                    model.error.value != null -> "Не удалось загрузить каталог. Проверьте соединение."
                    else -> "Популярные запросы"
                }
                return
            }

            val matches = model.products
                .filter { productMatchesSearch(it, cleaned) }
                .filter { product ->
                    val numericPrice = product.price
                        .replace(Regex("[^0-9]"), "")
                        .toIntOrNull() ?: 0

                    numericPrice in minPrice..maxPrice &&
                            product.rating >= minRating
                }
                .let { list ->
                    when (sortMode) {
                        1 -> list.sortedBy {
                            it.price.replace(
                                Regex("[^0-9]"),
                                ""
                            ).toIntOrNull() ?: 0
                        }

                        2 -> list.sortedByDescending {
                            it.price.replace(
                                Regex("[^0-9]"),
                                ""
                            ).toIntOrNull() ?: 0
                        }

                        3 -> list.sortedByDescending {
                            it.rating
                        }

                        4 -> list.sortedByDescending {
                            it.isNew
                        }

                        else -> list
                    }
                }

            caption.text = when {
                matches.isNotEmpty() -> "Нашли для вас · ${matches.size}"
                model.isLoading.value -> "Ищем в каталоге…"
                model.error.value != null -> "Не удалось загрузить каталог. Проверьте соединение."
                else -> "Пока ничего не найдено"
            }

            matches.forEach { product ->
                val card = layoutInflater.inflate(
                    R.layout.item_product,
                    results,
                    false
                )
                card.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(395)
                ).apply {
                    topMargin = dp(5)
                    bottomMargin = dp(10)
                }
                val art = card.findViewById<FrameLayout>(R.id.product_art)
                art.layoutParams = art.layoutParams.apply { height = dp(210) }
                bindProduct(card, product, model)
                results.addView(card)
            }
        }

        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) = Unit

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                render(s?.toString().orEmpty())
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val imeVisible = insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
            if (keyboardVisible != imeVisible) {
                keyboardVisible = imeVisible
                render(edit.text?.toString().orEmpty())
                view.findViewById<View>(R.id.search_bar).requestLayout()
            }
            (activity as? MainActivity)?.setBottomNavigationForIme(!imeVisible)
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(view)

        view.findViewById<View>(R.id.search_filter_button)
            .setOnClickListener {
                val fields = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(22), dp(8), dp(22), 0)
                }

                fun createField(
                    hintText: String,
                    value: String
                ): EditText {
                    return EditText(requireContext()).apply {
                        hint = hintText
                        setText(value)

                        inputType =
                            android.text.InputType.TYPE_CLASS_NUMBER or
                                    android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL

                        fields.addView(this)
                    }
                }

                val minField = createField(
                    "Цена от, ₸",
                    if (minPrice == 0) "" else minPrice.toString()
                )

                val maxField = createField(
                    "Цена до, ₸",
                    if (maxPrice == Int.MAX_VALUE) "" else maxPrice.toString()
                )

                val ratingField = createField(
                    "Рейтинг от (0–5)",
                    if (minRating == 0.0) "" else minRating.toString()
                )

                AlertDialog.Builder(requireContext())
                    .setTitle("Фильтры")
                    .setView(fields)
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Применить") { _, _ ->
                        minPrice = minField.text.toString()
                            .toIntOrNull() ?: 0

                        maxPrice = maxField.text.toString()
                            .toIntOrNull() ?: Int.MAX_VALUE

                        minRating = ratingField.text.toString()
                            .toDoubleOrNull()
                            ?.coerceIn(0.0, 5.0) ?: 0.0

                        render(edit.text?.toString().orEmpty())
                    }
                    .show()
            }

        view.findViewById<View>(R.id.search_sort_button)
            .setOnClickListener {
                val options = arrayOf(
                    "По релевантности",
                    "Сначала дешевле",
                    "Сначала дороже",
                    "По рейтингу",
                    "Сначала новинки"
                )

                AlertDialog.Builder(requireContext())
                    .setTitle("Сортировка")
                    .setSingleChoiceItems(
                        options,
                        sortMode
                    ) { dialog, which ->
                        sortMode = which
                        dialog.dismiss()
                        render(edit.text?.toString().orEmpty())
                    }
                    .show()
            }

        view.findViewById<View>(R.id.search_reset_button)
            .setOnClickListener {
                minPrice = 0
                maxPrice = Int.MAX_VALUE
                minRating = 0.0
                sortMode = 0
                // Clear the query as well as filters and sorting.
                edit.text?.clear()
                render("")
            }

        view.findViewById<View>(R.id.search_camera)
            .setOnClickListener {
                Toast.makeText(
                    requireContext(),
                    "Поиск по фото скоро появится",
                    Toast.LENGTH_SHORT
                ).show()
            }

        val historyPrefs = requireContext().getSharedPreferences("altyn_search_history", android.content.Context.MODE_PRIVATE)
        fun rememberSearch() {
            val query = edit.text?.toString()?.trim().orEmpty()
            if (query.isBlank()) return
            val old = historyPrefs.getString("queries", "").orEmpty().split("\n").filter(String::isNotBlank)
            historyPrefs.edit().putString("queries", (listOf(query) + old.filterNot { it.equals(query, true) }).take(10).joinToString("\n")).apply()
        }
        fun hideSearchKeyboard() {
            val keyboard = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            keyboard.hideSoftInputFromWindow(edit.windowToken, 0)
            edit.clearFocus()
        }
        view.findViewById<View>(R.id.search_history).setOnClickListener {
            val queries = historyPrefs.getString("queries", "").orEmpty().split("\n").filter(String::isNotBlank)
            if (queries.isEmpty()) {
                Toast.makeText(requireContext(), "История поиска пока пуста", Toast.LENGTH_SHORT).show()
            } else {
                AlertDialog.Builder(requireContext()).setTitle("История поиска")
                    .setItems(queries.toTypedArray()) { _, which -> edit.setText(queries[which]); edit.setSelection(edit.length()) }
                    .setNeutralButton("Очистить") { _, _ -> historyPrefs.edit().remove("queries").apply() }
                    .setNegativeButton("Закрыть", null).show()
            }
        }

        view.findViewById<View>(R.id.search_submit)
            .setOnClickListener {
                rememberSearch()
                hideSearchKeyboard()
            }

        edit.setOnEditorActionListener { _, _, _ -> rememberSearch(); hideSearchKeyboard(); true }

        val initialQuery = arguments
            ?.getString(ARG_QUERY)
            .orEmpty()

        if (initialQuery.isNotBlank()) {
            edit.setText(initialQuery)
            edit.setSelection(initialQuery.length)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.productsFlow.collect { render(edit.text?.toString().orEmpty()) } }
                launch { model.isLoading.collect { render(edit.text?.toString().orEmpty()) } }
                launch { model.error.collect { render(edit.text?.toString().orEmpty()) } }
            }
        }
    }

    companion object {
        private const val ARG_QUERY = "query"

        fun newInstance(query: String) = SearchFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_QUERY, query)
            }
        }
    }
}

class BagFragment : Fragment(R.layout.fragment_bag) {

    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val host = activity as? MainActivity ?: return

        val empty = view.findViewById<View>(
            R.id.bag_empty_state
        )

        val content = view.findViewById<View>(
            R.id.bag_content
        )

        val continueButton = view.findViewById<MaterialButton>(
            R.id.continue_shopping
        )

        val items = view.findViewById<LinearLayout>(
            R.id.bag_cart_items
        )

        empty.visibility =
            if (model.cart.isEmpty()) View.VISIBLE else View.GONE

        content.visibility =
            if (model.cart.isEmpty()) View.GONE else View.VISIBLE

        continueButton.visibility =
            if (model.cart.isEmpty()) View.VISIBLE else View.GONE

        view.findViewById<TextView>(R.id.bag_count).text =
            "В корзине ${model.getCartItemCount()} товара"

        model.cart.forEach { product ->
            val card = MaterialCardView(requireContext()).apply { radius = dp(18).toFloat(); cardElevation = 0f; setCardBackgroundColor(Color.WHITE); strokeWidth = dp(1); strokeColor = Color.rgb(231,226,216); layoutParams = LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(12) } }
            val row = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(dp(10),dp(10),dp(10),dp(10)) }
            val image = ImageView(requireContext()).apply { scaleType = ImageView.ScaleType.CENTER_CROP; layoutParams = LinearLayout.LayoutParams(dp(92),dp(105)); background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(Color.rgb(239,232,220)) }; clipToOutline = true }
            if (!product.imageUrl.isNullOrBlank()) ProductImageLoader.load(image, product.imageUrl)
            else image.setImageDrawable(null)
            row.addView(image)
            val details = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12),0,0,0); layoutParams = LinearLayout.LayoutParams(0,-2,1f) }
            details.addView(TextView(requireContext()).apply { text = product.brand; textSize = 11f; setTextColor(Color.GRAY) })
            details.addView(TextView(requireContext()).apply { text = product.name; textSize = 15f; maxLines=2; setTextColor(Color.rgb(38,61,48)) })
            details.addView(TextView(requireContext()).apply { text = product.price; textSize = 16f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(Color.rgb(38,61,48)); setPadding(0,dp(5),0,dp(5)) })
            val controls = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            fun qtyButton(textValue:String, callback:()->Unit) = TextView(requireContext()).apply { text=textValue; gravity=android.view.Gravity.CENTER; textSize=18f; setTextColor(Color.rgb(31,77,58)); layoutParams=LinearLayout.LayoutParams(dp(34),dp(34)); background=GradientDrawable().apply { cornerRadius=dp(17).toFloat(); setColor(Color.rgb(239,244,238)) }; setOnClickListener { callback() } }
            controls.addView(qtyButton("−") { val q=model.getCartQuantity(product); if(q<=1) model.removeFromCart(product) else model.changeCartQuantity(product,q-1); host.navigateToTab(R.id.nav_bag) })
            controls.addView(TextView(requireContext()).apply { text="${model.getCartQuantity(product)}"; gravity=android.view.Gravity.CENTER; layoutParams=LinearLayout.LayoutParams(dp(34),-2) })
            controls.addView(qtyButton("+") { if(model.changeCartQuantity(product,model.getCartQuantity(product)+1)) host.navigateToTab(R.id.nav_bag) else Toast.makeText(context,"Доступно ${product.stock} шт.",Toast.LENGTH_SHORT).show() })
            controls.addView(TextView(requireContext()).apply { text="Убрать"; textSize=11f; setTextColor(Color.rgb(163,75,67)); setPadding(dp(8),0,0,0); setOnClickListener { model.removeFromCart(product); host.navigateToTab(R.id.nav_bag) } })
            details.addView(controls); row.addView(details); card.addView(row); items.addView(card)
        }

        continueButton.setOnClickListener {
            host.navigateToTab(R.id.nav_explore)
        }

        view.findViewById<MaterialButton>(
            R.id.bag_checkout
        ).setOnClickListener {
            host.openCheckout()
        }
        view.findViewById<TextView>(R.id.bag_count).text = "В корзине ${model.getCartItemCount()} товара · Итого ${"%,d".format(java.util.Locale.US, model.cartTotal()).replace(',', ' ')} ₸"
    }
}

private fun bindProduct(
    view: View,
    product: ShopProduct,
    model: ShopViewModel,
    showAddToCart: Boolean = true
) {
    val context = view.context

    val backgrounds = listOf(
        intArrayOf(Color.rgb(228, 236, 223), Color.rgb(247, 232, 211)),
        intArrayOf(Color.rgb(239, 207, 198), Color.rgb(248, 230, 219)),
        intArrayOf(Color.rgb(233, 222, 187), Color.rgb(248, 240, 215)),
        intArrayOf(Color.rgb(213, 222, 205), Color.rgb(236, 235, 219)),
        intArrayOf(Color.rgb(223, 210, 191), Color.rgb(243, 232, 215)),
        intArrayOf(Color.rgb(218, 206, 220), Color.rgb(241, 228, 236))
    )

    view.findViewById<FrameLayout>(
        R.id.product_art
    ).background = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        backgrounds[Math.floorMod(product.palette, backgrounds.size)]
    ).apply {
        cornerRadius = context.resources.displayMetrics.density * 16
    }

    val emoji = view.findViewById<TextView>(
        R.id.product_emoji
    )

    emoji.text = product.emoji
    emoji.visibility = if (product.imageUrl.isNullOrBlank()) {
        View.VISIBLE
    } else {
        View.GONE
    }

    val photo = view.findViewById<ImageView>(
        R.id.product_photo
    )

    if (product.imageUrl.isNullOrBlank()) {
        photo.visibility = View.GONE
    } else {
        photo.visibility = View.VISIBLE
        ProductImageLoader.load(photo, product.imageUrl) { loaded ->
            emoji.visibility = if (loaded) View.GONE else View.VISIBLE
        }
    }

    view.findViewById<TextView>(
        R.id.product_brand
    ).text = product.brand

    view.findViewById<TextView>(
        R.id.product_name
    ).text = product.name

    view.findViewById<TextView>(R.id.product_rating).apply {
        text = if (product.reviewCount > 0) {
            "${ratingStars(product.rating)}  ${"%.1f".format(java.util.Locale.forLanguageTag("ru"), product.rating)} (${product.reviewCount})"
        } else "Нет оценок"
        setTextColor(ContextCompat.getColor(context, if (product.reviewCount > 0) R.color.altyn_gold else R.color.altyn_field_hint))
    }

    view.findViewById<TextView>(
        R.id.product_price
    ).text = product.price

    view.findViewById<TextView>(
        R.id.product_old_price
    ).apply {
        text = product.oldPrice.orEmpty()

        visibility = if (product.oldPrice == null) {
            View.GONE
        } else {
            View.VISIBLE
        }

        if (product.oldPrice != null) {
            paintFlags = paintFlags or
                    android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
        }
    }

    view.findViewById<TextView>(R.id.product_badge).apply {
        text = product.badge
        visibility = if (product.badge.isBlank()) View.GONE else View.VISIBLE
    }

    view.setOnClickListener {
        (context as? MainActivity)?.openProduct(product.id)
    }

    val favorite = view.findViewById<TextView>(
        R.id.product_favorite
    )

    fun updateFavorite() {
        val selected = product.id in model.favorites

        styleFavoriteButton(favorite, selected)
    }

    updateFavorite()

    favorite.setOnClickListener {
        model.toggleFavorite(product)
        updateFavorite()
    }

    val addButton = view.findViewById<MaterialButton>(R.id.product_add)
    addButton.visibility = if (showAddToCart) View.VISIBLE else View.GONE
    fun refreshCartButton() {
        val added = model.isInCart(product)
        val unavailable = product.stock <= 0 && !added
        addButton.text = when { added -> "Убрать из корзины"; unavailable -> "Нет в наличии"; else -> "В корзину" }
        addButton.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(context, when { added -> R.color.altyn_warning; unavailable -> R.color.altyn_card_border; else -> R.color.altyn_forest_green })
        )
        addButton.setTextColor(ContextCompat.getColor(context, if (unavailable) R.color.altyn_graphite else R.color.altyn_on_forest))
        addButton.isEnabled = !unavailable
    }
    refreshCartButton()
    addButton.setOnClickListener {
        val added = if (model.isInCart(product)) {
            model.removeFromCart(product)
            false
        } else {
            model.addToCart(product)
        }
        refreshCartButton()

        (context as? MainActivity)?.refreshCartBadge()

        Toast.makeText(
            context,
            if (added) "Добавили в корзину" else if (model.isInCart(product)) "На складе максимум ${product.stock} шт." else "Убрали из корзины",
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun Fragment.color(id: Int): Int {
    return ContextCompat.getColor(requireContext(), id)
}

private fun Fragment.dp(value: Int): Int {
    return (value * resources.displayMetrics.density).toInt()
}

