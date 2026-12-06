package kz.altyn.market.ui.seller

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.model.Product
import kz.altyn.market.ui.ProductImageLoader
import kz.altyn.market.viewmodel.ProductViewModel
import kz.altyn.market.viewmodel.StoreViewModel

class SellerStudioFragment : Fragment(R.layout.fragment_seller_studio) {

    private val storeViewModel: StoreViewModel by viewModels()
    private val productViewModel: ProductViewModel by viewModels()

    private var currentUserId: String? = null
    private var productsContainer: LinearLayout? = null
    private var productsStatus: TextView? = null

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
    }

    override fun onResume() {
        super.onResume()

        currentUserId?.let { uid ->
            storeViewModel.loadStore(uid)
            productViewModel.loadSellerProducts(uid)
        }
    }

    private fun createProductCard(product: Product): View {
        val context = requireContext()
        val density = resources.displayMetrics.density

        fun dp(value: Int): Int = (value * density).toInt()

        val card = MaterialCardView(context).apply {
            radius = dp(16).toFloat()
            cardElevation = dp(2).toFloat()
            strokeWidth = dp(1)
            strokeColor = Color.parseColor("#E7E2D8")
            setCardBackgroundColor(Color.WHITE)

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
            setBackgroundColor(Color.parseColor("#E7E2D8"))
            contentDescription = "Фотография ${product.name}"
        }

        ProductImageLoader.load(
            image,
            product.images.firstOrNull()
        )

        val name = TextView(context).apply {
            text = product.name
            textSize = 17f
            setTextColor(Color.parseColor("#263D30"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(12), 0, 0)
        }

        val description = TextView(context).apply {
            text = product.description.ifBlank { "Описание отсутствует" }
            textSize = 13f
            setTextColor(Color.parseColor("#77776F"))
            setPadding(0, dp(6), 0, 0)
        }

        val category = TextView(context).apply {
            text = "Категория: ${product.categoryId}"
            textSize = 13f
            setTextColor(Color.parseColor("#77776F"))
            setPadding(0, dp(8), 0, 0)
        }

        val price = TextView(context).apply {
            text = "${product.price} ₸"
            textSize = 17f
            setTextColor(Color.parseColor("#1F4D3A"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }

        val stock = TextView(context).apply {
            text = "На складе: ${product.stock} шт."
            textSize = 13f
            setTextColor(Color.parseColor("#77776F"))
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
            setTextColor(
                Color.parseColor(
                    when {
                        product.stock == 0 -> "#A05252"
                        product.stock <= 5 -> "#B7791F"
                        else -> "#1F4D3A"
                    }
                )
            )
            setPadding(0, dp(5), 0, 0)
        }

        val status = TextView(context).apply {
            text = if (product.isActive) "Активен" else "Неактивен"
            textSize = 12f
            gravity = Gravity.END
            setTextColor(
                Color.parseColor(
                    if (product.isActive) "#1F4D3A" else "#A05252"
                )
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
            setTextColor(Color.WHITE)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor("#1F4D3A")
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
            setTextColor(Color.parseColor("#1F4D3A"))
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor("#E7E2D8")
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
            setTextColor(Color.parseColor("#1F4D3A"))
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor("#E7E2D8")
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
            setTextColor(Color.parseColor("#A05252"))
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor("#F5E8E5")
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

        val categoryInput = createInput(
            "Категория",
            product.categoryId,
            android.text.InputType.TYPE_CLASS_TEXT
        )

        form.addView(nameInput)
        form.addView(descriptionInput)
        form.addView(priceInput)
        form.addView(stockInput)
        form.addView(categoryInput)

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

                        else -> {
                            productViewModel.updateProduct(
                                product.copy(
                                    name = name,
                                    description = description,
                                    price = price,
                                    stock = stock,
                                    categoryId = category
                                )
                            )
                            dialog.dismiss()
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
