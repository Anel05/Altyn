package kz.altyn.market.ui.seller

import android.os.Bundle
import kz.altyn.market.ui.friendlyError
import android.view.View
import android.widget.Toast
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
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.model.Store
import kz.altyn.market.viewmodel.StoreViewModel

class CreateStoreFragment : Fragment(R.layout.fragment_create_store) {

    private val storeViewModel: StoreViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val nameLayout = view.findViewById<TextInputLayout>(R.id.create_store_name_layout)
        val nameEdit = view.findViewById<TextInputEditText>(R.id.create_store_name)
        val descriptionEdit =
            view.findViewById<TextInputEditText>(R.id.create_store_description)

        val createButton =
            view.findViewById<MaterialButton>(R.id.create_store_button)

        val backButton =
            view.findViewById<MaterialButton>(R.id.create_store_back)

        val user = FirebaseAuth.getInstance().currentUser

        if (user == null) {
            (activity as? MainActivity)?.openAuth()
            return
        }

        backButton.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        createButton.setOnClickListener {
            val name = nameEdit.text?.toString()?.trim().orEmpty()
            val description = descriptionEdit.text?.toString()?.trim().orEmpty()

            nameLayout.error = null

            if (name.isBlank()) {
                nameLayout.error = getString(R.string.seller_enter_store_name)
                return@setOnClickListener
            }

            if (name.length > 60) {
                nameLayout.error = getString(R.string.seller_max_60)
                return@setOnClickListener
            }

            storeViewModel.createStore(
                Store(
                    storeId = user.uid,
                    ownerId = user.uid,
                    name = name,
                    description = description
                )
            )
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                storeViewModel.uiState.collect { state ->

                    createButton.isEnabled = !state.isLoading
                    createButton.text = if (state.isLoading) {
                        getString(R.string.seller_creating)
                    } else {
                        getString(R.string.seller_create_button)
                    }

                    if (!state.error.isNullOrBlank()) {
                        Toast.makeText(
                            requireContext(),
                            requireContext().friendlyError(state.error),
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    if (state.isSuccess && state.store != null) {
                        Toast.makeText(
                            requireContext(),
                            getString(R.string.seller_store_created),
                            Toast.LENGTH_SHORT
                        ).show()

                        (activity as? MainActivity)?.openSellerStudio()
                    }
                }
            }
        }
    }
}
