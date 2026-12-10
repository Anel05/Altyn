package kz.altyn.market.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kz.altyn.market.BuildConfig
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.viewmodel.ShopViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Помощник по подаркам на OpenAI (Chat Completions).
 *
 * Ключ берётся из local.properties (OPENAI_API_KEY) через BuildConfig и в Git не попадает.
 * Но его можно извлечь из APK — поэтому на ключе должен быть небольшой баланс
 * без автопополнения, а после защиты ключ нужно удалить в кабинете OpenAI.
 */
object GiftAssistant {

    /**
     * Переписка живёт, пока открыто приложение: если открыть товар из ответа и нажать «Назад»,
     * чат восстановится. history — для модели, transcript — для повторного показа пузырей.
     */
    val sessionHistory = mutableListOf<Pair<String, String>>()
    val transcript = mutableListOf<Pair<String?, Answer?>>()

    // ---------- Сохранение чата у каждого пользователя (Firestore: users/{uid}/assistant/chat) ----------

    /** Чей чат сейчас в памяти. При входе под другим аккаунтом память очищается. */
    private var sessionUid: String? = null
    /** Переписку из Firestore уже подгрузили для этого пользователя. */
    var loaded = false
        private set
    private val chatRepository by lazy { kz.altyn.market.data.repository.ChatRepository() }
    /** Сохранение не привязано к экрану: дописывается, даже если пользователь сразу ушёл из чата. */
    private val saveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    fun resetFor(uid: String?) {
        if (sessionUid == uid) return
        sessionUid = uid
        sessionHistory.clear()
        transcript.clear()
        loaded = uid == null // гостю загружать нечего
    }

    /** Подгрузить сохранённую переписку. true — что-то загрузили (и чат ещё был пуст). */
    suspend fun loadSaved(): Boolean {
        val uid = sessionUid ?: return false
        val saved = runCatching { chatRepository.load() }.getOrElse { return false }
        if (sessionUid != uid) return false
        loaded = true
        if (transcript.isNotEmpty() || saved.isEmpty()) return false
        saved.forEach { message ->
            val text = message["text"] as? String ?: return@forEach
            if (message["role"] == "user") {
                transcript += text to null
                sessionHistory += "user" to text
            } else {
                @Suppress("UNCHECKED_CAST")
                val answer = Answer(
                    reply = text,
                    productIds = (message["productIds"] as? List<Number>).orEmpty().map { it.toInt() },
                    packaging = (message["packaging"] as? List<String>).orEmpty(),
                    cardText = message["cardText"] as? String ?: ""
                )
                transcript += null to answer
                sessionHistory += "assistant" to text
            }
        }
        return transcript.isNotEmpty()
    }

    /** Записать текущую переписку пользователя в Firestore (фоном). */
    fun persist() {
        if (sessionUid == null) return
        val snapshot = transcript.mapNotNull { (userText, answer) ->
            when {
                userText != null -> mapOf("role" to "user", "text" to userText)
                answer != null -> mapOf(
                    "role" to "assistant",
                    "text" to answer.reply,
                    "productIds" to answer.productIds,
                    "packaging" to answer.packaging,
                    "cardText" to answer.cardText
                )
                else -> null
            }
        }
        saveScope.launch { runCatching { chatRepository.save(snapshot) } }
    }

    data class Answer(
        val reply: String,
        val productIds: List<Int>,
        val packaging: List<String>,
        val cardText: String
    )

    /** Ошибка помощника: текст берётся из strings.xml на языке интерфейса (messageRes + необязательное число). */
    class AssistantException(val messageRes: Int, val arg: Int? = null) : Exception()

    private const val ENDPOINT = "https://api.openai.com/v1/chat/completions"

    val isConfigured: Boolean get() = BuildConfig.OPENAI_API_KEY.isNotBlank()

    /** Каталог для модели: только товары в наличии, коротко — чтобы запрос был дешёвым. */
    private fun catalog(products: List<ShopProduct>): String =
        products.filter { it.stock > 0 }
            .sortedByDescending { it.orderCount }
            .take(80)
            .joinToString("\n") { p ->
                val rating = if (p.reviewCount > 0) "%.1f".format(java.util.Locale.US, p.rating) else "нет"
                "${p.id} | ${p.name} | ${p.seller} | ${p.category} | ${p.price} | рейтинг $rating"
            }

    private fun systemPrompt(products: List<ShopProduct>, language: String) = """
        Ты — помощник по подаркам маркетплейса Altyn (Казахстан): проверенные казахстанские и зарубежные бренды.
        Помогаешь выбрать подарок ТОЛЬКО из каталога ниже, советуешь, как красиво упаковать и что написать в открытке.

        Правила:
        - Рекомендуй 1–3 товара строго из каталога, по их числовому ID. Никогда не придумывай товары, цены и бренды.
        - Учитывай бюджет, повод, возраст и интересы. Если чего-то не хватает — подбери лучшее и задай один уточняющий вопрос.
        - Если в каталоге ничего не подходит — честно скажи об этом и предложи ближайшую категорию.
        - Советы по упаковке: 2–3 коротких практичных совета под выбранные товары.
        - Текст для открытки: 1–2 тёплых предложения, если уместно; иначе пустая строка.
        - Отвечай на языке: $language. Дружелюбно и коротко (до 70 слов в reply). Цены — в тенге (₸).
        - На вопросы не про подарки и покупки вежливо возвращай разговор к подаркам.

        Ответ — строго JSON без пояснений:
        {"reply": "текст", "product_ids": [ID], "packaging": ["совет"], "card_text": "текст"}

        Каталог (ID | название | бренд | категория | цена | рейтинг):
        ${catalog(products)}
    """.trimIndent()

    /**
     * Отправляет диалог модели. history — пары (role, text): "user" или "assistant".
     * Вызывать из корутины: сетевой запрос выполняется на Dispatchers.IO.
     */
    /** language — язык ответа: «русский», «казахский» или «английский» (по языку интерфейса). */
    suspend fun ask(history: List<Pair<String, String>>, products: List<ShopProduct>, language: String): Answer = withContext(Dispatchers.IO) {
        if (!isConfigured) throw AssistantException(R.string.ai_key_missing)

        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", systemPrompt(products, language)))
        history.takeLast(10).forEach { (role, text) -> messages.put(JSONObject().put("role", role).put("content", text)) }
        val body = JSONObject()
            .put("model", BuildConfig.OPENAI_MODEL)
            .put("messages", messages)
            .put("temperature", 0.7)
            .put("response_format", JSONObject().put("type", "json_object"))

        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer ${BuildConfig.OPENAI_API_KEY}")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                throw when (code) {
                    401 -> AssistantException(R.string.ai_key_invalid)
                    429 -> AssistantException(R.string.ai_limit)
                    else -> AssistantException(R.string.ai_unavailable, code)
                }
            }
            val raw = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val content = JSONObject(raw).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
            val json = JSONObject(content)
            val ids = json.optJSONArray("product_ids") ?: JSONArray()
            val tips = json.optJSONArray("packaging") ?: JSONArray()
            Answer(
                reply = json.optString("reply"),
                productIds = (0 until ids.length()).mapNotNull { ids.optString(it).trim().toIntOrNull() },
                packaging = (0 until tips.length()).map { tips.optString(it) }.filter(String::isNotBlank),
                cardText = json.optString("card_text")
            )
        } catch (e: AssistantException) {
            throw e
        } catch (e: java.io.IOException) {
            throw AssistantException(R.string.ai_no_internet)
        } catch (e: org.json.JSONException) {
            throw AssistantException(R.string.ai_bad_answer)
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Экран чата «Подобрать подарок»: подсказки, сообщения, карточки товаров из каталога
 * с кнопкой «В корзину», советы по упаковке и текст открытки.
 */
class GiftChatFragment : Fragment() {

    private val model: ShopViewModel by activityViewModels()
    private val history get() = GiftAssistant.sessionHistory
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var chips: View
    private var busy = false

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        // Новогодний фон: снег на весь экран, сверху — мерцающая гирлянда.
        val screen = FrameLayout(context).apply { setBackgroundColor(color(R.color.altyn_warm_white)) }
        screen.addView(SnowView(context), FrameLayout.LayoutParams(-1, -1))
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
            tag = "nav_inset" // MainActivity поднимет поле ввода над навбаром
        }
        screen.addView(root, FrameLayout.LayoutParams(-1, -1))

        // Шапка
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(FrameLayout(context).apply {
            setBackgroundResource(R.drawable.bg_home_circle)
            contentDescription = getString(R.string.back)
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_line_chevron_left); setColorFilter(color(R.color.altyn_graphite)) },
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        }, LinearLayout.LayoutParams(dp(52), dp(52)))
        header.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
            addView(TextView(context).apply { text = getString(R.string.ai_title); font(21f, 600, R.color.altyn_graphite) })
            addView(TextView(context).apply { text = getString(R.string.ai_subtitle); font(13f, 400, R.color.altyn_field_hint) })
        })
        root.addView(header)
        root.addView(GarlandView(context), LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(4) })

        messages = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(messages)
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Быстрые подсказки
        val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        // Подсказки — карточки с объёмными иконками (как в референсе): нажатие отправляет вопрос.
        listOf(
            getString(R.string.ai_chip_mom) to ClayIconView.Kind.FLOWER,
            getString(R.string.ai_chip_colleague) to ClayIconView.Kind.CUP,
            getString(R.string.ai_chip_partner) to ClayIconView.Kind.HEART,
            getString(R.string.ai_chip_friend) to ClayIconView.Kind.STAR,
            getString(R.string.ai_chip_wrap) to ClayIconView.Kind.GIFT
        ).forEachIndexed { index, (prompt, icon) ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(14))
                background = GradientDrawable().apply {
                    cornerRadius = dp(24).toFloat()
                    setColor(color(R.color.altyn_card_white))
                    setStroke(dp(1), color(R.color.altyn_card_border))
                }
                setOnClickListener { send(prompt) }
            }
            card.addView(ClayIconView(context, icon), LinearLayout.LayoutParams(dp(64), dp(64)))
            card.addView(TextView(context).apply {
                text = prompt
                maxLines = 3
                font(15f, 600, R.color.altyn_graphite)
                setPadding(0, dp(8), 0, 0)
            })
            chipRow.addView(card, LinearLayout.LayoutParams(dp(150), -1).apply { marginEnd = dp(10) })
            // Карточки выезжают по очереди
            card.alpha = 0f
            card.translationY = dp(16).toFloat()
            card.animate().alpha(1f).translationY(0f).setStartDelay(80L * index).setDuration(320).start()
        }
        chips = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(4), dp(8), dp(4))
            addView(chipRow)
        }
        root.addView(chips, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        // Поле ввода
        val inputRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        input = EditText(context).apply {
            hint = getString(R.string.ai_input_hint)
            maxLines = 4
            textSize = 15f
            setTextColor(color(R.color.altyn_graphite))
            setHintTextColor(color(R.color.altyn_field_hint))
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(color(R.color.altyn_card_white))
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
            setPadding(dp(18), dp(13), dp(18), dp(13))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { send(text.toString()); true } else false
            }
        }
        inputRow.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        inputRow.addView(FrameLayout(context).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF1F4D3A.toInt()) }
            contentDescription = getString(R.string.send)
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_line_arrow_right); setColorFilter(Color.WHITE) },
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            setOnClickListener { send(input.text.toString()) }
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
        root.addView(inputRow)

        assistantBubble(
            GiftAssistant.Answer(
                reply = getString(R.string.ai_greeting),
                productIds = emptyList(), packaging = emptyList(), cardText = ""
            )
        )
        if (!GiftAssistant.isConfigured) {
            errorBubble(getString(R.string.ai_key_missing))
        }
        // Возвращаем прежнюю переписку: из памяти (после «Назад») или из Firestore (после входа) — в onViewCreated.
        GiftAssistant.resetFor(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid)
        if (GiftAssistant.transcript.isNotEmpty()) replayTranscript()
        return screen
    }

    private var imeShown = false
    private var imeListener: android.view.ViewTreeObserver.OnGlobalLayoutListener? = null

    private fun replayTranscript() {
        chips.visibility = View.GONE
        GiftAssistant.transcript.forEach { (userText, answer) ->
            userText?.let(::userBubble)
            answer?.let(::assistantBubble)
        }
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (!GiftAssistant.loaded) {
            viewLifecycleOwner.lifecycleScope.launch {
                if (GiftAssistant.loadSaved() && !busy) replayTranscript()
            }
        }
        // Когда открыта клавиатура, прячем навбар, чтобы поле ввода было прямо над ней.
        val column = view.findViewWithTag<View>("nav_inset") ?: return
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            val ime = androidx.core.view.ViewCompat.getRootWindowInsets(view)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            if (ime != imeShown) {
                imeShown = ime
                (activity as? MainActivity)?.setBottomNavigationForIme(!ime)
                column.setPadding(column.paddingLeft, column.paddingTop, column.paddingRight, dp(12) + if (ime) 0 else dp(NAV_SPACE))
                if (ime) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
        imeListener = listener
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    override fun onDestroyView() {
        imeListener?.let { view?.viewTreeObserver?.removeOnGlobalLayoutListener(it) }
        imeListener = null
        if (imeShown) (activity as? MainActivity)?.setBottomNavigationForIme(true)
        imeShown = false
        super.onDestroyView()
    }

    private companion object {
        /** Совпадает с отступом под навбар в MainActivity (NAV_SPACE_DP). */
        const val NAV_SPACE = 100
    }

    private fun send(raw: String) {
        val text = raw.trim()
        if (text.isBlank() || busy) return
        if (model.products.isEmpty()) {
            Toast.makeText(requireContext(), R.string.ai_catalog_loading, Toast.LENGTH_SHORT).show()
            return
        }
        busy = true
        input.setText("")
        chips.visibility = View.GONE
        userBubble(text)
        history += "user" to text
        GiftAssistant.transcript += text to null
        val typing = typingBubble()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val answer = GiftAssistant.ask(history, model.products, replyLanguage())
                messages.removeView(typing)
                history += "assistant" to answer.reply.ifBlank { getString(R.string.ai_default_reply) }
                GiftAssistant.transcript += null to answer
                GiftAssistant.persist()
                assistantBubble(answer)
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Ушли с экрана, не дождавшись ответа: убираем неотвеченный вопрос, чтобы чат не «завис».
                history.removeLastOrNull()
                GiftAssistant.transcript.removeLastOrNull()
                throw e
            } catch (e: GiftAssistant.AssistantException) {
                messages.removeView(typing)
                history.removeLastOrNull()
                GiftAssistant.transcript.removeLastOrNull()
                errorBubble(if (e.arg != null) getString(e.messageRes, e.arg) else getString(e.messageRes))
            } catch (e: Exception) {
                messages.removeView(typing)
                history.removeLastOrNull()
                GiftAssistant.transcript.removeLastOrNull()
                errorBubble(getString(R.string.ai_failed))
            } finally {
                busy = false
            }
        }
    }

    // ---------- Сообщения ----------

    private fun userBubble(text: String) {
        val bubble = TextView(requireContext()).apply {
            this.text = text
            font(15f, 400, R.color.altyn_on_forest)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                val r = dp(20).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, dp(6).toFloat(), dp(6).toFloat(), r, r)
                setColor(0xFF1F4D3A.toInt())
            }
            setPadding(dp(16), dp(11), dp(16), dp(11))
        }
        addMessage(bubble, Gravity.END)
    }

    private fun assistantBubble(answer: GiftAssistant.Answer) {
        val context = requireContext()
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(TextView(context).apply {
            text = answer.reply.ifBlank { getString(R.string.ai_default_reply) }
            font(15f, 400, R.color.altyn_graphite)
            background = GradientDrawable().apply {
                val r = dp(20).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, r, r, dp(6).toFloat(), dp(6).toFloat())
                setColor(color(R.color.altyn_card_white))
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
            setPadding(dp(16), dp(12), dp(16), dp(12))
        })

        // Только товары, которые действительно есть в каталоге.
        val byId = model.products.associateBy { it.id }
        val found = answer.productIds.mapNotNull { byId[it] }.distinctBy { it.id }
        if (found.isNotEmpty()) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            found.forEach { product -> row.addView(productCard(product), LinearLayout.LayoutParams(dp(156), -2).apply { marginEnd = dp(10) }) }
            column.addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                addView(row)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }

        if (answer.packaging.isNotEmpty() || answer.cardText.isNotBlank()) {
            val tips = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(color(R.color.altyn_tab_track))
                }
                setPadding(dp(16), dp(12), dp(16), dp(14))
            }
            if (answer.packaging.isNotEmpty()) {
                tips.addView(TextView(context).apply { text = getString(R.string.ai_how_to_wrap); font(14f, 600, R.color.altyn_graphite) })
                answer.packaging.forEach { tip ->
                    tips.addView(TextView(context).apply {
                        text = "•  $tip"
                        font(14f, 400, R.color.altyn_graphite)
                        setPadding(0, dp(4), 0, 0)
                    })
                }
            }
            if (answer.cardText.isNotBlank()) {
                tips.addView(TextView(context).apply {
                    text = getString(R.string.ai_card_text)
                    font(14f, 600, R.color.altyn_graphite)
                    setPadding(0, dp(if (answer.packaging.isEmpty()) 0 else 12), 0, 0)
                })
                tips.addView(TextView(context).apply {
                    text = "«${answer.cardText}»"
                    font(14f, 400, R.color.altyn_graphite)
                    setTypeface(typeface, android.graphics.Typeface.ITALIC)
                    setPadding(0, dp(4), 0, 0)
                    setOnLongClickListener {
                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Открытка", answer.cardText))
                        Toast.makeText(context, R.string.ai_copied, Toast.LENGTH_SHORT).show()
                        true
                    }
                })
            }
            column.addView(tips, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
        addMessage(column, Gravity.START, fullWidth = true)
    }

    private fun productCard(product: ShopProduct): View {
        val context = requireContext()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(color(R.color.altyn_card_white))
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
            setPadding(dp(8), dp(8), dp(8), dp(10))
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }
        val photo = FrameLayout(context).apply {
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(color(R.color.altyn_tab_track)) }
            clipToOutline = true
            contentDescription = product.name
        }
        product.imageUrl?.takeIf(String::isNotBlank)?.let { url ->
            val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            photo.addView(image, FrameLayout.LayoutParams(-1, -1))
            ProductImageLoader.load(image, url)
        }
        card.addView(photo, LinearLayout.LayoutParams(-1, dp(130)))
        card.addView(TextView(context).apply {
            text = product.name
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            font(13f, 500, R.color.altyn_graphite)
            setPadding(dp(2), dp(8), dp(2), 0)
        })
        card.addView(TextView(context).apply {
            text = product.price
            font(14f, 600, R.color.altyn_forest_green)
            setPadding(dp(2), dp(2), dp(2), 0)
        })
        card.addView(TextView(context).apply {
            fun render() {
                val inCart = model.isInCart(product)
                text = getString(if (inCart) R.string.in_cart_check else R.string.add_to_cart)
                font(13f, 600, if (inCart) R.color.altyn_forest_green else R.color.altyn_on_forest)
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    if (inCart) setStroke(dp(1), color(R.color.altyn_forest_green)) else setColor(color(R.color.altyn_forest_green))
                }
            }
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
            render()
            setOnClickListener {
                if (!model.isInCart(product)) {
                    if (model.addToCart(product)) {
                        (activity as? MainActivity)?.refreshCartBadge()
                        Toast.makeText(context, R.string.added_to_cart, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, R.string.out_of_stock, Toast.LENGTH_SHORT).show()
                    }
                }
                render()
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        return card
    }

    private fun typingBubble(): View {
        val context = requireContext()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(color(R.color.altyn_card_white))
                setStroke(dp(1), color(R.color.altyn_card_border))
            }
            setPadding(dp(14), dp(10), dp(16), dp(10))
        }
        row.addView(ProgressBar(context).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(0xFF1F4D3A.toInt())
        }, LinearLayout.LayoutParams(dp(18), dp(18)))
        row.addView(TextView(context).apply {
            text = getString(R.string.ai_thinking)
            font(14f, 400, R.color.altyn_field_hint)
            setPadding(dp(10), 0, 0, 0)
        })
        addMessage(row, Gravity.START)
        return row
    }

    private fun errorBubble(text: String) {
        val bubble = TextView(requireContext()).apply {
            this.text = text
            font(14f, 400, R.color.altyn_warning)
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(color(R.color.altyn_warning_surface))
            }
            setPadding(dp(16), dp(11), dp(16), dp(11))
        }
        addMessage(bubble, Gravity.START)
    }

    private fun addMessage(view: View, gravity: Int, fullWidth: Boolean = false) {
        val width = if (fullWidth) -1 else -2
        if (!fullWidth && view is TextView) view.maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        messages.addView(view, LinearLayout.LayoutParams(width, -2).apply {
            this.gravity = gravity
            topMargin = dp(10)
        })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- Общие ----------

    private fun TextView.font(size: Float, weight: Int, colorRes: Int) {
        textSize = size
        typeface = ResourcesCompat.getFont(context, R.font.inter)
        setFontVariationSettings("'wght' $weight")
        setTextColor(color(colorRes))
    }

    /** Язык ответа помощника — по языку интерфейса. */
    private fun replyLanguage(): String = when (resources.configuration.locales[0].language) {
        "kk" -> "казахский"
        "en" -> "английский"
        else -> "русский"
    }

    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}


/**
 * Новогодняя гирлянда: провисающий провод и лампочки, которые мягко мерцают по очереди.
 * Рисуется сама, без картинок; анимация идёт только пока экран открыт.
 */
class GarlandView(context: android.content.Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val wire = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0x665B6B5E
    }
    private val bulb = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(0xFFE9CF8E.toInt(), 0xFFD0645A.toInt(), 0xFF8FAA8B.toInt(), 0xFFFFF3D6.toInt(), 0xFFC9A24B.toInt())
    private val path = android.graphics.Path()
    private val measure = android.graphics.PathMeasure()
    private val point = FloatArray(2)
    private val startTime = System.nanoTime()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val top = 4f * density
        val sag = height - 14f * density
        // Три провисающих дуги по ширине экрана.
        path.reset()
        path.moveTo(0f, top)
        val spans = 3
        for (i in 0 until spans) {
            val x0 = w * i / spans
            val x1 = w * (i + 1) / spans
            path.quadTo((x0 + x1) / 2f, sag, x1, top)
        }
        canvas.drawPath(path, wire)

        measure.setPath(path, false)
        val length = measure.length
        val step = 30f * density
        val time = (System.nanoTime() - startTime) / 1_000_000_000f
        var distance = step / 2
        var index = 0
        while (distance < length) {
            measure.getPosTan(distance, point, null)
            val glow = 0.35f + 0.65f * ((kotlin.math.sin(time * 2.2f + index * 1.3f) + 1f) / 2f)
            val c = colors[index % colors.size]
            bulb.color = c
            bulb.alpha = (glow * 70).toInt()
            canvas.drawCircle(point[0], point[1] + 5f * density, 9f * density, bulb)
            bulb.alpha = (110 + glow * 145).toInt()
            canvas.drawCircle(point[0], point[1] + 5f * density, 4.2f * density, bulb)
            distance += step
            index++
        }
        if (isAttachedToWindow && windowVisibility == VISIBLE) postInvalidateOnAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postInvalidateOnAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) postInvalidateOnAnimation()
    }
}
