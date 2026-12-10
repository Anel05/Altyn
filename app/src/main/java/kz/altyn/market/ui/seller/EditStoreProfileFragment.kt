package kz.altyn.market.ui.seller

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.core.widget.doAfterTextChanged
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
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.R
import kz.altyn.market.data.remote.CloudinaryUploader
import kz.altyn.market.data.model.Store
import kz.altyn.market.ui.ProductImageLoader
import kz.altyn.market.viewmodel.StoreViewModel

class EditStoreProfileFragment :
    Fragment(R.layout.fragment_edit_store_profile) {

    private val storeViewModel: StoreViewModel by viewModels()

    private var currentStore: Store? = null
    private var selectedLogoUri: Uri? = null
    private var selectedCoverUri: Uri? = null
    private var isSaving = false

    private lateinit var logoPreview: ImageView
    private lateinit var nameInput: TextInputEditText
    private lateinit var descriptionInput: TextInputEditText
    private lateinit var saveButton: MaterialButton
    private lateinit var logoButton: MaterialButton
    private lateinit var coverPreview: ImageView
    private lateinit var coverButton: MaterialButton
    private lateinit var accentColorLayout: TextInputLayout
    private lateinit var accentColorInput: TextInputEditText
    private lateinit var accentSwatch: View
    private lateinit var countryLayout: TextInputLayout
    private lateinit var countryInput: TextInputEditText

    private val logoPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                selectedLogoUri = uri
                logoPreview.setImageURI(uri)
            }
        }

    private val coverPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                selectedCoverUri = uri
                coverPreview.setImageURI(uri)
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        logoPreview =
            view.findViewById(R.id.edit_store_logo_preview)

        nameInput =
            view.findViewById(R.id.edit_store_name)

        descriptionInput =
            view.findViewById(R.id.edit_store_description)

        saveButton =
            view.findViewById(R.id.edit_store_save)

        logoButton =
            view.findViewById(R.id.edit_store_logo_button)

        coverPreview = view.findViewById(R.id.edit_store_cover_preview)
        coverButton = view.findViewById(R.id.edit_store_cover_button)
        accentColorLayout = view.findViewById(R.id.edit_store_accent_color_layout)
        accentColorInput = view.findViewById(R.id.edit_store_accent_color)
        accentSwatch = view.findViewById(R.id.edit_store_accent_swatch)
        countryLayout = view.findViewById(R.id.edit_store_country_layout)
        countryInput = view.findViewById(R.id.edit_store_country)

        accentColorInput.doAfterTextChanged { updateSwatch(it?.toString().orEmpty()) }

        val userId = FirebaseAuth.getInstance().currentUser?.uid

        if (userId == null) {
            parentFragmentManager.popBackStack()
            return
        }

        view.findViewById<MaterialButton>(R.id.edit_store_back)
            .setOnClickListener {
                parentFragmentManager.popBackStack()
            }

        logoButton.setOnClickListener {
            logoPicker.launch("image/*")
        }

        coverButton.setOnClickListener {
            coverPicker.launch("image/*")
        }

        saveButton.setOnClickListener {
            saveStore()
        }

        storeViewModel.loadStore(userId)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                storeViewModel.uiState.collect { state ->

                    saveButton.isEnabled = !state.isLoading
                    logoButton.isEnabled = !state.isLoading
                    coverButton.isEnabled = !state.isLoading

                    if (state.isLoading) {
                        saveButton.text = getString(R.string.seller_saving)
                    } else {
                        saveButton.text = getString(R.string.seller_save_changes)
                    }

                    state.store?.let { store ->
                        if (currentStore?.storeId != store.storeId) {
                            currentStore = store

                            nameInput.setText(store.name)
                            descriptionInput.setText(store.description)
                            accentColorInput.setText(store.accentColor)
                            countryInput.setText(store.country)

                            if (store.coverUrl.isNotBlank()) {
                                ProductImageLoader.load(
                                    coverPreview,
                                    store.coverUrl
                                )
                            }

                            if (store.logoUrl.isNotBlank()) {
                                ProductImageLoader.load(
                                    logoPreview,
                                    store.logoUrl
                                )
                            }
                        }
                    }

                    if (!state.error.isNullOrBlank()) {
                        isSaving = false
                        Toast.makeText(
                            requireContext(),
                            state.error,
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    if (state.isSuccess && isSaving) {
                        isSaving = false

                        Toast.makeText(
                            requireContext(),
                            getString(R.string.seller_profile_updated),
                            Toast.LENGTH_SHORT
                        ).show()

                        storeViewModel.resetState()
                        parentFragmentManager.popBackStack()
                    }
                }
            }
        }
    }

    private fun saveStore() {
        val store = currentStore ?: run {
            Toast.makeText(
                requireContext(),
                getString(R.string.seller_store_still_loading),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val name = nameInput.text?.toString()?.trim().orEmpty()
        val description =
            descriptionInput.text?.toString()?.trim().orEmpty()

        val accentColor = accentColorInput.text?.toString()?.trim()?.uppercase().orEmpty()
            .let { if (it.isNotEmpty() && !it.startsWith("#")) "#$it" else it }
        val country = countryInput.text?.toString()?.trim()?.uppercase().orEmpty()

        nameInput.error = null
        accentColorLayout.error = null
        countryLayout.error = null

        if (accentColor.isNotEmpty() && !HEX_COLOR.matches(accentColor)) {
            accentColorLayout.error = getString(R.string.seller_color_format)
            return
        }

        if (country.isNotEmpty() && !COUNTRY_CODE.matches(country)) {
            countryLayout.error = getString(R.string.seller_country_format)
            return
        }

        if (name.isBlank()) {
            nameInput.error = getString(R.string.seller_enter_store_name)
            return
        }

        if (name.length > 60) {
            nameInput.error = getString(R.string.seller_max_60)
            return
        }

        if (description.length > 500) {
            descriptionInput.error = getString(R.string.seller_max_500)
            return
        }

        saveButton.isEnabled = false
        logoButton.isEnabled = false
        coverButton.isEnabled = false
        isSaving = true

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val logoUrl = selectedLogoUri?.let { uri ->
                    CloudinaryUploader.uploadImage(
                        requireContext(),
                        uri
                    )
                } ?: store.logoUrl

                val coverUrl = selectedCoverUri?.let { uri ->
                    CloudinaryUploader.uploadImage(
                        requireContext(),
                        uri
                    )
                } ?: store.coverUrl

                storeViewModel.updateStore(
                    store.copy(
                        name = name,
                        description = description,
                        logoUrl = logoUrl,
                        coverUrl = coverUrl,
                        accentColor = accentColor,
                        country = country
                    )
                )
            } catch (e: Exception) {
                isSaving = false
                saveButton.isEnabled = true
                logoButton.isEnabled = true
                coverButton.isEnabled = true
                saveButton.text = getString(R.string.seller_save_changes)

                Toast.makeText(
                    requireContext(),
                    e.message ?: getString(R.string.seller_image_upload_failed),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun updateSwatch(raw: String) {
        val value = raw.trim().let { if (it.isNotEmpty() && !it.startsWith("#")) "#$it" else it }
        if (HEX_COLOR.matches(value)) {
            accentSwatch.setBackgroundColor(Color.parseColor(value))
        } else {
            accentSwatch.setBackgroundResource(R.color.altyn_card_border)
        }
    }

    private companion object {
        val HEX_COLOR = Regex("^#[0-9A-Fa-f]{6}$")
        val COUNTRY_CODE = Regex("^[A-Z]{2}$")
    }
}
