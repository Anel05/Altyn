package kz.altyn.market.ui

import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import kz.altyn.market.R
import java.util.Locale

/*
 * Общие мелочи витрины магазина: страна, фирменный цвет, галочка «проверенный бренд».
 * Данные приходят из ShopProduct.store* (их заполняет ShopViewModel).
 */

/** Флаг страны по ISO-коду: "KZ" → 🇰🇿. Пустая строка, если код некорректный. */
fun countryFlag(code: String): String {
    val iso = code.trim().uppercase(Locale.ROOT)
    if (iso.length != 2 || iso.any { it !in 'A'..'Z' }) return ""
    return iso.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

/** «🇰🇿 Казахстан» на языке интерфейса; пусто, если страна не указана. */
fun countryLabel(context: Context, code: String): String {
    val flag = countryFlag(code)
    if (flag.isEmpty()) return ""
    val name = Locale("", code.trim().uppercase(Locale.ROOT))
        .getDisplayCountry(context.resources.configuration.locales[0])
    return if (name.isBlank()) flag else "$flag $name"
}

/** Фирменный цвет магазина (#RRGGBB) или null, если не задан или записан неверно. */
fun accentColorOrNull(hex: String): Int? =
    hex.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Color.parseColor(it) }.getOrNull() }

/** Золотая галочка после названия бренда (только для проверенных). */
fun TextView.setVerifiedBadge(verified: Boolean) {
    if (!verified) {
        setCompoundDrawablesRelative(null, null, null, null)
        return
    }
    val size = (textSize * 1.05f).toInt()
    val badge = ContextCompat.getDrawable(context, R.drawable.ic_fill_verified)?.mutate()?.apply {
        setBounds(0, 0, size, size)
    }
    setCompoundDrawablesRelative(null, null, badge, null)
    compoundDrawablePadding = (4 * resources.displayMetrics.density).toInt()
    contentDescription = "$text, ${context.getString(R.string.verified_brand)}"
}

/**
 * Понятный номер заказа для людей: «AL-251210-4821» — дата заказа и 4 цифры из ID документа.
 * Считается одинаково у покупателя и продавца, в базе ничего менять не нужно.
 */
fun orderNumber(orderId: String, createdAt: Long): String {
    val date = java.text.SimpleDateFormat("yyMMdd", Locale.ROOT).format(java.util.Date(createdAt))
    val digits = (orderId.hashCode().toLong() and 0x7fffffffL) % 10000
    return "AL-$date-" + digits.toString().padStart(4, '0')
}

fun kz.altyn.market.data.model.Order.number(): String = orderNumber(orderId, createdAt)

// ---------- Доставка ----------

/** Курьер стоит 1 500 ₸; при заказе от 10 000 ₸ — бесплатно. Самовывоз всегда бесплатный. */
const val COURIER_FEE_TENGE = 1500L
const val FREE_COURIER_FROM_TENGE = 10_000L

fun courierFee(itemsTotal: Long): Long = if (itemsTotal >= FREE_COURIER_FROM_TENGE) 0L else COURIER_FEE_TENGE

// ---------- Личные данные на телефоне ----------

/**
 * Ключ настроек, свой у каждого аккаунта: «demo_cards_<uid>» (гость — «_guest»).
 * Так на одном телефоне разные пользователи не видят карты и адреса друг друга.
 */
fun userKey(base: String): String =
    "${base}_${com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "guest"}"

/** Сохранённый адрес доставки текущего пользователя. */
const val KEY_ADDRESS = "address"

// ---------- Понятные ошибки ----------

/**
 * Текст ошибки для пользователя на языке интерфейса. Ошибки из Firebase и репозиториев
 * приходят по-английски («Not enough stock…», «PERMISSION_DENIED») — переводим известные,
 * остальное заменяем общим сообщением fallback (русский текст оставляем, если язык русский).
 */
fun Context.friendlyError(raw: String?, fallbackRes: Int = R.string.err_generic): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return getString(fallbackRes)
    val t = text.lowercase()
    val res = when {
        "stock" in t || "недостаточно товара" in t -> R.string.err_stock
        "already reviewed" in t -> R.string.err_review_twice
        "only delivered" in t || "delivered orders" in t -> R.string.err_review_not_delivered
        "already in use" in t -> R.string.err_email_in_use
        "credential" in t || "password is invalid" in t || "no user record" in t || "invalid_login" in t -> R.string.err_credentials
        "badly formatted" in t -> R.string.auth_bad_email
        "at least 6" in t || "weak_password" in t || "weak password" in t -> R.string.auth_min_password
        "5 мб" in t || "5 mb" in t -> R.string.err_image_size
        "jpg, png" in t -> R.string.err_image_type
        "permission" in t -> R.string.err_permission
        "not authenticated" in t || "войдите" in t || "sign in" in t -> R.string.err_sign_in
        "unavailable" in t || "unable to resolve host" in t || "network" in t || "timeout" in t || "failed to connect" in t -> R.string.err_network
        "корзина пуста" in t || "cart is empty" in t -> R.string.err_cart_empty
        else -> null
    }
    if (res != null) return getString(res)
    val russianUi = resources.configuration.locales[0].language == "ru"
    return if (russianUi && text.any { it in 'а'..'я' || it in 'А'..'Я' }) text else getString(fallbackRes)
}

// ---------- Микроанимации ----------

/** «Пружинка» при нажатии (сердечко, корзина) и лёгкая вибрация. */
fun View.pop() {
    performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
    animate().cancel()
    scaleX = 0.78f
    scaleY = 0.78f
    animate().scaleX(1f).scaleY(1f).setDuration(380)
        .setInterpolator(android.view.animation.OvershootInterpolator(3.2f)).start()
}

// ---------- Тема оформления ----------

/** Выбранная тема: системная, светлая или тёмная. Хранится на телефоне и применяется при запуске. */
object ThemePrefs {
    private const val PREFS = "altyn_settings"
    private const val KEY = "night_mode"

    val modes = intArrayOf(
        androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO,
        androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
    )

    fun saved(context: Context): Int = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getInt(KEY, androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    /** Применить сохранённую тему (вызывается в MainActivity до создания экрана). */
    fun apply(context: Context) = androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(saved(context))

    /** Сменить тему: запоминаем и сразу перекрашиваем приложение. */
    fun set(context: Context, mode: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, mode).apply()
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(mode)
    }
}
