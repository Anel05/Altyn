package kz.altyn.market.ui

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.viewmodel.ShopViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/*
 * ДЕМО-ОПЛАТА. Настоящие платежи не проводятся, номер карты и CVV никуда не отправляются
 * и не сохраняются. На устройстве хранятся только платёжная система, последние 4 цифры,
 * срок действия и имя владельца — как в настоящих приложениях.
 *
 * Тестовые карты (как у реальных платёжных шлюзов):
 *   4242 4242 4242 4242 — оплата проходит
 *   4000 0000 0000 0002 — отказ «Недостаточно средств»
 *   4000 0000 0000 0069 — отказ «Срок действия карты истёк»
 *   любая другая карта, прошедшая проверку Луна, — оплата проходит
 * Код подтверждения 3-D Secure: 1234
 */

/** Название платёжной системы для экрана: у неизвестной — «Карта» на языке интерфейса. */
fun CardBrand.label(context: Context): String =
    if (this == CardBrand.UNKNOWN) context.getString(R.string.card_generic) else title

enum class CardBrand(val title: String, val startColor: Int, val endColor: Int) {
    VISA("VISA", 0xFF1F4D3A.toInt(), 0xFF2E6B52.toInt()),
    MASTERCARD("Mastercard", 0xFF2B2E2C.toInt(), 0xFF4A4F4C.toInt()),
    UNIONPAY("UnionPay", 0xFF7A4A3A.toInt(), 0xFFB5677A.toInt()),
    HUMO("Humo", 0xFF3F5E45.toInt(), 0xFF8FAA8B.toInt()),
    UNKNOWN("Карта", 0xFF8FAA8B.toInt(), 0xFFC9A24B.toInt());

    companion object {
        fun detect(digits: String): CardBrand = when {
            digits.startsWith("4") -> VISA
            digits.length >= 2 && digits.take(2).toIntOrNull() in 51..55 -> MASTERCARD
            digits.length >= 4 && digits.take(4).toIntOrNull() in 2221..2720 -> MASTERCARD
            digits.startsWith("9860") -> HUMO
            digits.startsWith("62") -> UNIONPAY
            else -> UNKNOWN
        }
    }
}

/** Ответ «банка» на попытку оплаты. */
enum class DemoOutcome(val messageRes: Int?) {
    APPROVED(null),
    INSUFFICIENT_FUNDS(R.string.decline_funds),
    EXPIRED(R.string.decline_expired);

    companion object {
        fun forNumber(digits: String): DemoOutcome = when (digits) {
            "4000000000000002" -> INSUFFICIENT_FUNDS
            "4000000000000069" -> EXPIRED
            else -> APPROVED
        }
    }
}

object DemoCards {
    data class SavedCard(
        val id: String,
        val brand: CardBrand,
        val last4: String,
        val expiry: String,
        val holder: String,
        /** Как «банк» ответит на оплату этой картой — определяется тестовым номером при добавлении. */
        val outcome: DemoOutcome
    ) {
        val masked: String get() = "•••• $last4"
    }

    private const val PREFS = "altyn_shopping"
    private const val KEY_CARDS = "demo_cards"
    private const val KEY_DEFAULT = "demo_card_default"

    fun all(context: Context): List<SavedCard> {
        val raw = prefs(context).getString(userKey(KEY_CARDS), null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                SavedCard(
                    o.getString("id"),
                    runCatching { CardBrand.valueOf(o.getString("brand")) }.getOrDefault(CardBrand.UNKNOWN),
                    o.getString("last4"),
                    o.getString("expiry"),
                    o.optString("holder"),
                    runCatching { DemoOutcome.valueOf(o.getString("outcome")) }.getOrDefault(DemoOutcome.APPROVED)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun defaultCard(context: Context): SavedCard? {
        val cards = all(context)
        val id = prefs(context).getString(userKey(KEY_DEFAULT), null)
        return cards.firstOrNull { it.id == id } ?: cards.firstOrNull()
    }

    fun setDefault(context: Context, id: String) = prefs(context).edit().putString(userKey(KEY_DEFAULT), id).apply()

    /** Сохраняет только безопасные данные. Полный номер и CVV сюда не передаются. */
    fun add(context: Context, brand: CardBrand, last4: String, expiry: String, holder: String, outcome: DemoOutcome): SavedCard {
        val card = SavedCard(System.currentTimeMillis().toString(), brand, last4, expiry, holder, outcome)
        write(context, all(context) + card)
        setDefault(context, card.id)
        return card
    }

    fun remove(context: Context, id: String) = write(context, all(context).filterNot { it.id == id })

    private fun write(context: Context, cards: List<SavedCard>) {
        val array = JSONArray()
        cards.forEach { c ->
            array.put(
                JSONObject().put("id", c.id).put("brand", c.brand.name).put("last4", c.last4)
                    .put("expiry", c.expiry).put("holder", c.holder).put("outcome", c.outcome.name)
            )
        }
        prefs(context).edit().putString(userKey(KEY_CARDS), array.toString()).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Проверка номера по алгоритму Луна — так платёжные формы ловят опечатки. */
    fun luhnValid(digits: String): Boolean {
        if (digits.length !in 13..19) return false
        var sum = 0
        digits.reversed().forEachIndexed { i, ch ->
            var d = ch - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return sum % 10 == 0
    }

    /** Срок «ММ/ГГ» корректен и не в прошлом. */
    fun expiryValid(expiry: String): Boolean {
        if (!Regex("""\d{2}/\d{2}""").matches(expiry)) return false
        val month = expiry.take(2).toInt()
        val year = 2000 + expiry.takeLast(2).toInt()
        if (month !in 1..12) return false
        val now = Calendar.getInstance()
        val currentYear = now.get(Calendar.YEAR)
        val currentMonth = now.get(Calendar.MONTH) + 1
        return year > currentYear || (year == currentYear && month >= currentMonth)
    }
}

/** Визуальная банковская карта с лицевой и оборотной стороной. */
class CardPreview(context: Context) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    private val front = FrameLayout(context)
    private val back = FrameLayout(context)
    private val brandText = TextView(context)
    private val numberText = TextView(context)
    private val holderText = TextView(context)
    private val expiryText = TextView(context)
    private val cvvText = TextView(context)
    private var showingBack = false
    private var brand = CardBrand.UNKNOWN

    init {
        cameraDistance = 12000 * density
        clipChildren = false
        listOf(front, back).forEach { side ->
            side.clipToOutline = true
            addView(side, FrameLayout.LayoutParams(-1, -1))
        }
        back.visibility = View.GONE

        // Лицевая сторона: чип, бесконтакт, платёжная система, номер, владелец, срок.
        front.addView(View(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(0xFFE9CF8E.toInt())
            }
        }, FrameLayout.LayoutParams(dp(44), dp(32)).apply { setMargins(dp(22), dp(58), 0, 0) })
        front.addView(TextView(context).apply {
            text = "ALTYN"
            letterSpacing = 0.2f
            textSize = 13f
            setTextColor(0xCCFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
        }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(22), dp(20), 0, 0) })
        brandText.apply {
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT_BOLD, Typeface.ITALIC)
        }
        front.addView(brandText, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(18), dp(22), 0) })
        numberText.apply {
            textSize = 21f
            letterSpacing = 0.08f
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
        }
        front.addView(numberText, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL or Gravity.START).apply { setMargins(dp(22), dp(28), 0, 0) })
        val bottom = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        bottom.addView(caption(holderText, context.getString(R.string.card_holder)), LinearLayout.LayoutParams(0, -2, 1f))
        bottom.addView(caption(expiryText, context.getString(R.string.card_expiry)), LinearLayout.LayoutParams(-2, -2))
        front.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(22), 0, dp(22), dp(18)) })

        // Оборотная сторона: магнитная полоса и поле CVV.
        back.addView(View(context).apply { setBackgroundColor(0xFF1B1D1C.toInt()) },
            FrameLayout.LayoutParams(-1, dp(44), Gravity.TOP).apply { topMargin = dp(26) })
        val strip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            background = GradientDrawable().apply {
                cornerRadius = dp(4).toFloat()
                setColor(0xFFF2EEE6.toInt())
            }
            setPadding(dp(12), 0, dp(12), 0)
        }
        cvvText.apply {
            textSize = 16f
            typeface = Typeface.MONOSPACE
            setTextColor(0xFF2B2E2C.toInt())
        }
        strip.addView(cvvText)
        back.addView(strip, FrameLayout.LayoutParams(-1, dp(40), Gravity.CENTER_VERTICAL).apply { setMargins(dp(22), dp(16), dp(22), 0) })
        back.addView(TextView(context).apply {
            text = context.getString(R.string.card_cvv_hint)
            textSize = 11f
            setTextColor(0xCCFFFFFF.toInt())
        }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(22), 0, 0, dp(18)) })

        update("", "", "", "")
    }

    private fun caption(value: TextView, title: String): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(context).apply {
            text = title
            textSize = 9f
            letterSpacing = 0.12f
            setTextColor(0xB3FFFFFF.toInt())
        })
        value.apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
        }
        addView(value)
    }

    fun update(digits: String, holder: String, expiry: String, cvv: String) {
        val detected = CardBrand.detect(digits)
        if (detected != brand || front.background == null) {
            brand = detected
            listOf(front, back).forEach {
                it.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(brand.startColor, brand.endColor)).apply {
                    cornerRadius = dp(22).toFloat()
                }
            }
        }
        brandText.text = if (brand == CardBrand.UNKNOWN) "" else brand.title
        numberText.text = digits.padEnd(16, '•').chunked(4).joinToString(" ")
        holderText.text = holder.ifBlank { context.getString(R.string.card_name_placeholder) }.uppercase(Locale.ROOT)
        expiryText.text = expiry.ifBlank { context.getString(R.string.mm_yy) }
        cvvText.text = cvv.padEnd(3, '•')
    }

    /** Показывает сохранённую карту: только последние 4 цифры. */
    fun showSaved(card: DemoCards.SavedCard) {
        brand = card.brand
        listOf(front, back).forEach {
            it.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(card.brand.startColor, card.brand.endColor)).apply {
                cornerRadius = dp(22).toFloat()
            }
        }
        brandText.text = if (card.brand == CardBrand.UNKNOWN) "" else card.brand.title
        numberText.text = "•••• •••• •••• ${card.last4}"
        holderText.text = card.holder.ifBlank { context.getString(R.string.card_holder) }.uppercase(Locale.ROOT)
        expiryText.text = card.expiry
    }

    /** Переворот карты: на CVV показываем обратную сторону. */
    fun flip(toBack: Boolean) {
        if (toBack == showingBack) return
        showingBack = toBack
        val first = ObjectAnimator.ofFloat(this, View.ROTATION_Y, 0f, 90f).setDuration(160)
        val second = ObjectAnimator.ofFloat(this, View.ROTATION_Y, -90f, 0f).setDuration(160)
        first.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                front.visibility = if (toBack) View.GONE else View.VISIBLE
                back.visibility = if (toBack) View.VISIBLE else View.GONE
            }
        })
        AnimatorSet().apply { playSequentially(first, second) }.start()
    }
}

// ---------- Общие элементы экранов оплаты ----------

private fun Fragment.pdp(v: Int) = (v * resources.displayMetrics.density).toInt()
private fun Fragment.pcolor(id: Int) = ContextCompat.getColor(requireContext(), id)

private fun TextView.payFont(sizeSp: Float, weight: Int, color: Int) {
    textSize = sizeSp
    typeface = ResourcesCompat.getFont(context, R.font.inter)
    setFontVariationSettings("'wght' $weight")
    setTextColor(color)
}

private fun Fragment.payField(hintText: String, inputKind: Int, maxLength: Int): EditText = EditText(requireContext()).apply {
    hint = hintText
    inputType = inputKind
    filters = arrayOf(InputFilter.LengthFilter(maxLength))
    setSingleLine()
    textSize = 17f
    setTextColor(pcolor(R.color.altyn_graphite))
    setHintTextColor(pcolor(R.color.altyn_field_hint))
    background = GradientDrawable().apply {
        cornerRadius = pdp(16).toFloat()
        setColor(pcolor(R.color.altyn_card_white))
        setStroke(pdp(1), pcolor(R.color.altyn_card_border))
    }
    setPadding(pdp(18), pdp(16), pdp(18), pdp(16))
}

private fun EditText.formatAs(formatter: (String) -> String) {
    var changing = false
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            if (changing) return
            val value = formatter(s?.toString().orEmpty())
            if (value != s.toString()) {
                changing = true
                setText(value)
                setSelection(value.length)
                changing = false
            }
        }
    })
}

private fun Fragment.payHeader(title: String): LinearLayout = LinearLayout(requireContext()).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    addView(FrameLayout(context).apply {
        setBackgroundResource(R.drawable.bg_home_circle)
        contentDescription = getString(R.string.back)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_line_chevron_left)
            setColorFilter(pcolor(R.color.altyn_graphite))
        }, FrameLayout.LayoutParams(pdp(22), pdp(22), Gravity.CENTER))
        setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
    }, LinearLayout.LayoutParams(pdp(52), pdp(52)))
    addView(TextView(context).apply {
        text = title
        payFont(22f, 600, pcolor(R.color.altyn_graphite))
        setPadding(pdp(14), 0, 0, 0)
    })
}

private fun Fragment.payButton(text: String, onClick: () -> Unit): MaterialButton = MaterialButton(requireContext()).apply {
    this.text = text
    isAllCaps = false
    textSize = 16f
    insetTop = 0
    insetBottom = 0
    cornerRadius = pdp(28)
    setTextColor(Color.WHITE)
    backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF1F4D3A.toInt())
    setOnClickListener { onClick() }
}

private fun Fragment.demoNote(): TextView = TextView(requireContext()).apply {
    text = getString(R.string.demo_note)
    payFont(12f, 400, pcolor(R.color.altyn_field_hint))
    setPadding(pdp(4), pdp(14), pdp(4), 0)
}

private fun formatTenge(amount: Long) = "%,d".format(Locale.US, amount).replace(',', ' ') + " ₸"

// ---------- Добавление карты ----------

/**
 * «Новая карта»: живое превью, проверка номера по Луну и срока действия,
 * подтверждение кодом 3-D Secure. Если открыт из оплаты (payAfter), после сохранения
 * возвращается к оплате с этой картой.
 */
class AddCardFragment : Fragment() {

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pcolor(R.color.altyn_warm_white))
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pdp(16), pdp(14), pdp(16), pdp(16))
        }
        root.addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
        }, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(payHeader(getString(R.string.new_card)))

        val preview = CardPreview(context)
        val cardWidth = resources.displayMetrics.widthPixels - pdp(32)
        content.addView(preview, LinearLayout.LayoutParams(-1, (cardWidth * 0.63f).toInt()).apply { topMargin = pdp(22) })

        val number = payField(getString(R.string.card_number), InputType.TYPE_CLASS_NUMBER, 19).apply { formatAs { it.filter(Char::isDigit).take(16).chunked(4).joinToString(" ") } }
        val holder = payField(getString(R.string.card_name_hint), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, 26)
        val expiry = payField(getString(R.string.mm_yy), InputType.TYPE_CLASS_NUMBER, 5).apply {
            formatAs { raw -> val d = raw.filter(Char::isDigit).take(4); if (d.length > 2) d.take(2) + "/" + d.drop(2) else d }
        }
        val cvv = payField("CVV", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, 3)

        content.addView(number, LinearLayout.LayoutParams(-1, -2).apply { topMargin = pdp(22) })
        content.addView(holder, LinearLayout.LayoutParams(-1, -2).apply { topMargin = pdp(12) })
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(expiry, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = pdp(6) })
        row.addView(cvv, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = pdp(6) })
        content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = pdp(12) })
        content.addView(demoNote())

        fun refresh() = preview.update(number.text.filter(Char::isDigit).toString(), holder.text.toString(), expiry.text.toString(), cvv.text.toString())
        listOf(number, holder, expiry, cvv).forEach { field ->
            field.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = refresh()
            })
        }
        cvv.setOnFocusChangeListener { _, focused -> preview.flip(focused) }

        root.addView(payButton(getString(R.string.save_card)) {
            val digits = number.text.filter(Char::isDigit).toString()
            var ok = true
            if (!DemoCards.luhnValid(digits)) { number.error = getString(R.string.check_card_number); ok = false }
            if (holder.text.isBlank()) { holder.error = getString(R.string.enter_card_name); ok = false }
            if (!DemoCards.expiryValid(expiry.text.toString())) { expiry.error = getString(R.string.bad_expiry); ok = false }
            if (cvv.text.length != 3) { cvv.error = getString(R.string.cvv_3); ok = false }
            if (!ok) return@payButton

            // Банк просит подтвердить привязку карты кодом.
            showThreeDs(this, getString(R.string.bind_card, "${CardBrand.detect(digits).label(requireContext())} •••• ${digits.takeLast(4)}")) {
                DemoCards.add(
                    requireContext(),
                    CardBrand.detect(digits),
                    digits.takeLast(4),
                    expiry.text.toString(),
                    holder.text.toString().trim(),
                    DemoOutcome.forNumber(digits)
                )
                Toast.makeText(requireContext(), R.string.card_saved, Toast.LENGTH_SHORT).show()
                parentFragmentManager.popBackStack()
            }
        }, LinearLayout.LayoutParams(-1, pdp(56)).apply { setMargins(pdp(16), pdp(8), pdp(16), pdp(16)) })
        return root
    }
}

// ---------- Оплата заказа ----------

/**
 * Экран оплаты: сумма, выбор сохранённой карты или новой, затем 3-D Secure,
 * «связь с банком» и результат. Заказ создаётся только после успешной оплаты.
 */
class PaymentFragment : Fragment() {

    private val model: ShopViewModel by activityViewModels()
    private var selectedId: String? = null
    private lateinit var cardsHolder: LinearLayout
    private lateinit var overlay: FrameLayout

    private val address by lazy { requireArguments().getString(ARG_ADDRESS).orEmpty() }
    private val deliveryFee by lazy { requireArguments().getLong(ARG_FEE) }
    /** COURIER или PICKUP: курьер может быть бесплатным (от 10 000 ₸), поэтому способ передаём явно. */
    private val deliveryMethod by lazy { requireArguments().getString(ARG_METHOD) ?: if (deliveryFee > 0) "COURIER" else "PICKUP" }
    private val amount: Long get() = model.cartTotal() + deliveryFee

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        val root = FrameLayout(context).apply { setBackgroundColor(pcolor(R.color.altyn_warm_white)) }
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(column, FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pdp(16), pdp(14), pdp(16), pdp(16))
        }
        column.addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
        }, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(payHeader(getString(R.string.payment)))
        content.addView(TextView(context).apply {
            text = formatTenge(amount)
            payFont(34f, 600, pcolor(R.color.altyn_graphite))
            setPadding(pdp(4), pdp(24), 0, 0)
        })
        content.addView(TextView(context).apply {
            text = if (deliveryFee > 0) getString(R.string.pay_breakdown, formatTenge(model.cartTotal()), formatTenge(deliveryFee)) else getString(R.string.delivery_free)
            payFont(14f, 400, pcolor(R.color.altyn_field_hint))
            setPadding(pdp(4), pdp(4), 0, 0)
        })
        content.addView(TextView(context).apply {
            text = getString(R.string.payment_method)
            payFont(19f, 600, pcolor(R.color.altyn_graphite))
            setPadding(pdp(4), pdp(28), 0, pdp(12))
        })
        cardsHolder = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(cardsHolder)
        content.addView(demoNote())

        column.addView(payButton(getString(R.string.pay_amount, formatTenge(amount))) { pay() },
            LinearLayout.LayoutParams(-1, pdp(56)).apply { setMargins(pdp(16), pdp(8), pdp(16), pdp(16)) })

        overlay = FrameLayout(context).apply {
            setBackgroundColor(0xCC1D211F.toInt())
            visibility = View.GONE
            isClickable = true
        }
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    /** Чтобы форма карты открылась сама только один раз, а не при каждом возврате. */
    private var autoOpenedAddCard = false

    override fun onResume() {
        super.onResume()
        renderCards()
        // Нет сохранённых карт — сразу открываем форму. Есть — показываем их для выбора.
        if (!autoOpenedAddCard && DemoCards.all(requireContext()).isEmpty()) {
            autoOpenedAddCard = true
            openAddCard()
        }
    }

    private fun renderCards() {
        val context = requireContext()
        cardsHolder.removeAllViews()
        val cards = DemoCards.all(context)
        if (selectedId == null || cards.none { it.id == selectedId }) selectedId = DemoCards.defaultCard(context)?.id

        cards.forEach { card ->
            val selected = card.id == selectedId
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(pdp(14), pdp(14), pdp(16), pdp(14))
                background = GradientDrawable().apply {
                    cornerRadius = pdp(18).toFloat()
                    setColor(pcolor(R.color.altyn_card_white))
                    setStroke(pdp(if (selected) 2 else 1), pcolor(if (selected) R.color.altyn_forest_green else R.color.altyn_card_border))
                }
                setOnClickListener {
                    selectedId = card.id
                    DemoCards.setDefault(context, card.id)
                    renderCards()
                }
            }
            row.addView(View(context).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(card.brand.startColor, card.brand.endColor)).apply {
                    cornerRadius = pdp(6).toFloat()
                }
            }, LinearLayout.LayoutParams(pdp(48), pdp(32)))
            row.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pdp(14), 0, 0, 0)
                addView(TextView(context).apply {
                    text = "${card.brand.label(context)} ${card.masked}"
                    payFont(16f, 500, pcolor(R.color.altyn_graphite))
                })
                addView(TextView(context).apply {
                    text = getString(R.string.valid_until, card.expiry)
                    payFont(13f, 400, pcolor(R.color.altyn_field_hint))
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (selected) setColor(pcolor(R.color.altyn_forest_green)) else setStroke(pdp(2), pcolor(R.color.altyn_card_border))
                }
            }, LinearLayout.LayoutParams(pdp(20), pdp(20)))
            cardsHolder.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = pdp(10) })
        }

        cardsHolder.addView(TextView(context).apply {
            text = getString(R.string.add_card_plus)
            gravity = Gravity.CENTER
            payFont(16f, 500, pcolor(R.color.altyn_forest_green))
            background = GradientDrawable().apply {
                cornerRadius = pdp(18).toFloat()
                setStroke(pdp(1), pcolor(R.color.altyn_card_border), pdp(6).toFloat(), pdp(4).toFloat())
            }
            setPadding(0, pdp(18), 0, pdp(18))
            setOnClickListener { openAddCard() }
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun openAddCard() {
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, AddCardFragment())
            addToBackStack("add_card")
        }
    }

    private fun pay() {
        val card = DemoCards.all(requireContext()).firstOrNull { it.id == selectedId }
        if (card == null) {
            Toast.makeText(requireContext(), R.string.add_card_to_pay, Toast.LENGTH_SHORT).show()
            openAddCard()
            return
        }
        showThreeDs(this, getString(R.string.pay_subject, formatTenge(amount), "${card.brand.label(requireContext())} ${card.masked}")) {
            process(card)
        }
    }

    /** «Связь с банком»: шаги со спиннером, затем ответ банка и создание заказа. */
    private fun process(card: DemoCards.SavedCard) {
        val context = requireContext()
        overlay.removeAllViews()
        overlay.visibility = View.VISIBLE
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pdp(28), pdp(28), pdp(28), pdp(28))
            background = GradientDrawable().apply {
                cornerRadius = pdp(28).toFloat()
                setColor(pcolor(R.color.altyn_card_white))
            }
        }
        val spinner = ProgressBar(context).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(0xFF1F4D3A.toInt())
        }
        val status = TextView(context).apply {
            gravity = Gravity.CENTER
            payFont(16f, 500, pcolor(R.color.altyn_graphite))
            setPadding(0, pdp(16), 0, 0)
        }
        box.addView(spinner, LinearLayout.LayoutParams(pdp(48), pdp(48)))
        box.addView(status)
        overlay.addView(box, FrameLayout.LayoutParams(pdp(280), -2, Gravity.CENTER))

        viewLifecycleOwner.lifecycleScope.launch {
            for (step in listOf(getString(R.string.step_check_card), getString(R.string.step_bank), getString(R.string.step_confirm))) {
                status.text = step
                delay(800)
            }
            val declined = (card.outcome.messageRes ?: if (!DemoCards.expiryValid(card.expiry)) DemoOutcome.EXPIRED.messageRes else null)?.let { getString(it) }
            if (declined != null) {
                showDeclined(box, declined)
                return@launch
            }
            status.text = getString(R.string.paid_creating_order)
            try {
                val orders = model.checkoutWithFirestore(
                    address,
                    deliveryMethod = deliveryMethod,
                    deliveryFee = deliveryFee,
                    paymentMethod = "CARD"
                )
                requireContext().getSharedPreferences("altyn_shopping", 0).edit().putString(userKey(KEY_ADDRESS), address).apply()
                val orderId = if (orders.size == 1) orders.first().number()
                else getString(R.string.orders_multi, resources.getQuantityString(R.plurals.orders, orders.size, orders.size), orders.joinToString { it.number() })
                (activity as? MainActivity)?.refreshCartBadge()
                parentFragmentManager.commit {
                    replace(R.id.fragment_container, OrderSuccessFragment.newInstance(orderId))
                    addToBackStack("order_success")
                }
            } catch (e: Exception) {
                android.util.Log.e("ALTYN_PAYMENT", "Оплата прошла, но заказ не создан", e)
                showDeclined(box, requireContext().friendlyError(e.localizedMessage, R.string.order_failed_no_charge))
            }
        }
    }

    private fun showDeclined(box: LinearLayout, message: String) {
        val context = requireContext()
        box.removeAllViews()
        box.addView(TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            textSize = 30f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFA05252.toInt())
            }
        }, LinearLayout.LayoutParams(pdp(64), pdp(64)))
        box.addView(TextView(context).apply {
            text = getString(R.string.payment_declined)
            gravity = Gravity.CENTER
            payFont(19f, 600, pcolor(R.color.altyn_graphite))
            setPadding(0, pdp(14), 0, 0)
        })
        box.addView(TextView(context).apply {
            text = message
            gravity = Gravity.CENTER
            payFont(14f, 400, pcolor(R.color.altyn_field_hint))
            setPadding(0, pdp(6), 0, pdp(18))
        })
        box.addView(payButton(getString(R.string.choose_other_card)) { overlay.visibility = View.GONE }, LinearLayout.LayoutParams(-1, pdp(50)))
    }

    companion object {
        private const val ARG_ADDRESS = "address"
        private const val ARG_FEE = "delivery_fee"
        private const val ARG_METHOD = "delivery_method"
        fun newInstance(address: String, deliveryFee: Long, deliveryMethod: String) = PaymentFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_ADDRESS, address)
                putLong(ARG_FEE, deliveryFee)
                putString(ARG_METHOD, deliveryMethod)
            }
        }
    }
}

// ---------- 3-D Secure ----------

/** Окно подтверждения кодом из SMS, как у банка. Демо-код: 1234. */
private fun showThreeDs(fragment: Fragment, subject: String, onConfirmed: () -> Unit) {
    val context = fragment.requireContext()
    val dialog = BottomSheetDialog(context)
    fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()
    val color = { id: Int -> ContextCompat.getColor(context, id) }

    val sheet = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(24), dp(24), dp(28))
        setBackgroundColor(color(R.color.altyn_card_white))
    }
    sheet.addView(TextView(context).apply {
        text = context.getString(R.string.tds_badge)
        letterSpacing = 0.1f
        payFont(11f, 600, color(R.color.altyn_gold))
    })
    sheet.addView(TextView(context).apply {
        text = context.getString(R.string.tds_title)
        payFont(21f, 600, color(R.color.altyn_graphite))
        setPadding(0, dp(6), 0, 0)
    })
    sheet.addView(TextView(context).apply {
        text = context.getString(R.string.tds_text, subject)
        payFont(14f, 400, color(R.color.altyn_field_hint))
        setPadding(0, dp(8), 0, dp(16))
    })
    val code = EditText(context).apply {
        hint = context.getString(R.string.sms_code)
        inputType = InputType.TYPE_CLASS_NUMBER
        filters = arrayOf(InputFilter.LengthFilter(4))
        gravity = Gravity.CENTER
        textSize = 24f
        letterSpacing = 0.5f
        setTextColor(color(R.color.altyn_graphite))
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), color(R.color.altyn_card_border))
        }
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }
    sheet.addView(code)
    sheet.addView(MaterialButton(context).apply {
        text = context.getString(R.string.confirm)
        isAllCaps = false
        textSize = 16f
        insetTop = 0
        insetBottom = 0
        cornerRadius = dp(28)
        setTextColor(Color.WHITE)
        backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF1F4D3A.toInt())
        setOnClickListener {
            if (code.text.toString() == "1234") {
                dialog.dismiss()
                onConfirmed()
            } else {
                code.error = context.getString(R.string.wrong_code)
                code.animate().translationX(dp(10).toFloat()).setDuration(60).withEndAction {
                    code.animate().translationX(-dp(10).toFloat()).setDuration(60).withEndAction {
                        code.animate().translationX(0f).setDuration(60).start()
                    }.start()
                }.start()
            }
        }
    }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(16) })
    dialog.setContentView(sheet)
    dialog.show()
}

// ---------- Карточка «Способы оплаты» для профиля ----------

/** Лента карт в профиле: сохранённые карты и карточка «Добавить карту», как в референсе. */
fun Fragment.paymentMethodsStrip(): View {
    val context = requireContext()
    val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    val width = resources.displayMetrics.widthPixels - pdp(64)
    val height = (width * 0.6f).toInt()

    DemoCards.all(context).forEach { card ->
        row.addView(CardPreview(context).apply {
            showSaved(card)
            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle("${card.brand.label(context)} ${card.masked}")
                    .setItems(arrayOf<CharSequence>(getString(R.string.make_default), getString(R.string.delete_card))) { _, which ->
                        if (which == 0) DemoCards.setDefault(context, card.id) else DemoCards.remove(context, card.id)
                        Toast.makeText(context, if (which == 0) R.string.default_changed else R.string.card_deleted, Toast.LENGTH_SHORT).show()
                        (this@paymentMethodsStrip.view?.findViewById<ViewGroup>(R.id.profile_payment_cards))?.let { holder ->
                            holder.removeAllViews()
                            holder.addView(paymentMethodsStrip())
                        }
                    }
                    .show()
            }
        }, LinearLayout.LayoutParams(width, height).apply { marginEnd = pdp(12) })
    }

    val add = FrameLayout(context).apply {
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF8FAA8B.toInt(), 0xFFC9A24B.toInt())).apply {
            cornerRadius = pdp(22).toFloat()
        }
        clipToOutline = true
        contentDescription = getString(R.string.add_card)
        // Декор: чип и полоса, как на пустой карте.
        addView(View(context).apply {
            background = GradientDrawable().apply { cornerRadius = pdp(8).toFloat(); setColor(0x40FFFFFF) }
        }, FrameLayout.LayoutParams(pdp(48), pdp(40), Gravity.TOP or Gravity.END).apply { setMargins(0, pdp(14), pdp(14), 0) })
        addView(View(context).apply {
            background = GradientDrawable().apply { cornerRadius = pdp(6).toFloat(); setColor(0x33FFFFFF) }
        }, FrameLayout.LayoutParams(-1, pdp(12), Gravity.BOTTOM).apply { setMargins(pdp(16), 0, pdp(16), pdp(20)) })
        addView(TextView(context).apply {
            text = getString(R.string.add_card)
            payFont(17f, 500, 0xFF2B2E2C.toInt())
            background = GradientDrawable().apply { cornerRadius = pdp(26).toFloat(); setColor(0xF2FFFFFF.toInt()) }
            setPadding(pdp(24), pdp(14), pdp(24), pdp(14))
        }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setOnClickListener {
            parentFragmentManager.commit {
                setReorderingAllowed(true)
                replace(R.id.fragment_container, AddCardFragment())
                addToBackStack("add_card")
            }
        }
    }
    row.addView(add, LinearLayout.LayoutParams(width, height))
    return android.widget.HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        addView(row)
    }
}
