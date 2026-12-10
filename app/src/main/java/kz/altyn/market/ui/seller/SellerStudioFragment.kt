package kz.altyn.market.ui.seller

import android.graphics.Color
import kz.altyn.market.ui.friendlyError
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.fragment.app.activityViewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.model.Product
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.remote.CloudinaryUploader
import kz.altyn.market.ui.ProductImageLoader
import kz.altyn.market.ui.number
import kz.altyn.market.viewmodel.ProductViewModel
import kz.altyn.market.viewmodel.StoreViewModel
import kz.altyn.market.viewmodel.ShopViewModel
import kz.altyn.market.viewmodel.OrderViewModel

/** Фильтр «Архив»: доставленные и отменённые заказы (в базе отдельного статуса нет). */
private const val ARCHIVE = "ARCHIVE"

class SellerStudioFragment : Fragment(R.layout.fragment_seller_studio) {

    private val storeViewModel: StoreViewModel by viewModels()
    private val productViewModel: ProductViewModel by viewModels()
    private val shopViewModel: ShopViewModel by activityViewModels()
    private val orderViewModel: OrderViewModel by viewModels()

    private var currentUserId: String? = null
    private var productsContainer: LinearLayout? = null
    private var productsStatus: TextView? = null
    private var ordersStatus: TextView? = null
    private var ordersContainer: LinearLayout? = null
    private var ordersFilterContainer: LinearLayout? = null
    private var selectedOrderStatus: String = "ALL"
    private var onEditPhotosSelected: ((List<Uri>) -> Unit)? = null
    // Истории бренда: выбор фото или видео с телефона
    private var storiesSection: SellerStoriesSection? = null
    private val storyPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { storiesSection?.upload(it) }
    }

    private val editProductPhotosPicker = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        onEditPhotosSelected?.invoke(uris)
    }

    private fun themeColor(id: Int): Int = ContextCompat.getColor(requireContext(), id)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val storeName =
            view.findViewById<TextView>(R.id.seller_store_name)

        val storeDescription =
            view.findViewById<TextView>(R.id.seller_store_description)

        val storeLogo =
            view.findViewById<ImageView>(R.id.seller_store_logo)
        storeLogo.clipToOutline = true // круглый логотип (подложка bg_logo_circle)

        val editStoreButton =
            view.findViewById<MaterialButton>(R.id.seller_edit_store)

        productsStatus =
            view.findViewById(R.id.seller_products_status)

        productsContainer =
            view.findViewById(R.id.seller_products_container)

        createOrdersSection()

        val backButton =
            view.findViewById<MaterialButton>(R.id.seller_back_to_shopping)

        val addProductButton =
            view.findViewById<MaterialButton>(R.id.seller_add_product)

        val user = FirebaseAuth.getInstance().currentUser

        if (user == null) {
            (activity as? MainActivity)?.openAuth()
            return
        }

        currentUserId = user.uid

        backButton.setOnClickListener {
            (activity as? MainActivity)?.navigateToTab(R.id.nav_home)
        }

        addProductButton.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, AddProductFragment())
                .addToBackStack(null)
                .commit()
        }

        // Раздел «Истории бренда» — сразу под кнопкой редактирования магазина
        storiesSection = SellerStoriesSection(
            fragment = this,
            onPick = { storyPicker.launch(arrayOf("image/*", "video/*")) },
            onChanged = {
                storeViewModel.loadStore(user.uid)
                shopViewModel.loadProducts() // чтобы истории сразу появились у покупателей
            }
        ).also { section ->
            (editStoreButton.parent as? android.widget.LinearLayout)?.let { parent ->
                parent.addView(section.view, parent.indexOfChild(editStoreButton) + 1)
            }
            section.render(emptyList())
        }

        // Открытие редактирования профиля магазина
        editStoreButton.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(
                    R.id.fragment_container,
                    EditStoreProfileFragment()
                )
                .addToBackStack(null)
                .commit()
        }

        storeViewModel.loadStore(user.uid)

        // Загрузка и отображение данных магазина
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                storeViewModel.uiState.collect { state ->

                    if (state.isLoading) {
                        storeName.text = getString(R.string.seller_store_loading)
                    }

                    state.store?.let { store ->
                        storiesSection?.render(store.stories)
                        storeName.text = store.name

                        storeDescription.text =
                            store.description.ifBlank {
                                getString(R.string.seller_store_no_description)
                            }

                        if (store.logoUrl.isNotBlank()) {
                            ProductImageLoader.load(
                                storeLogo,
                                store.logoUrl
                            )
                        } else {
                            storeLogo.setImageDrawable(null)
                        }
                    }

                    if (!state.error.isNullOrBlank()) {
                        showMessage(state.error)
                    }
                }
            }
        }

        // Загрузка и отображение товаров продавца
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                productViewModel.uiState.collect { state ->

                    when {
                        state.isLoading -> {
                            productsStatus?.text = getString(R.string.seller_products_updating)
                        }

                        !state.error.isNullOrBlank() -> {
                            productsStatus?.text = requireContext().friendlyError(state.error)
                            showMessage(state.error)
                        }

                        state.products.isEmpty() -> {
                            productsStatus?.text = getString(R.string.seller_no_products)
                            productsContainer?.removeAllViews()
                        }

                        else -> {
                            productsStatus?.text =
                                getString(R.string.seller_products_total, state.products.size)

                            productsContainer?.removeAllViews()

                            state.products.forEach { product ->
                                productsContainer?.addView(
                                    createProductCard(product)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Загрузка и отображение заказов этого продавца
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                orderViewModel.uiState.collect { state ->
                    when {
                        state.isLoading && state.orders.isEmpty() -> {
                            ordersStatus?.text = getString(R.string.seller_orders_loading)
                        }

                        !state.error.isNullOrBlank() -> {
                            ordersStatus?.text = requireContext().friendlyError(state.error)
                        }

                        else -> {
                            renderSellerOrders(state.orders)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()

        currentUserId?.let { uid ->
            storeViewModel.loadStore(uid)
            productViewModel.loadSellerProducts(uid)
            shopViewModel.loadProducts()
            orderViewModel.loadSellerOrders(uid)
        }
    }

    /**
     * Добавляет блок заказов над списком товаров,
     * не требуя изменения fragment_seller_studio.xml.
     */
    private fun createOrdersSection() {
        val context = requireContext()
        val parent = productsStatus?.parent as? LinearLayout ?: return

        val section = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(8))
        }

        section.addView(TextView(context).apply {
            text = getString(R.string.seller_store_orders)
            textSize = 22f
            setTextColor(themeColor(R.color.altyn_graphite))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        ordersStatus = TextView(context).apply {
            text = getString(R.string.seller_orders_loading)
            textSize = 14f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(8), 0, dp(8))
        }
        section.addView(ordersStatus)

        ordersFilterContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), dp(8), dp(10))
        }
        // Фильтры листаются вбок, поэтому последние вкладки больше не обрезаются.
        section.addView(android.widget.HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(ordersFilterContainer)
        })
        renderOrderFilters()

        ordersContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        section.addView(ordersContainer)

        // Вставляем блок перед заголовком "Мои товары".
        val statusIndex = parent.indexOfChild(productsStatus)
        val insertIndex = (statusIndex - 1).coerceAtLeast(0)
        parent.addView(section, insertIndex)
    }

    private fun renderOrderFilters() {
        val container = ordersFilterContainer ?: return
        if (!isAdded) return

        container.removeAllViews()

        // «Активные» — всё, что ещё в работе; доставленные и отменённые уходят в «Архив».
        val filters = listOf(
            "ALL" to getString(R.string.seller_filter_active),
            "PENDING" to getString(R.string.seller_filter_new),
            "PROCESSING" to getString(R.string.seller_filter_processing),
            "SHIPPED" to getString(R.string.seller_filter_shipped),
            ARCHIVE to getString(R.string.seller_filter_archive)
        )

        filters.forEach { (status, title) ->
            val button = MaterialButton(requireContext()).apply {
                text = title
                isAllCaps = false
                textSize = 13f
                minHeight = dp(36)
                minimumHeight = dp(36)
                insetTop = 0
                insetBottom = 0
                setPadding(dp(10), 0, dp(10), 0)
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (selectedOrderStatus == status)
                        themeColor(R.color.altyn_forest_green)
                    else
                        themeColor(R.color.altyn_card_border)
                )
                setTextColor(
                    if (selectedOrderStatus == status)
                        themeColor(R.color.altyn_on_forest)
                    else
                        themeColor(R.color.altyn_graphite)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(38)
                ).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    selectedOrderStatus = status
                    renderOrderFilters()
                    renderSellerOrders(orderViewModel.uiState.value.orders)
                }
            }
            container.addView(button)
        }
    }

    private fun renderSellerOrders(orders: List<Order>) {
        val container = ordersContainer ?: return
        if (!isAdded) return

        container.removeAllViews()
        renderOrderFilters()

        val archived = setOf("DELIVERED", "CANCELLED")
        val filteredOrders = when (selectedOrderStatus) {
            "ALL" -> orders.filter { it.status !in archived }
            ARCHIVE -> orders.filter { it.status in archived }
            else -> orders.filter { it.status == selectedOrderStatus }
        }.sortedByDescending { it.createdAt }

        ordersStatus?.text = when {
            orders.isEmpty() -> getString(R.string.seller_no_orders)
            selectedOrderStatus != "ALL" || filteredOrders.size != orders.size ->
                getString(R.string.seller_orders_filtered, filteredOrders.size, orders.size)
            else -> getString(R.string.seller_orders_total, orders.size)
        }

        if (filteredOrders.isEmpty()) {
            container.addView(TextView(requireContext()).apply {
                text = getString(R.string.seller_no_orders_in_filter)
                textSize = 13f
                setTextColor(themeColor(R.color.altyn_field_hint))
                setPadding(0, dp(10), 0, dp(14))
            })
            return
        }

        filteredOrders.forEach { order ->
            container.addView(createSellerOrderCard(order))
        }
    }

    private fun createSellerOrderCard(order: Order): View {
        val context = requireContext()

        val card = MaterialCardView(context).apply {
            radius = dp(16).toFloat()
            cardElevation = dp(2).toFloat()
            strokeWidth = dp(1)
            strokeColor = themeColor(R.color.altyn_card_border)
            setCardBackgroundColor(themeColor(R.color.altyn_card_white))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        val statusText = when (order.status) {
            "PENDING" -> getString(R.string.seller_status_pending)
            "PROCESSING" -> getString(R.string.seller_status_processing)
            "SHIPPED" -> getString(R.string.seller_status_handed)
            "DELIVERED" -> getString(R.string.seller_status_delivered)
            "CANCELLED" -> getString(R.string.seller_status_cancelled_by_buyer)
            else -> order.status
        }

        content.addView(TextView(context).apply {
            text = getString(R.string.seller_order_title, order.number())
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(themeColor(R.color.altyn_graphite))
        })

        content.addView(TextView(context).apply {
            text = statusText
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(
                if (order.status == "CANCELLED")
                    themeColor(R.color.altyn_warning)
                else
                    themeColor(R.color.altyn_forest_green)
            )
            setPadding(0, dp(5), 0, dp(8))
        })

        content.addView(TextView(context).apply {
            text = order.items.joinToString("\n") {
                "• ${it.name} × ${it.quantity} — ${formatMoney(it.price * it.quantity)} ₸"
            }
            textSize = 14f
            setTextColor(themeColor(R.color.altyn_graphite))
        })

        content.addView(TextView(context).apply {
            text = getString(R.string.seller_address, order.address)
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(8), 0, 0)
        })

        deliveryPaymentLine(order)?.let { line ->
            content.addView(TextView(context).apply {
                text = line
                textSize = 13f
                setTextColor(themeColor(R.color.altyn_field_hint))
                setPadding(0, dp(4), 0, 0)
            })
        }

        content.addView(TextView(context).apply {
            text = getString(R.string.seller_order_sum, formatMoney(order.total))
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(themeColor(R.color.altyn_forest_green))
            setPadding(0, dp(8), 0, dp(4))
        })

        val nextStatus = when (order.status) {
            "PENDING" -> "PROCESSING"
            "PROCESSING" -> "SHIPPED"
            "SHIPPED" -> "DELIVERED"
            else -> null
        }

        val buttonText = when (order.status) {
            "PENDING" -> getString(R.string.seller_action_accept)
            "PROCESSING" -> getString(R.string.seller_action_ship)
            "SHIPPED" -> getString(R.string.seller_action_deliver)
            else -> null
        }

        if (nextStatus != null && buttonText != null) {
            val button = MaterialButton(context).apply {
                text = buttonText
                isAllCaps = false
                setTextColor(themeColor(R.color.altyn_on_forest))
                backgroundTintList =
                    android.content.res.ColorStateList.valueOf(
                        themeColor(R.color.altyn_forest_green)
                    )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(46)
                ).apply {
                    topMargin = dp(10)
                }

                setOnClickListener {
                    val uid = currentUserId ?: return@setOnClickListener
                    isEnabled = false
                    orderViewModel.updateSellerOrderStatus(
                        sellerId = uid,
                        orderId = order.orderId,
                        newStatus = nextStatus
                    )
                }
            }
            content.addView(button)
        }

        card.setOnClickListener {
            showSellerOrderDetails(order)
        }

        card.addView(content)
        return card
    }

    private fun showSellerOrderDetails(order: Order) {
        val context = requireContext()
        val statusLabel = when (order.status) {
            "PENDING" -> getString(R.string.seller_status_pending)
            "PROCESSING" -> getString(R.string.seller_status_processing)
            "SHIPPED" -> getString(R.string.seller_status_shipped)
            "DELIVERED" -> getString(R.string.seller_status_delivered)
            "CANCELLED" -> getString(R.string.seller_status_cancelled)
            else -> order.status
        }

        val details = buildString {
            appendLine(getString(R.string.seller_detail_number, order.number()))
            appendLine(getString(R.string.seller_detail_status, statusLabel))
            appendLine()
            appendLine(getString(R.string.seller_detail_items))
            order.items.forEach { item ->
                appendLine("• ${item.name}")
                appendLine("  ${item.quantity} × ${formatMoney(item.price)} ₸")
            }
            appendLine()
            appendLine(getString(R.string.seller_detail_address))
            appendLine(order.address)
            deliveryPaymentLine(order)?.let { appendLine(it) }
            if (order.deliveryFee > 0) {
                appendLine(getString(R.string.seller_detail_delivery_fee, formatMoney(order.deliveryFee)))
            }
            appendLine()
            append(getString(R.string.seller_detail_total, formatMoney(order.total)))
        }

        AlertDialog.Builder(context)
            .setTitle(R.string.seller_order_details)
            .setMessage(details)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    /** «Доставка: Курьер · Оплата: Картой онлайн», если заказ создан с этими данными. */
    private fun deliveryPaymentLine(order: Order): String? {
        if (order.deliveryMethod.isBlank() && order.paymentMethod.isBlank()) return null
        val delivery = when (order.deliveryMethod) {
            "COURIER" -> getString(R.string.seller_delivery_courier)
            "PICKUP" -> getString(R.string.seller_delivery_pickup)
            else -> "—"
        }
        val payment = when (order.paymentMethod) {
            "CARD" -> getString(R.string.seller_payment_card)
            "CASH_ON_DELIVERY" -> getString(R.string.seller_payment_cash)
            else -> "—"
        }
        return getString(R.string.seller_order_delivery_line, delivery, payment)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun formatMoney(value: Double): String =
        "%,.0f".format(java.util.Locale.US, value).replace(',', ' ')

    private fun createProductCard(product: Product): View {
        val context = requireContext()
        val density = resources.displayMetrics.density

        fun dp(value: Int): Int = (value * density).toInt()

        val card = MaterialCardView(context).apply {
            radius = dp(16).toFloat()
            cardElevation = dp(2).toFloat()
            strokeWidth = dp(1)
            strokeColor = themeColor(R.color.altyn_card_border)
            setCardBackgroundColor(themeColor(R.color.altyn_card_white))

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        val image = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(180)
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(themeColor(R.color.altyn_card_border))
            contentDescription = getString(R.string.seller_photo_of, product.name)
        }

        ProductImageLoader.load(
            image,
            product.images.firstOrNull()
        )

        val name = TextView(context).apply {
            text = product.name
            textSize = 17f
            setTextColor(themeColor(R.color.altyn_graphite))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(12), 0, 0)
        }

        val description = TextView(context).apply {
            text = product.description.ifBlank { getString(R.string.seller_no_description) }
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(6), 0, 0)
        }

        val category = TextView(context).apply {
            text = getString(R.string.seller_category_value, SellerCategories.label(context, product.categoryId))
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(8), 0, 0)
        }

        val price = TextView(context).apply {
            text = getString(R.string.seller_price_value, formatMoney(product.price))
            textSize = 17f
            setTextColor(themeColor(R.color.altyn_forest_green))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }

        val stock = TextView(context).apply {
            text = getString(R.string.seller_in_stock_qty, product.stock)
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(4), 0, 0)
        }

        val stockWarning = TextView(context).apply {
            text = when {
                product.stock == 0 -> getString(R.string.seller_out_of_stock)
                product.stock <= 5 -> getString(R.string.seller_low_stock, product.stock)
                else -> getString(R.string.seller_in_stock)
            }
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(when {
                product.stock == 0 -> themeColor(R.color.altyn_warning)
                product.stock <= 5 -> themeColor(R.color.altyn_low_stock)
                else -> themeColor(R.color.altyn_forest_green)
            })
            setPadding(0, dp(5), 0, 0)
        }

        val status = TextView(context).apply {
            text = if (product.isActive) getString(R.string.seller_active) else getString(R.string.seller_inactive)
            textSize = 12f
            gravity = Gravity.END
            setTextColor(
                themeColor(if (product.isActive) R.color.altyn_forest_green else R.color.altyn_warning)
            )
            setPadding(0, dp(8), 0, 0)
        }

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }

        val editButton = MaterialButton(context).apply {
            text = getString(R.string.seller_edit)
            isAllCaps = false
            setTextColor(themeColor(R.color.altyn_on_forest))
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    themeColor(R.color.altyn_forest_green)
                )
            layoutParams = LinearLayout.LayoutParams(
                0,
                dp(44),
                1f
            ).apply {
                marginEnd = dp(6)
            }

            setOnClickListener {
                showEditDialog(product)
            }
        }

        val activeButton = MaterialButton(context).apply {
            text = if (product.isActive) getString(R.string.seller_deactivate) else getString(R.string.seller_activate)
            isAllCaps = false
            setTextColor(themeColor(R.color.altyn_forest_green))
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    themeColor(R.color.altyn_card_border)
                )
            layoutParams = LinearLayout.LayoutParams(
                0,
                dp(44),
                1f
            ).apply {
                marginStart = dp(6)
            }

            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle(
                        if (product.isActive) {
                            getString(R.string.seller_deactivate_q)
                        } else {
                            getString(R.string.seller_activate_q)
                        }
                    )
                    .setMessage(product.name)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.confirm) { _, _ ->
                        productViewModel.setProductActive(
                            product.productId,
                            !product.isActive
                        )
                    }
                    .show()
            }
        }

        val updateStockButton = MaterialButton(context).apply {
            text = getString(R.string.seller_change_stock)
            isAllCaps = false
            setTextColor(themeColor(R.color.altyn_forest_green))
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    themeColor(R.color.altyn_card_border)
                )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply {
                topMargin = dp(8)
            }
            setOnClickListener {
                showUpdateStockDialog(product)
            }
        }

        val deleteButton = MaterialButton(context).apply {
            text = getString(R.string.seller_delete_product)
            isAllCaps = false
            setTextColor(themeColor(R.color.altyn_warning))
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    themeColor(R.color.altyn_warning_surface)
                )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply {
                topMargin = dp(8)
            }

            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle(R.string.seller_delete_product_q)
                    .setMessage(
                        getString(R.string.seller_delete_product_text, product.name)
                    )
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        productViewModel.deleteProduct(product.productId)
                    }
                    .show()
            }
        }

        actions.addView(editButton)
        actions.addView(activeButton)

        content.addView(image)
        content.addView(name)
        content.addView(description)
        content.addView(category)
        content.addView(price)
        content.addView(stock)
        content.addView(stockWarning)
        content.addView(status)
        content.addView(actions)
        content.addView(updateStockButton)
        content.addView(deleteButton)

        card.addView(content)

        return card
    }

    private fun showUpdateStockDialog(product: Product) {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val stockInput = EditText(context).apply {
            hint = getString(R.string.seller_stock_qty)
            setText(product.stock.toString())
            android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.seller_change_stock)
            .setMessage(product.name)
            .setView(stockInput)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    val newStock = stockInput.text.toString().toIntOrNull()

                    if (newStock == null || newStock < 0) {
                        stockInput.error = getString(R.string.seller_stock_int)
                    } else {
                        productViewModel.updateStock(
                            product.productId,
                            newStock
                        )
                        dialog.dismiss()
                    }
                }
        }

        dialog.show()
    }

    private fun showEditDialog(product: Product) {
        val context = requireContext()
        val density = resources.displayMetrics.density

        fun dp(value: Int) = (value * density).toInt()

        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        fun createInput(
            hintText: String,
            value: String,
            inputType: Int
        ): EditText {
            return EditText(context).apply {
                hint = hintText
                setText(value)
                this.inputType = inputType
                maxLines = 3
                setPadding(dp(8), dp(10), dp(8), dp(10))
            }
        }

        val nameInput = createInput(
            getString(R.string.seller_name),
            product.name,
            android.text.InputType.TYPE_CLASS_TEXT
        )

        val descriptionInput = createInput(
            getString(R.string.seller_description),
            product.description,
            android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        )

        val priceInput = createInput(
            getString(R.string.seller_price),
            if (product.price % 1.0 == 0.0) product.price.toLong().toString() else product.price.toString(),
            android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        val stockInput = createInput(
            getString(R.string.seller_stock_qty),
            product.stock.toString(),
            android.text.InputType.TYPE_CLASS_NUMBER
        )

        val categoryInput = MaterialAutoCompleteTextView(context).apply {
            hint = getString(R.string.seller_category)
            setText(SellerCategories.label(context, product.categoryId), false)
            inputType = android.text.InputType.TYPE_NULL
            setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, SellerCategories.labels(context)))
            setOnClickListener { showDropDown() }
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }

        var selectedPhotoUris: List<Uri> = emptyList()
        val photosButton = MaterialButton(context).apply {
            text = getString(R.string.seller_change_photos, product.images.size)
            isAllCaps = false
            setOnClickListener {
                onEditPhotosSelected = { uris ->
                    selectedPhotoUris = uris
                    text = if (uris.isEmpty()) getString(R.string.seller_keep_photos) else getString(R.string.seller_photos_selected, uris.size)
                }
                editProductPhotosPicker.launch("image/*")
            }
        }

        form.addView(nameInput)
        form.addView(descriptionInput)
        form.addView(priceInput)
        form.addView(stockInput)
        form.addView(categoryInput)
        form.addView(photosButton)
        form.addView(TextView(context).apply {
            text = getString(R.string.specs)
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(themeColor(R.color.altyn_graphite))
            setPadding(dp(4), dp(18), 0, dp(6))
        })
        val specsEditor = SpecsEditor(context).apply { setSpecs(product.specs) }
        form.addView(specsEditor)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.seller_edit_product)
            .setView(android.widget.ScrollView(context).apply { addView(form) })
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    val name = nameInput.text.toString().trim()
                    val description =
                        descriptionInput.text.toString().trim()
                    val price = priceInput.text.toString().toDoubleOrNull()
                    val stock = stockInput.text.toString().toIntOrNull()
                    // Сохраняем код категории (beauty, home…), а не подпись на языке интерфейса
                    val category = SellerCategories.codeForLabel(context, categoryInput.text.toString()).orEmpty()

                    when {
                        name.isBlank() -> {
                            nameInput.error = getString(R.string.seller_enter_name)
                        }

                        price == null || price <= 0 -> {
                            priceInput.error = getString(R.string.seller_enter_valid_price)
                        }

                        stock == null || stock < 0 -> {
                            stockInput.error =
                                getString(R.string.seller_stock_negative)
                        }

                        category.isBlank() -> {
                            categoryInput.error = getString(R.string.seller_choose_category)
                        }

                        else -> viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                val images = if (selectedPhotoUris.isEmpty()) product.images else
                                    selectedPhotoUris.map { CloudinaryUploader.uploadImage(context, it) }
                                productViewModel.updateProduct(product.copy(
                                    name = name,
                                    description = description,
                                    price = price,
                                    stock = stock,
                                    categoryId = category,
                                    images = images,
                                    specs = specsEditor.specs()
                                ))
                                onEditPhotosSelected = null
                                dialog.dismiss()
                            } catch (error: Exception) {
                                showMessage(error.localizedMessage ?: getString(R.string.seller_photo_upload_failed))
                            }
                        }
                    }
                }
        }

        dialog.show()
    }

    private fun showMessage(raw: String) {
        // Ошибки из базы приходят по-английски — показываем понятный текст на языке интерфейса.
        val message = requireContext().friendlyError(raw)
        Toast.makeText(
            requireContext(),
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
