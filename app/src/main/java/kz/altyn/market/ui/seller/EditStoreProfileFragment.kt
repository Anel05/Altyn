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
    private var isSaving = false

    private lateinit var logoPreview: ImageView
    private lateinit var nameInput: TextInputEditText
    private lateinit var descriptionInput: TextInputEditText
    private lateinit var saveButton: MaterialButton
    private lateinit var logoButton: MaterialButton

    private val logoPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                selectedLogoUri = uri
                logoPreview.setImageURI(uri)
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

        saveButton.setOnClickListener {
            saveStore()
        }

        storeViewModel.loadStore(userId)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                storeViewModel.uiState.collect { state ->

                    saveButton.isEnabled = !state.isLoading
                    logoButton.isEnabled = !state.isLoading

                    if (state.isLoading) {
                        saveButton.text = "Сохранение..."
                    } else {
                        saveButton.text = "Сохранить изменения"
                    }

                    state.store?.let { store ->
                        if (currentStore?.storeId != store.storeId) {
                            currentStore = store

                            nameInput.setText(store.name)
                            descriptionInput.setText(store.description)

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
                            "Профиль магазина обновлён",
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
                "Данные магазина ещё загружаются",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val name = nameInput.text?.toString()?.trim().orEmpty()
        val description =
            descriptionInput.text?.toString()?.trim().orEmpty()

        nameInput.error = null

        if (name.isBlank()) {
            nameInput.error = "Введите название магазина"
            return
        }

        if (name.length > 60) {
            nameInput.error = "Максимум 60 символов"
            return
        }

        if (description.length > 500) {
            descriptionInput.error = "Максимум 500 символов"
            return
        }

        saveButton.isEnabled = false
        logoButton.isEnabled = false
        isSaving = true

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val logoUrl = selectedLogoUri?.let { uri ->
                    CloudinaryUploader.uploadImage(
                        requireContext(),
                        uri
                    )
                } ?: store.logoUrl

                storeViewModel.updateStore(
                    store.copy(
                        name = name,
                        description = description,
                        logoUrl = logoUrl
                    )
                )
            } catch (e: Exception) {
                isSaving = false
                saveButton.isEnabled = true
                logoButton.isEnabled = true
                saveButton.text = "Сохранить изменения"

                Toast.makeText(
                    requireContext(),
                    e.message ?: "Не удалось загрузить логотип",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
