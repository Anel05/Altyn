package kz.altyn.market.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.data.model.Order
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * Уведомления внутри приложения (работают на бесплатном тарифе Firebase, без Cloud Functions):
 * приложение «слушает» заказы в Firestore в реальном времени и показывает красивый баннер сверху,
 * а все события складывает в «Уведомления» под колокольчиком.
 *
 * Покупателю: заказ собирается / в пути / доставлен, новинки брендов из подписок.
 * Продавцу: новый заказ, покупатель отменил заказ.
 */
object NotificationHub {

    enum class Type { PACKING, SHIPPED, DELIVERED, NEW_ORDER, CANCELLED, ARRIVAL }

    data class Notice(
        val id: String,
        val type: Type,
        val title: String,
        val body: String,
        val time: Long,
        val read: Boolean,
        /** orderId (заказы) или числовой id товара (новинки). */
        val target: String,
        /** Фото товара из заказа или новинки — показываем вместо значка. */
        val image: String = ""
    )

    private const val PREFS = "altyn_notifications"
    private const val MAX_NOTICES = 60

    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread

    private var activityRef: WeakReference<MainActivity>? = null
    private var buyerListener: ListenerRegistration? = null
    private var sellerListener: ListenerRegistration? = null
    private var currentUid: String? = null
    private val authListener = FirebaseAuth.AuthStateListener { auth -> restart(auth.currentUser?.uid) }

    /** Подключить к экрану: вызывается из MainActivity.onCreate. */
    fun attach(activity: MainActivity) {
        activityRef = WeakReference(activity)
        FirebaseAuth.getInstance().addAuthStateListener(authListener)
    }

    fun detach(activity: MainActivity) {
        if (activityRef?.get() === activity) activityRef = null
        FirebaseAuth.getInstance().removeAuthStateListener(authListener)
        stopListeners()
        currentUid = null
    }

    private fun stopListeners() {
        buyerListener?.remove(); buyerListener = null
        sellerListener?.remove(); sellerListener = null
    }

    private fun restart(uid: String?) {
        if (uid == currentUid && buyerListener != null) return
        stopListeners()
        currentUid = uid
        val context = activityRef?.get() ?: return
        refreshUnread(context)
        if (uid == null) return
        val orders = FirebaseFirestore.getInstance().collection("orders")
        buyerListener = orders.whereEqualTo("buyerId", uid).addSnapshotListener { snapshot, _ ->
            snapshot ?: return@addSnapshotListener
            handleOrders(snapshot.documents.mapNotNull { it.toOrder() }, asSeller = false)
        }
        sellerListener = orders.whereEqualTo("sellerId", uid).addSnapshotListener { snapshot, _ ->
            snapshot ?: return@addSnapshotListener
            handleOrders(snapshot.documents.mapNotNull { it.toOrder() }, asSeller = true)
        }
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toOrder(): Order? =
        runCatching { toObject(Order::class.java)?.let { if (it.orderId.isBlank()) it.copy(orderId = id) else it } }.getOrNull()

    /**
     * Сравниваем статусы с запомненными. Первый запуск — просто запоминаем (без лавины уведомлений).
     * Изменения, случившиеся пока приложение было закрыто, тоже попадут в «Уведомления».
     */
    private fun handleOrders(orders: List<Order>, asSeller: Boolean) {
        val context = activityRef?.get() ?: return
        val prefix = if (asSeller) "s:" else "b:"
        // Отдельно для заказов покупателя и продавца: у каждого свой «первый запуск»
        val key = userKey(if (asSeller) "notif_seen_s" else "notif_seen_b")
        val prefs = prefs(context)
        val firstRun = !prefs.contains(key)
        val seen = JSONObject(prefs.getString(key, "{}") ?: "{}")
        val fresh = mutableListOf<Notice>()
        orders.forEach { order ->
            val k = prefix + order.orderId
            val before = seen.optString(k, "")
            val now = order.status
            if (!firstRun && before != now) {
                noticeFor(context, order, before, asSeller)?.let(fresh::add)
            }
            seen.put(k, now)
        }
        prefs.edit().putString(key, seen.toString()).apply()
        fresh.forEach { add(context, it, showBanner = true) }
    }

    private fun noticeFor(context: Context, order: Order, before: String, asSeller: Boolean): Notice? {
        val number = order.number()
        val photo = order.items.firstOrNull { it.imageUrl.isNotBlank() }?.imageUrl.orEmpty()
        val id = "${order.orderId}:${order.status}:${if (asSeller) "s" else "b"}"
        val time = System.currentTimeMillis()
        if (asSeller) {
            return when {
                before.isEmpty() && order.status == "PENDING" -> {
                    val count = order.items.sumOf { it.quantity }
                    Notice(id, Type.NEW_ORDER,
                        context.getString(R.string.notif_new_order_title, money(order.total)),
                        context.getString(R.string.notif_new_order_body, number, context.resources.getQuantityString(R.plurals.products, count, count)),
                        time, false, order.orderId, photo)
                }
                order.status == "CANCELLED" && before.isNotEmpty() -> Notice(id, Type.CANCELLED,
                    context.getString(R.string.notif_cancelled_title), number, time, false, order.orderId, photo)
                else -> null
            }
        }
        // Покупатель: новый заказ (сам только что оформил) и отмену (сам отменил) не показываем
        if (before.isEmpty()) return null
        return when (order.status) {
            "PROCESSING" -> Notice(id, Type.PACKING, context.getString(R.string.notif_processing_title, number),
                context.getString(R.string.notif_processing_body), time, false, order.orderId, photo)
            "SHIPPED" -> Notice(id, Type.SHIPPED, context.getString(R.string.notif_shipped_title, number),
                context.getString(R.string.notif_shipped_body), time, false, order.orderId, photo)
            "DELIVERED" -> Notice(id, Type.DELIVERED, context.getString(R.string.notif_delivered_title, number),
                context.getString(R.string.notif_delivered_body), time, false, order.orderId, photo)
            else -> null
        }
    }

    /** Новинки от брендов из подписок (вызывает главная, когда обновился каталог). */
    fun checkArrivals(context: Context, products: List<ShopProduct>, followed: Set<String>) {
        if (FirebaseAuth.getInstance().currentUser == null || products.isEmpty()) return
        val prefs = prefs(context)
        val key = userKey("notif_arrivals_ts")
        val newest = products.maxOf { it.createdAt }
        val last = prefs.getLong(key, 0L)
        prefs.edit().putLong(key, maxOf(newest, last)).apply()
        if (last == 0L || followed.isEmpty()) return
        products.filter { it.storeId in followed && it.createdAt > last }
            .sortedByDescending { it.createdAt }.take(3)
            .forEach { p ->
                add(context, Notice("arrival:${p.firestoreId}", Type.ARRIVAL,
                    context.getString(R.string.notif_arrival_title, p.seller), p.name,
                    System.currentTimeMillis(), false, p.id.toString(), p.imageUrl.orEmpty()), showBanner = true)
            }
    }

    // ---------- Хранение (у каждого аккаунта своё) ----------

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(context: Context): List<Notice> {
        val raw = prefs(context).getString(userKey("notif_list"), "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            runCatching {
                Notice(o.getString("id"), Type.valueOf(o.getString("type")), o.getString("title"), o.getString("body"),
                    o.getLong("time"), o.optBoolean("read"), o.optString("target"), o.optString("image"))
            }.getOrNull()
        }
    }

    private fun save(context: Context, list: List<Notice>) {
        val array = JSONArray()
        list.take(MAX_NOTICES).forEach { n ->
            array.put(JSONObject().put("id", n.id).put("type", n.type.name).put("title", n.title).put("body", n.body)
                .put("time", n.time).put("read", n.read).put("target", n.target).put("image", n.image))
        }
        prefs(context).edit().putString(userKey("notif_list"), array.toString()).apply()
        refreshUnread(context)
    }

    private fun add(context: Context, notice: Notice, showBanner: Boolean) {
        val list = all(context)
        if (list.any { it.id == notice.id }) return
        save(context, listOf(notice) + list)
        if (showBanner) activityRef?.get()?.let { NoticeBanner.show(it, notice) }
    }

    fun markRead(context: Context, id: String) = save(context, all(context).map { if (it.id == id) it.copy(read = true) else it })
    fun markAllRead(context: Context) = save(context, all(context).map { it.copy(read = true) })
    fun refreshUnread(context: Context) { _unread.value = all(context).count { !it.read } }

    /** Куда ведёт уведомление. */
    fun open(activity: MainActivity, notice: Notice) {
        markRead(activity, notice.id)
        when (notice.type) {
            Type.NEW_ORDER, Type.CANCELLED -> activity.openSellerStudio()
            Type.ARRIVAL -> notice.target.toIntOrNull()?.let(activity::openProduct)
            else -> activity.supportFragmentManager.commit {
                setReorderingAllowed(true)
                replace(R.id.fragment_container, OrderDetailFragment.newInstance(notice.target))
                addToBackStack("order_detail")
            }
        }
    }

    private fun money(value: Double) = "%,.0f".format(Locale.US, value).replace(',', ' ') + " ₸"

    /** Иконка и цвет по типу уведомления. */
    fun style(type: Type): Pair<Int, Int> = when (type) {
        Type.PACKING -> R.drawable.ic_line_package to 0xFFC9A24B.toInt()
        Type.SHIPPED -> R.drawable.ic_line_pin to 0xFF2E4A7D.toInt()
        Type.DELIVERED -> R.drawable.ic_line_gift to 0xFF1F4D3A.toInt()
        Type.NEW_ORDER -> R.drawable.ic_nav_bag to 0xFF1F4D3A.toInt()
        Type.CANCELLED -> R.drawable.ic_line_close to 0xFFA05252.toInt()
        Type.ARRIVAL -> R.drawable.ic_fill_heart to 0xFFE98FA4.toInt()
    }
}

private fun Context.dpx(v: Int) = (v * resources.displayMetrics.density).toInt()

private fun TextView.noticeFont(size: Float, weight: Int, colorRes: Int) {
    textSize = size
    typeface = ResourcesCompat.getFont(context, R.font.inter)
    setFontVariationSettings("'wght' $weight")
    setTextColor(ContextCompat.getColor(context, colorRes))
}

/**
 * Фото товара (скруглённый квадрат) с маленьким значком типа в углу.
 * Если фото нет — цветной кружок со значком.
 */
private fun noticeVisual(context: Context, notice: NotificationHub.Notice, sizeDp: Int, fallbackImage: String = ""): View {
    val image = notice.image.ifBlank { fallbackImage }
    if (image.isBlank()) return noticeIcon(context, notice.type, sizeDp)
    val (icon, tone) = NotificationHub.style(notice.type)
    return FrameLayout(context).apply {
        clipChildren = false
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                cornerRadius = context.dpx(14).toFloat()
                setColor(ContextCompat.getColor(context, R.color.altyn_tab_track))
            }
            clipToOutline = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            ProductImageLoader.load(this, image)
        }, FrameLayout.LayoutParams(-1, -1).apply { setMargins(0, 0, context.dpx(4), context.dpx(4)) })
        addView(FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(tone)
                setStroke(context.dpx(2), ContextCompat.getColor(context, R.color.altyn_card_white))
            }
            elevation = context.dpx(2).toFloat()
            addView(ImageView(context).apply {
                setImageResource(icon)
                setColorFilter(Color.WHITE)
            }, FrameLayout.LayoutParams(context.dpx(11), context.dpx(11), Gravity.CENTER))
        }, FrameLayout.LayoutParams(context.dpx(22), context.dpx(22), Gravity.BOTTOM or Gravity.END))
    }
}

/** Цветной кружок с иконкой типа уведомления. */
private fun noticeIcon(context: Context, type: NotificationHub.Type, sizeDp: Int): View {
    val (icon, tone) = NotificationHub.style(type)
    return FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(tone, 0x2E))
        }
        addView(ImageView(context).apply {
            setImageResource(icon)
            setColorFilter(tone)
        }, FrameLayout.LayoutParams(context.dpx(sizeDp / 2), context.dpx(sizeDp / 2), Gravity.CENTER))
    }
}

/**
 * Баннер сверху экрана: выезжает с «пружинкой», висит 4 секунды и уезжает.
 * Смахнуть вверх — закрыть, нажать — открыть заказ / товар / Seller Studio.
 */
object NoticeBanner {
    private var current: View? = null

    @SuppressLint("ClickableViewAccessibility")
    fun show(activity: MainActivity, notice: NotificationHub.Notice) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        current?.let { root.removeView(it) }
        val topInset = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: activity.dpx(28)

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(activity.dpx(14), activity.dpx(12), activity.dpx(16), activity.dpx(12))
            background = GradientDrawable().apply {
                cornerRadius = activity.dpx(24).toFloat()
                setColor(ContextCompat.getColor(activity, R.color.altyn_card_white))
                setStroke(activity.dpx(1), ContextCompat.getColor(activity, R.color.altyn_card_border))
            }
            elevation = activity.dpx(12).toFloat()
        }
        card.addView(noticeVisual(activity, notice, 46), LinearLayout.LayoutParams(activity.dpx(46), activity.dpx(46)))
        card.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dpx(12), 0, 0, 0)
            addView(TextView(activity).apply { text = notice.title; maxLines = 2; noticeFont(15f, 600, R.color.altyn_graphite) })
            addView(TextView(activity).apply { text = notice.body; maxLines = 2; noticeFont(13f, 400, R.color.altyn_field_hint); setPadding(0, activity.dpx(2), 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            setMargins(activity.dpx(12), topInset + activity.dpx(8), activity.dpx(12), 0)
        })
        current = card

        fun hide() {
            if (current !== card) return
            current = null
            card.animate().translationY(-card.height - activity.dpx(80).toFloat()).alpha(0f).setDuration(220)
                .withEndAction { root.removeView(card) }.start()
        }

        card.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
        card.translationY = -activity.dpx(160).toFloat()
        card.alpha = 0f
        card.animate().translationY(0f).alpha(1f).setDuration(420).setInterpolator(OvershootInterpolator(1.1f)).start()
        val autoHide = Runnable { hide() }
        card.postDelayed(autoHide, 4200)

        var downY = 0f
        card.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; card.removeCallbacks(autoHide) }
                MotionEvent.ACTION_MOVE -> card.translationY = (e.rawY - downY).coerceAtMost(0f)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dy = e.rawY - downY
                    when {
                        dy < -activity.dpx(30) -> hide()
                        kotlin.math.abs(dy) < activity.dpx(8) && e.actionMasked == MotionEvent.ACTION_UP -> {
                            hide()
                            NotificationHub.open(activity, notice)
                        }
                        else -> {
                            card.animate().translationY(0f).setDuration(160).start()
                            card.postDelayed(autoHide, 2500)
                        }
                    }
                }
            }
            true
        }
    }
}

/** «Уведомления» под колокольчиком: «Сегодня» / «Ранее», непрочитанные с золотой точкой. */
class NotificationsFragment : Fragment() {

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dpx(16), context.dpx(14), context.dpx(16), context.dpx(24))
        }
        return ScrollView(context).apply {
            clipToPadding = false
            setBackgroundColor(ContextCompat.getColor(context, R.color.altyn_warm_white))
            addView(page)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val page = (view as ScrollView).getChildAt(0) as LinearLayout
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                NotificationHub.unread.collect { render(page) }
            }
        }
        // Подгружаем заказы, чтобы у старых уведомлений тоже появились фото товаров
        viewLifecycleOwner.lifecycleScope.launch {
            val model = (activity as? MainActivity)?.shopViewModel ?: return@launch
            if (model.buyerOrders.value.isEmpty()) {
                runCatching { model.loadBuyerOrders() }
                if (isAdded && getView() != null && view.isAttachedToWindow) render(page)
            }
        }
    }

    private fun render(page: LinearLayout) {
        val context = requireContext()
        page.removeAllViews()
        val notices = NotificationHub.all(context)

        // Шапка: «Назад», заголовок, «Прочитать все»
        page.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(FrameLayout(context).apply {
                setBackgroundResource(R.drawable.bg_home_circle)
                contentDescription = getString(R.string.back)
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_line_chevron_left)
                    setColorFilter(ContextCompat.getColor(context, R.color.altyn_graphite))
                }, FrameLayout.LayoutParams(context.dpx(22), context.dpx(22), Gravity.CENTER))
                setOnClickListener { parentFragmentManager.popBackStack() }
            }, LinearLayout.LayoutParams(context.dpx(52), context.dpx(52)))
            addView(TextView(context).apply {
                text = getString(R.string.notifications_title)
                noticeFont(24f, 600, R.color.altyn_graphite)
                // всегда в одну строку: если не влезает — шрифт уменьшается, а не переносится буква
                maxLines = 1
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, 16, 24, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                setPadding(context.dpx(14), 0, context.dpx(8), 0)
            }, LinearLayout.LayoutParams(0, context.dpx(40), 1f).apply { gravity = Gravity.CENTER_VERTICAL })
            if (notices.any { !it.read }) addView(TextView(context).apply {
                text = getString(R.string.notif_read_all)
                noticeFont(13f, 600, R.color.altyn_forest_green)
                maxLines = 1
                setPadding(context.dpx(12), context.dpx(8), context.dpx(12), context.dpx(8))
                background = GradientDrawable().apply {
                    cornerRadius = context.dpx(18).toFloat()
                    setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.altyn_forest_green), 0x1A))
                }
                setOnClickListener { NotificationHub.markAllRead(context) }
            })
        })

        if (notices.isEmpty()) {
            page.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(context.dpx(24), context.dpx(90), context.dpx(24), 0)
                addView(FrameLayout(context).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ContextCompat.getColor(context, R.color.altyn_tab_track)) }
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_line_bell)
                        setColorFilter(ContextCompat.getColor(context, R.color.altyn_gold))
                    }, FrameLayout.LayoutParams(context.dpx(36), context.dpx(36), Gravity.CENTER))
                }, LinearLayout.LayoutParams(context.dpx(88), context.dpx(88)))
                addView(TextView(context).apply {
                    text = getString(R.string.notif_empty_title)
                    gravity = Gravity.CENTER
                    noticeFont(19f, 600, R.color.altyn_graphite)
                    setPadding(0, context.dpx(18), 0, context.dpx(6))
                })
                addView(TextView(context).apply {
                    text = getString(R.string.notif_empty_text)
                    gravity = Gravity.CENTER
                    noticeFont(14f, 400, R.color.altyn_field_hint)
                })
            })
            return
        }

        val dayStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val (today, earlier) = notices.partition { it.time >= dayStart }
        listOf(R.string.notif_today to today, R.string.notif_earlier to earlier).forEach { (title, items) ->
            if (items.isEmpty()) return@forEach
            page.addView(TextView(context).apply {
                text = getString(title)
                noticeFont(15f, 600, R.color.altyn_field_hint)
                setPadding(context.dpx(4), context.dpx(22), 0, context.dpx(8))
            })
            items.forEachIndexed { index, notice ->
                val row = noticeRow(notice)
                page.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dpx(8) })
                row.alpha = 0f
                row.translationY = context.dpx(10).toFloat()
                row.animate().alpha(1f).translationY(0f).setStartDelay(30L * index.coerceAtMost(8)).setDuration(240).start()
            }
        }
    }

    private fun noticeRow(notice: NotificationHub.Notice): View {
        val context = requireContext()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpx(14), context.dpx(14), context.dpx(14), context.dpx(14))
            background = GradientDrawable().apply {
                cornerRadius = context.dpx(22).toFloat()
                setColor(ContextCompat.getColor(context, if (notice.read) R.color.altyn_card_white else R.color.altyn_tint_sand))
                setStroke(context.dpx(1), ContextCompat.getColor(context, R.color.altyn_card_border))
            }
            // для старых уведомлений без фото подставляем фото из заказа, если он загружен
            val fallback = (activity as? MainActivity)?.shopViewModel?.buyerOrders?.value
                ?.firstOrNull { it.orderId == notice.target }?.items?.firstOrNull { it.imageUrl.isNotBlank() }?.imageUrl.orEmpty()
            addView(noticeVisual(context, notice, 56, fallback), LinearLayout.LayoutParams(context.dpx(56), context.dpx(56)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dpx(12), 0, context.dpx(8), 0)
                addView(TextView(context).apply { text = notice.title; noticeFont(15f, if (notice.read) 500 else 600, R.color.altyn_graphite) })
                addView(TextView(context).apply { text = notice.body; maxLines = 2; noticeFont(13f, 400, R.color.altyn_field_hint); setPadding(0, context.dpx(2), 0, 0) })
                addView(TextView(context).apply { text = ago(notice.time); noticeFont(12f, 400, R.color.altyn_field_hint); setPadding(0, context.dpx(4), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!notice.read) addView(View(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ContextCompat.getColor(context, R.color.altyn_gold)) }
            }, LinearLayout.LayoutParams(context.dpx(10), context.dpx(10)))
            setOnClickListener { (activity as? MainActivity)?.let { NotificationHub.open(it, notice) } }
        }
    }

    private fun ago(time: Long): String {
        val minutes = ((System.currentTimeMillis() - time) / 60_000).toInt()
        return when {
            minutes < 1 -> getString(R.string.notif_now)
            minutes < 60 -> getString(R.string.notif_min, minutes)
            minutes < 24 * 60 -> getString(R.string.notif_hours, minutes / 60)
            else -> java.text.SimpleDateFormat("d MMMM, HH:mm", resources.configuration.locales[0]).format(java.util.Date(time))
        }
    }
}
