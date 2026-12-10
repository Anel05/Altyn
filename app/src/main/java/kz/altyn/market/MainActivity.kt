package kz.altyn.market

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import kz.altyn.market.ui.AuthFragment
import kz.altyn.market.ui.BagFragment
import kz.altyn.market.ui.ExploreFragment
import kz.altyn.market.ui.HomeFragment
import kz.altyn.market.ui.OnboardingFragment
import kz.altyn.market.ui.ProfileFragment
import kz.altyn.market.ui.ProductDetailFragment
import kz.altyn.market.ui.SavedProductsFragment
import kz.altyn.market.ui.SearchFragment
import kz.altyn.market.ui.SplashFragment
import kz.altyn.market.viewmodel.ShopViewModel

class MainActivity : AppCompatActivity() {
    private lateinit var bottomNavigation: FrameLayout
    private lateinit var navItems: ViewGroup
    private lateinit var navSelection: View
    private lateinit var cartBadge: TextView
    private var selectedTabId: Int = R.id.nav_home
    private var searchQuery: String = ""
    val shopViewModel: ShopViewModel by viewModels()
    private val preferences by lazy { getSharedPreferences("altyn_preferences", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Тема (системная / светлая / тёмная) из настроек профиля — до создания экрана.
        kz.altyn.market.ui.ThemePrefs.apply(this)
        super.onCreate(savedInstanceState)
        // Дисковый кэш фото (50 МБ): после перезапуска картинки открываются с телефона, без повторной загрузки
        if (android.net.http.HttpResponseCache.getInstalled() == null) {
            runCatching { android.net.http.HttpResponseCache.install(java.io.File(cacheDir, "http_images"), 50L * 1024 * 1024) }
        }
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        // Уведомления внутри приложения: заказы и новинки в реальном времени (без Cloud Functions)
        kz.altyn.market.ui.NotificationHub.attach(this)
        bottomNavigation = findViewById(R.id.bottom_navigation)
        navItems = findViewById(R.id.nav_items)
        navSelection = findViewById(R.id.nav_selection)
        cartBadge = findViewById(R.id.nav_bag_badge)
        NAV_ITEMS.forEach { itemId ->
            findViewById<View>(itemId).setOnClickListener { navigateToTab(itemId) }
        }
        // Навбар лежит поверх экрана. Каждому экрану добавляем снизу отступ на высоту навбара,
        // чтобы последний элемент можно было прокрутить выше него и ничего не перекрывалось.
        supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
                if (f.id == R.id.fragment_container && f.parentFragment == null &&
                    bottomNavigation.visibility == View.VISIBLE
                ) applyNavigationInset(v)
            }
        }, false)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val current = supportFragmentManager.findFragmentById(R.id.fragment_container)
                when {
                    supportFragmentManager.backStackEntryCount > 0 -> supportFragmentManager.popBackStack()
                    current is AuthFragment -> closeAuth()
                    bottomNavigation.visibility == android.view.View.VISIBLE && selectedTabId != R.id.nav_home -> navigateToTab(R.id.nav_home)
                    else -> finish()
                }
            }
        })
        if (savedInstanceState == null) {
            showStartup()
            // Новогодний приветственный экран с 3D-кроликом (~3 с) поверх загружающейся ленты
            kz.altyn.market.ui.WelcomeSplash.show(this)
        }
    }

    private fun showStartup() {
        if (preferences.getBoolean(KEY_ONBOARDING_DONE, false)) {
            navigateToTab(R.id.nav_home)
        } else {
            // Заставку теперь показывает WelcomeSplash поверх онбординга
            showOnboarding()
        }
    }

    fun showOnboarding() {
        bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.commit { replace(R.id.fragment_container, OnboardingFragment()) }
    }

    fun finishOnboarding() {
        preferences.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        navigateToTab(R.id.nav_home)
    }

    fun openAuth(mode: String = AuthFragment.MODE_LOGIN) {
        bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.commit {
            replace(R.id.fragment_container, AuthFragment.newInstance(mode))
        }
    }

    fun closeAuth(signedIn: Boolean = false) {
        if (signedIn) preferences.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        if (!preferences.getBoolean(KEY_ONBOARDING_DONE, false)) showOnboarding()
        else navigateToTab(R.id.nav_home)
    }

    fun openProfile() = openUtilityScreen(ProfileFragment(), "profile")

    fun returnToProfile() {
        if (isFinishing || supportFragmentManager.isStateSaved) return
        bottomNavigation.visibility = View.VISIBLE
        selectedTabId = R.id.nav_home
        animateNavigationSelection(R.id.nav_home)
        val profileAlreadyOnBackStack = (0 until supportFragmentManager.backStackEntryCount)
            .any { supportFragmentManager.getBackStackEntryAt(it).name == "profile" }
        if (profileAlreadyOnBackStack) {
            supportFragmentManager.popBackStack("profile", 0)
            return
        }
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, ProfileFragment())
            addToBackStack("profile")
        }
    }

    fun openSellerStudio() = openUtilityScreen(kz.altyn.market.ui.seller.SellerStudioFragment(), "seller_studio")

    /** Поиск по каталогу открывается отдельным экраном (из категорий, брендов и т. п.).
     *  Вкладка с лупой теперь — ИИ-помощник по подаркам. */
    fun openSearch(query: String = "") {
        searchQuery = query
        openUtilityScreen(SearchFragment.newInstance(query), "search")
    }

    fun openProduct(productId: Int) {
        rememberRecentlyViewed(productId)
        bottomNavigation.visibility = android.view.View.VISIBLE
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, ProductDetailFragment.create(productId))
            addToBackStack("product_detail")
        }
    }

    /** Витрина бренда: обложка, подписка и все товары магазина. */
    fun openStore(storeId: String) {
        if (storeId.isBlank()) return
        openUtilityScreen(kz.altyn.market.ui.StoreFragment.newInstance(storeId), "store")
    }

    fun openFavorites() = openUtilityScreen(SavedProductsFragment(), "favorites")
    fun openGiftAssistant() = navigateToTab(R.id.nav_search)
    fun openCheckout() = openUtilityScreen(kz.altyn.market.ui.CheckoutFragment(), "checkout")


    private fun openUtilityScreen(fragment: androidx.fragment.app.Fragment, name: String) {
        bottomNavigation.visibility = android.view.View.VISIBLE
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, fragment)
            addToBackStack(name)
        }
    }

    fun navigateToTab(itemId: Int) {
        bottomNavigation.visibility = android.view.View.VISIBLE
        supportFragmentManager.popBackStack(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        selectedTabId = itemId
        animateNavigationSelection(itemId)
        showTab(itemId)
    }

    private fun animateNavigationSelection(itemId: Int) {
        val iconIds = listOf(R.id.nav_home_icon, R.id.nav_explore_icon, R.id.nav_search_icon, R.id.nav_bag_icon)
        val index = NAV_ITEMS.indexOf(itemId).takeIf { it >= 0 } ?: return
        val activeColor = ContextCompat.getColor(this, R.color.altyn_graphite)
        val inactiveColor = ContextCompat.getColor(this, R.color.altyn_field_hint)
        bottomNavigation.post {
            val item = findViewById<View>(itemId)
            val target = navItems.left + item.left + (item.width - navSelection.width) / 2f
            navSelection.animate().cancel()
            navSelection.scaleX = 0.84f
            navSelection.scaleY = 0.84f
            navSelection.animate().translationX(target).scaleX(1f).scaleY(1f)
                .setDuration(430).setInterpolator(OvershootInterpolator(1.12f)).start()
            iconIds.forEachIndexed { iconIndex, iconId ->
                val icon = findViewById<ImageView>(iconId)
                icon.setColorFilter(if (iconIndex == index) activeColor else inactiveColor)
                icon.animate().cancel()
                if (iconIndex == index) {
                    icon.scaleX = 0.72f; icon.scaleY = 0.72f
                    icon.animate().scaleX(1f).scaleY(1f).setDuration(410).setInterpolator(OvershootInterpolator(1.45f)).start()
                } else icon.animate().scaleX(1f).scaleY(1f).setDuration(190).start()
            }
        }
    }

    private fun dp(value: Int): Float = value * resources.displayMetrics.density

    /**
     * Нижний отступ под плавающий навбар. Экран может отметить нужный контейнер
     * android:tag="nav_inset" (обычно ScrollView ленты) — тогда контент прокручивается
     * под навбаром, но последний элемент поднимается выше него. Иначе отступ получает корень экрана.
     */
    private fun applyNavigationInset(root: View) {
        val target = root.findViewWithTag<View>(NAV_INSET_TAG) ?: root
        if (target.getTag(R.id.nav_inset_applied) == true) return
        target.setPadding(
            target.paddingLeft,
            target.paddingTop,
            target.paddingRight,
            target.paddingBottom + dp(NAV_SPACE_DP).toInt()
        )
        if (target is android.widget.ScrollView || target is androidx.core.widget.NestedScrollView) {
            (target as ViewGroup).clipToPadding = false
        }
        target.setTag(R.id.nav_inset_applied, true)
    }

    fun recentlyViewedIds(): List<Int> =
        preferences.getString(kz.altyn.market.ui.userKey(KEY_RECENT), "").orEmpty()
            .split(',')
            .mapNotNull(String::toIntOrNull)

    private fun rememberRecentlyViewed(productId: Int) {
        val updated = (listOf(productId) + recentlyViewedIds().filter { it != productId }).take(MAX_RECENT)
        preferences.edit().putString(kz.altyn.market.ui.userKey(KEY_RECENT), updated.joinToString(",")).apply()
    }

    override fun onDestroy() {
        kz.altyn.market.ui.NotificationHub.detach(this)
        super.onDestroy()
    }

    fun refreshCartBadge() {
        val itemCount = shopViewModel.getCartItemCount()
        cartBadge.text = if (itemCount > 9) "9+" else itemCount.toString()
        cartBadge.visibility = if (itemCount == 0) View.GONE else View.VISIBLE
    }

    fun setBottomNavigationForIme(visible: Boolean) {
        bottomNavigation.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun showTab(itemId: Int) {
        val fragment = when (itemId) {
            R.id.nav_explore -> ExploreFragment()
            R.id.nav_search -> kz.altyn.market.ui.GiftChatFragment()
            R.id.nav_bag -> BagFragment()
            else -> HomeFragment()
        }
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, fragment)
        }
        refreshCartBadge()
    }

    companion object {
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_RECENT = "recently_viewed"
        private const val MAX_RECENT = 12
        private const val NAV_INSET_TAG = "nav_inset"
        /** Высота навбара 72dp + отступ снизу 16dp + воздух 12dp. */
        private const val NAV_SPACE_DP = 100
        private val NAV_ITEMS = listOf(R.id.nav_home, R.id.nav_explore, R.id.nav_search, R.id.nav_bag)
    }
}
