package kz.altyn.market.ui

import android.animation.Animator
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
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
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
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
import kotlin.math.roundToInt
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
/**
 * Главная в стиле Shop + Pinterest.
 * Лента «Для вас» собирается из магазинов-брендов и их товаров:
 * недавно смотрели → бренд с обложкой → блок подарков (анимация) → бренды сеткой / цветной картой / лентой
 * → «Идеи для вас» (две колонки разной высоты).
 */
class HomeFragment : Fragment(R.layout.fragment_home) {

    private val model: ShopViewModel by activityViewModels()
    private val animators = mutableListOf<Animator>()
    private var selectedTab = TAB_FOR_YOU

    private enum class BrandStyle { COVER, GRID, TINTED, ROW }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val host = activity as? MainActivity ?: return
        selectedTab = pendingTab ?: savedInstanceState?.getInt(KEY_TAB) ?: TAB_FOR_YOU
        pendingTab = null

        renderProfileAvatar(view)
        view.findViewById<View>(R.id.shortcut_profile).setOnClickListener { openProfileOrAuth(host) }
        setupInlineSearch(view)
        // Колокольчик: центр уведомлений + золотой счётчик непрочитанных
        val bell = view.findViewById<FrameLayout>(R.id.home_notifications)
        bell.contentDescription = getString(R.string.notifications_title)
        bell.setOnClickListener {
            parentFragmentManager.commit {
                setReorderingAllowed(true)
                replace(R.id.fragment_container, NotificationsFragment())
                addToBackStack("notifications")
            }
        }
        val badge = TextView(requireContext()).apply {
            gravity = Gravity.CENTER
            inter(10f, 700, R.color.altyn_on_forest)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { cornerRadius = dp(9).toFloat(); setColor(color(R.color.altyn_gold)) }
            setPadding(dp(4), 0, dp(4), 0)
            minWidth = dp(18)
            visibility = View.GONE
        }
        bell.addView(badge, FrameLayout.LayoutParams(-2, dp(18), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(4), dp(2), 0) })
        NotificationHub.refreshUnread(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                NotificationHub.unread.collect { count ->
                    val wasHidden = badge.visibility != View.VISIBLE
                    badge.visibility = if (count > 0) View.VISIBLE else View.GONE
                    badge.text = if (count > 9) "9+" else count.toString()
                    if (count > 0 && wasHidden) badge.pop()
                }
            }
        }

        // Белая «таблетка» плавно переезжает под выбранную вкладку, лента въезжает с нужной стороны.
        tabIndicator = TabIndicator(view.findViewById(R.id.home_tabs), color(R.color.altyn_card_white), dp(19).toFloat())
        listOf(
            R.id.home_tab_for_you to TAB_FOR_YOU,
            R.id.home_tab_following to TAB_FOLLOWING,
            R.id.home_tab_saved to TAB_SAVED
        ).forEach { (id, tab) ->
            view.findViewById<TextView>(id).setOnClickListener { tabView ->
                if (selectedTab == tab) return@setOnClickListener
                val direction = if (tab > selectedTab) 1 else -1
                selectedTab = tab
                styleTabs(view)
                tabIndicator?.select(tabView)
                view.findViewById<ScrollView>(R.id.home_scroll).smoothScrollTo(0, 0)
                view.findViewById<View>(R.id.home_feed).slideSwap(direction) { showFeed(view, model.products) }
            }
        }
        styleTabs(view)
        tabIndicator?.select(view.findViewById(tabId(selectedTab)), animate = false)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.productsFlow.collect { products ->
                    renderFeed(view, products)
                    // Новинки от брендов из подписок → уведомление
                    NotificationHub.checkArrivals(requireContext(), products, model.followedStoreIds.value)
                }
            }
        }
        // Подписки меняются — перерисовываем вкладку «Подписки», если она открыта.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.followedStoreIds.collect {
                    dirtyTabs[TAB_FOLLOWING] = true
                    if (selectedTab == TAB_FOLLOWING && searchQuery.isEmpty()) showFeed(view, model.products)
                }
            }
        }
        // Потянуть ленту вниз — обновить каталог (новые товары продавцов видны без перезапуска).
        attachPullToRefresh(view.findViewById(R.id.home_scroll), model)
        if (FirebaseAuth.getInstance().currentUser != null) {
            val owner = viewLifecycleOwner
            owner.lifecycleScope.launch {
                runCatching { model.loadBuyerOrders() }
                // экран могли закрыть, пока грузились заказы — тогда не рисуем (иначе вылет)
                if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED) && isAdded && getView() != null) {
                    renderFeed(view, model.products)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        view?.let(::renderProfileAvatar)
        refreshCatalog(model)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, selectedTab)
    }

    override fun onDestroyView() {
        stopAnimations()
        tabContainers.fill(null)
        searchContainer = null
        tabIndicator = null
        view?.removeCallbacks(searchRunnable)
        super.onDestroyView()
    }

    // ---------- Поиск на главной ----------

    private var searchQuery = ""
    private val searchRunnable = Runnable { view?.let { showFeed(it, model.products) } }

    /** Поле поиска в шапке: ищем бренды и товары прямо в ленте, без перехода на другой экран. */
    private fun setupInlineSearch(root: View) {
        val input = root.findViewById<EditText>(R.id.home_search_input)
        val clear = root.findViewById<View>(R.id.home_search_clear)
        root.findViewById<View>(R.id.open_home_search).setOnClickListener {
            input.requestFocus()
            val imm = requireContext().getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            imm?.showSoftInput(input, 0)
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim().orEmpty()
                clear.visibility = if (searchQuery.isEmpty()) View.GONE else View.VISIBLE
                root.findViewById<View>(R.id.home_tabs).visibility = if (searchQuery.isEmpty()) View.VISIBLE else View.GONE
                root.removeCallbacks(searchRunnable)
                root.postDelayed(searchRunnable, 250)
            }
        })
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                requireContext().getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    ?.hideSoftInputFromWindow(input.windowToken, 0)
                true
            } else false
        }
        clear.setOnClickListener {
            input.setText("")
            input.clearFocus()
            requireContext().getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(input.windowToken, 0)
        }
    }

    /** Результаты: сначала подходящие бренды, затем товары (название, бренд, категория). */
    private fun renderSearch(feed: LinearLayout, products: List<ShopProduct>, query: String) {
        val normalized = normalizeSearchText(query)
        val brands = products.filter { it.storeId.isNotBlank() }
            .groupBy { it.storeId }
            .values
            .filter { storeItems -> normalizeSearchText(storeItems.first().seller).contains(normalized) }
        val matched = products.filter { productMatchesSearch(it, query) }

        if (brands.isEmpty() && matched.isEmpty()) {
            addCard(feed, emptyState(
                if (model.isLoading.value) getString(R.string.loading_catalog) else getString(R.string.nothing_found),
                getString(R.string.nothing_found_hint)
            ))
            return
        }
        if (brands.isNotEmpty()) {
            addCard(feed, TextView(requireContext()).apply {
                text = getString(R.string.search_brands, brands.size)
                letterSpacing = -0.02f
                inter(19f, 600, R.color.altyn_graphite)
            })
            brands.forEach { storeItems -> addCard(feed, brandResult(storeItems)) }
        }
        if (matched.isNotEmpty()) addCard(feed, masonry(getString(R.string.search_products, matched.size), matched))
    }

    private fun brandResult(storeItems: List<ShopProduct>): View {
        val context = requireContext()
        val first = storeItems.first()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedCard(R.color.altyn_card_white, 22, withBorder = true)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener { (activity as? MainActivity)?.openStore(first.storeId) }
        }
        row.addView(brandLogo(first.seller, first.storeLogoUrl), LinearLayout.LayoutParams(dp(48), dp(48)))
        row.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            addView(TextView(context).apply { text = first.seller; maxLines = 1; inter(16f, 600, R.color.altyn_graphite); setVerifiedBadge(first.storeVerified) })
            addView(TextView(context).apply {
                val n = storeItems.size
                text = "${storeRatingLine(storeItems)} · ${resources.getQuantityString(R.plurals.products, n, n)}"
                maxLines = 1
                inter(13f, 400, R.color.altyn_field_hint)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_line_chevron_right)
            setColorFilter(color(R.color.altyn_field_hint))
        }, LinearLayout.LayoutParams(dp(18), dp(18)))
        return row
    }

    // ---------- Шапка ----------

    private fun renderProfileAvatar(root: View) {
        val circle = root.findViewById<FrameLayout>(R.id.shortcut_profile)
        val guest = root.findViewById<ImageView>(R.id.home_profile_guest)
        val initial = root.findViewById<TextView>(R.id.home_profile_initial)
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            circle.setBackgroundResource(R.drawable.bg_profile_circle)
            guest.visibility = View.VISIBLE
            initial.visibility = View.GONE
            return
        }

        circle.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color(R.color.altyn_forest_green))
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

    private fun openProfileOrAuth(host: MainActivity) {
        if (FirebaseAuth.getInstance().currentUser != null) host.openProfile() else host.openAuth()
    }

    /** Колокольчик ведёт в «Мои заказы»: там покупатель видит смену статусов. */
    private fun openOrders(host: MainActivity) {
        if (FirebaseAuth.getInstance().currentUser == null) {
            host.openAuth()
            return
        }
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, OrdersFragment())
            addToBackStack("orders")
        }
    }

    private var tabIndicator: TabIndicator? = null

    private fun tabId(tab: Int) = when (tab) {
        TAB_FOLLOWING -> R.id.home_tab_following
        TAB_SAVED -> R.id.home_tab_saved
        else -> R.id.home_tab_for_you
    }

    private fun styleTabs(root: View) {
        listOf(
            R.id.home_tab_for_you to TAB_FOR_YOU,
            R.id.home_tab_following to TAB_FOLLOWING,
            R.id.home_tab_saved to TAB_SAVED
        ).forEach { (id, tab) ->
            val selected = tab == selectedTab
            root.findViewById<TextView>(id).apply {
                inter(14f, if (selected) 600 else 500, if (selected) R.color.altyn_forest_green else R.color.altyn_graphite)
                background = null
                elevation = 0f
            }
        }
    }

    // ---------- Лента ----------

    /**
     * У каждой вкладки свой контейнер, собранный один раз: при переключении вкладок лента
     * не пересобирается заново (раньше «Для вас» строилась каждый раз — отсюда рывки анимации).
     * Пересобираем, только когда изменились данные (dirty).
     */
    private val tabContainers = arrayOfNulls<LinearLayout>(3)
    private var searchContainer: LinearLayout? = null
    private val dirtyTabs = BooleanArray(3) { true }

    private fun container(feed: LinearLayout, tab: Int): LinearLayout =
        tabContainers[tab]?.takeIf { it.parent === feed } ?: LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            tabContainers[tab] = this
            dirtyTabs[tab] = true
            feed.addView(this, LinearLayout.LayoutParams(-1, -2))
        }

    /** Данные изменились: все вкладки устарели, текущую пересобираем сразу. */
    private fun renderFeed(root: View, products: List<ShopProduct>) {
        dirtyTabs.fill(true)
        showFeed(root, products)
    }

    /** Показать текущую вкладку (или поиск); пересобрать, только если она устарела. */
    private fun showFeed(root: View, products: List<ShopProduct>) {
        val feed = root.findViewById<LinearLayout>(R.id.home_feed)
        if (searchQuery.isNotEmpty()) {
            tabContainers.forEach { it?.visibility = View.GONE }
            val box = searchContainer?.takeIf { it.parent === feed } ?: LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                searchContainer = this
                feed.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
            box.visibility = View.VISIBLE
            box.removeAllViews()
            renderSearch(box, products, searchQuery)
            return
        }
        searchContainer?.visibility = View.GONE
        val box = container(feed, selectedTab)
        tabContainers.forEachIndexed { i, c -> c?.visibility = if (i == selectedTab) View.VISIBLE else View.GONE }
        if (!dirtyTabs[selectedTab]) return
        dirtyTabs[selectedTab] = false
        box.removeAllViews()
        if (selectedTab == TAB_FOR_YOU) stopAnimations()
        renderTab(box, products)
    }

    private fun renderTab(feed: LinearLayout, products: List<ShopProduct>) {
        when (selectedTab) {
            TAB_FOLLOWING -> renderFollowing(feed, products)
            TAB_SAVED -> {
                val saved = products.filter { it.id in model.favorites }
                if (saved.isEmpty()) {
                    addCard(feed, emptyState(
                        getString(R.string.saved_empty_title),
                        getString(R.string.saved_empty_text)
                    ))
                } else {
                    addCard(feed, masonry(null, saved))
                }
            }
            else -> renderForYou(feed, products)
        }
    }

    private fun renderForYou(feed: LinearLayout, products: List<ShopProduct>) {
        if (products.isEmpty() && model.isLoading.value) {
            // Каталог грузится — мерцающие заглушки карточек вместо текста
            addCard(feed, skeletonFeed(requireContext()))
            return
        }
        if (products.isEmpty()) {
            addCard(feed, emptyState(
                when {
                    model.isLoading.value -> getString(R.string.loading_catalog)
                    model.error.value != null -> getString(R.string.catalog_error)
                    else -> getString(R.string.catalog_empty)
                },
                if (model.error.value != null) getString(R.string.check_connection)
                else getString(R.string.brands_soon)
            ))
            addCard(feed, giftBlock(products))
            return
        }

        val host = activity as? MainActivity
        // Истории брендов — самым первым блоком (кольцо золотое, пока есть непросмотренные)
        val storyBrands = storyBrands(products)
        if (host != null && storyBrands.isNotEmpty()) {
            addCard(feed, storiesRow(host, storyBrands) {
                // После просмотра перерисуем кольца
                dirtyTabs[TAB_FOR_YOU] = true
                view?.let { showFeed(it, model.products) }
            })
        }
        val byId = products.associateBy { it.id }
        val recent = host?.recentlyViewedIds().orEmpty().mapNotNull { byId[it] }
        if (recent.isNotEmpty()) addCard(feed, recentCard(recent))

        val stores = products
            .filter { it.storeId.isNotBlank() }
            .groupBy { it.storeId }
            .values
            .sortedByDescending { storeProducts -> storeProducts.sumOf { it.orderCount } }

        stores.firstOrNull()?.let { addCard(feed, brandCard(it, BrandStyle.COVER, 0)) }
        addCard(feed, giftBlock(products))

        stores.drop(1).forEachIndexed { index, storeProducts ->
            val style = when (index % 3) {
                0 -> if (storeProducts.size >= 4) BrandStyle.GRID else BrandStyle.ROW
                1 -> BrandStyle.TINTED
                else -> BrandStyle.ROW
            }
            addCard(feed, brandCard(storeProducts, style, index + 1))
        }

        val ideas = model.recommendedProducts(products).take(MAX_IDEAS)
        if (ideas.isNotEmpty()) addCard(feed, masonry(getString(R.string.ideas_for_you), ideas))
    }

    private fun addCard(feed: LinearLayout, card: View) {
        feed.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(16), dp(if (feed.childCount == 0) 6 else 16), dp(16), 0)
        })
    }

    private fun emptyState(title: String, text: String): View =
        LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(36), dp(24), dp(36))
            background = roundedCard(R.color.altyn_card_white, 24, withBorder = true)
            addView(TextView(context).apply {
                this.text = title
                gravity = Gravity.CENTER
                inter(19f, 600, R.color.altyn_graphite)
            })
            addView(TextView(context).apply {
                this.text = text
                gravity = Gravity.CENTER
                inter(14f, 400, R.color.altyn_field_hint)
                setPadding(0, dp(8), 0, 0)
            })
        }

    // ---------- Подписки ----------

    /** Вкладка «Подписки»: новинки и карточки брендов, на которые подписан покупатель, ниже — что ещё открыть. */
    private fun renderFollowing(feed: LinearLayout, products: List<ShopProduct>) {
        val stores = products.filter { it.storeId.isNotBlank() }.groupBy { it.storeId }
        if (FirebaseAuth.getInstance().currentUser == null) {
            val guest = emptyState(getString(R.string.following_title), getString(R.string.following_guest_text)) as LinearLayout
            guest.addView(TextView(requireContext()).apply {
                text = getString(R.string.auth_sign_in)
                gravity = Gravity.CENTER
                setPadding(dp(28), 0, dp(28), 0)
                background = roundedCard(R.color.altyn_forest_green, 23)
                inter(15f, 600, R.color.altyn_on_forest)
                setOnClickListener { (activity as? MainActivity)?.openAuth() }
            }, LinearLayout.LayoutParams(-2, dp(46)).apply { topMargin = dp(18) })
            addCard(feed, guest)
            addFollowSuggestions(feed, stores.values.toList())
            return
        }

        val followed = model.followedStoreIds.value
        val mine = stores.filterKeys { it in followed }.values
            .sortedByDescending { items -> items.maxOf { it.createdAt } }
        if (mine.isEmpty()) {
            addCard(feed, emptyState(getString(R.string.following_empty_title), getString(R.string.following_empty_text)))
        } else {
            val fresh = mine.flatten().sortedByDescending { it.createdAt }.take(MAX_IDEAS)
            addCard(feed, masonry(getString(R.string.following_new), fresh))
            mine.forEach { storeItems -> addCard(feed, brandCard(storeItems, BrandStyle.ROW, 0)) }
        }
        addFollowSuggestions(feed, stores.filterKeys { it !in followed }.values.toList())
    }

    private fun addFollowSuggestions(feed: LinearLayout, candidates: List<List<ShopProduct>>) {
        val top = candidates.sortedByDescending { items -> items.sumOf { it.orderCount } }.take(4)
        if (top.isEmpty()) return
        addCard(feed, TextView(requireContext()).apply {
            text = getString(R.string.brands_to_follow)
            letterSpacing = -0.02f
            inter(19f, 600, R.color.altyn_graphite)
        })
        top.forEach { storeItems -> addCard(feed, followRow(storeItems)) }
    }

    /** Строка бренда с кнопкой «Подписаться»; нажатие на строку открывает витрину. */
    private fun followRow(storeItems: List<ShopProduct>): View {
        val context = requireContext()
        val first = storeItems.first()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedCard(R.color.altyn_card_white, 22, withBorder = true)
            setPadding(dp(14), dp(12), dp(12), dp(12))
            setOnClickListener { (activity as? MainActivity)?.openStore(first.storeId) }
        }
        row.addView(brandLogo(first.seller, first.storeLogoUrl), LinearLayout.LayoutParams(dp(48), dp(48)))
        row.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            addView(TextView(context).apply {
                text = first.seller
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                inter(16f, 600, R.color.altyn_graphite)
                setVerifiedBadge(first.storeVerified)
            })
            addView(TextView(context).apply {
                text = storeRatingLine(storeItems)
                maxLines = 1
                inter(13f, 400, R.color.altyn_field_hint)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(followPill(model, first.storeId, first.seller), LinearLayout.LayoutParams(-2, dp(40)))
        return row
    }

    // ---------- Недавно смотрели ----------

    private fun recentCard(recent: List<ShopProduct>): View {
        val card = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), 0, dp(16))
            background = roundedCard(R.color.altyn_card_white, 24, withBorder = true)
        }
        card.addView(TextView(requireContext()).apply {
            text = getString(R.string.recently_viewed)
            inter(19f, 600, R.color.altyn_graphite)
        })
        val row = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
        recent.take(10).forEach { product ->
            row.addView(photoFrame(product, 18).apply {
                setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
            }, LinearLayout.LayoutParams(dp(100), dp(100)).apply { marginEnd = dp(10) })
        }
        card.addView(HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(12), dp(6), 0)
            addView(row)
        })
        return card
    }

    // ---------- Карточка бренда ----------

    private fun brandCard(storeProducts: List<ShopProduct>, style: BrandStyle, index: Int): View {
        val context = requireContext()
        val first = storeProducts.first()
        val brand = first.seller
        val onDark = style == BrandStyle.COVER
        val openStore = View.OnClickListener { (activity as? MainActivity)?.openStore(first.storeId) }
        val accent = accentColorOrNull(first.storeAccentColor)

        val card = FrameLayout(context).apply {
            clipToOutline = true
            background = when (style) {
                // Фирменный цвет магазина, если продавец его задал.
                BrandStyle.COVER -> accent?.let { tintedCard(it, 1f) } ?: roundedCard(R.color.altyn_brand_cover, 28)
                BrandStyle.TINTED -> accent?.let { tintedCard(it, 0.22f) } ?: roundedCard(TINTS[index % TINTS.size], 28)
                // Белые карточки получают лёгкий оттенок фирменного цвета и рамку в его тоне.
                else -> accent?.let {
                    tintedCard(it, 0.12f).apply { setStroke(dp(1), ColorUtils.blendARGB(color(R.color.altyn_card_white), it, 0.35f)) }
                } ?: roundedCard(R.color.altyn_card_white, 28, withBorder = true)
            }
        }

        if (style == BrandStyle.COVER) {
            // Обложка магазина; если продавец её не загрузил — фото самого популярного товара.
            val hasCover = first.storeCoverUrl.isNotBlank()
            val coverUrl = first.storeCoverUrl.takeIf { hasCover }
                ?: storeProducts.firstNotNullOfOrNull { it.imageUrl?.takeIf(String::isNotBlank) }
            if (coverUrl != null) {
                val cover = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    alpha = if (hasCover) 0.62f else 0.5f
                }
                card.addView(cover, FrameLayout.LayoutParams(-1, -1))
                ProductImageLoader.load(cover, coverUrl)
            }
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val endPadding = if (style == BrandStyle.GRID) 18 else 0
            setPadding(dp(18), dp(18), dp(endPadding), dp(18))
        }

        // Шапка: логотип, название, рейтинг, «ещё»
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(if (style == BrandStyle.GRID) 0 else 14), 0)
            setOnClickListener(openStore)
        }
        header.addView(brandLogo(brand, first.storeLogoUrl), LinearLayout.LayoutParams(dp(48), dp(48)))
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        titles.addView(TextView(context).apply {
            text = brand
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(17f, 600, R.color.altyn_graphite)
            if (onDark) setTextColor(Color.WHITE)
            setVerifiedBadge(first.storeVerified)
        })
        titles.addView(TextView(context).apply {
            text = storeRatingLine(storeProducts)
            inter(13f, 400, R.color.altyn_field_hint)
            if (onDark) setTextColor(0xFFF4EDE6.toInt())
            setPadding(0, dp(2), 0, 0)
        })
        header.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_line_more)
            setColorFilter(if (onDark) Color.WHITE else color(R.color.altyn_graphite))
            contentDescription = getString(R.string.brand_all_products, brand)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener(openStore)
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        content.addView(header)

        // Товары
        val items = storeProducts.sortedByDescending { it.orderCount }
        if (style == BrandStyle.GRID) {
            val grid = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(14), 0, 0)
            }
            items.take(6).chunked(2).forEachIndexed { rowIndex, pair ->
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEachIndexed { i, product ->
                    row.addView(productTile(product), LinearLayout.LayoutParams(0, dp(150), 1f).apply {
                        if (i == 0) marginEnd = dp(5) else marginStart = dp(5)
                    })
                }
                if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, dp(150), 1f).apply { marginStart = dp(5) })
                grid.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (rowIndex > 0) topMargin = dp(10) })
            }
            content.addView(grid)
        } else {
            val (w, h) = if (style == BrandStyle.TINTED) 160 to 210 else 150 to 170
            val strip = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            items.take(8).forEach { product ->
                strip.addView(productTile(product), LinearLayout.LayoutParams(dp(w), dp(h)).apply { marginEnd = dp(10) })
            }
            content.addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(0, dp(14), dp(8), 0)
                addView(strip)
            })
        }

        // Футер «Смотреть все →»
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), dp(if (style == BrandStyle.GRID) 0 else 18), 0)
            setOnClickListener(openStore)
        }
        footer.addView(TextView(context).apply {
            text = getString(R.string.see_all)
            letterSpacing = -0.02f
            inter(22f, 600, R.color.altyn_graphite)
            if (onDark) setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        footer.addView(FrameLayout(context).apply {
            contentDescription = getString(R.string.open_brand, brand)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    when (style) {
                        BrandStyle.COVER -> 0x38FFFFFF
                        BrandStyle.TINTED -> color(R.color.altyn_card_white)
                        else -> color(R.color.altyn_forest_green)
                    }
                )
            }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_line_arrow_right)
                setColorFilter(
                    when (style) {
                        BrandStyle.TINTED -> color(R.color.altyn_forest_green)
                        BrandStyle.COVER -> Color.WHITE
                        else -> color(R.color.altyn_on_forest)
                    }
                )
            }, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            setOnClickListener(openStore)
        }, LinearLayout.LayoutParams(dp(46), dp(46)))
        content.addView(footer)

        card.addView(content, FrameLayout.LayoutParams(-1, -2))
        return card
    }

    // ---------- Подарки ----------

    private fun giftBlock(products: List<ShopProduct>): View {
        val block = layoutInflater.inflate(R.layout.item_home_gifts, null, false)
        block.clipToOutline = true

        val bubbleIds = listOf(R.id.gift_bubble_1, R.id.gift_bubble_2, R.id.gift_bubble_3, R.id.gift_bubble_4, R.id.gift_bubble_5)
        val fallbacks = listOf(R.drawable.category_beauty, R.drawable.category_home, R.drawable.category_for_her, R.drawable.category_sport, R.drawable.category_gifts)
        val photos = products.mapNotNull { it.imageUrl?.takeIf(String::isNotBlank) }.distinct().shuffled()
        bubbleIds.forEachIndexed { i, id ->
            val bubble = block.findViewById<ImageView>(id)
            bubble.clipToOutline = true
            val url = photos.getOrNull(i)
            if (url != null) {
                ProductImageLoader.load(bubble, url) { loaded -> if (!loaded) bubble.setImageResource(fallbacks[i]) }
            } else {
                bubble.setImageResource(fallbacks[i])
            }
        }

        // ИИ-помощник по подаркам (OpenAI): подбор из каталога, упаковка, текст открытки.
        block.findViewById<View>(R.id.gift_pick).setOnClickListener {
            (activity as? MainActivity)?.navigateToTab(R.id.nav_search)
        }

        startGiftAnimations(block, bubbleIds)
        return block
    }

    private fun startGiftAnimations(block: View, bubbleIds: List<Int>) {
        // Переливающийся фон
        val from = intArrayOf(0xFFF3E6C9.toInt(), 0xFFE7EEE3.toInt(), 0xFFEFD9CF.toInt())
        val to = intArrayOf(0xFFEFD9CF.toInt(), 0xFFF6EEDC.toInt(), 0xFFDDE6D8.toInt())
        val background = GradientDrawable(GradientDrawable.Orientation.TL_BR, from.copyOf()).apply {
            cornerRadius = dp(28).toFloat()
        }
        block.background = background
        val evaluator = ArgbEvaluator()
        track(ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 5000
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { animation ->
                val f = animation.animatedValue as Float
                background.colors = IntArray(3) { evaluator.evaluate(f, from[it], to[it]) as Int }
            }
        })

        // Медленно вращается пунктирная орбита
        track(ObjectAnimator.ofFloat(block.findViewById<View>(R.id.gift_ring), View.ROTATION, 0f, 360f).apply {
            duration = 40000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        })

        // Пульсирует золотой шар, от него расходится свечение
        track(ObjectAnimator.ofPropertyValuesHolder(
            block.findViewById<View>(R.id.gift_orb),
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.06f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.06f)
        ).apply {
            duration = 1600
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        })
        track(ObjectAnimator.ofPropertyValuesHolder(
            block.findViewById<View>(R.id.gift_halo),
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.55f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.55f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.6f, 0f)
        ).apply {
            duration = 3200
            repeatCount = ValueAnimator.INFINITE
            interpolator = DecelerateInterpolator()
        })

        // Фото товаров покачиваются
        bubbleIds.forEachIndexed { i, id ->
            track(ObjectAnimator.ofFloat(block.findViewById<View>(id), View.TRANSLATION_Y, 0f, -dp(12).toFloat()).apply {
                duration = 3000
                startDelay = i * 450L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
            })
        }

        // Мерцают звёздочки
        listOf(R.id.gift_sparkle_1, R.id.gift_sparkle_2, R.id.gift_sparkle_3, R.id.gift_sparkle_4)
            .forEachIndexed { i, id ->
                track(ObjectAnimator.ofPropertyValuesHolder(
                    block.findViewById<View>(id),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.2f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.6f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.6f, 1f)
                ).apply {
                    duration = 1300
                    startDelay = i * 350L
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                })
            }
    }

    private fun track(animator: Animator) {
        animators += animator
        animator.start()
    }

    private fun stopAnimations() {
        animators.forEach { it.cancel() }
        animators.clear()
    }

    // ---------- «Идеи для вас»: две колонки разной высоты ----------

    private fun masonry(title: String?, products: List<ShopProduct>): View {
        val context = requireContext()
        val wrapper = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (title != null) {
            wrapper.addView(TextView(context).apply {
                text = title
                letterSpacing = -0.02f
                inter(21f, 600, R.color.altyn_graphite)
                setPadding(0, dp(4), 0, dp(12))
            })
        }
        val columns = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        columns.addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        columns.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5) })

        var leftHeight = 0
        var rightHeight = 0
        products.forEachIndexed { i, product ->
            val photoHeight = IDEA_HEIGHTS[i % IDEA_HEIGHTS.size]
            val target = if (leftHeight <= rightHeight) left else right
            target.addView(ideaCard(product, photoHeight), LinearLayout.LayoutParams(-1, -2).apply {
                if (target.childCount > 0) topMargin = dp(14)
            })
            if (target === left) leftHeight += photoHeight + IDEA_TEXT_HEIGHT else rightHeight += photoHeight + IDEA_TEXT_HEIGHT
        }
        wrapper.addView(columns)
        return wrapper
    }

    private fun ideaCard(product: ShopProduct, photoHeightDp: Int): View {
        val context = requireContext()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }
        val photo = photoFrame(product, 20, swipeable = true)
        photo.addView(heartButton(product, 34), FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(8), dp(8), 0)
        })
        card.addView(photo, LinearLayout.LayoutParams(-1, dp(photoHeightDp)))

        card.addView(TextView(context).apply {
            text = product.name
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(13f, 500, R.color.altyn_graphite)
            setPadding(0, dp(6), 0, 0)
        })
        card.addView(ratingRow(product))
        card.addView(TextView(context).apply {
            text = product.price
            inter(14f, 600, R.color.altyn_forest_green)
            setPadding(0, dp(3), 0, 0)
        })
        return card
    }

    private fun ratingRow(product: ShopProduct): View {
        val context = requireContext()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        if (product.reviewCount <= 0) {
            row.addView(TextView(context).apply {
                text = if (product.isNew) getString(R.string.new_badge) else getString(R.string.no_ratings)
                inter(12f, 400, R.color.altyn_field_hint)
            })
            return row
        }
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_fill_star)
            setColorFilter(color(R.color.altyn_gold))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(12), dp(12)))
        row.addView(TextView(context).apply {
            text = formatRating(product.rating)
            inter(12f, 500, R.color.altyn_graphite)
            setPadding(dp(4), 0, 0, 0)
        })
        row.addView(TextView(context).apply {
            text = " (${product.reviewCount})"
            inter(12f, 400, R.color.altyn_field_hint)
        })
        row.contentDescription = getString(R.string.rating_cd, formatRating(product.rating), resources.getQuantityString(R.plurals.reviews, product.reviewCount, product.reviewCount))
        return row
    }

    // ---------- Общие элементы карточек ----------

    /** Плитка товара в карточке бренда: фото, плашка с ценой слева сверху, сердечко справа снизу. */
    private fun productTile(product: ShopProduct): View {
        val context = requireContext()
        val frame = photoFrame(product, 20).apply {
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedCard(R.color.altyn_price_pill, 12)
            setPadding(dp(9), dp(5), dp(9), dp(5))
        }
        pill.addView(TextView(context).apply {
            text = product.price
            inter(13f, 600, R.color.altyn_graphite)
            setTextColor(Color.WHITE)
        })
        product.oldPrice?.let { old ->
            pill.addView(TextView(context).apply {
                text = old
                inter(11f, 400, R.color.altyn_graphite)
                setTextColor(0xFFD9D4CC.toInt())
                paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            })
        }
        frame.addView(pill, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            setMargins(dp(8), dp(8), 0, 0)
        })
        frame.addView(heartButton(product, 36), FrameLayout.LayoutParams(dp(36), dp(36), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(8), dp(8))
        })
        return frame
    }

    private fun heartButton(product: ShopProduct, sizeDp: Int): ImageView =
        heartIcon(product, sizeDp, model) { saved ->
            // Сохранённое меняется сердечком — вкладку «Сохранённое» пересоберём при следующем показе.
            dirtyTabs[TAB_SAVED] = true
            if (selectedTab == TAB_SAVED && !saved) view?.let { root -> showFeed(root, model.products) }
        }

    companion object {
        private const val KEY_TAB = "home_tab"

        /** Вкладка, которую главная откроет при следующем показе (например, «Подписки» из профиля). */
        private var pendingTab: Int? = null
        fun openFollowingNext() { pendingTab = TAB_FOLLOWING }
        private const val TAB_FOR_YOU = 0
        private const val TAB_FOLLOWING = 1
        private const val TAB_SAVED = 2
        private const val MAX_IDEAS = 20
        /** Высоты фото в «Идеях» — дают эффект Pinterest. */
        private val IDEA_HEIGHTS = listOf(230, 160, 200, 170, 240, 150)
        /** Примерная высота подписи под фото (название, рейтинг, цена) для раскладки по колонкам. */
        private const val IDEA_TEXT_HEIGHT = 80
        private val TINTS = listOf(
            R.color.altyn_tint_sage,
            R.color.altyn_tint_sand,
            R.color.altyn_tint_blush,
            R.color.altyn_tint_mist
        )
    }
}


// ---------- Общие элементы карточек (главная и «Обзор») ----------

/** Inter с точным весом (400 — обычный, 500 — средний, 600 — полужирный). */
private fun TextView.inter(sizeSp: Float, weight: Int, colorRes: Int) {
    textSize = sizeSp
    typeface = ResourcesCompat.getFont(context, R.font.inter)
    setFontVariationSettings("'wght' $weight")
    setTextColor(ContextCompat.getColor(context, colorRes))
}

private fun formatRating(value: Double): String =
    "%.1f".format(java.util.Locale.forLanguageTag("ru"), value)

private fun Fragment.roundedCard(colorRes: Int, cornerDp: Int, withBorder: Boolean = false) =
    GradientDrawable().apply {
        cornerRadius = dp(cornerDp).toFloat()
        setColor(color(colorRes))
        if (withBorder) setStroke(dp(1), color(R.color.altyn_card_border))
    }

/**
 * Фото товара со скруглением; пока фото грузится или его нет — символ категории на светлом фоне.
 * swipeable = true: если у товара несколько фото, их можно листать прямо в ленте.
 */
private fun Fragment.photoFrame(product: ShopProduct, cornerDp: Int, withBorder: Boolean = false, swipeable: Boolean = false): FrameLayout {
    val context = requireContext()
    val frame = FrameLayout(context).apply {
        background = roundedCard(R.color.altyn_tab_track, cornerDp, withBorder)
        clipToOutline = true
        contentDescription = product.name
    }
    val placeholder = TextView(context).apply {
        text = product.emoji
        textSize = 34f
        gravity = Gravity.CENTER
        setTextColor(color(R.color.altyn_sage_green))
    }
    frame.addView(placeholder, FrameLayout.LayoutParams(-1, -1))
    val gallery = product.imageUrls.filter(String::isNotBlank).distinct()
    if (swipeable && gallery.size > 1) {
        val pager = PhotoPager(context).apply { contentDescription = product.name }
        frame.addView(pager, FrameLayout.LayoutParams(-1, -1))
        pager.setPhotos(gallery) { loaded -> placeholder.visibility = if (loaded) View.GONE else View.VISIBLE }
        return frame
    }
    if (!product.imageUrl.isNullOrBlank()) {
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
        }
        frame.addView(image, FrameLayout.LayoutParams(-1, -1))
        ProductImageLoader.load(image, product.imageUrl) { loaded ->
            image.visibility = if (loaded) View.VISIBLE else View.GONE
            placeholder.visibility = if (loaded) View.GONE else View.VISIBLE
        }
    }
    return frame
}

private fun Fragment.brandLogo(brand: String, logoUrl: String): View {
    val context = requireContext()
    return FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
            setStroke(dp(1), color(R.color.altyn_card_border))
        }
        clipToOutline = true
        addView(TextView(context).apply {
            text = brand.trim().take(2).uppercase()
            gravity = Gravity.CENTER
            inter(14f, 600, R.color.altyn_forest_green)
            setTextColor(0xFF1F4D3A.toInt())
        }, FrameLayout.LayoutParams(-1, -1))
        if (logoUrl.isNotBlank()) {
            val logo = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = getString(R.string.logo_of, brand)
                visibility = View.GONE
            }
            addView(logo, FrameLayout.LayoutParams(-1, -1))
            ProductImageLoader.load(logo, logoUrl) { loaded ->
                logo.visibility = if (loaded) View.VISIBLE else View.GONE
            }
        }
    }
}

/** «🇰🇿 · 4,8 ★ (12)»: флаг страны магазина (если указана) и рейтинг. */
private fun Fragment.storeRatingLine(storeProducts: List<ShopProduct>, withCountry: Boolean = true): String {
    val first = storeProducts.first()
    val flag = if (withCountry) countryFlag(first.storeCountry) else ""
    val productReviews = storeProducts.sumOf { it.reviewCount }
    val reviews = maxOf(productReviews, first.storeReviewCount)
    val rating = when {
        reviews <= 0 -> return listOf(flag, getString(R.string.new_brand)).filter(String::isNotEmpty).joinToString(" · ")
        first.storeReviewCount >= productReviews && first.storeReviewCount > 0 -> first.storeRating
        else -> storeProducts.sumOf { it.rating * it.reviewCount } / productReviews
    }
    return listOf(flag, "${formatRating(rating)} ★ ($reviews)").filter(String::isNotEmpty).joinToString(" · ")
}

/**
 * Подпись категории на языке интерфейса. В данных категории хранятся по-русски
 * (их отдаёт ShopViewModel), поэтому переводим только то, что видит пользователь.
 */
private fun Fragment.categoryTitle(label: String): String = when (label) {
    "Красота" -> getString(R.string.cat_beauty)
    "Дом" -> getString(R.string.cat_home)
    "Стиль" -> getString(R.string.cat_style)
    "Подарки" -> getString(R.string.cat_gifts)
    "Украшения" -> getString(R.string.cat_jewelry)
    "Для детей" -> getString(R.string.cat_kids)
    "Спорт" -> getString(R.string.cat_sport)
    "Еда" -> getString(R.string.cat_food)
    else -> label
}

/** Круглая кнопка-сердечко поверх фото: контур — не сохранено, заливка — сохранено. */
private fun Fragment.heartIcon(
    product: ShopProduct,
    sizeDp: Int,
    model: ShopViewModel,
    onChanged: (Boolean) -> Unit = {}
): ImageView = ImageView(requireContext()).apply {
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color(R.color.altyn_icon_scrim))
    }
    val inset = (sizeDp - 17) / 2
    setPadding(dp(inset), dp(inset), dp(inset), dp(inset))
    setColorFilter(Color.WHITE)
    fun render(saved: Boolean) {
        setImageResource(if (saved) R.drawable.ic_fill_heart else R.drawable.ic_line_heart)
        contentDescription = if (saved) getString(R.string.unsave_item) else getString(R.string.save_item)
    }
    render(product.id in model.favorites)
    setOnClickListener {
        val saved = model.toggleFavorite(product)
        render(saved)
        pop() // «пружинка» и лёгкая вибрация
        onChanged(saved)
    }
}

/**
 * «Обзор»: баннер «Идеи, которые вдохновляют», плитки категорий, а ниже — подборки по категориям:
 * «Высокий рейтинг · Дом» (только товары с отзывами, по рейтингу), «Новинки · Красота»
 * (товары за последние 30 дней) и сетка брендов каждой категории.
 */
class ExploreFragment : Fragment(R.layout.fragment_explore) {

    private val model: ShopViewModel by activityViewModels()
    private var allCategoriesShown = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val grid = view.findViewById<GridLayout>(R.id.explore_categories)
        val scroll = view.findViewById<ScrollView>(R.id.explore_scroll)
        val sections = view.findViewById<LinearLayout>(R.id.explore_sections)
        view.findViewById<FrameLayout>(R.id.explore_ideas_banner).setOnClickListener {
            scroll.post { scroll.smoothScrollTo(0, sections.top) }
        }

        // Все категории каталога: первые шесть видны сразу, остальные — по кнопке «Показать все».
        val categories = listOf(
            ExploreCategory(getString(R.string.cat_gifts), "Подарки", "category_gifts", R.drawable.bg_category_gifts),
            ExploreCategory(getString(R.string.cat_beauty), "Красота", "category_beauty", R.drawable.bg_category_beauty),
            ExploreCategory(getString(R.string.cat_for_her), "Стиль", "category_for_her", R.drawable.bg_category_style),
            ExploreCategory(getString(R.string.cat_for_him), "Стиль", "category_for_him", R.drawable.bg_category_style),
            ExploreCategory(getString(R.string.cat_home), "Дом", "category_home", R.drawable.bg_category_home),
            ExploreCategory(getString(R.string.cat_sport_health), "Спорт", "category_sport", R.drawable.bg_category_home),
            // Фото: res/drawable-nodpi/category_jewelry.jpg, category_kids.jpg, category_food.jpg.
            // Пока файлов нет — на плитке фото популярного товара категории.
            ExploreCategory(getString(R.string.cat_jewelry), "Украшения", "category_jewelry", R.drawable.bg_category_gifts),
            ExploreCategory(getString(R.string.cat_kids), "Для детей", "category_kids", R.drawable.bg_category_beauty),
            ExploreCategory(getString(R.string.cat_food), "Еда", "category_food", R.drawable.bg_category_home)
        )
        val more = TextView(requireContext()).apply {
            gravity = Gravity.CENTER
            inter(15f, 600, R.color.altyn_forest_green)
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), color(R.color.altyn_card_border))
                setColor(color(R.color.altyn_card_white))
            }
        }
        fun showCategories() {
            populateCategories(grid, if (allCategoriesShown) categories else categories.take(VISIBLE_CATEGORIES))
            more.text = getString(if (allCategoriesShown) R.string.show_less else R.string.show_all_categories)
        }
        more.setOnClickListener {
            allCategoriesShown = !allCategoriesShown
            grid.slideSwap(0) { showCategories() }
        }
        (grid.parent as? LinearLayout)?.let { parent ->
            parent.addView(more, parent.indexOfChild(grid) + 1, LinearLayout.LayoutParams(-1, dp(48)).apply {
                setMargins(dp(19), dp(10), dp(19), dp(4))
            })
        }
        showCategories()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.productsFlow.collect { products ->
                    renderSections(sections, products)
                    showCategories() // у категорий без своего фото подставляем фото товаров
                }
            }
        }
        attachPullToRefresh(scroll, model)
    }

    override fun onResume() {
        super.onResume()
        refreshCatalog(model)
    }

    // ---------- Категории ----------

    private fun populateCategories(grid: GridLayout, categories: List<ExploreCategory>) {
        grid.removeAllViews()
        categories.forEach { category ->
            val tile = layoutInflater.inflate(R.layout.item_explore_category, grid, false)
            tile.background = ContextCompat.getDrawable(requireContext(), category.backgroundResource)

            val name = tile.findViewById<TextView>(R.id.explore_category_name).apply {
                text = category.name
                // Цвета фиксированные: в тёмной теме плитки выглядят так же, как в светлой.
                setTextColor(CATEGORY_TEXT_ON_LIGHT)
            }
            val emoji = tile.findViewById<TextView>(R.id.explore_category_emoji).apply {
                text = ShopData.categories.firstOrNull { it.first == category.query }?.second.orEmpty()
                visibility = View.VISIBLE
            }
            val photo = tile.findViewById<ImageView>(R.id.explore_category_photo)
            val scrim = tile.findViewById<View>(R.id.explore_category_scrim)
            val imageResource = if (category.imageResourceName.isBlank()) 0
            else resources.getIdentifier(category.imageResourceName, "drawable", requireContext().packageName)
            if (imageResource != 0) {
                photo.setImageResource(imageResource)
                photo.visibility = View.VISIBLE
                scrim.visibility = View.VISIBLE
                emoji.visibility = View.GONE
                name.setTextColor(Color.WHITE)
            } else {
                // Своего фото нет — берём фото популярного товара этой категории.
                model.products.filter { it.category == category.query && !it.imageUrl.isNullOrBlank() }
                    .maxByOrNull { it.orderCount }?.imageUrl?.let { url ->
                        ProductImageLoader.load(photo, url) { loaded ->
                            if (!loaded) return@load
                            photo.visibility = View.VISIBLE
                            scrim.visibility = View.VISIBLE
                            emoji.visibility = View.GONE
                            name.setTextColor(Color.WHITE)
                        }
                    }
            }
            tile.setOnClickListener {
                parentFragmentManager.commit {
                    setReorderingAllowed(true)
                    replace(R.id.fragment_container, CategoryFragment.newInstance(category.name, category.query, category.imageResourceName))
                    addToBackStack("category")
                }
            }

            tile.layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                height = dp(178)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            grid.addView(tile)
        }
    }

    // ---------- Подборки под категориями ----------

    private fun renderSections(holder: LinearLayout, products: List<ShopProduct>) {
        holder.removeAllViews()
        if (products.isEmpty() && model.isLoading.value) {
            holder.addView(HorizontalScrollView(requireContext()).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(dp(16), dp(20), 0, 0)
                clipToPadding = false
                addView(skeletonRail(context))
            })
            return
        }
        if (products.isEmpty()) {
            holder.addView(TextView(requireContext()).apply {
                text = when {
                    model.isLoading.value -> getString(R.string.loading_catalog)
                    model.error.value != null -> getString(R.string.catalog_error_full)
                    else -> getString(R.string.collections_soon)
                }
                inter(15f, 400, R.color.altyn_field_hint)
                setPadding(dp(22), dp(8), dp(22), 0)
            })
            return
        }

        // Категории с наибольшим числом товаров — выше.
        val byCategory = products
            .filter { it.category.isNotBlank() }
            .groupBy { it.category }
            .toList()
            .sortedByDescending { (_, items) -> items.size }

        // 1. Высокий рейтинг: только товары с отзывами, сначала по оценке, затем по числу отзывов.
        byCategory.mapNotNull { (category, items) ->
            val rated = items.filter { it.reviewCount > 0 }
                .sortedWith(compareByDescending<ShopProduct> { it.rating }.thenByDescending { it.reviewCount })
            if (rated.size >= MIN_RAIL) category to rated else null
        }.take(3).forEach { (category, rated) ->
            addSection(holder, getString(R.string.top_rated_in, categoryTitle(category)), category, productRail(rated.take(10)))
        }

        // 2. Новинки категории: добавлены за последние 30 дней, свежие первыми.
        byCategory.mapNotNull { (category, items) ->
            val fresh = items.filter { it.isNew }.sortedByDescending { it.createdAt }
            if (fresh.size >= MIN_RAIL) category to fresh else null
        }.take(2).forEach { (category, fresh) ->
            addSection(holder, getString(R.string.new_in, categoryTitle(category)), category, productRail(fresh.take(10)))
        }

        // Пока отзывов и новинок мало — показываем популярное, чтобы экран не был пустым.
        if (holder.childCount == 0) {
            val popular = products.sortedWith(
                compareByDescending<ShopProduct> { it.orderCount }.thenByDescending { it.createdAt }
            )
            addSection(holder, getString(R.string.popular), null, productRail(popular.take(10)))
        }

        // 3. Бренды каждой категории: фото лучшего товара бренда в этой категории + логотип и рейтинг.
        byCategory.forEach { (category, items) ->
            val stores = items.filter { it.storeId.isNotBlank() }
                .groupBy { it.storeId }
                .values
                .sortedByDescending { storeItems -> storeItems.sumOf { it.orderCount } }
            if (stores.isNotEmpty()) {
                addSection(holder, categoryTitle(category), category, brandGrid(stores.take(4), products))
            }
        }
    }

    private fun addSection(holder: LinearLayout, title: String, query: String?, content: View) {
        val context = requireContext()
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
        }
        header.addView(TextView(context).apply {
            text = title
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            letterSpacing = -0.02f
            maxWidth = resources.displayMetrics.widthPixels - dp(100)
            inter(22f, 600, R.color.altyn_graphite)
        }, LinearLayout.LayoutParams(-2, -2))
        if (query != null) {
            header.addView(FrameLayout(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color(R.color.altyn_tab_track))
                }
                contentDescription = getString(R.string.all_products_in, categoryTitle(query))
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_line_chevron_right)
                    setColorFilter(color(R.color.altyn_graphite))
                }, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
            }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(10) })
            // Стрелка ведёт на новую страницу категории (вместо старого экрана поиска).
            header.setOnClickListener {
                val image = when (query) {
                    "Красота" -> "category_beauty"; "Дом" -> "category_home"; "Стиль" -> "category_for_her"
                    "Подарки" -> "category_gifts"; "Спорт" -> "category_sport"; "Украшения" -> "category_jewelry"
                    "Для детей" -> "category_kids"; "Еда" -> "category_food"; else -> ""
                }
                parentFragmentManager.commit {
                    setReorderingAllowed(true)
                    replace(R.id.fragment_container, CategoryFragment.newInstance(categoryTitle(query), query, image))
                    addToBackStack("category")
                }
            }
        }
        holder.addView(header, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(if (holder.childCount == 0) 8 else 30)
        })
        holder.addView(content, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }

    /** Горизонтальная лента: фото, бренд, название, звёзды с числом отзывов, цена. */
    private fun productRail(products: List<ShopProduct>): View {
        val context = requireContext()
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        products.forEach { product ->
            row.addView(railCard(product), LinearLayout.LayoutParams(dp(170), -2).apply { marginEnd = dp(12) })
        }
        return HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(16), 0, dp(4), 0)
            addView(row)
        }
    }

    private fun railCard(product: ShopProduct): View {
        val context = requireContext()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }
        val photo = photoFrame(product, 22, withBorder = true)
        discountPercent(product)?.let { percent ->
            photo.addView(TextView(context).apply {
                text = "−$percent %"
                inter(12f, 600, R.color.altyn_graphite)
                setTextColor(0xFF2B2E2C.toInt())
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(0xFFF4E6C2.toInt())
                }
                setPadding(dp(9), dp(4), dp(9), dp(4))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(10), dp(10), 0, 0) })
        }
        photo.addView(heartIcon(product, 40, model), FrameLayout.LayoutParams(dp(40), dp(40), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(10), dp(10))
        })
        card.addView(photo, LinearLayout.LayoutParams(dp(170), dp(170)))

        card.addView(TextView(context).apply {
            text = product.seller
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(13f, 400, R.color.altyn_field_hint)
            setPadding(dp(4), dp(10), dp(4), 0)
        })
        card.addView(TextView(context).apply {
            text = product.name
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(14f, 500, R.color.altyn_graphite)
            setPadding(dp(4), dp(2), dp(4), 0)
        })
        card.addView(starsRow(product))
        card.addView(TextView(context).apply {
            text = product.price
            inter(15f, 600, R.color.altyn_graphite)
            setPadding(dp(4), dp(4), dp(4), 0)
        })
        return card
    }

    /** Пять звёзд: закрашено по округлённой оценке, рядом число отзывов. Без отзывов — «Нет оценок». */
    private fun starsRow(product: ShopProduct): View {
        val context = requireContext()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(5), dp(4), 0)
        }
        if (product.reviewCount <= 0) {
            row.addView(TextView(context).apply {
                text = if (product.isNew) getString(R.string.new_badge) else getString(R.string.no_ratings)
                inter(13f, 400, R.color.altyn_field_hint)
            })
            return row
        }
        val filled = kotlin.math.round(product.rating).toInt().coerceIn(0, 5)
        repeat(5) { index ->
            row.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_fill_star)
                setColorFilter(color(if (index < filled) R.color.altyn_gold else R.color.altyn_card_border))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(1) })
        }
        row.addView(TextView(context).apply {
            text = " (${product.reviewCount})"
            inter(13f, 400, R.color.altyn_field_hint)
        })
        row.contentDescription = getString(R.string.rating_cd, formatRating(product.rating), resources.getQuantityString(R.plurals.reviews, product.reviewCount, product.reviewCount))
        return row
    }

    /** Сетка брендов 2 колонки: фото лучшего товара бренда, под ним логотип, название и рейтинг бренда. */
    private fun brandGrid(stores: List<List<ShopProduct>>, allProducts: List<ShopProduct>): View {
        val context = requireContext()
        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        stores.chunked(2).forEachIndexed { rowIndex, pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { i, storeItems ->
                // Рейтинг бренда считаем по всем его товарам, а не только по этой категории.
                val wholeStore = allProducts.filter { it.storeId == storeItems.first().storeId }
                row.addView(brandTile(storeItems, wholeStore), LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i == 0) marginEnd = dp(6) else marginStart = dp(6)
                })
            }
            if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(6) })
            grid.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (rowIndex > 0) topMargin = dp(18) })
        }
        return grid
    }

    private fun brandTile(categoryItems: List<ShopProduct>, wholeStore: List<ShopProduct>): View {
        val context = requireContext()
        val best = categoryItems.sortedWith(
            compareByDescending<ShopProduct> { !it.imageUrl.isNullOrBlank() }
                .thenByDescending { it.orderCount }
                .thenByDescending { it.rating }
        ).first()
        val brand = best.seller
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { (activity as? MainActivity)?.openStore(best.storeId) }
        }
        tile.addView(photoFrame(best, 24, withBorder = true), LinearLayout.LayoutParams(-1, dp(170)))

        val info = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        info.addView(brandLogo(brand, best.storeLogoUrl), LinearLayout.LayoutParams(dp(44), dp(44)))
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
        }
        texts.addView(TextView(context).apply {
            text = brand
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(15f, 600, R.color.altyn_graphite)
            setVerifiedBadge(best.storeVerified)
        })
        texts.addView(TextView(context).apply {
            text = storeRatingLine(wholeStore)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(13f, 400, R.color.altyn_field_hint)
            setPadding(0, dp(2), 0, 0)
        })
        info.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        tile.addView(info)
        return tile
    }

    private fun discountPercent(product: ShopProduct): Int? {
        val price = product.price.filter(Char::isDigit).toLongOrNull() ?: return null
        val old = product.oldPrice?.filter(Char::isDigit)?.toLongOrNull() ?: return null
        if (old <= price || old == 0L) return null
        return (((old - price) * 100.0) / old).roundToInt().takeIf { it > 0 }
    }

    companion object {
        /** Сколько товаров нужно, чтобы показать ленту категории. */
        private const val MIN_RAIL = 2
        private const val VISIBLE_CATEGORIES = 6
        private val CATEGORY_TEXT_ON_LIGHT = 0xFF263D30.toInt()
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
            getString(R.string.sugg_home) to "Дом",
            getString(R.string.sugg_gifts) to "Подарки",
            getString(R.string.sugg_beauty) to "Красота"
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
                keyboardVisible -> getString(if (cleaned.isEmpty()) R.string.search_q_short else R.string.search_results)
                cleaned.isEmpty() -> getString(R.string.search_title)
                else -> getString(R.string.search_results)
            }
            searchTitle.textSize = if (cleaned.isEmpty() && !keyboardVisible) 34f else 23f
            searchTitle.maxLines = if (keyboardVisible) 1 else 2
            historyIcon.visibility = if (cleaned.isEmpty() && !keyboardVisible) View.VISIBLE else View.GONE
            caption.visibility = if (keyboardVisible && cleaned.isEmpty()) View.GONE else View.VISIBLE

            if (cleaned.isEmpty()) {
                caption.text = when {
                    model.isLoading.value -> getString(R.string.loading_catalog)
                    model.error.value != null -> getString(R.string.catalog_error_full)
                    else -> getString(R.string.popular_queries)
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
                matches.isNotEmpty() -> getString(R.string.found_for_you, matches.size)
                model.isLoading.value -> getString(R.string.searching_catalog)
                model.error.value != null -> getString(R.string.catalog_error_full)
                else -> getString(R.string.nothing_found_yet)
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
                    getString(R.string.price_from),
                    if (minPrice == 0) "" else minPrice.toString()
                )

                val maxField = createField(
                    getString(R.string.price_to),
                    if (maxPrice == Int.MAX_VALUE) "" else maxPrice.toString()
                )

                val ratingField = createField(
                    getString(R.string.rating_from),
                    if (minRating == 0.0) "" else minRating.toString()
                )

                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.filters)
                    .setView(fields)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.apply) { _, _ ->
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
                val options = arrayOf<CharSequence>(
                    getString(R.string.sort_relevance),
                    getString(R.string.sort_cheap),
                    getString(R.string.sort_expensive),
                    getString(R.string.sort_rating),
                    getString(R.string.sort_new)
                )

                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.sorting)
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
                    getString(R.string.photo_search_soon),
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
                Toast.makeText(requireContext(), R.string.history_empty, Toast.LENGTH_SHORT).show()
            } else {
                AlertDialog.Builder(requireContext()).setTitle(R.string.search_history)
                    .setItems(queries.toTypedArray()) { _, which -> edit.setText(queries[which]); edit.setSelection(edit.length()) }
                    .setNeutralButton(R.string.clear) { _, _ -> historyPrefs.edit().remove("queries").apply() }
                    .setNegativeButton(R.string.close, null).show()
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

/**
 * Корзина: товары сгруппированы по брендам (логотип, название, рейтинг), у каждого товара —
 * фото, название, цена, количество (− / корзина, +) и «Отложить» (перенос в сохранённое).
 * Внизу итог и кнопка оформления. На фоне — падающий снег (SnowView в разметке).
 */
private const val TAG_FREE_DELIVERY = "free_delivery_hint"

class BagFragment : Fragment(R.layout.fragment_bag) {

    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val host = activity as? MainActivity ?: return
        view.findViewById<MaterialButton>(R.id.continue_shopping).setOnClickListener { host.navigateToTab(R.id.nav_explore) }
        view.findViewById<MaterialButton>(R.id.bag_checkout).setOnClickListener { host.openCheckout() }
        render(view)
    }

    private fun render(root: View) {
        val host = activity as? MainActivity ?: return
        host.refreshCartBadge()
        val empty = model.cart.isEmpty()
        root.findViewById<View>(R.id.bag_empty_state).visibility = if (empty) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.bag_content).visibility = if (empty) View.GONE else View.VISIBLE
        if (empty) return

        val count = model.getCartItemCount()
        val brandCount = model.cart.map { it.storeId }.distinct().size
        root.findViewById<TextView>(R.id.bag_count).text =
            "${resources.getQuantityString(R.plurals.products, count, count)} · ${resources.getQuantityString(R.plurals.brands, brandCount, brandCount)}"
        root.findViewById<TextView>(R.id.bag_total).text = tenge(model.cartTotal())
        renderFreeDeliveryHint(root.findViewById(R.id.bag_summary), model.cartTotal())

        val items = root.findViewById<LinearLayout>(R.id.bag_cart_items)
        items.removeAllViews()
        model.cart.groupBy { it.storeId }.values.forEach { storeItems ->
            items.addView(storeCard(root, storeItems), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        }
    }

    private fun storeCard(root: View, storeItems: List<ShopProduct>): View {
        val context = requireContext()
        val first = storeItems.first()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedCard(R.color.altyn_card_white, 28, withBorder = true)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        // Бренд
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { (activity as? MainActivity)?.openStore(first.storeId) }
        }
        header.addView(brandLogo(first.seller, first.storeLogoUrl), LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(TextView(context).apply {
                text = first.seller
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                inter(17f, 600, R.color.altyn_graphite)
            })
            val allOfStore = model.products.filter { it.storeId == first.storeId }.ifEmpty { storeItems }
            addView(TextView(context).apply {
                text = storeRatingLine(allOfStore)
                inter(13f, 400, R.color.altyn_field_hint)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(header)

        storeItems.forEach { product -> card.addView(cartLine(root, product), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }) }

        // Сумма по бренду
        val subtotal = storeItems.sumOf { (it.price.filter(Char::isDigit).toLongOrNull() ?: 0L) * model.getCartQuantity(it) }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        row.addView(TextView(context).apply {
            text = getString(R.string.subtotal)
            inter(16f, 400, R.color.altyn_graphite)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(context).apply {
            text = tenge(subtotal)
            inter(16f, 600, R.color.altyn_graphite)
        })
        card.addView(row)
        return card
    }

    private fun cartLine(root: View, product: ShopProduct): View {
        val context = requireContext()
        val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        line.addView(photoFrame(product, 20, withBorder = true).apply {
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }, LinearLayout.LayoutParams(dp(104), dp(104)))

        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(TextView(context).apply {
            text = product.name
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(15f, 500, R.color.altyn_graphite)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(TextView(context).apply {
            text = product.price
            inter(15f, 600, R.color.altyn_graphite)
            setPadding(dp(8), 0, 0, 0)
        })
        details.addView(top)
        details.addView(TextView(context).apply {
            text = product.brand
            maxLines = 1
            inter(12f, 400, R.color.altyn_field_hint)
            setPadding(0, dp(2), 0, 0)
        })

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val quantity = model.getCartQuantity(product)
        // Пилюля количества: слева корзина (если 1 шт.) или «−», в центре число, справа «+».
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
        }
        pill.addView(TextView(context).apply {
            text = if (quantity <= 1) "🗑" else "−"
            gravity = Gravity.CENTER
            inter(if (quantity <= 1) 15f else 18f, 500, R.color.altyn_graphite)
            contentDescription = if (quantity <= 1) getString(R.string.cart_remove) else getString(R.string.qty_decrease)
            setOnClickListener {
                if (quantity <= 1) model.removeFromCart(product) else model.changeCartQuantity(product, quantity - 1)
                render(root)
            }
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        pill.addView(TextView(context).apply {
            text = quantity.toString()
            gravity = Gravity.CENTER
            inter(15f, 600, R.color.altyn_graphite)
        }, LinearLayout.LayoutParams(dp(28), -2))
        pill.addView(TextView(context).apply {
            text = "+"
            gravity = Gravity.CENTER
            inter(18f, 500, R.color.altyn_graphite)
            contentDescription = getString(R.string.qty_increase)
            setOnClickListener {
                if (model.changeCartQuantity(product, quantity + 1)) render(root)
                else Toast.makeText(context, getString(R.string.stock_available, product.stock), Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        controls.addView(pill)
        // Сердечко: сохранить товар в избранное (товар остаётся в корзине).
        controls.addView(ImageView(context).apply {
            fun paint(saved: Boolean) {
                setImageResource(if (saved) R.drawable.ic_fill_heart else R.drawable.ic_line_heart)
                setColorFilter(color(if (saved) R.color.altyn_forest_green else R.color.altyn_graphite))
                contentDescription = getString(if (saved) R.string.unsave_item else R.string.save_item)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
            setPadding(dp(9), dp(9), dp(9), dp(9))
            paint(product.id in model.favorites)
            setOnClickListener { paint(model.toggleFavorite(product)); pop() }
        }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(8) })
        details.addView(controls)
        line.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
        return line
    }

    private fun tenge(amount: Long) = "%,d".format(java.util.Locale.US, amount).replace(',', ' ') + " ₸"

    /** Подсказка в итоге корзины: сколько осталось до бесплатного курьера (от 10 000 ₸) и полоска прогресса. */
    private fun renderFreeDeliveryHint(summary: LinearLayout, total: Long) {
        val context = requireContext()
        summary.findViewWithTag<View>(TAG_FREE_DELIVERY)?.let(summary::removeView)
        val box = LinearLayout(context).apply {
            tag = TAG_FREE_DELIVERY
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(2))
        }
        val free = total >= FREE_COURIER_FROM_TENGE
        box.addView(TextView(context).apply {
            text = if (free) getString(R.string.free_delivery_done)
            else getString(R.string.free_delivery_left, tenge(FREE_COURIER_FROM_TENGE - total))
            inter(13f, 500, if (free) R.color.altyn_forest_green else R.color.altyn_field_hint)
        })
        val track = FrameLayout(context).apply { background = roundedCard(R.color.altyn_tab_track, 3) }
        val progress = (total.toFloat() / FREE_COURIER_FROM_TENGE).coerceIn(0.04f, 1f)
        track.addView(View(context).apply { background = roundedCard(if (free) R.color.altyn_forest_green else R.color.altyn_gold, 3) },
            FrameLayout.LayoutParams(0, -1))
        track.post {
            track.getChildAt(0)?.layoutParams = FrameLayout.LayoutParams((track.width * progress).toInt(), -1)
        }
        box.addView(track, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(8) })
        summary.addView(box, 1.coerceAtMost(summary.childCount))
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
        } else context.getString(R.string.no_ratings)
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
        addButton.text = context.getString(when { added -> R.string.remove_from_cart; unavailable -> R.string.out_of_stock; else -> R.string.add_to_cart })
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

        val host = context as? MainActivity
        if (added && host != null) {
            // Окно «Ещё для вас» с итогом корзины и кнопкой оформления.
            showAddedToCartSheet(host, model, product)
        } else {
            Toast.makeText(
                context,
                if (added) context.getString(R.string.added_to_cart) else if (model.isInCart(product)) context.getString(R.string.stock_max, product.stock) else context.getString(R.string.removed_from_cart),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}

private fun Fragment.color(id: Int): Int {
    return ContextCompat.getColor(requireContext(), id)
}

/** Карточка в фирменном цвете магазина: amount = 1 — сам цвет, меньше — мягкий оттенок на фоне карточки. */
private fun Fragment.tintedCard(accent: Int, amount: Float) = GradientDrawable().apply {
    cornerRadius = dp(28).toFloat()
    setColor(if (amount >= 1f) accent else ColorUtils.blendARGB(color(R.color.altyn_card_white), accent, amount))
}

// ---------- Обновление каталога ----------

/** Когда каталог загружали в последний раз (ShopViewModel грузит его сам при запуске). */
private object CatalogRefresh {
    var lastMs = SystemClock.elapsedRealtime()
}

/** Перезагружает каталог, если он старше 20 секунд (или сразу при force). true — загрузка началась. */
private fun refreshCatalog(model: ShopViewModel, force: Boolean = false): Boolean {
    if (model.isLoading.value) return false
    val now = SystemClock.elapsedRealtime()
    if (!force && now - CatalogRefresh.lastMs < 20_000L) return false
    CatalogRefresh.lastMs = now
    model.loadProducts()
    return true
}

/** Простой «потяни, чтобы обновить» для ScrollView: лента слегка опускается, отпустили ниже порога — обновляем. */
@android.annotation.SuppressLint("ClickableViewAccessibility")
private fun Fragment.attachPullToRefresh(scroll: ScrollView, model: ShopViewModel) {
    val threshold = dp(72).toFloat()
    var startY = Float.NaN
    scroll.setOnTouchListener { _, event ->
        val content = scroll.getChildAt(0) ?: return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startY = event.rawY
            MotionEvent.ACTION_MOVE -> {
                if (startY.isNaN() || scroll.scrollY > 0) startY = event.rawY
                val pull = event.rawY - startY
                content.translationY = if (scroll.scrollY == 0 && pull > 0) (pull * 0.4f).coerceAtMost(threshold * 1.3f) else 0f
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val pulled = content.translationY
                startY = Float.NaN
                if (pulled != 0f) content.animate().translationY(0f).setDuration(220).start()
                if (event.actionMasked == MotionEvent.ACTION_UP && pulled >= threshold && refreshCatalog(model, force = true)) {
                    Toast.makeText(requireContext(), R.string.catalog_refreshing, Toast.LENGTH_SHORT).show()
                }
            }
        }
        false
    }
}

// ---------- Подписка на бренд ----------

private fun Fragment.styleFollowPill(pill: TextView, following: Boolean) {
    pill.text = getString(if (following) R.string.following_btn else R.string.follow)
    pill.background = GradientDrawable().apply {
        cornerRadius = dp(26).toFloat()
        if (following) {
            setColor(color(R.color.altyn_card_white))
            setStroke(dp(1), color(R.color.altyn_card_border))
        } else {
            setColor(color(R.color.altyn_forest_green))
        }
    }
    pill.inter(14f, 600, if (following) R.color.altyn_graphite else R.color.altyn_on_forest)
}

/** Кнопка «Подписаться / Вы подписаны». Без входа в аккаунт предлагает войти. */
private fun Fragment.followPill(model: ShopViewModel, storeId: String, brand: String): TextView =
    TextView(requireContext()).apply {
        gravity = Gravity.CENTER
        setPadding(dp(16), 0, dp(16), 0)
        styleFollowPill(this, model.isFollowing(storeId))
        setOnClickListener { toggleFollowFrom(model, storeId, brand) { now -> styleFollowPill(this, now) } }
    }

private fun Fragment.toggleFollowFrom(model: ShopViewModel, storeId: String, brand: String, onDone: (Boolean) -> Unit) {
    if (FirebaseAuth.getInstance().currentUser == null) {
        Toast.makeText(requireContext(), R.string.follow_sign_in, Toast.LENGTH_SHORT).show()
        (activity as? MainActivity)?.openAuth()
        return
    }
    viewLifecycleOwner.lifecycleScope.launch {
        try {
            val now = model.toggleFollow(storeId)
            onDone(now)
            Toast.makeText(
                requireContext(),
                getString(if (now) R.string.followed_toast else R.string.unfollowed_toast, brand),
                Toast.LENGTH_SHORT
            ).show()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Toast.makeText(requireContext(), R.string.follow_failed, Toast.LENGTH_SHORT).show()
        }
    }
}

// ---------- Витрина бренда ----------

/**
 * Страница бренда: обложка в фирменном цвете, логотип, галочка «проверенный бренд»,
 * страна и рейтинг, кнопка подписки и все товары магазина сеткой.
 */
class StoreFragment : Fragment() {

    private val model: ShopViewModel by activityViewModels()
    private val storeId by lazy { requireArguments().getString(ARG_STORE).orEmpty() }
    private var followButton: TextView? = null

    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: android.view.ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(24))
        }
        return ScrollView(context).apply {
            clipToPadding = false
            isFillViewport = true
            setBackgroundColor(color(R.color.altyn_warm_white))
            addView(page, FrameLayout.LayoutParams(-1, -2))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val scroll = view as ScrollView
        val page = scroll.getChildAt(0) as LinearLayout
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.productsFlow.collect { products -> render(page, products) } }
                launch {
                    model.followedStoreIds.collect { ids ->
                        followButton?.let { styleFollowPill(it, storeId in ids) }
                    }
                }
            }
        }
        attachPullToRefresh(scroll, model)
    }

    override fun onDestroyView() {
        followButton = null
        super.onDestroyView()
    }

    private fun render(page: LinearLayout, products: List<ShopProduct>) {
        val context = requireContext()
        page.removeAllViews()
        followButton = null
        val items = products.filter { it.storeId == storeId }
            .sortedWith(compareByDescending<ShopProduct> { it.orderCount }.thenByDescending { it.createdAt })

        if (items.isEmpty()) {
            page.addView(backButton(), LinearLayout.LayoutParams(dp(48), dp(48)).apply { setMargins(dp(16), dp(14), 0, 0) })
            page.addView(TextView(context).apply {
                text = getString(if (model.isLoading.value) R.string.loading_catalog else R.string.store_not_found)
                gravity = Gravity.CENTER
                inter(17f, 600, R.color.altyn_graphite)
                setPadding(dp(24), dp(80), dp(24), 0)
            })
            return
        }

        val first = items.first()
        val brand = first.seller
        val accent = accentColorOrNull(first.storeAccentColor)

        // Обложка: фото магазина или (если его нет) фото товара поверх фирменного цвета.
        val cover = FrameLayout(context).apply {
            setBackgroundColor(accent ?: color(R.color.altyn_brand_cover))
        }
        val hasCover = first.storeCoverUrl.isNotBlank()
        val coverUrl = first.storeCoverUrl.takeIf { hasCover }
            ?: items.firstNotNullOfOrNull { it.imageUrl?.takeIf(String::isNotBlank) }
        if (coverUrl != null) {
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                alpha = if (hasCover) 1f else 0.45f
            }
            cover.addView(image, FrameLayout.LayoutParams(-1, -1))
            ProductImageLoader.load(image, coverUrl)
        }
        cover.addView(backButton(), FrameLayout.LayoutParams(dp(48), dp(48)).apply { setMargins(dp(16), dp(14), 0, 0) })
        page.addView(cover, LinearLayout.LayoutParams(-1, dp(210)))

        // Шапка: логотип наезжает на обложку
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
        }
        val logo = brandLogo(brand, first.storeLogoUrl).apply {
            (background as? GradientDrawable)?.setStroke(dp(3), color(R.color.altyn_warm_white))
            elevation = dp(2).toFloat()
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(88), dp(88)))
        header.addView(TextView(context).apply {
            text = brand
            letterSpacing = -0.02f
            inter(27f, 600, R.color.altyn_graphite)
            setVerifiedBadge(first.storeVerified)
            setPadding(0, dp(12), 0, 0)
        })
        if (first.storeVerified) {
            header.addView(TextView(context).apply {
                text = getString(R.string.verified_brand)
                inter(13f, 600, R.color.altyn_gold)
                setPadding(0, dp(4), 0, 0)
            })
        }
        val meta = listOf(
            countryLabel(context, first.storeCountry),
            storeRatingLine(items, withCountry = false),
            resources.getQuantityString(R.plurals.products, items.size, items.size)
        ).filter(String::isNotBlank).joinToString(" · ")
        header.addView(TextView(context).apply {
            text = meta
            inter(14f, 400, R.color.altyn_field_hint)
            setPadding(0, dp(6), 0, 0)
        })
        val follow = followPill(model, storeId, brand).apply { textSize = 15f }
        followButton = follow
        header.addView(follow, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(18) })
        page.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = -dp(44) })

        // Истории бренда — высокие карточки-превью
        val host = activity as? MainActivity
        if (host != null && first.storeStories.isNotEmpty()) {
            page.addView(TextView(context).apply {
                text = getString(R.string.stories_store)
                letterSpacing = -0.02f
                inter(21f, 600, R.color.altyn_graphite)
                setPadding(dp(20), dp(26), dp(20), dp(12))
            })
            val storyBrand = StoryBrand(first.storeId, brand, first.storeLogoUrl, first.storeVerified, first.storeStories, first.storeAccentColor)
            page.addView(storeStoriesStrip(host, storyBrand) { render(page, model.products) }.apply { setPadding(dp(16), 0, dp(6), 0) })
        }

        // Товары сеткой в две колонки
        page.addView(TextView(context).apply {
            text = getString(R.string.store_products_title)
            letterSpacing = -0.02f
            inter(21f, 600, R.color.altyn_graphite)
            setPadding(dp(20), dp(26), dp(20), dp(12))
        })
        items.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(16), 0, dp(16), dp(16))
            }
            pair.forEachIndexed { i, product ->
                row.addView(gridTile(product), LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i == 0) marginEnd = dp(6) else marginStart = dp(6)
                })
            }
            if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(6) })
            page.addView(row)
        }
    }

    private fun gridTile(product: ShopProduct): View {
        val context = requireContext()
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }
        val photo = photoFrame(product, 20, withBorder = true, swipeable = true)
        photo.addView(heartIcon(product, 34, model), FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(8), dp(8), 0)
        })
        tile.addView(photo, LinearLayout.LayoutParams(-1, dp(200)))
        tile.addView(TextView(context).apply {
            text = product.name
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(14f, 500, R.color.altyn_graphite)
            setPadding(0, dp(8), 0, 0)
        })
        if (product.reviewCount > 0) {
            tile.addView(TextView(context).apply {
                text = "★ ${formatRating(product.rating)} (${product.reviewCount})"
                inter(12f, 400, R.color.altyn_field_hint)
                setPadding(0, dp(2), 0, 0)
            })
        }
        tile.addView(TextView(context).apply {
            text = product.price
            inter(15f, 600, R.color.altyn_graphite)
            setPadding(0, dp(3), 0, 0)
        })
        return tile
    }

    private fun backButton(): View = FrameLayout(requireContext()).apply {
        setBackgroundResource(R.drawable.bg_home_circle)
        contentDescription = getString(R.string.back)
        elevation = dp(2).toFloat()
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_line_chevron_left)
            setColorFilter(color(R.color.altyn_graphite))
        }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        setOnClickListener { parentFragmentManager.popBackStack() }
    }

    companion object {
        private const val ARG_STORE = "store_id"
        fun newInstance(storeId: String) = StoreFragment().apply {
            arguments = Bundle().apply { putString(ARG_STORE, storeId) }
        }
    }
}

private fun Fragment.dp(value: Int): Int {
    return (value * resources.displayMetrics.density).toInt()
}


// ---------- Страница категории ----------

/** Скидка в процентах по старой и новой цене (или null). */
private fun discountPercentOf(product: ShopProduct): Int? {
    val price = product.price.filter(Char::isDigit).toLongOrNull() ?: return null
    val old = product.oldPrice?.filter(Char::isDigit)?.toLongOrNull() ?: return null
    if (old <= price || old == 0L) return null
    return (((old - price) * 100.0) / old).roundToInt().takeIf { it > 0 }
}

/**
 * Категория в стиле референса: крупный заголовок, бренды-фильтры, баннер,
 * ленты «Высокий рейтинг» и «Новинки», баннер ИИ-помощника, другие категории и все товары.
 */
class CategoryFragment : Fragment() {

    private val model: ShopViewModel by activityViewModels()
    private val title by lazy { requireArguments().getString(ARG_TITLE).orEmpty() }
    private val query by lazy { requireArguments().getString(ARG_QUERY).orEmpty() }
    private val imageName by lazy { requireArguments().getString(ARG_IMAGE).orEmpty() }
    private var storeFilter: String? = null
    private var allSort = SORT_POPULAR
    private var allProductsAnchor: View? = null

    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: android.view.ViewGroup?,
        savedInstanceState: Bundle?
    ): View = ScrollView(requireContext()).apply {
        clipToPadding = false
        setBackgroundColor(color(R.color.altyn_warm_white))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(24))
        }, FrameLayout.LayoutParams(-1, -2))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val scroll = view as ScrollView
        val page = scroll.getChildAt(0) as LinearLayout
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.productsFlow.collect { render(page, it) }
            }
        }
        attachPullToRefresh(scroll, model)
    }

    override fun onDestroyView() {
        allProductsAnchor = null
        super.onDestroyView()
    }

    private fun render(page: LinearLayout, products: List<ShopProduct>) {
        val context = requireContext()
        page.removeAllViews()
        val inCategory = products.filter { it.category == query }
        val shown = storeFilter?.let { id -> inCategory.filter { it.storeId == id } } ?: inCategory

        // Шапка
        page.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            addView(FrameLayout(context).apply {
                setBackgroundResource(R.drawable.bg_home_circle)
                contentDescription = getString(R.string.back)
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_line_chevron_left)
                    setColorFilter(color(R.color.altyn_graphite))
                }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
                setOnClickListener { parentFragmentManager.popBackStack() }
            }, LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(TextView(context).apply {
                text = title
                letterSpacing = -0.03f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                inter(32f, 600, R.color.altyn_graphite)
                setPadding(dp(14), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })

        if (inCategory.isEmpty() && model.isLoading.value) {
            page.addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(dp(16), dp(24), 0, 0)
                clipToPadding = false
                addView(skeletonRail(context))
            })
            return
        }
        if (inCategory.isEmpty()) {
            page.addView(TextView(context).apply {
                text = getString(if (model.isLoading.value) R.string.loading_catalog else R.string.category_empty)
                gravity = Gravity.CENTER
                inter(16f, 500, R.color.altyn_field_hint)
                setPadding(dp(24), dp(80), dp(24), dp(40))
            })
            otherCategories(page)
            return
        }

        // Бренды категории — как подкатегории-чипсы в референсе; нажатие фильтрует товары.
        val stores = inCategory.groupBy { it.storeId }.values.sortedByDescending { items -> items.sumOf { it.orderCount } }
        val chips = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), 0, dp(10), 0) }
        // Выбранный бренд встаёт первым, за ним «Все» и остальные бренды.
        fun storeChip(items: List<ShopProduct>) {
            val first = items.first()
            chips.addView(chip(first.seller, first, storeFilter == first.storeId) {
                storeFilter = if (storeFilter == first.storeId) null else first.storeId
                render(page, model.products)
            })
        }
        val selectedStore = stores.firstOrNull { it.first().storeId == storeFilter }
        selectedStore?.let(::storeChip)
        chips.addView(chip(getString(R.string.cat_all), null, storeFilter == null) { storeFilter = null; render(page, model.products) })
        stores.filter { it !== selectedStore }.forEach(::storeChip)
        page.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(chips)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        // Баннер категории
        page.addView(banner(
            imageRes = if (imageName.isBlank()) 0 else resources.getIdentifier(imageName, "drawable", context.packageName),
            imageUrl = shown.firstNotNullOfOrNull { it.storeCoverUrl.takeIf(String::isNotBlank) }
                ?: shown.maxByOrNull { it.orderCount }?.imageUrl,
            heading = getString(R.string.cat_hero_title, title),
            sub = getString(R.string.cat_hero_sub)
        ) { scrollToAll(page, SORT_POPULAR) }, bannerParams())

        // Ленты
        val rated = shown.filter { it.reviewCount > 0 }.sortedByDescending { it.rating * 100 + it.reviewCount }
            .ifEmpty { shown.sortedByDescending { it.orderCount } }
        rail(page, getString(R.string.top_rated), rated.take(10)) { scrollToAll(page, SORT_RATING) }
        rail(page, getString(R.string.whats_new), shown.sortedByDescending { it.createdAt }.take(10)) { scrollToAll(page, SORT_NEW) }

        // Баннер ИИ-помощника по подаркам
        page.addView(banner(
            imageRes = resources.getIdentifier("category_gifts", "drawable", context.packageName),
            imageUrl = null,
            heading = getString(R.string.gift_help_title),
            sub = getString(R.string.gift_help_sub)
        ) { (activity as? MainActivity)?.openGiftAssistant() }, bannerParams())

        otherCategories(page)

        // Все товары сеткой
        val sorted = when (allSort) {
            SORT_RATING -> shown.sortedByDescending { it.rating * 100 + it.reviewCount }
            SORT_NEW -> shown.sortedByDescending { it.createdAt }
            else -> shown.sortedByDescending { it.orderCount }
        }
        val anchor = sectionTitle(getString(R.string.all_products_n, sorted.size), null)
        allProductsAnchor = anchor
        page.addView(anchor)
        sorted.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), 0, dp(16), dp(18)) }
            pair.forEachIndexed { i, product ->
                row.addView(productCard(product, swipe = true), LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i == 0) marginEnd = dp(6) else marginStart = dp(6)
                })
            }
            if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(6) })
            page.addView(row)
        }
    }

    private fun scrollToAll(page: LinearLayout, sort: Int) {
        if (allSort != sort) {
            allSort = sort
            render(page, model.products)
        }
        val scroll = page.parent as? ScrollView ?: return
        scroll.post { allProductsAnchor?.let { scroll.smoothScrollTo(0, it.top) } }
    }

    /** Чипс бренда: круглый логотип + название; выбранный — с зелёной обводкой. */
    private fun chip(label: String, store: ShopProduct?, selected: Boolean, onClick: () -> Unit): View {
        val context = requireContext()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(if (store != null) 6 else 20), dp(6), dp(20), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(30).toFloat()
                setColor(color(R.color.altyn_card_white))
                setStroke(dp(if (selected) 2 else 1), color(if (selected) R.color.altyn_forest_green else R.color.altyn_card_border))
            }
            if (store != null) {
                addView(brandLogo(store.seller, store.storeLogoUrl), LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(10) })
            }
            addView(TextView(context).apply {
                text = label
                inter(16f, if (selected) 600 else 500, R.color.altyn_graphite)
                setVerifiedBadge(store?.storeVerified == true)
            })
            setOnClickListener { onClick() }
        }.also { it.layoutParams = LinearLayout.LayoutParams(-2, dp(56)).apply { marginEnd = dp(10) } }
    }

    /** Большой баннер с фото, заголовком, подзаголовком и круглой стрелкой. */
    private fun banner(imageRes: Int, imageUrl: String?, heading: String, sub: String, onClick: () -> Unit): View {
        val context = requireContext()
        val card = FrameLayout(context).apply {
            background = roundedCard(R.color.altyn_brand_cover, 30)
            clipToOutline = true
            setOnClickListener { onClick() }
        }
        val photo = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        card.addView(photo, FrameLayout.LayoutParams(-1, -1))
        if (imageRes != 0) photo.setImageResource(imageRes) else ProductImageLoader.load(photo, imageUrl)
        card.addView(View(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0x22000000, 0x99000000.toInt()))
        }, FrameLayout.LayoutParams(-1, -1))
        val text = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply { this.text = heading; inter(25f, 600, R.color.altyn_on_forest); setTextColor(Color.WHITE) })
            addView(TextView(context).apply { this.text = sub; inter(15f, 400, R.color.altyn_on_forest); setTextColor(0xEEFFFFFF.toInt()); setPadding(0, dp(4), 0, 0) })
        }
        card.addView(text, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(20), 0, dp(84), dp(20)) })
        card.addView(FrameLayout(context).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x55FFFFFF) }
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_line_arrow_right); setColorFilter(Color.WHITE) },
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        }, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(18), dp(20)) })
        return card
    }

    private fun bannerParams() = LinearLayout.LayoutParams(-1, dp(250)).apply { setMargins(dp(16), dp(22), dp(16), 0) }

    /** Заголовок секции «Высокий рейтинг ›»; стрелка ведёт к полному списку с этой сортировкой. */
    private fun sectionTitle(text: String, onMore: (() -> Unit)?): View {
        val context = requireContext()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(28), dp(16), dp(12))
            addView(TextView(context).apply { this.text = text; letterSpacing = -0.02f; inter(23f, 600, R.color.altyn_graphite) })
            if (onMore != null) {
                addView(FrameLayout(context).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color(R.color.altyn_tab_track)) }
                    addView(ImageView(context).apply { setImageResource(R.drawable.ic_line_chevron_right); setColorFilter(color(R.color.altyn_graphite)) },
                        FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
                }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(10) })
                setOnClickListener { onMore() }
            }
        }
    }

    private fun rail(page: LinearLayout, title: String, items: List<ShopProduct>, onMore: () -> Unit) {
        if (items.isEmpty()) return
        page.addView(sectionTitle(title, onMore))
        val strip = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), 0, dp(6), 0) }
        items.forEach { strip.addView(productCard(it), LinearLayout.LayoutParams(dp(214), -2).apply { marginEnd = dp(12) }) }
        page.addView(HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(strip)
        })
    }

    /** Карточка товара: фото (листается), скидка, сердечко, бренд, название, звёзды, цена. */
    // swipe = false в горизонтальных лентах: там свайп вбок прокручивает саму ленту.
    private fun productCard(product: ShopProduct, swipe: Boolean = false): View {
        val context = requireContext()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }
        val photo = photoFrame(product, 26, withBorder = true, swipeable = swipe)
        discountPercentOf(product)?.let { percent ->
            photo.addView(TextView(context).apply {
                text = "−$percent%"
                inter(13f, 600, R.color.altyn_on_forest)
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xFFC8402F.toInt()) }
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(10), dp(10), 0, 0) })
        }
        photo.addView(heartIcon(product, 40, model), FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(10), dp(10), 0)
        })
        card.addView(photo, LinearLayout.LayoutParams(-1, dp(214)))
        card.addView(TextView(context).apply {
            text = product.seller
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(14f, 400, R.color.altyn_field_hint)
            setPadding(dp(4), dp(10), dp(4), 0)
        })
        card.addView(TextView(context).apply {
            text = product.name
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            inter(15f, 500, R.color.altyn_graphite)
            setPadding(dp(4), dp(2), dp(4), 0)
        })
        if (product.reviewCount > 0) {
            card.addView(TextView(context).apply {
                text = "${ratingStars(product.rating)} (${product.reviewCount})"
                inter(13f, 500, R.color.altyn_graphite)
                setPadding(dp(4), dp(3), dp(4), 0)
            })
        }
        card.addView(TextView(context).apply {
            val old = product.oldPrice
            text = if (old == null) product.price else android.text.SpannableString("${product.price}  $old").apply {
                setSpan(android.text.style.StrikethroughSpan(), product.price.length + 2, length, 0)
                setSpan(android.text.style.ForegroundColorSpan(color(R.color.altyn_field_hint)), product.price.length + 2, length, 0)
            }
            inter(16f, 600, R.color.altyn_graphite)
            setPadding(dp(4), dp(3), dp(4), 0)
        })
        return card
    }

    /** Плитки остальных категорий с фото — переход сразу на их страницу. */
    private fun otherCategories(page: LinearLayout) {
        val context = requireContext()
        val others = listOf(
            Triple(getString(R.string.cat_gifts), "Подарки", "category_gifts"),
            Triple(getString(R.string.cat_beauty), "Красота", "category_beauty"),
            Triple(getString(R.string.cat_style), "Стиль", "category_for_her"),
            Triple(getString(R.string.cat_home), "Дом", "category_home"),
            Triple(getString(R.string.cat_sport), "Спорт", "category_sport"),
            Triple(getString(R.string.cat_jewelry), "Украшения", "category_jewelry"),
            Triple(getString(R.string.cat_kids), "Для детей", "category_kids"),
            Triple(getString(R.string.cat_food), "Еда", "category_food")
        ).filter { it.second != query }
        page.addView(sectionTitle(getString(R.string.other_categories), null))
        others.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), 0, dp(16), dp(12)) }
            pair.forEachIndexed { i, (name, q, image) ->
                val tile = FrameLayout(context).apply {
                    background = roundedCard(R.color.altyn_tab_track, 26)
                    clipToOutline = true
                    setOnClickListener {
                        parentFragmentManager.commit {
                            setReorderingAllowed(true)
                            replace(R.id.fragment_container, newInstance(name, q, image))
                            addToBackStack("category")
                        }
                    }
                }
                tile.addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    val res = resources.getIdentifier(image, "drawable", context.packageName)
                    if (res != 0) setImageResource(res)
                    else model.products.filter { it.category == q && !it.imageUrl.isNullOrBlank() }
                        .maxByOrNull { it.orderCount }?.imageUrl?.let { ProductImageLoader.load(this, it) }
                }, FrameLayout.LayoutParams(-1, -1))
                tile.addView(View(context).apply { setBackgroundResource(R.drawable.bg_category_scrim) }, FrameLayout.LayoutParams(-1, -1))
                tile.addView(TextView(context).apply {
                    text = name
                    gravity = Gravity.CENTER
                    inter(19f, 600, R.color.altyn_on_forest)
                    setTextColor(Color.WHITE)
                }, FrameLayout.LayoutParams(-1, -1))
                row.addView(tile, LinearLayout.LayoutParams(0, dp(130), 1f).apply {
                    if (i == 0) marginEnd = dp(6) else marginStart = dp(6)
                })
            }
            if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(6) })
            page.addView(row)
        }
    }

    companion object {
        private const val ARG_TITLE = "title"
        private const val ARG_QUERY = "query"
        private const val ARG_IMAGE = "image"
        private const val SORT_POPULAR = 0
        private const val SORT_RATING = 1
        private const val SORT_NEW = 2

        fun newInstance(title: String, query: String, imageName: String) = CategoryFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_TITLE, title)
                putString(ARG_QUERY, query)
                putString(ARG_IMAGE, imageName)
            }
        }
    }
}
