package kz.altyn.market.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.viewmodel.StoreViewModel

class ProfileFragment : Fragment(R.layout.fragment_profile) {

    private val storeViewModel: StoreViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val host = activity as? MainActivity ?: return
        val user = FirebaseAuth.getInstance().currentUser

        if (user == null) {
            host.openAuth()
            return
        }

        val nameText = view.findViewById<TextView>(R.id.profile_name)
        val emailText = view.findViewById<TextView>(R.id.profile_email)
        val storeButton = view.findViewById<MaterialButton>(R.id.profile_store_button)
        val ordersButton = view.findViewById<MaterialButton>(R.id.profile_orders_button)
        val logoutButton = view.findViewById<MaterialButton>(R.id.profile_logout)

        nameText.text = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
                    ?: "Покупатель"

        emailText.text = user.email ?: ""

        storeViewModel.loadStore(user.uid)

        storeButton.setOnClickListener {
            val store = storeViewModel.uiState.value.store

            if (store != null) {
                openSellerStudio()
            } else {
                openCreateStore()
            }
        }

        ordersButton.setOnClickListener {
            Toast.makeText(
                requireContext(),
                "История заказов будет подключена следующим этапом",
                Toast.LENGTH_SHORT
            ).show()
        }

        logoutButton.setOnClickListener {
            FirebaseAuth.getInstance().signOut()
            Toast.makeText(
                requireContext(),
                "Вы вышли из аккаунта",
                Toast.LENGTH_SHORT
            ).show()
            host.navigateToTab(R.id.nav_home)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                storeViewModel.uiState.collect { state ->

                    storeButton.isEnabled = !state.isLoading

                    storeButton.text = when {
                        state.isLoading -> "Проверяем магазин..."
                        state.store != null -> "Открыть Seller Studio"
                        else -> "Открыть магазин"
                    }

                    if (!state.error.isNullOrBlank()) {
                        Toast.makeText(
                            requireContext(),
                            state.error,
                            Toast.LENGTH_LONG
                        ).show()
                        storeViewModel.resetState()
                    }
                }
            }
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
}
