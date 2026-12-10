package kz.altyn.market.ui.seller

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.R
import kz.altyn.market.data.model.Product
import kz.altyn.market.data.remote.CloudinaryUploader
import android.widget.ArrayAdapter
import androidx.fragment.app.activityViewModels
import kz.altyn.market.viewmodel.ShopViewModel
import kz.altyn.market.viewmodel.ProductViewModel

class AddProductFragment : Fragment(R.layout.fragment_add_product) {

    private val productViewModel: ProductViewModel by viewModels()
    private val shopViewModel: ShopViewModel by activityViewModels()

    private var selectedImageUris: List<Uri> = emptyList()

    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            if (uris.isNotEmpty()) {
                selectedImageUris = uris
                view?.findViewById<ImageView>(
                    R.id.product_image_preview
                )?.setImageURI(uris.first())
                view?.findViewById<MaterialButton>(R.id.select_product_image_button)?.text =
                    getString(R.string.seller_photos_selected, uris.size)
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val nameInput =
            view.findViewById<TextInputEditText>(R.id.product_name_input)

        val descriptionInput =
            view.findViewById<TextInputEditText>(R.id.product_description_input)

        val priceInput =
            view.findViewById<TextInputEditText>(R.id.product_price_input)

        val stockInput =
            view.findViewById<TextInputEditText>(R.id.product_stock_input)

        val categoryInput =
            view.findViewById<MaterialAutoCompleteTextView>(R.id.product_category_input)

        // Показываем категории на языке интерфейса, а сохраняем код (beauty, home…)
        val availableCategories = SellerCategories.labels(requireContext())
        categoryInput.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, availableCategories))
        categoryInput.setOnClickListener { categoryInput.showDropDown() }

        val saveButton =
            view.findViewById<MaterialButton>(R.id.save_product_button)

        val selectImageButton =
            view.findViewById<MaterialButton>(
                R.id.select_product_image_button
            )

        selectImageButton.setOnClickListener {
            imagePicker.launch("image/*")
        }

        view.findViewById<MaterialButton>(R.id.add_product_back)
            .setOnClickListener {
                parentFragmentManager.popBackStack()
            }

        saveButton.setOnClickListener {
            val name = nameInput.text?.toString()?.trim().orEmpty()
            val description =
                descriptionInput.text?.toString()?.trim().orEmpty()
            val priceText = priceInput.text?.toString()?.trim().orEmpty()
            val stockText = stockInput.text?.toString()?.trim().orEmpty()
            val category = SellerCategories.codeForLabel(
                requireContext(),
                categoryInput.text?.toString().orEmpty()
            ).orEmpty()

            val price = priceText.toDoubleOrNull()
            val stock = stockText.toIntOrNull()

            when {
                name.isBlank() -> {
                    nameInput.error = getString(R.string.seller_enter_name)
                    return@setOnClickListener
                }

                price == null || price <= 0 -> {
                    priceInput.error = getString(R.string.seller_enter_valid_price)
                    return@setOnClickListener
                }

                stock == null || stock < 0 -> {
                    stockInput.error = getString(R.string.seller_enter_valid_stock)
                    return@setOnClickListener
                }

                category.isBlank() -> {
                    categoryInput.error = getString(R.string.seller_choose_category)
                    return@setOnClickListener
                }
            }

            val uid = FirebaseAuth.getInstance().currentUser?.uid

            if (uid == null) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.seller_sign_in_required),
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            saveButton.isEnabled = false
            selectImageButton.isEnabled = false

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val imageUrls = selectedImageUris.map { uri ->
                        CloudinaryUploader.uploadImage(requireContext(), uri)
                    }

                    productViewModel.addProduct(
                        Product(
                            sellerId = uid,
                            storeId = uid,
                            name = name,
                            description = description,
                            price = price,
                            stock = stock,
                            categoryId = category,
                            images = imageUrls,
                            isActive = true
                        )
                    )
                } catch (e: Exception) {
                    saveButton.isEnabled = true
                    selectImageButton.isEnabled = true

                    Toast.makeText(
                        requireContext(),
                        e.message ?: getString(R.string.seller_image_upload_failed),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                productViewModel.uiState.collect { state ->
                    saveButton.isEnabled = !state.isLoading
                    selectImageButton.isEnabled = !state.isLoading

                    if (state.isSuccess) {
                        shopViewModel.loadProducts()
                        Toast.makeText(
                            requireContext(),
                            getString(R.string.seller_product_added),
                            Toast.LENGTH_SHORT
                        ).show()

                        productViewModel.resetSuccess()
                        parentFragmentManager.popBackStack()
                    }

                    if (!state.error.isNullOrBlank()) {
                        Toast.makeText(
                            requireContext(),
                            state.error,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }
}
