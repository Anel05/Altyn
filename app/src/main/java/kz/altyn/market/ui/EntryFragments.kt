package kz.altyn.market.ui

import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.viewmodel.AuthViewModel

class SplashFragment : Fragment(R.layout.fragment_splash)

class OnboardingFragment : Fragment(R.layout.fragment_onboarding) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = activity as? MainActivity ?: return

        view.findViewById<MaterialButton>(R.id.start_shopping)
            .setOnClickListener { host.finishOnboarding() }

        view.findViewById<MaterialButton>(R.id.skip_onboarding)
            .setOnClickListener { host.finishOnboarding() }

        view.findViewById<TextView>(R.id.open_login)
            .setOnClickListener { host.openAuth(AuthFragment.MODE_LOGIN) }
    }
}

class AuthFragment : Fragment(R.layout.fragment_auth) {

    private var mode: String = MODE_LOGIN

    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = arguments?.getString(ARG_MODE) ?: MODE_LOGIN
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = activity as? MainActivity ?: return

        val title = view.findViewById<TextView>(R.id.auth_title)
        val subtitle = view.findViewById<TextView>(R.id.auth_subtitle)

        val nameField = view.findViewById<TextInputLayout>(R.id.auth_name_field)
        val passwordField = view.findViewById<TextInputLayout>(R.id.auth_password_field)

        val forgot = view.findViewById<TextView>(R.id.auth_forgot)
        val switch = view.findViewById<TextView>(R.id.auth_switch)
        val submit = view.findViewById<MaterialButton>(R.id.auth_submit)
        val message = view.findViewById<TextView>(R.id.auth_message)

        val nameEdit = view.findViewById<TextInputEditText>(R.id.auth_name)
        val emailEdit = view.findViewById<TextInputEditText>(R.id.auth_email)
        val passwordEdit = view.findViewById<TextInputEditText>(R.id.auth_password)

        fun configure(nextMode: String) {
            mode = nextMode
            authViewModel.resetState()

            message.text = ""
            emailEdit.error = null
            passwordEdit.error = null
            nameEdit.error = null

            nameField.visibility =
                if (mode == MODE_REGISTER) View.VISIBLE else View.GONE

            passwordField.visibility =
                if (mode == MODE_FORGOT) View.GONE else View.VISIBLE

            forgot.visibility =
                if (mode == MODE_LOGIN) View.VISIBLE else View.GONE

            switch.visibility =
                if (mode == MODE_FORGOT) View.GONE else View.VISIBLE

            when (mode) {
                MODE_REGISTER -> {
                    title.text = "Создайте аккаунт"
                    subtitle.text =
                        "Сохраняйте любимые находки и оформляйте покупки."
                    submit.text = "Зарегистрироваться"
                    switch.text = "Уже есть аккаунт?  Войти"
                }

                MODE_FORGOT -> {
                    title.text = "Восстановление"
                    subtitle.text =
                        "Укажите почту, и мы отправим ссылку для восстановления."
                    submit.text = "Продолжить"
                }

                else -> {
                    title.text = "С возвращением"
                    subtitle.text =
                        "Войдите, чтобы продолжить покупки."
                    submit.text = "Войти"
                    switch.text = "Нет аккаунта?  Создать"
                }
            }
        }

        configure(mode)

        view.findViewById<TextView>(R.id.auth_back)
            .setOnClickListener { host.closeAuth() }

        forgot.setOnClickListener {
            configure(MODE_FORGOT)
        }

        switch.setOnClickListener {
            configure(
                if (mode == MODE_REGISTER) MODE_LOGIN
                else MODE_REGISTER
            )
        }

        submit.setOnClickListener {
            message.text = ""

            val email = emailEdit.text?.toString()?.trim().orEmpty()
            val password = passwordEdit.text?.toString().orEmpty()
            val name = nameEdit.text?.toString()?.trim().orEmpty()

            if (email.isBlank() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                emailEdit.error = "Введите корректную почту"
                return@setOnClickListener
            }

            if (mode == MODE_REGISTER && name.isBlank()) {
                nameEdit.error = "Введите имя"
                return@setOnClickListener
            }

            if (mode != MODE_FORGOT && password.length < 6) {
                passwordEdit.error = "Минимум 6 символов"
                return@setOnClickListener
            }

            when (mode) {
                MODE_REGISTER -> {
                    authViewModel.register(
                        name = name,
                        email = email,
                        password = password,
                        role = "BUYER"
                    )
                }

                MODE_FORGOT -> {
                    authViewModel.resetPassword(email)
                }

                else -> {
                    authViewModel.login(email, password)
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                authViewModel.uiState.collect { state ->

                    submit.isEnabled = !state.isLoading

                    if (state.isLoading) {
                        submit.text = "Подождите..."
                    } else {
                        submit.text = when (mode) {
                            MODE_REGISTER -> "Зарегистрироваться"
                            MODE_FORGOT -> "Продолжить"
                            else -> "Войти"
                        }
                    }

                    state.error?.let {
                        message.text = it
                    }

                    if (!state.error.isNullOrBlank()) {
                        message.text = state.error
                    } else if (!state.message.isNullOrBlank()) {
                        message.text = state.message
                    }

                    if (state.isLoggedIn) {
                        Toast.makeText(
                            requireContext(),
                            "Добро пожаловать!",
                            Toast.LENGTH_SHORT
                        ).show()

                        host.closeAuth(signedIn = true)
                    }
                }
            }
        }
    }

    companion object {
        const val MODE_LOGIN = "login"
        const val MODE_REGISTER = "register"
        const val MODE_FORGOT = "forgot"

        private const val ARG_MODE = "mode"

        fun newInstance(mode: String) =
            AuthFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_MODE, mode)
                }
            }
    }
}
