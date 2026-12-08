package kz.altyn.market.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.viewmodel.StoreViewModel
import kz.altyn.market.viewmodel.ShopViewModel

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

        val nameText = view.findViewById<TextView>(R.id.profile_name)
        val emailText = view.findViewById<TextView>(R.id.profile_email)
        val storeButton = view.findViewById<MaterialButton>(R.id.profile_store_button)
        val ordersButton = view.findViewById<MaterialButton>(R.id.profile_orders_button)
        val logoutButton = view.findViewById<MaterialButton>(R.id.profile_logout)
        ordersButton.text = "Мои заказы · ${shopViewModel.savedOrders().size}"

        nameText.text = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
                    ?: "Покупатель"

        emailText.text = user.email ?: ""
        val prefs = requireContext().getSharedPreferences("altyn_shopping", 0)
        val savedName = prefs.getString("profile_name", null)
        if (savedName != null) nameText.text = savedName
        nameText.setOnClickListener {
            val input = android.widget.EditText(requireContext()).apply { setText(nameText.text) }
            androidx.appcompat.app.AlertDialog.Builder(requireContext()).setTitle("Ваше имя").setView(input)
                .setPositiveButton("Сохранить") { _, _ ->
                    val value = input.text.toString().trim()
                    if (value.isNotBlank()) { prefs.edit().putString("profile_name", value).apply(); nameText.text = value }
                }.setNegativeButton("Отмена", null).show()
        }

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
            parentFragmentManager.commit { setReorderingAllowed(true); replace(R.id.fragment_container, kz.altyn.market.ui.OrdersFragment()); addToBackStack("orders") }
        }

        view.findViewById<android.view.View>(R.id.profile_about).setOnClickListener {
            parentFragmentManager.commit { replace(R.id.fragment_container, kz.altyn.market.ui.AboutFragment()); addToBackStack("about") }
        }
        view.findViewById<android.view.View>(R.id.profile_settings).setOnClickListener {
            val input = android.widget.EditText(requireContext()).apply { hint = "Адрес доставки"; setText(prefs.getString("address", "")) }
            androidx.appcompat.app.AlertDialog.Builder(requireContext()).setTitle("Настройки профиля").setMessage("Электронная почта: ${user.email ?: "не указана"}").setView(input)
                .setPositiveButton("Сохранить адрес") { _, _ -> prefs.edit().putString("address", input.text.toString().trim()).apply(); Toast.makeText(context, "Адрес сохранён", Toast.LENGTH_SHORT).show() }
                .setNegativeButton("Закрыть", null).show()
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
