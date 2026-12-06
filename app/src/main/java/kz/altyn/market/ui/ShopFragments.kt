package kz.altyn.market.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.card.MaterialCardView
import androidx.core.content.ContextCompat
import androidx.core.view.setPadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopData
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.viewmodel.ShopViewModel

class HomeFragment : Fragment(R.layout.fragment_home) {
    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = activity as? MainActivity ?: return
        view.findViewById<MaterialButton>(R.id.profile_button).setOnClickListener { host.openAuth() }
        view.findViewById<View>(R.id.shortcut_profile).setOnClickListener { host.openAuth() }
        view.findViewById<View>(R.id.shortcut_gifts).setOnClickListener { host.openSearch("Подарки") }
        view.findViewById<View>(R.id.shortcut_following).setOnClickListener { host.navigateToTab(R.id.nav_explore) }
        view.findViewById<View>(R.id.shortcut_saved).setOnClickListener {
            host.openFavorites()
        }
        view.findViewById<View>(R.id.shortcut_notifications).setOnClickListener {
            Toast.makeText(requireContext(), "Уведомления появятся здесь", Toast.LENGTH_SHORT).show()
        }
        view.findViewById<View>(R.id.open_home_search).setOnClickListener { host.openSearch() }
        view.findViewById<View>(R.id.open_all_categories).setOnClickListener { host.navigateToTab(R.id.nav_explore) }
        CatalogImageLoader.into(view.findViewById(R.id.home_campaign_photo), R.drawable.altyn_editorial_banner)
        populateHomeCategories(view, host)
        populateStoreCollections(view, model)
        populateSection(view, R.id.section_popular, "Популярное", model.products.take(4))
        populateSection(view, R.id.section_recommended, "Для вас", model.products.drop(2).take(4))
        populateSection(view, R.id.section_new, "Новинки", model.products.reversed().take(4))
    }

    private fun populateHomeCategories(root: View, host: MainActivity) {
        val row = root.findViewById<LinearLayout>(R.id.home_categories)
        ShopData.categories.take(6).forEach { (name, emoji, color) ->
            val item = layoutInflater.inflate(R.layout.item_category, row, false)
            item.findViewById<TextView>(R.id.category_emoji).apply {
                text = emoji
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(22).toFloat()
                    setColor(Color.parseColor(color))
                }
            }
            item.findViewById<TextView>(R.id.category_name).text = name
            item.setOnClickListener { host.openSearch(name) }
            row.addView(item)
        }
    }

    private fun populateSection(root: View, id: Int, title: String, products: List<ShopProduct>) {
        val section = root.findViewById<LinearLayout>(id)
        val header = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        header.addView(TextView(requireContext()).apply {
            text = title
            textSize = 20f
            setTextColor(color(R.color.altyn_graphite))
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(TextView(requireContext()).apply {
            text = "Все  →"
            textSize = 13f
            setTextColor(color(R.color.altyn_forest_green))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setOnClickListener { (activity as? MainActivity)?.navigateToTab(R.id.nav_explore) }
        })
        section.addView(header)
        val scroller = HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(22), dp(12), dp(22), dp(3))
        }
        val cards = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
        products.forEach { cards.addView(productCard(it)) }
        scroller.addView(cards)
        section.addView(scroller)
    }

    private fun populateStoreCollections(root: View, model: ShopViewModel) {
        val holder = root.findViewById<LinearLayout>(R.id.store_collections)
        val collections = listOf(
            Triple("SÄULE BEAUTY", "4.8 ★  ·  Алматы", model.products.filter { it.category == "Красота" }) to Color.rgb(211, 183, 174),
            Triple("ARU HOME", "4.9 ★  ·  Астана", model.products.filter { it.category == "Дом" }) to Color.rgb(255, 255, 255),
            Triple("TAMYR STUDIO", "4.7 ★  ·  Алматы", model.products.filter { it.category == "Подарки" || it.category == "Украшения" }) to Color.rgb(241, 230, 194)
        )
        collections.forEach { (details, backgroundColor) ->
            val (brand, rating, products) = details
            val store = MaterialCardView(requireContext()).apply {
                radius = dp(28).toFloat()
                cardElevation = dp(7).toFloat()
                strokeWidth = dp(1)
                strokeColor = color(R.color.altyn_card_border)
                setCardBackgroundColor(backgroundColor)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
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
            top.addView(TextView(requireContext()).apply {
                text = brand.take(1)
                textSize = 23f
                gravity = android.view.Gravity.CENTER
                setTextColor(color(R.color.altyn_forest_green))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(32, 31, 77, 58))
                }
                layoutParams = LinearLayout.LayoutParams(dp(50), dp(50)).apply { marginEnd = dp(12) }
            })
            val textGroup = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setOnClickListener { (activity as? MainActivity)?.openSearch(brand) }
            }
            textGroup.addView(TextView(requireContext()).apply {
                text = brand
                textSize = 17f
                setTextColor(color(R.color.altyn_graphite))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            textGroup.addView(TextView(requireContext()).apply {
                text = rating
                textSize = 13f
                setTextColor(color(R.color.altyn_field_hint))
                setPadding(0, dp(3), 0, 0)
            })
            top.addView(textGroup, LinearLayout.LayoutParams(0, -2, 1f))
            top.addView(TextView(requireContext()).apply {
                text = "•••"
                textSize = 18f
                setTextColor(color(R.color.altyn_graphite))
                setPadding(dp(8), dp(8), dp(2), dp(8))
            })
            content.addView(top)

            val strip = HorizontalScrollView(requireContext()).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(0, dp(15), 0, dp(6))
            }
            val tiles = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
            products.take(3).forEach { product -> tiles.addView(collectionProduct(product)) }
            strip.addView(tiles)
            content.addView(strip)

            val footer = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(1))
                setOnClickListener { (activity as? MainActivity)?.openSearch(brand) }
            }
            footer.addView(TextView(requireContext()).apply {
                text = "Смотреть магазин"
                textSize = 21f
                setTextColor(color(R.color.altyn_graphite))
                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            footer.addView(TextView(requireContext()).apply {
                text = "→"
                textSize = 23f
                gravity = android.view.Gravity.CENTER
                setTextColor(color(R.color.altyn_graphite))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(38, 31, 46, 39))
                }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            })
            content.addView(footer)
            store.addView(content)
            holder.addView(store)
        }
    }

    private fun collectionProduct(product: ShopProduct): View {
        val context = requireContext()
        val frame = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(23).toFloat()
            }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(144), dp(144)).apply { marginEnd = dp(11) }
            isClickable = true
            isFocusable = true
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }
        val photo = android.widget.ImageView(context).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            contentDescription = product.name
        }
        CatalogImageLoader.into(photo, productImage(product.category))
        frame.addView(photo, FrameLayout.LayoutParams(-1, -1))
        frame.addView(TextView(context).apply {
            text = product.price
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = ContextCompat.getDrawable(context, R.drawable.bg_pill_dark)
            setPadding(dp(9), dp(5), dp(9), dp(5))
            layoutParams = FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.START).apply {
                setMargins(dp(9), dp(9), 0, 0)
            }
        })
        val favorite = TextView(context).apply {
            text = if (product.id in (activity as? MainActivity)?.shopViewModel?.favorites.orEmpty()) "♥" else "♡"
            textSize = 21f
            gravity = android.view.Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(155, 55, 55, 55))
            }
            layoutParams = FrameLayout.LayoutParams(dp(42), dp(42), android.view.Gravity.BOTTOM or android.view.Gravity.END).apply {
                setMargins(0, 0, dp(9), dp(9))
            }
            setOnClickListener {
                val host = activity as? MainActivity ?: return@setOnClickListener
                text = if (host.shopViewModel.toggleFavorite(product)) "♥" else "♡"
            }
        }
        frame.addView(favorite)
        return frame
    }

    private fun productCard(product: ShopProduct): View {
        val card = layoutInflater.inflate(R.layout.item_product, null, false)
        bindProduct(card, product, model)
        return card
    }
}

class ExploreFragment : Fragment(R.layout.fragment_explore) {
    private val model: ShopViewModel by activityViewModels()
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = activity as? MainActivity ?: return
        CatalogImageLoader.into(view.findViewById(R.id.explore_campaign_photo), R.drawable.altyn_editorial_banner)
        val grid = view.findViewById<GridLayout>(R.id.explore_categories)
        val backgrounds = listOf(R.drawable.bg_category_beauty, R.drawable.bg_category_home, R.drawable.bg_category_style, R.drawable.bg_category_gifts)
        val categories = listOf(
            Triple("Подарки", "Подарки", R.drawable.category_gifts),
            Triple("Красота", "Красота", R.drawable.category_beauty),
            Triple("Для неё", "Стиль", R.drawable.category_style),
            Triple("Для него", "Стиль", R.drawable.category_style),
            Triple("Дом", "Дом", R.drawable.category_home),
            Triple("Спорт и здоровье", "Спорт", R.drawable.category_style)
        )
        categories.forEachIndexed { index, (name, query, photoResource) ->
            val tile = layoutInflater.inflate(R.layout.item_explore_category, grid, false)
            tile.background = ContextCompat.getDrawable(requireContext(), backgrounds[index % backgrounds.size])
            tile.findViewById<TextView>(R.id.explore_category_name).text = name
            CatalogImageLoader.into(tile.findViewById(R.id.explore_category_photo), photoResource)
            tile.setOnClickListener { host.openSearch(query) }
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
        populateRail(view, R.id.explore_popular, "Популярное", model.products.take(6))
        populateRail(view, R.id.explore_new, "Новинки", model.products.filter { it.isNew })
    }

    private fun populateRail(root: View, id: Int, title: String, products: List<ShopProduct>) {
        val section = root.findViewById<LinearLayout>(id)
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
            setOnClickListener { (activity as? MainActivity)?.openSearch(title) }
        })
        section.addView(heading)
        val strip = HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(18), dp(11), dp(18), dp(4))
        }
        val cards = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
        products.forEach { product ->
            val card = layoutInflater.inflate(R.layout.item_product, cards, false)
            bindProduct(card, product, model)
            card.setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
            cards.addView(card)
        }
        strip.addView(cards)
        section.addView(strip)
    }
}

class SearchFragment : Fragment(R.layout.fragment_search) {
    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val edit = view.findViewById<android.widget.EditText>(R.id.search_input)
        val suggestions = view.findViewById<LinearLayout>(R.id.search_suggestions)
        val results = view.findViewById<LinearLayout>(R.id.search_results)
        val caption = view.findViewById<TextView>(R.id.search_caption)
        val controls = view.findViewById<LinearLayout>(R.id.search_controls)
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
                background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_search_suggestion)
                setPadding(dp(15), dp(7), dp(15), dp(7))
                layoutParams = LinearLayout.LayoutParams(-1, dp(54)).apply { bottomMargin = dp(8) }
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
            suggestion.setOnClickListener { edit.setText(query); edit.setSelection(query.length) }
            suggestions.addView(suggestion)
        }
        fun render(query: String) {
            val cleaned = query.trim()
            results.removeAllViews()
            suggestions.visibility = if (cleaned.isEmpty()) View.VISIBLE else View.GONE
            controls.visibility = if (cleaned.isEmpty()) View.GONE else View.VISIBLE
            if (cleaned.isEmpty()) {
                caption.text = "Популярные запросы"
                return
            }
            val matches = model.products.filter {
                it.name.contains(cleaned, true) || it.brand.contains(cleaned, true) || it.category.contains(cleaned, true)
            }.filter { product ->
                val numericPrice = product.price.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0
                numericPrice in minPrice..maxPrice && product.rating >= minRating
            }.let { list -> when (sortMode) {
                1 -> list.sortedBy { it.price.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0 }
                2 -> list.sortedByDescending { it.price.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0 }
                3 -> list.sortedByDescending { it.rating }
                4 -> list.sortedByDescending { it.isNew }
                else -> list
            } }
            caption.text = if (matches.isEmpty()) "Пока ничего не найдено" else "Нашли для вас · ${matches.size}"
            matches.chunked(2).forEach { pair ->
                val row = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(5), 0, dp(5))
                }
                pair.forEach { product ->
                    val card = layoutInflater.inflate(R.layout.item_product, row, false)
                    bindProduct(card, product, model)
                    row.addView(card)
                }
                results.addView(row)
            }
        }
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render(s?.toString().orEmpty())
            override fun afterTextChanged(s: Editable?) = Unit
        })
        view.findViewById<View>(R.id.search_filter_button).setOnClickListener {
            val fields = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
            fun field(hint: String, value: String): android.widget.EditText = android.widget.EditText(requireContext()).apply {
                this.hint = hint; setText(value); inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                fields.addView(this)
            }
            val minField = field("Цена от, ₸", if (minPrice == 0) "" else minPrice.toString())
            val maxField = field("Цена до, ₸", if (maxPrice == Int.MAX_VALUE) "" else maxPrice.toString())
            val ratingField = field("Рейтинг от (0–5)", if (minRating == 0.0) "" else minRating.toString())
            androidx.appcompat.app.AlertDialog.Builder(requireContext()).setTitle("Фильтры")
                .setView(fields).setNegativeButton("Отмена", null).setPositiveButton("Применить") { _, _ ->
                    minPrice = minField.text.toString().toIntOrNull() ?: 0
                    maxPrice = maxField.text.toString().toIntOrNull() ?: Int.MAX_VALUE
                    minRating = ratingField.text.toString().toDoubleOrNull()?.coerceIn(0.0, 5.0) ?: 0.0
                    render(edit.text?.toString().orEmpty())
                }.show()
        }
        view.findViewById<View>(R.id.search_sort_button).setOnClickListener {
            val options = arrayOf("По релевантности", "Сначала дешевле", "Сначала дороже", "По рейтингу", "Сначала новинки")
            androidx.appcompat.app.AlertDialog.Builder(requireContext()).setTitle("Сортировка")
                .setSingleChoiceItems(options, sortMode) { dialog, which -> sortMode = which; dialog.dismiss(); render(edit.text?.toString().orEmpty()) }.show()
        }
        view.findViewById<View>(R.id.search_reset_button).setOnClickListener {
            minPrice = 0; maxPrice = Int.MAX_VALUE; minRating = 0.0; sortMode = 0
            render(edit.text?.toString().orEmpty())
        }
        view.findViewById<View>(R.id.search_camera).setOnClickListener {
            Toast.makeText(requireContext(), "Поиск по фото скоро появится", Toast.LENGTH_SHORT).show()
        }
        view.findViewById<View>(R.id.search_history).setOnClickListener {
            Toast.makeText(requireContext(), "История поиска пока пуста", Toast.LENGTH_SHORT).show()
        }
        view.findViewById<View>(R.id.search_submit).setOnClickListener {
            edit.clearFocus()
            val keyboard = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            keyboard.hideSoftInputFromWindow(edit.windowToken, 0)
        }
        val initialQuery = arguments?.getString(ARG_QUERY).orEmpty()
        if (initialQuery.isNotBlank()) {
            edit.setText(initialQuery)
            edit.setSelection(initialQuery.length)
        }
    }

    companion object {
        private const val ARG_QUERY = "query"
        fun newInstance(query: String) = SearchFragment().apply {
            arguments = Bundle().apply { putString(ARG_QUERY, query) }
        }
    }
}

class BagFragment : Fragment(R.layout.fragment_bag) {
    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = activity as? MainActivity ?: return
        val empty = view.findViewById<View>(R.id.bag_empty_state)
        val content = view.findViewById<View>(R.id.bag_content)
        val continueButton = view.findViewById<MaterialButton>(R.id.continue_shopping)
        val items = view.findViewById<GridLayout>(R.id.bag_cart_items)
        empty.visibility = if (model.cart.isEmpty()) View.VISIBLE else View.GONE
        content.visibility = if (model.cart.isEmpty()) View.GONE else View.VISIBLE
        continueButton.visibility = if (model.cart.isEmpty()) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.bag_count).text = "В корзине ${model.cart.size} товара"
        model.cart.forEach { product ->
            val card = layoutInflater.inflate(R.layout.item_product, items, false)
            bindProduct(card, product, model)
            card.findViewById<MaterialButton>(R.id.product_add).apply {
                visibility = View.VISIBLE
                text = "Убрать"
                setOnClickListener {
                    model.cart.removeAll { it.id == product.id }
                    (activity as? MainActivity)?.refreshCartBadge()
                    parentFragmentManager.commit { replace(R.id.fragment_container, BagFragment()) }
                }
            }
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED)
            ).apply { width = 0; setMargins(dp(2), dp(3), dp(2), dp(3)) }
            card.layoutParams = params
            items.addView(card)
        }
        continueButton.setOnClickListener { host.navigateToTab(R.id.nav_explore) }
        view.findViewById<MaterialButton>(R.id.bag_checkout).setOnClickListener {
            Toast.makeText(requireContext(), "Оформление заказа скоро появится", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun bindProduct(view: View, product: ShopProduct, model: ShopViewModel) {
    val context = view.context
    val backgrounds = listOf(
        intArrayOf(Color.rgb(228, 236, 223), Color.rgb(247, 232, 211)),
        intArrayOf(Color.rgb(239, 207, 198), Color.rgb(248, 230, 219)),
        intArrayOf(Color.rgb(233, 222, 187), Color.rgb(248, 240, 215)),
        intArrayOf(Color.rgb(213, 222, 205), Color.rgb(236, 235, 219)),
        intArrayOf(Color.rgb(223, 210, 191), Color.rgb(243, 232, 215)),
        intArrayOf(Color.rgb(218, 206, 220), Color.rgb(241, 228, 236))
    )
    view.findViewById<FrameLayout>(R.id.product_art).background = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, backgrounds[product.palette % backgrounds.size]
    ).apply { cornerRadius = context.resources.displayMetrics.density * 16 }
    view.findViewById<TextView>(R.id.product_emoji).text = product.emoji
    val productIcon = view.findViewById<TextView>(R.id.product_emoji).apply { visibility = View.VISIBLE }
    CatalogImageLoader.into(view.findViewById(R.id.product_photo), productImage(product.category)) {
        productIcon.visibility = View.GONE
    }
    view.findViewById<TextView>(R.id.product_brand).text = product.brand
    view.findViewById<TextView>(R.id.product_name).text = product.name
    view.findViewById<TextView>(R.id.product_rating).text = "★★★★★  ${product.rating}"
    view.findViewById<TextView>(R.id.product_price).text = product.price
    view.findViewById<TextView>(R.id.product_old_price).apply {
        text = product.oldPrice.orEmpty()
        visibility = if (product.oldPrice == null) View.GONE else View.VISIBLE
        if (product.oldPrice != null) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
    }
    view.setOnClickListener { (context as? MainActivity)?.openProduct(product.id) }
    view.findViewById<TextView>(R.id.product_badge).text = product.badge
    val favorite = view.findViewById<TextView>(R.id.product_favorite)
    fun updateFavorite() {
        val selected = product.id in model.favorites
        favorite.text = if (selected) "♥" else "♡"
        favorite.setTextColor(ContextCompat.getColor(context, if (selected) R.color.altyn_forest_green else R.color.altyn_graphite))
    }
    updateFavorite()
    favorite.setOnClickListener { model.toggleFavorite(product); updateFavorite() }
    view.findViewById<MaterialButton>(R.id.product_add).setOnClickListener {
        model.addToCart(product)
        (context as? MainActivity)?.refreshCartBadge()
        Toast.makeText(context, "Добавили в корзину", Toast.LENGTH_SHORT).show()
    }
}

private fun Fragment.color(id: Int): Int = ContextCompat.getColor(requireContext(), id)
internal fun Fragment.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

private fun productImage(category: String): Int = when (category) {
    "Красота" -> R.drawable.category_beauty
    "Дом", "Еда", "Для детей" -> R.drawable.category_home
    "Стиль", "Украшения", "Спорт" -> R.drawable.category_style
    else -> R.drawable.category_gifts
}
