package kz.altyn.market.ui.seller

import android.graphics.Color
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
import kz.altyn.market.viewmodel.ProductViewModel
import kz.altyn.market.viewmodel.StoreViewModel
import kz.altyn.market.viewmodel.ShopViewModel
import kz.altyn.market.viewmodel.OrderViewModel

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
                        storeName.text = "Загрузка магазина..."
                    }

                    state.store?.let { store ->
                        storeName.text = store.name

                        storeDescription.text =
                            store.description.ifBlank {
                                "Описание магазина пока не добавлено"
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
                            productsStatus?.text = "Обновление товаров..."
                        }

                        !state.error.isNullOrBlank() -> {
                            productsStatus?.text = state.error
                            showMessage(state.error)
                        }

                        state.products.isEmpty() -> {
                            productsStatus?.text = "У вас пока нет товаров"
                            productsContainer?.removeAllViews()
                        }

                        else -> {
                            productsStatus?.text =
                                "Всего товаров: ${state.products.size}"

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
                            ordersStatus?.text = "Загрузка заказов..."
                        }

                        !state.error.isNullOrBlank() -> {
                            ordersStatus?.text = state.error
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
            text = "Заказы магазина"
            textSize = 22f
            setTextColor(themeColor(R.color.altyn_graphite))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        ordersStatus = TextView(context).apply {
            text = "Загрузка заказов..."
            textSize = 14f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(8), 0, dp(8))
        }
        section.addView(ordersStatus)

        ordersFilterContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(10))
        }
        section.addView(ordersFilterContainer)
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

        val filters = listOf(
            "ALL" to "Все",
            "PENDING" to "Новые",
            "PROCESSING" to "Собираются",
            "SHIPPED" to "В пути",
            "DELIVERED" to "Доставлены",
            "CANCELLED" to "Отменены"
        )

        filters.forEach { (status, title) ->
            val button = MaterialButton(requireContext()).apply {
                text = title
                isAllCaps = false
                textSize = 11f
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

        val filteredOrders = if (selectedOrderStatus == "ALL") {
            orders
        } else {
            orders.filter { it.status == selectedOrderStatus }
        }.sortedByDescending { it.createdAt }

        ordersStatus?.text = when {
            orders.isEmpty() -> "Пока нет заказов с товарами вашего магазина"
            selectedOrderStatus != "ALL" ->
                "${filteredOrders.size} из ${orders.size} заказов"
            else -> "Всего заказов: ${orders.size}"
        }

        if (filteredOrders.isEmpty()) {
            container.addView(TextView(requireContext()).apply {
                text = "Заказов в этой категории нет"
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
            "PENDING" -> "Ожидает подтверждения"
            "PROCESSING" -> "Собирается"
            "SHIPPED" -> "Передан в доставку"
            "DELIVERED" -> "Доставлен"
            "CANCELLED" -> "Отменён покупателем"
            else -> order.status
        }

        content.addView(TextView(context).apply {
            text = "Заказ ${order.orderId.take(10)}"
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
            text = "Адрес: ${order.address}"
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(8), 0, 0)
        })

        content.addView(TextView(context).apply {
            text = "Сумма заказа: ${formatMoney(order.total)} ₸"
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
            "PENDING" -> "Принять заказ"
            "PROCESSING" -> "Передать в доставку"
            "SHIPPED" -> "Отметить доставленным"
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
            "PENDING" -> "Ожидает подтверждения"
            "PROCESSING" -> "Собирается"
            "SHIPPED" -> "В пути"
            "DELIVERED" -> "Доставлен"
            "CANCELLED" -> "Отменён"
            else -> order.status
        }

        val details = buildString {
            appendLine("Номер: ${order.orderId}")
            appendLine("Статус: $statusLabel")
            appendLine()
            appendLine("Товары:")
            order.items.forEach { item ->
                appendLine("• ${item.name}")
                appendLine("  ${item.quantity} × ${formatMoney(item.price)} ₸")
            }
            appendLine()
            appendLine("Адрес доставки:")
            appendLine(order.address)
            appendLine()
            append("Итого: ${formatMoney(order.total)} ₸")
        }

        AlertDialog.Builder(context)
            .setTitle("Детали заказа")
            .setMessage(details)
            .setPositiveButton("Закрыть", null)
            .show()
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
            contentDescription = "Фотография ${product.name}"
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
            text = product.description.ifBlank { "Описание отсутствует" }
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(6), 0, 0)
        }

        val category = TextView(context).apply {
            text = "Категория: ${product.categoryId}"
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(8), 0, 0)
        }

        val price = TextView(context).apply {
            text = "${product.price} ₸"
            textSize = 17f
            setTextColor(themeColor(R.color.altyn_forest_green))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }

        val stock = TextView(context).apply {
            text = "На складе: ${product.stock} шт."
            textSize = 13f
            setTextColor(themeColor(R.color.altyn_field_hint))
            setPadding(0, dp(4), 0, 0)
        }

        val stockWarning = TextView(context).apply {
            text = when {
                product.stock == 0 -> "Нет в наличии"
                product.stock <= 5 -> "Заканчивается — осталось ${product.stock} шт."
                else -> "В наличии"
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
            text = if (product.isActive) "Активен" else "Неактивен"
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
            text = "Изменить"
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
            text = if (product.isActive) "Снять" else "Активировать"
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
                            "Деактивировать товар?"
                        } else {
                            "Активировать товар?"
                        }
                    )
                    .setMessage(product.name)
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Подтвердить") { _, _ ->
                        productViewModel.setProductActive(
                            product.productId,
                            !product.isActive
                        )
                    }
                    .show()
            }
        }

        val updateStockButton = MaterialButton(context).apply {
            text = "Изменить остаток"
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
            text = "Удалить товар"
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
                    .setTitle("Удалить товар?")
                    .setMessage(
                        "Товар «${product.name}» будет удалён из магазина. " +
                                "Это действие нельзя отменить."
                    )
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Удалить") { _, _ ->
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
            hint = "Количество на складе"
            setText(product.stock.toString())
            android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle("Изменить остаток")
            .setMessage(product.name)
            .setView(stockInput)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    val newStock = stockInput.text.toString().toIntOrNull()

                    if (newStock == null || newStock < 0) {
                        stockInput.error = "Введите целое число не меньше 0"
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
            "Название",
            product.name,
            android.text.InputType.TYPE_CLASS_TEXT
        )

        val descriptionInput = createInput(
            "Описание",
            product.description,
            android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        )

        val priceInput = createInput(
            "Цена",
            product.price.toString(),
            android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        val stockInput = createInput(
            "Количество на складе",
            product.stock.toString(),
            android.text.InputType.TYPE_CLASS_NUMBER
        )

        val categoryInput = MaterialAutoCompleteTextView(context).apply {
            hint = "Категория"
            setText(product.categoryId, false)
            inputType = android.text.InputType.TYPE_NULL
            setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, kz.altyn.market.data.ShopData.categories.map { it.first }))
            setOnClickListener { showDropDown() }
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }

        var selectedPhotoUris: List<Uri> = emptyList()
        val photosButton = MaterialButton(context).apply {
            text = "Изменить фото (${product.images.size})"
            isAllCaps = false
            setOnClickListener {
                onEditPhotosSelected = { uris ->
                    selectedPhotoUris = uris
                    text = if (uris.isEmpty()) "Оставить текущие фото" else "Выбрано фото: ${uris.size}"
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

        val dialog = AlertDialog.Builder(context)
            .setTitle("Редактировать товар")
            .setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    val name = nameInput.text.toString().trim()
                    val description =
                        descriptionInput.text.toString().trim()
                    val price = priceInput.text.toString().toDoubleOrNull()
                    val stock = stockInput.text.toString().toIntOrNull()
                    val category = categoryInput.text.toString().trim()

                    when {
                        name.isBlank() -> {
                            nameInput.error = "Введите название"
                        }

                        price == null || price <= 0 -> {
                            priceInput.error = "Введите корректную цену"
                        }

                        stock == null || stock < 0 -> {
                            stockInput.error =
                                "Количество не может быть отрицательным"
                        }

                        category.isBlank() -> {
                            categoryInput.error = "Укажите категорию"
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
                                    images = images
                                ))
                                onEditPhotosSelected = null
                                dialog.dismiss()
                            } catch (error: Exception) {
                                showMessage(error.localizedMessage ?: "Не удалось загрузить фото")
                            }
                        }
                    }
                }
        }

        dialog.show()
    }

    private fun showMessage(message: String) {
        Toast.makeText(
            requireContext(),
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
