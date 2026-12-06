package kz.altyn.market

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.commit
import com.google.android.material.bottomnavigation.BottomNavigationView
import kz.altyn.market.ui.AuthFragment
import kz.altyn.market.ui.BagFragment
import kz.altyn.market.ui.ExploreFragment
import kz.altyn.market.ui.HomeFragment
import kz.altyn.market.ui.OnboardingFragment
import kz.altyn.market.ui.ProfileFragment
import kz.altyn.market.ui.SearchFragment
import kz.altyn.market.ui.SplashFragment
import kz.altyn.market.viewmodel.ShopViewModel

class MainActivity : AppCompatActivity() {

    private lateinit var bottomNavigation: BottomNavigationView
    private var searchQuery: String = ""

    val shopViewModel: ShopViewModel by viewModels()

    private val preferences by lazy {
        getSharedPreferences("altyn_preferences", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        bottomNavigation = findViewById(R.id.bottom_navigation)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        bottomNavigation.setOnItemSelectedListener { item ->
            showTab(item.itemId)
            true
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val current = supportFragmentManager
                        .findFragmentById(R.id.fragment_container)

                    when {
                        current is AuthFragment -> closeAuth()

                        current is ProfileFragment ->
                            navigateToTab(R.id.nav_home)

                        bottomNavigation.visibility == android.view.View.VISIBLE &&
                                bottomNavigation.selectedItemId != R.id.nav_home ->
                            navigateToTab(R.id.nav_home)

                        else -> finish()
                    }
                }
            }
        )

        if (savedInstanceState == null) {
            showStartup()
        }
    }

    private fun showStartup() {
        if (preferences.getBoolean(KEY_ONBOARDING_DONE, false)) {
            bottomNavigation.selectedItemId = R.id.nav_home
        } else {
            bottomNavigation.visibility = android.view.View.GONE

            supportFragmentManager.commit {
                replace(R.id.fragment_container, SplashFragment())
            }

            Handler(Looper.getMainLooper()).postDelayed({
                if (!isFinishing &&
                    !preferences.getBoolean(KEY_ONBOARDING_DONE, false)
                ) {
                    showOnboarding()
                }
            }, 700)
        }
    }

    fun showOnboarding() {
        bottomNavigation.visibility = android.view.View.GONE

        supportFragmentManager.commit {
            replace(R.id.fragment_container, OnboardingFragment())
        }
    }

    fun finishOnboarding() {
        preferences.edit()
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .apply()

        navigateToTab(R.id.nav_home)
    }

    fun openAuth(mode: String = AuthFragment.MODE_LOGIN) {
        bottomNavigation.visibility = android.view.View.GONE

        supportFragmentManager.commit {
            replace(
                R.id.fragment_container,
                AuthFragment.newInstance(mode)
            )
        }
    }

    fun closeAuth(signedIn: Boolean = false) {
        if (signedIn) {
            preferences.edit()
                .putBoolean(KEY_ONBOARDING_DONE, true)
                .apply()
        }

        if (!preferences.getBoolean(KEY_ONBOARDING_DONE, false)) {
            showOnboarding()
        } else {
            navigateToTab(R.id.nav_home)
        }
    }

    fun openProfile() {
        bottomNavigation.visibility = android.view.View.VISIBLE

        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, ProfileFragment())
        }
    }

    fun openSellerStudio() {
        bottomNavigation.visibility = android.view.View.VISIBLE

        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(
                R.id.fragment_container,
                kz.altyn.market.ui.seller.SellerStudioFragment()
            )
        }
    }
    fun openSearch(query: String = "") {
        searchQuery = query
        navigateToTab(R.id.nav_search)
    }

    fun navigateToTab(itemId: Int) {
        bottomNavigation.visibility = android.view.View.VISIBLE

        if (bottomNavigation.selectedItemId == itemId) {
            showTab(itemId)
        } else {
            bottomNavigation.selectedItemId = itemId
        }
    }

    fun refreshCartBadge() {
        val badge = bottomNavigation.getOrCreateBadge(R.id.nav_bag)

        badge.number = shopViewModel.cart.size
        badge.isVisible = shopViewModel.cart.isNotEmpty()
    }

    private fun showTab(itemId: Int) {
        val fragment = when (itemId) {
            R.id.nav_explore -> ExploreFragment()

            R.id.nav_search -> SearchFragment.newInstance(searchQuery).also {
                searchQuery = ""
            }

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
    }
}
