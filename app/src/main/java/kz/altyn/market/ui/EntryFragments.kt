package kz.altyn.market.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import kz.altyn.market.MainActivity
import kz.altyn.market.R

class SplashFragment : Fragment(R.layout.fragment_splash)

class OnboardingFragment : Fragment(R.layout.fragment_onboarding) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = activity as? MainActivity ?: return
        view.findViewById<MaterialButton>(R.id.start_shopping).setOnClickListener { host.finishOnboarding() }
        view.findViewById<MaterialButton>(R.id.skip_onboarding).setOnClickListener { host.finishOnboarding() }
        view.findViewById<TextView>(R.id.open_login).setOnClickListener { host.openAuth(AuthFragment.MODE_LOGIN) }
    }
}

class AuthFragment : Fragment(R.layout.fragment_auth) {
    private var mode: String = MODE_LOGIN

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = arguments?.getString(ARG_MODE) ?: MODE_LOGIN
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = activity as? MainActivity ?: return
        val title = view.findViewById<TextView>(R.id.auth_title)
        val subtitle = view.findViewById<TextView>(R.id.auth_subtitle)
        val nameField = view.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.auth_name_field)
        val passwordField = view.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.auth_password_field)
        val forgot = view.findViewById<TextView>(R.id.auth_forgot)
        val switch = view.findViewById<TextView>(R.id.auth_switch)
        val submit = view.findViewById<MaterialButton>(R.id.auth_submit)
        val message = view.findViewById<TextView>(R.id.auth_message)
        val nameEdit = view.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.auth_name)
        val emailEdit = view.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.auth_email)
        val passwordEdit = view.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.auth_password)

        fun configure(nextMode: String) {
            mode = nextMode
            message.text = ""
            nameField.visibility = if (mode == MODE_REGISTER) View.VISIBLE else View.GONE
            passwordField.visibility = if (mode == MODE_FORGOT) View.GONE else View.VISIBLE
            forgot.visibility = if (mode == MODE_LOGIN) View.VISIBLE else View.GONE
            switch.visibility = if (mode == MODE_FORGOT) View.GONE else View.VISIBLE
            when (mode) {
                MODE_REGISTER -> {
                    title.text = "Создайте аккаунт"
                    subtitle.text = "Сохраняйте любимые находки и оформляйте покупки."
                    submit.text = "Зарегистрироваться"
                    switch.text = "Уже есть аккаунт?  Войти"
                }
                MODE_FORGOT -> {
                    title.text = "Восстановление"
                    subtitle.text = "Укажите почту, и мы подскажем следующий шаг."
                    submit.text = "Продолжить"
                }
                else -> {
                    title.text = "С возвращением"
                    subtitle.text = "Войдите, чтобы продолжить покупки."
                    submit.text = "Войти"
                    switch.text = "Нет аккаунта?  Создать"
                }
            }
        }

        configure(mode)
        view.findViewById<TextView>(R.id.auth_back).setOnClickListener { host.closeAuth() }
        forgot.setOnClickListener { configure(MODE_FORGOT) }
        switch.setOnClickListener {
            configure(if (mode == MODE_REGISTER) MODE_LOGIN else MODE_REGISTER)
        }
        submit.setOnClickListener {
            message.text = ""
            val email = emailEdit.text?.toString()?.trim().orEmpty()
            val password = passwordEdit.text?.toString().orEmpty()
            when {
                email.isBlank() || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                    emailEdit.error = "Введите корректную почту"
                }
                mode == MODE_FORGOT -> message.text = "Интерфейс восстановления готов к подключению сервиса."
                mode == MODE_REGISTER && nameEdit.text.isNullOrBlank() -> nameEdit.error = "Введите имя"
                mode != MODE_FORGOT && password.length < 6 -> passwordEdit.error = "Минимум 6 символов"
                else -> {
                    android.widget.Toast.makeText(requireContext(), "Демо-вход · интерфейс без сервера", android.widget.Toast.LENGTH_SHORT).show()
                    host.closeAuth(signedIn = true)
                }
            }
        }
    }

    companion object {
        const val MODE_LOGIN = "login"
        const val MODE_REGISTER = "register"
        const val MODE_FORGOT = "forgot"
        private const val ARG_MODE = "mode"

        fun newInstance(mode: String) = AuthFragment().apply {
            arguments = Bundle().apply { putString(ARG_MODE, mode) }
        }
    }
}
