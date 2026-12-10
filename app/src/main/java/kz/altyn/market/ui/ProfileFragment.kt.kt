package kz.altyn.market.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.data.model.Order
import kz.altyn.market.viewmodel.ShopViewModel
import kz.altyn.market.viewmodel.StoreViewModel

/**
 * Личный кабинет в стиле Shop: карточка профиля, «Сохранённое» и «Подписки»,
 * вход в Seller Studio, недавно смотрели, история заказов, настройки и выход.
 */
class ProfileFragment : Fragment(R.layout.fragment_profile) {

    private val storeViewModel: StoreViewModel by viewModels()
    private val shopViewModel: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val host = activity as? MainActivity ?: return
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            host.openAuth()
            return
        }

        view.findViewById<View>(R.id.profile_back).setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }

        // ---------- Профиль ----------
        val prefs = requireContext().getSharedPreferences("altyn_shopping", 0)
        val nameText = view.findViewById<TextView>(R.id.profile_name)
        val initialText = view.findViewById<TextView>(R.id.profile_initial)
        fun showName(name: String) {
            nameText.text = name
            initialText.text = name.trim().split(' ').filter(String::isNotBlank).take(2)
                .joinToString("") { it.first().uppercase() }.ifBlank { "•" }
        }
        showName(
            prefs.getString("profile_name", null)
                ?: user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: getString(R.string.buyer)
        )
        view.findViewById<TextView>(R.id.profile_email).text = user.email.orEmpty()
        view.findViewById<View>(R.id.profile_header).setOnClickListener {
            val input = EditText(requireContext()).apply { setText(nameText.text) }
            AlertDialog.Builder(requireContext()).setTitle(R.string.your_name).setView(input)
                .setPositiveButton(R.string.save) { _, _ ->
                    val value = input.text.toString().trim()
                    if (value.isNotBlank()) {
                        prefs.edit().putString("profile_name", value).apply()
                        showName(value)
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        // ---------- Сохранённое и Подписки ----------
        view.findViewById<View>(R.id.profile_saved).setOnClickListener { host.openFavorites() }
        view.findViewById<View>(R.id.profile_following).setOnClickListener {
            // Открываем главную сразу на вкладке «Подписки».
            HomeFragment.openFollowingNext()
            host.navigateToTab(R.id.nav_home)
        }

        // ---------- Seller Studio ----------
        storeViewModel.loadStore(user.uid)
        val storeCard = view.findViewById<View>(R.id.profile_store_card)
        val storeTitle = view.findViewById<TextView>(R.id.profile_store_title)
        val storeSubtitle = view.findViewById<TextView>(R.id.profile_store_subtitle)
        storeCard.setOnClickListener {
            if (storeViewModel.uiState.value.store != null) openSellerStudio() else openCreateStore()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                storeViewModel.uiState.collect { state ->
                    storeCard.isEnabled = !state.isLoading
                    val store = state.store
                    when {
                        state.isLoading -> {
                            storeTitle.text = getString(R.string.checking_store)
                            storeSubtitle.text = getString(R.string.one_moment)
                        }
                        store != null -> {
                            storeTitle.text = store.name.ifBlank { getString(R.string.my_store) }
                            storeSubtitle.text = getString(R.string.store_subtitle_owner)
                        }
                        else -> {
                            storeTitle.text = getString(R.string.open_your_store)
                            storeSubtitle.text = getString(R.string.store_subtitle_new)
                        }
                    }
                    if (!state.error.isNullOrBlank()) {
                        Toast.makeText(requireContext(), requireContext().friendlyError(state.error), Toast.LENGTH_LONG).show()
                        storeViewModel.resetState()
                    }
                }
            }
        }

        // ---------- Недавно смотрели, сохранённое, история заказов ----------
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                shopViewModel.productsFlow.collect { products ->
                    renderSaved(view, products)
                    renderRecent(view, host, products)
                    renderOrders(view, products)
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                shopViewModel.followedStoreIds.collect { renderSaved(view, shopViewModel.products) }
            }
        }
        // Экран могли закрыть, пока грузились заказы: тогда ничего не рисуем (иначе — вылет).
        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            runCatching { shopViewModel.loadBuyerOrders() }
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED) && isAdded && getView() != null) {
                renderOrders(view, shopViewModel.products)
            }
        }
        view.findViewById<View>(R.id.profile_orders_header).setOnClickListener { openOrders() }

        // ---------- Настройки ----------
        view.findViewById<View>(R.id.profile_address).setOnClickListener {
            val input = EditText(requireContext()).apply {
                hint = getString(R.string.address_hint)
                setText(prefs.getString(userKey(KEY_ADDRESS), ""))
            }
            AlertDialog.Builder(requireContext()).setTitle(R.string.delivery_address).setView(input)
                .setPositiveButton(R.string.save) { _, _ ->
                    prefs.edit().putString(userKey(KEY_ADDRESS), input.text.toString().trim()).apply()
                    Toast.makeText(context, R.string.address_saved, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(R.string.close, null)
                .show()
        }
        view.findViewById<View>(R.id.profile_orders_row).setOnClickListener { openOrders() }
        view.findViewById<View>(R.id.profile_about).setOnClickListener {
            parentFragmentManager.commit {
                replace(R.id.fragment_container, AboutFragment())
                addToBackStack("about")
            }
        }

        // ---------- Язык ----------
        val languageTags = arrayOf("ru", "kk", "en")
        val languageNames = arrayOf<CharSequence>("Русский", "Қазақша", "English")
        val current = AppCompatDelegate.getApplicationLocales().get(0)?.language
            ?: resources.configuration.locales[0].language
        val currentIndex = languageTags.indexOf(current).takeIf { it >= 0 } ?: 0
        view.findViewById<TextView>(R.id.profile_language_value).text = languageNames[currentIndex]
        view.findViewById<View>(R.id.profile_language).setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.language)
                .setSingleChoiceItems(languageNames, currentIndex) { dialog, which ->
                    dialog.dismiss()
                    if (which != currentIndex) {
                        // AppCompat запоминает язык и пересоздаёт экран с новыми строками.
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTags[which]))
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        // ---------- Тема ----------
        val themeNames = arrayOf<CharSequence>(getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark))
        val themeIndex = ThemePrefs.modes.indexOf(ThemePrefs.saved(requireContext())).coerceAtLeast(0)
        view.findViewById<TextView>(R.id.profile_theme_value).text = themeNames[themeIndex]
        view.findViewById<View>(R.id.profile_theme).setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.theme)
                .setSingleChoiceItems(themeNames, themeIndex) { dialog, which ->
                    dialog.dismiss()
                    // Приложение плавно перекрасится само (AppCompat пересоздаёт экран).
                    if (which != themeIndex) ThemePrefs.set(requireContext(), ThemePrefs.modes[which])
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        view.findViewById<View>(R.id.profile_logout).setOnClickListener {
            FirebaseAuth.getInstance().signOut()
            shopViewModel.switchUser() // гость: своя (пустая) корзина, избранное, подписки
            Toast.makeText(requireContext(), R.string.signed_out, Toast.LENGTH_SHORT).show()
            host.navigateToTab(R.id.nav_home)
        }

        val version = runCatching {
            requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        }.getOrNull()
        view.findViewById<TextView>(R.id.profile_version).text =
            if (version.isNullOrBlank()) "Altyn" else getString(R.string.version, version)
    }

    override fun onResume() {
        super.onResume()
        // Обновляем карты после возврата с экрана «Новая карта».
        view?.findViewById<FrameLayout>(R.id.profile_payment_cards)?.let { holder ->
            holder.removeAllViews()
            holder.addView(paymentMethodsStrip())
        }
    }

    private fun renderSaved(root: View, products: List<ShopProduct>) {
        val saved = products.filter { it.id in shopViewModel.favorites }
        root.findViewById<TextView>(R.id.profile_saved_count).text =
            if (saved.isEmpty()) getString(R.string.empty_yet) else resources.getQuantityString(R.plurals.products, saved.size, saved.size)
        // Веер из фото сохранённых товаров: карточки внахлёст, чуть повёрнуты
        val stack = root.findViewById<FrameLayout>(R.id.profile_saved_stack)
        val photos = saved.filter { !it.imageUrl.isNullOrBlank() }.take(4)
        val stackKey = photos.joinToString { it.id.toString() }
        if (stack.tag != stackKey) {
            stack.tag = stackKey
            stack.removeAllViews()
            if (photos.isEmpty()) {
                stack.addView(softCircle(R.drawable.ic_line_heart), FrameLayout.LayoutParams(dp(56), dp(56)))
            } else {
                val step = dp(25)
                photos.forEachIndexed { i, product ->
                    val tile = thumbnail(product.imageUrl, product.name, 16).apply {
                        background = GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(color(R.color.altyn_tab_track))
                            setStroke(dp(2), color(R.color.altyn_card_white))
                        }
                        elevation = dp(2 + i).toFloat()
                        rotation = if (i % 2 == 0) -5f else 4f
                        alpha = 0f
                        translationX = -dp(14).toFloat()
                    }
                    stack.addView(tile, FrameLayout.LayoutParams(dp(58), dp(64)).apply { marginStart = i * step })
                    tile.animate().alpha(1f).translationX(0f).setStartDelay(60L * i).setDuration(320).start()
                }
            }
        }

        // Карточка «Подписки»: логотипы брендов, на которые подписан покупатель, и их число.
        val followed = shopViewModel.followedStoreIds.value
        root.findViewById<TextView>(R.id.profile_following_hint).text =
            if (followed.isEmpty()) getString(R.string.empty_yet)
            else resources.getQuantityString(R.plurals.brands, followed.size, followed.size)
        val logos = root.findViewById<FrameLayout>(R.id.profile_following_logos)
        logos.removeAllViews()
        val brands = products.filter { it.storeId in followed }.distinctBy { it.storeId }.take(2)
        if (brands.isEmpty()) {
            logos.addView(softCircle(R.drawable.ic_line_store), FrameLayout.LayoutParams(dp(56), dp(56)))
        } else {
            brands.forEachIndexed { i, product ->
                logos.addView(logoCircle(product.seller, product.storeLogoUrl), FrameLayout.LayoutParams(dp(64), dp(64)).apply {
                    marginStart = dp(i * 44)
                })
            }
        }
    }

    private fun renderRecent(root: View, host: MainActivity, products: List<ShopProduct>) {
        val byId = products.associateBy { it.id }
        val recent = host.recentlyViewedIds().mapNotNull { byId[it] }
        root.findViewById<View>(R.id.profile_recent_section).visibility = if (recent.isEmpty()) View.GONE else View.VISIBLE
        val row = root.findViewById<LinearLayout>(R.id.profile_recent)
        row.removeAllViews()
        recent.take(10).forEach { product ->
            row.addView(thumbnail(product.imageUrl, product.name, 22).apply {
                setOnClickListener { host.openProduct(product.id) }
            }, LinearLayout.LayoutParams(dp(112), dp(112)).apply { marginEnd = dp(10) })
        }
    }

    /** Последние 2 заказа: бренд, статус и фото первого товара. Нажатие — «Мои заказы». */
    private fun renderOrders(root: View, products: List<ShopProduct>) {
        val holder = root.findViewById<LinearLayout>(R.id.profile_orders)
        holder.removeAllViews()
        val orders = shopViewModel.buyerOrders.value
        if (orders.isEmpty()) {
            holder.addView(TextView(requireContext()).apply {
                text = getString(if (shopViewModel.ordersLoading.value) R.string.loading_orders else R.string.orders_empty)
                setTextColor(color(R.color.altyn_field_hint))
                textSize = 14f
                setPadding(dp(20), dp(16), dp(20), dp(16))
            })
            return
        }
        val stores = products.filter { it.storeId.isNotBlank() }.associateBy { it.storeId }
        orders.take(2).forEachIndexed { index, order ->
            if (index > 0) holder.addView(View(requireContext()).apply {
                setBackgroundColor(color(R.color.altyn_card_border))
            }, LinearLayout.LayoutParams(-1, dp(1)).apply { setMargins(dp(20), 0, dp(20), 0) })
            holder.addView(orderRow(order, stores[order.sellerId]))
        }
    }

    private fun orderRow(order: Order, storeProduct: ShopProduct?): View {
        val context = requireContext()
        val brand = storeProduct?.seller ?: getString(R.string.order_n, order.number())
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setOnClickListener { openOrders() }
        }
        row.addView(logoCircle(brand, storeProduct?.storeLogoUrl.orEmpty()), LinearLayout.LayoutParams(dp(52), dp(52)))
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(10), 0)
        }
        texts.addView(TextView(context).apply {
            text = brand
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 16f
            setFontVariationSettings("'wght' 600")
            setTextColor(color(R.color.altyn_graphite))
        })
        texts.addView(TextView(context).apply {
            text = statusLabel(order.status)
            textSize = 14f
            setTextColor(color(if (order.status == "CANCELLED") R.color.altyn_warning else R.color.altyn_field_hint))
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        val firstItem = order.items.firstOrNull()
        if (firstItem != null) {
            row.addView(thumbnail(firstItem.imageUrl, firstItem.name, 14), LinearLayout.LayoutParams(dp(52), dp(52)))
        }
        return row
    }

    // ---------- Общие элементы ----------

    private fun thumbnail(imageUrl: String?, description: String, cornerDp: Int): FrameLayout {
        val context = requireContext()
        return FrameLayout(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(cornerDp).toFloat()
                setColor(color(R.color.altyn_tab_track))
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
            clipToOutline = true
            contentDescription = description
            if (!imageUrl.isNullOrBlank()) {
                val image = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(image, FrameLayout.LayoutParams(-1, -1))
                ProductImageLoader.load(image, imageUrl)
            }
        }
    }

    private fun logoCircle(brand: String, logoUrl: String): FrameLayout {
        val context = requireContext()
        return FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(dp(2), color(R.color.altyn_card_white))
            }
            clipToOutline = true
            elevation = dp(1).toFloat()
            addView(TextView(context).apply {
                text = brand.trim().take(2).uppercase()
                gravity = Gravity.CENTER
                textSize = 15f
                setFontVariationSettings("'wght' 600")
                setTextColor(0xFF1F4D3A.toInt())
            }, FrameLayout.LayoutParams(-1, -1))
            if (logoUrl.isNotBlank()) {
                val logo = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = getString(R.string.logo_of, brand)
                    visibility = View.GONE
                }
                addView(logo, FrameLayout.LayoutParams(-1, -1))
                ProductImageLoader.load(logo, logoUrl) { loaded -> logo.visibility = if (loaded) View.VISIBLE else View.GONE }
            }
        }
    }

    private fun softCircle(iconRes: Int): FrameLayout =
        FrameLayout(requireContext()).apply {
            setBackgroundResource(R.drawable.bg_soft_circle)
            addView(ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(color(R.color.altyn_graphite))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        }

    private fun statusLabel(status: String) = when (status) {
        "PENDING" -> getString(R.string.status_pending)
        "PROCESSING" -> getString(R.string.status_processing)
        "SHIPPED" -> getString(R.string.status_shipped)
        "DELIVERED" -> getString(R.string.status_delivered)
        "CANCELLED" -> getString(R.string.status_cancelled)
        else -> status
    }


    private fun openOrders() {
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, OrdersFragment())
            addToBackStack("orders")
        }
    }

    private fun openCreateStore() {
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, kz.altyn.market.ui.seller.CreateStoreFragment())
            addToBackStack(null)
        }
    }

    private fun openSellerStudio() {
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, kz.altyn.market.ui.seller.SellerStudioFragment())
            addToBackStack(null)
        }
    }

    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
