package kz.altyn.market.ui

import android.os.Bundle
import android.view.View
import android.widget.*
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.content.Intent
import android.net.Uri
import android.view.animation.OvershootInterpolator
import android.text.Editable
import android.text.TextWatcher
import android.text.InputFilter
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.viewmodel.ShopViewModel
import kz.altyn.market.data.model.Review
import kz.altyn.market.data.model.Order
import kz.altyn.market.data.repository.ReviewRepository
import com.google.firebase.auth.FirebaseAuth
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


/**
 * Оформление заказа в стиле Altyn: доставка и оплата — карточки-переключатели,
 * адрес с определением по геолокации, состав заказа, расчёт итога и кнопка снизу.
 * Логика прежняя: оплата картой → PaymentFragment, при получении → заказ сразу.
 */
class CheckoutFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()
    private var deliveryAddress: EditText? = null
    private var courier = true
    private var payByCard = true
    private var actionButton: Button? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        fun c(id: Int) = androidx.core.content.ContextCompat.getColor(ctx, id)
        fun TextView.font(size: Float, weight: Int, colorRes: Int) {
            textSize = size
            typeface = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.inter)
            setFontVariationSettings("'wght' $weight")
            setTextColor(c(colorRes))
        }
        fun card(selected: Boolean = false) = GradientDrawable().apply {
            cornerRadius = flowDp(22).toFloat()
            setColor(c(R.color.altyn_card_white))
            setStroke(flowDp(if (selected) 2 else 1), c(if (selected) R.color.altyn_forest_green else R.color.altyn_card_border))
        }

        view.setBackgroundColor(c(R.color.altyn_warm_white))
        view.setPadding(flowDp(16), flowDp(14), flowDp(16), flowDp(12))
        view.findViewById<TextView>(R.id.flow_title).visibility = View.GONE
        view.findViewById<TextView>(R.id.flow_back).visibility = View.GONE
        val body = view.findViewById<LinearLayout>(R.id.flow_body)
        body.removeAllViews()
        body.setPadding(0, 0, 0, flowDp(12))

        // Шапка: круглая «Назад», заголовок, число товаров
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        header.addView(FrameLayout(ctx).apply {
            setBackgroundResource(R.drawable.bg_home_circle)
            contentDescription = getString(R.string.back)
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_line_chevron_left); setColorFilter(c(R.color.altyn_graphite)) },
                FrameLayout.LayoutParams(flowDp(22), flowDp(22), android.view.Gravity.CENTER))
            setOnClickListener { parentFragmentManager.popBackStack() }
        }, LinearLayout.LayoutParams(flowDp(52), flowDp(52)))
        header.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(flowDp(14), 0, 0, 0)
            addView(TextView(ctx).apply { text = getString(R.string.checkout_title); font(22f, 600, R.color.altyn_graphite) })
            addView(TextView(ctx).apply { text = getString(R.string.items_and_sum, model.getCartItemCount(), money(model.cartTotal())); font(14f, 400, R.color.altyn_field_hint) })
        })
        body.addView(header)

        fun section(title: String) = body.addView(TextView(ctx).apply {
            text = title
            letterSpacing = -0.02f
            font(20f, 600, R.color.altyn_graphite)
            setPadding(flowDp(4), flowDp(26), 0, flowDp(12))
        })

        // Карточки-переключатели: иконка, заголовок, подпись, кружок выбора.
        fun option(holder: LinearLayout, icon: Int, title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                background = card(selected)
                setPadding(flowDp(16), flowDp(14), flowDp(16), flowDp(14))
                setOnClickListener { onClick() }
            }
            row.addView(FrameLayout(ctx).apply {
                setBackgroundResource(R.drawable.bg_soft_circle)
                addView(ImageView(ctx).apply { setImageResource(icon); setColorFilter(c(R.color.altyn_graphite)) },
                    FrameLayout.LayoutParams(flowDp(22), flowDp(22), android.view.Gravity.CENTER))
            }, LinearLayout.LayoutParams(flowDp(44), flowDp(44)))
            row.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(flowDp(14), 0, flowDp(8), 0)
                addView(TextView(ctx).apply { text = title; font(16f, 500, R.color.altyn_graphite) })
                addView(TextView(ctx).apply { text = subtitle; font(13f, 400, R.color.altyn_field_hint) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (selected) setColor(c(R.color.altyn_forest_green)) else setStroke(flowDp(2), c(R.color.altyn_card_border))
                }
            }, LinearLayout.LayoutParams(flowDp(20), flowDp(20)))
            holder.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = flowDp(10) })
        }

        val totals = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val deliveryHolder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val paymentHolder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        // Курьер: 1 500 ₸, от 10 000 ₸ — бесплатно; пункт выдачи — всегда бесплатно.
        fun fee() = if (courier) courierFee(model.cartTotal()) else 0L
        fun renderTotals() {
            totals.removeAllViews()
            fun line(label: String, value: String, bold: Boolean) = totals.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, flowDp(if (bold) 10 else 4), 0, 0)
                addView(TextView(ctx).apply { text = label; font(if (bold) 18f else 15f, if (bold) 600 else 400, if (bold) R.color.altyn_graphite else R.color.altyn_field_hint) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(ctx).apply { text = value; font(if (bold) 18f else 15f, if (bold) 600 else 400, R.color.altyn_graphite) })
            })
            line(getString(R.string.goods), money(model.cartTotal()), false)
            line(getString(R.string.delivery), if (fee() == 0L) getString(R.string.free) else money(fee()), false)
            line(getString(R.string.total), money(model.cartTotal() + fee()), true)
            actionButton?.text = getString(if (payByCard) R.string.pay_btn else R.string.place_order_btn, money(model.cartTotal() + fee()))
        }
        fun renderDelivery() {
            deliveryHolder.removeAllViews()
            option(deliveryHolder, R.drawable.ic_line_package, getString(R.string.courier), getString(if (courierFee(model.cartTotal()) == 0L) R.string.courier_sub_free else R.string.courier_sub), courier) { courier = true; renderDelivery(); renderTotals() }
            option(deliveryHolder, R.drawable.ic_line_store, getString(R.string.pickup), getString(R.string.pickup_sub), !courier) { courier = false; renderDelivery(); renderTotals() }
        }
        fun renderPayment() {
            paymentHolder.removeAllViews()
            val saved = DemoCards.defaultCard(ctx)
            option(paymentHolder, R.drawable.ic_nav_bag, getString(R.string.pay_card),
                saved?.let { getString(R.string.pay_card_saved, "${it.brand.label(ctx)} ${it.masked}") } ?: getString(R.string.pay_card_new),
                payByCard) { payByCard = true; renderPayment(); renderTotals() }
            option(paymentHolder, R.drawable.ic_line_info, getString(R.string.pay_on_delivery), getString(R.string.pay_on_delivery_sub), !payByCard) { payByCard = false; renderPayment(); renderTotals() }
        }

        section(getString(R.string.delivery))
        renderDelivery()
        body.addView(deliveryHolder)

        // Адрес
        val addressCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = card()
            setPadding(flowDp(16), flowDp(14), flowDp(16), flowDp(14))
        }
        addressCard.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_line_pin); setColorFilter(c(R.color.altyn_graphite)) }, LinearLayout.LayoutParams(flowDp(20), flowDp(20)))
            addView(TextView(ctx).apply { text = getString(R.string.delivery_address); font(16f, 500, R.color.altyn_graphite); setPadding(flowDp(10), 0, 0, 0) })
        })
        val address = EditText(ctx).apply {
            hint = getString(R.string.address_hint)
            setSingleLine(true)
            textSize = 16f
            setTextColor(c(R.color.altyn_graphite))
            setHintTextColor(c(R.color.altyn_field_hint))
            background = GradientDrawable().apply { cornerRadius = flowDp(14).toFloat(); setColor(c(R.color.altyn_tab_track)) }
            setPadding(flowDp(14), flowDp(14), flowDp(14), flowDp(14))
            setText(ctx.getSharedPreferences("altyn_shopping", 0).getString(userKey(KEY_ADDRESS), ""))
        }
        deliveryAddress = address
        addressCard.addView(address, LinearLayout.LayoutParams(-1, -2).apply { topMargin = flowDp(12) })
        addressCard.addView(TextView(ctx).apply {
            text = getString(R.string.detect_location)
            font(15f, 500, R.color.altyn_forest_green)
            setPadding(flowDp(4), flowDp(14), 0, flowDp(2))
            detectButton = this
            setOnClickListener { fillCurrentAddress() }
        })
        body.addView(addressCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = flowDp(4) })

        // Состав заказа
        section(getString(R.string.your_order_n, model.getCartItemCount()))
        val orderCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = card()
            setPadding(flowDp(14), flowDp(6), flowDp(14), flowDp(6))
        }
        model.cart.forEachIndexed { index, product ->
            if (index > 0) orderCard.addView(View(ctx).apply { setBackgroundColor(c(R.color.altyn_card_border)) }, LinearLayout.LayoutParams(-1, flowDp(1)))
            val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(0, flowDp(10), 0, flowDp(10)) }
            val photo = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply { cornerRadius = flowDp(14).toFloat(); setColor(c(R.color.altyn_tab_track)) }
                clipToOutline = true
            }
            product.imageUrl?.takeIf(String::isNotBlank)?.let { ProductImageLoader.load(photo, it) }
            line.addView(photo, LinearLayout.LayoutParams(flowDp(64), flowDp(64)))
            line.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(flowDp(12), 0, flowDp(8), 0)
                addView(TextView(ctx).apply { text = product.name; maxLines = 2; font(15f, 500, R.color.altyn_graphite) })
                addView(TextView(ctx).apply { text = "${product.seller} · ×${model.getCartQuantity(product)}"; font(13f, 400, R.color.altyn_field_hint) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            line.addView(TextView(ctx).apply { text = product.price; font(15f, 600, R.color.altyn_graphite) })
            orderCard.addView(line)
        }
        body.addView(orderCard)

        section(getString(R.string.payment))
        renderPayment()
        body.addView(paymentHolder)

        body.addView(totals, LinearLayout.LayoutParams(-1, -2).apply { topMargin = flowDp(14); leftMargin = flowDp(4); rightMargin = flowDp(4) })

        // Кнопка внизу экрана
        val button = view.findViewById<Button>(R.id.flow_action)
        actionButton = button
        button.visibility = View.VISIBLE
        button.isAllCaps = false
        button.textSize = 16f
        button.setTextColor(Color.WHITE)
        button.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF1F4D3A.toInt())
        (button as? com.google.android.material.button.MaterialButton)?.apply { cornerRadius = flowDp(28); insetTop = 0; insetBottom = 0 }
        button.layoutParams = (button.layoutParams as LinearLayout.LayoutParams).apply { height = flowDp(56); topMargin = flowDp(8) }
        renderTotals()

        button.setOnClickListener {
            val addr = address.text.toString().trim()
            if (addr.isBlank()) { address.error = getString(R.string.enter_address); address.requestFocus(); return@setOnClickListener }
            val deliveryLabel = if (courier) "Курьер — 1 500 ₸" else "Пункт выдачи — бесплатно"
            if (payByCard) {
                // Оплата картой: сохранённая карта или форма новой; заказ — только после успешной оплаты.
                ctx.getSharedPreferences("altyn_shopping", 0).edit().putString(userKey(KEY_ADDRESS), addr).apply()
                parentFragmentManager.commit { replace(R.id.fragment_container, PaymentFragment.newInstance(addr, fee(), if (courier) "COURIER" else "PICKUP")); addToBackStack("payment") }
                return@setOnClickListener
            }
            createOrder(addr, deliveryLabel, "При получении · учебная оплата")
        }
    }

    private fun money(amount: Long) = "%,d".format(Locale.US, amount).replace(',', ' ') + " ₸"

    private fun createOrder(
        addr: String,
        delivery: String,
        payment: String
    )
    {
        val prefs = requireContext()
            .getSharedPreferences("altyn_shopping", 0)

        viewLifecycleOwner.lifecycleScope.launch {
            val actionButton = this@CheckoutFragment.actionButton
                ?: return@launch

            actionButton.isEnabled = false
            // Сразу показываем, что заказ оформляется (запись в базу занимает пару секунд).
            actionButton.text = getString(R.string.placing_order)
            Toast.makeText(requireContext(), R.string.placing_order, Toast.LENGTH_SHORT).show()

            try {
                // Доставка и оплата — кодами (их проверяют правила Firestore), итог = товары + доставка.
                val orders = model.checkoutWithFirestore(
                    addr,
                    deliveryMethod = if (courier) "COURIER" else "PICKUP",
                    deliveryFee = if (courier) courierFee(model.cartTotal()) else 0L,
                    paymentMethod = "CASH_ON_DELIVERY"
                )
                val orderId = if (orders.size == 1) orders.first().number() else getString(R.string.orders_multi, resources.getQuantityString(R.plurals.orders, orders.size, orders.size), orders.joinToString { it.number() })

                prefs.edit()
                    .putString(userKey(KEY_ADDRESS), addr)
                    .apply()

                parentFragmentManager.commit {
                    replace(
                        R.id.fragment_container,
                        OrderSuccessFragment.newInstance(orderId)
                    )
                    addToBackStack("order_success")
                }

                (activity as? MainActivity)?.refreshCartBadge()

            } catch (e: Exception) {
                android.util.Log.e(
                    "ALTYN_CHECKOUT",
                    "Ошибка оформления заказа",
                    e
                )

                Toast.makeText(
                    requireContext(),
                    requireContext().friendlyError(e.localizedMessage, R.string.order_failed),
                    Toast.LENGTH_LONG
                ).show()

                actionButton.isEnabled = true
                actionButton.text = getString(R.string.place_order_btn, money(model.cartTotal() + if (courier) courierFee(model.cartTotal()) else 0L))
            }
        }
    }


    // ---------- Адрес по геолокации ----------
    // Раньше брали только «последнюю известную» точку — её часто нет, и кнопка молча не срабатывала.
    // Теперь: проверяем, включена ли геолокация, запрашиваем свежую точку (с тайм-аутом),
    // а адрес по координатам ищем в фоне, чтобы не подвешивать экран.

    private var detectButton: TextView? = null
    private var locating = false
    private var locationListener: android.location.LocationListener? = null
    private var locationCancel: android.os.CancellationSignal? = null
    private val locationHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val locationPermission = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) fillCurrentAddress()
        else context?.let { Toast.makeText(it, getString(R.string.geo_manual), Toast.LENGTH_LONG).show() }
    }

    private fun hasLocationPermission(context: android.content.Context) =
        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    @android.annotation.SuppressLint("MissingPermission")
    private fun fillCurrentAddress() {
        val context = context ?: return
        if (!hasLocationPermission(context)) {
            locationPermission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        val manager = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
        if (!androidx.core.location.LocationManagerCompat.isLocationEnabled(manager)) {
            androidx.appcompat.app.AlertDialog.Builder(context)
                .setTitle(R.string.geo_off_title)
                .setMessage(R.string.geo_off_text)
                .setPositiveButton(R.string.geo_open_settings) { _, _ ->
                    runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        if (locating) return

        // Свежая «последняя» точка (до 10 минут) — сразу, без ожидания
        val providers = manager.getProviders(true)
        val last = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 10 * 60_000L) {
            resolveAddress(last)
            return
        }

        val provider = when {
            android.location.LocationManager.NETWORK_PROVIDER in providers -> android.location.LocationManager.NETWORK_PROVIDER
            android.location.LocationManager.GPS_PROVIDER in providers -> android.location.LocationManager.GPS_PROVIDER
            else -> providers.firstOrNull()
        }
        if (provider == null) {
            if (last != null) resolveAddress(last) else Toast.makeText(context, getString(R.string.geo_failed), Toast.LENGTH_LONG).show()
            return
        }
        setLocating(true)
        val done = { location: android.location.Location? ->
            if (locating) {
                stopLocationUpdates(manager)
                setLocating(false)
                val best = location ?: last
                if (best != null) resolveAddress(best)
                else this.context?.let { Toast.makeText(it, getString(R.string.geo_failed), Toast.LENGTH_LONG).show() }
            }
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val signal = android.os.CancellationSignal().also { locationCancel = it }
                manager.getCurrentLocation(provider, signal, androidx.core.content.ContextCompat.getMainExecutor(context)) { done(it) }
            } else {
                val listener = object : android.location.LocationListener {
                    override fun onLocationChanged(location: android.location.Location) { done(location) }
                    @Deprecated("API < 29") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
                    override fun onProviderEnabled(p: String) {}
                    override fun onProviderDisabled(p: String) {}
                }
                locationListener = listener
                manager.requestLocationUpdates(provider, 0L, 0f, listener, android.os.Looper.getMainLooper())
            }
            // Не ждём бесконечно: через 15 секунд берём то, что есть
            locationHandler.postDelayed({ done(null) }, 15_000L)
        } catch (_: SecurityException) {
            setLocating(false)
            Toast.makeText(context, getString(R.string.geo_no_permission), Toast.LENGTH_LONG).show()
        }
    }

    private fun stopLocationUpdates(manager: android.location.LocationManager? = null) {
        locationHandler.removeCallbacksAndMessages(null)
        locationCancel?.cancel(); locationCancel = null
        val m = manager ?: context?.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
        locationListener?.let { runCatching { m?.removeUpdates(it) } }
        locationListener = null
    }

    private fun setLocating(value: Boolean) {
        locating = value
        detectButton?.apply {
            text = getString(if (value) R.string.geo_detecting else R.string.detect_location)
            alpha = if (value) 0.6f else 1f
        }
    }

    /** Адрес по координатам ищем в фоне; если сервис адресов недоступен — подставляем координаты. */
    private fun resolveAddress(location: android.location.Location) {
        val context = context ?: return
        setLocating(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                if (!android.location.Geocoder.isPresent()) null
                else runCatching {
                    @Suppress("DEPRECATION")
                    android.location.Geocoder(context, Locale.getDefault())
                        .getFromLocation(location.latitude, location.longitude, 1)
                        ?.firstOrNull()?.getAddressLine(0)
                }.getOrNull()
            }
            if (view == null) return@launch
            setLocating(false)
            if (text.isNullOrBlank()) {
                deliveryAddress?.setText(String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude))
                Toast.makeText(context, getString(R.string.geo_address_failed), Toast.LENGTH_LONG).show()
            } else {
                deliveryAddress?.setText(text)
                deliveryAddress?.setSelection(text.length)
            }
        }
    }

    override fun onDestroyView() {
        stopLocationUpdates()
        locating = false
        detectButton = null
        super.onDestroyView()
    }
    companion object { private const val LOCATION_REQUEST=4102 }
}

// Старая форма карты заменена на PaymentFragment и AddCardFragment (DemoPayment.kt).

class OrderSuccessFragment : Fragment(R.layout.fragment_shopping_flow) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.flow_title).text = getString(R.string.order_placed)
        val body=view.findViewById<LinearLayout>(R.id.flow_body).apply { gravity=android.view.Gravity.CENTER }
        // Милая анимация: кролик в цветочной шляпке упаковывает заказ в коробку.
        val bunny = BunnyPackingView(requireContext()).apply {
            contentDescription = getString(R.string.bunny_packing_cd)
            alpha = 0f; scaleX = .6f; scaleY = .6f
        }
        body.addView(bunny, LinearLayout.LayoutParams(-1, flowDp(230)).apply { gravity = android.view.Gravity.CENTER; bottomMargin = flowDp(12) })
        bunny.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(700).setInterpolator(OvershootInterpolator(1.2f)).start()
        body.addView(label(requireContext(), getString(R.string.order_thanks, arguments?.getString("id").orEmpty())).apply { gravity=android.view.Gravity.CENTER; textSize=18f })
        view.findViewById<Button>(R.id.flow_action).apply { text = getString(R.string.my_orders); setOnClickListener { parentFragmentManager.commit { replace(R.id.fragment_container, OrdersFragment()); addToBackStack("orders") } } }
    }
    companion object { fun newInstance(id: String) = OrderSuccessFragment().apply { arguments = Bundle().apply { putString("id", id) } } }
}

/**
 * «Мои заказы»: шапка с круглой «Назад», вкладки «Активные / Завершённые» с плавающей таблеткой,
 * карточки заказов (статус цветной плашкой, мини-шкала прогресса, фото товаров, сумма).
 */
class OrdersFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()
    private var showCompleted = false
    private var indicator: TabIndicator? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        view.setBackgroundColor(c(R.color.altyn_warm_white))
        view.setPadding(dp(16), dp(14), dp(16), 0)
        view.findViewById<TextView>(R.id.flow_title).visibility = View.GONE
        view.findViewById<TextView>(R.id.flow_back).visibility = View.GONE
        view.findViewById<Button>(R.id.flow_action).visibility = View.GONE
        val body = view.findViewById<LinearLayout>(R.id.flow_body)
        body.removeAllViews()
        body.setPadding(0, 0, 0, dp(24))

        // Шапка
        val subtitle = TextView(ctx).apply { font(14f, 400, R.color.altyn_field_hint) }
        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(FrameLayout(ctx).apply {
                setBackgroundResource(R.drawable.bg_home_circle)
                contentDescription = getString(R.string.back)
                addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_line_chevron_left); setColorFilter(c(R.color.altyn_graphite)) },
                    FrameLayout.LayoutParams(dp(22), dp(22), android.view.Gravity.CENTER))
                setOnClickListener { (activity as? MainActivity)?.returnToProfile() }
            }, LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, 0, 0)
                addView(TextView(ctx).apply { text = getString(R.string.my_orders); font(24f, 600, R.color.altyn_graphite) })
                addView(subtitle)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })

        // Вкладки с плавающей таблеткой
        val tabs = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setBackgroundResource(R.drawable.bg_home_tabs)
        }
        fun tab(textRes: Int) = TextView(ctx).apply { text = getString(textRes); gravity = android.view.Gravity.CENTER }
        val active = tab(R.string.orders_active)
        val completed = tab(R.string.orders_completed)
        tabs.addView(active, LinearLayout.LayoutParams(0, -1, 1f))
        tabs.addView(completed, LinearLayout.LayoutParams(0, -1, 1f))
        body.addView(tabs, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(18) })
        indicator = TabIndicator(tabs, c(R.color.altyn_card_white), dp(19).toFloat())

        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, 0) }
        body.addView(list)

        fun styleTabs() {
            active.font(14f, if (!showCompleted) 600 else 500, if (!showCompleted) R.color.altyn_forest_green else R.color.altyn_graphite)
            completed.font(14f, if (showCompleted) 600 else 500, if (showCompleted) R.color.altyn_forest_green else R.color.altyn_graphite)
        }
        fun select(done: Boolean, animate: Boolean) {
            if (animate && done == showCompleted) return
            val direction = if (done) 1 else -1
            showCompleted = done
            styleTabs()
            indicator?.select(if (done) completed else active, animate)
            if (animate) list.slideSwap(direction) { render(list, subtitle) } else render(list, subtitle)
        }
        active.setOnClickListener { select(false, animate = true) }
        completed.setOnClickListener { select(true, animate = true) }
        styleTabs()
        indicator?.select(active, animate = false)
        list.addView(TextView(ctx).apply {
            text = getString(R.string.orders_loading_dots)
            gravity = android.view.Gravity.CENTER
            font(15f, 400, R.color.altyn_field_hint)
            setPadding(0, dp(40), 0, 0)
        })

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                model.loadBuyerOrders()
                render(list, subtitle)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                list.removeAllViews()
                list.addView(TextView(ctx).apply {
                    text = ctx.friendlyError(e.localizedMessage, R.string.orders_load_failed)
                    gravity = android.view.Gravity.CENTER
                    font(15f, 400, R.color.altyn_field_hint)
                    setPadding(0, dp(40), 0, 0)
                })
            }
        }
    }

    override fun onDestroyView() {
        indicator = null
        super.onDestroyView()
    }

    private fun render(list: LinearLayout, subtitle: TextView) {
        if (!isAdded) return
        list.removeAllViews()
        val all = model.buyerOrders.value
        val archived = setOf("DELIVERED", "CANCELLED")
        val activeCount = all.count { it.status !in archived }
        subtitle.text = if (all.isEmpty()) "" else getString(R.string.orders_summary, activeCount, all.size - activeCount)
        val filtered = all.filter { if (showCompleted) it.status in archived else it.status !in archived }
            .sortedByDescending { it.createdAt }
        if (filtered.isEmpty()) {
            list.addView(emptyState())
            return
        }
        filtered.forEachIndexed { index, order ->
            val card = orderCard(order)
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            // Карточки появляются лесенкой
            card.alpha = 0f
            card.translationY = dp(14).toFloat()
            card.animate().alpha(1f).translationY(0f).setStartDelay(40L * index.coerceAtMost(6)).setDuration(260).start()
        }
    }

    private fun orderCard(order: Order): View {
        val ctx = requireContext()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(c(R.color.altyn_card_white))
                setStroke(dp(1), c(R.color.altyn_card_border))
            }
            setOnClickListener {
                parentFragmentManager.commit {
                    replace(R.id.fragment_container, OrderDetailFragment.newInstance(order.orderId))
                    addToBackStack("order_detail")
                }
            }
        }
        // Номер, дата и статус
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        top.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(ctx).apply { text = getString(R.string.order_n, order.number()); font(16f, 600, R.color.altyn_graphite) })
            addView(TextView(ctx).apply {
                text = SimpleDateFormat("d MMMM yyyy · HH:mm", resources.configuration.locales[0]).format(Date(order.createdAt))
                font(13f, 400, R.color.altyn_field_hint)
                setPadding(0, dp(2), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(statusChip(order.status))
        card.addView(top)

        // Мини-шкала прогресса для активных заказов
        if (order.status !in setOf("DELIVERED", "CANCELLED")) {
            val step = listOf("PENDING", "PROCESSING", "SHIPPED", "DELIVERED").indexOf(order.status).coerceAtLeast(0)
            val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            (0..3).forEach { i ->
                bar.addView(View(ctx).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(3).toFloat()
                        setColor(c(if (i <= step) R.color.altyn_forest_green else R.color.altyn_tab_track))
                    }
                }, LinearLayout.LayoutParams(0, dp(5), 1f).apply { if (i > 0) marginStart = dp(4) })
            }
            card.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        }

        // Фото товаров
        val photos = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        order.items.take(4).forEach { item ->
            photos.addView(ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(c(R.color.altyn_tab_track)) }
                clipToOutline = true
                contentDescription = item.name
                if (item.imageUrl.isNotBlank()) ProductImageLoader.load(this, item.imageUrl)
            }, LinearLayout.LayoutParams(dp(58), dp(58)).apply { marginEnd = dp(8) })
        }
        if (order.items.size > 4) {
            photos.addView(TextView(ctx).apply {
                text = "+${order.items.size - 4}"
                gravity = android.view.Gravity.CENTER
                font(14f, 600, R.color.altyn_graphite)
                background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(c(R.color.altyn_tab_track)) }
            }, LinearLayout.LayoutParams(dp(58), dp(58)))
        }
        card.addView(photos, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        // Количество, сумма и стрелка
        val count = order.items.sumOf { it.quantity }
        val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        bottom.addView(TextView(ctx).apply {
            text = resources.getQuantityString(R.plurals.products, count, count)
            font(14f, 400, R.color.altyn_field_hint)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        bottom.addView(TextView(ctx).apply {
            text = "%,.0f".format(Locale.US, order.total).replace(',', ' ') + " ₸"
            font(17f, 600, R.color.altyn_graphite)
        })
        bottom.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_line_chevron_right)
            setColorFilter(c(R.color.altyn_field_hint))
        }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(6) })
        card.addView(bottom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        return card
    }

    /** Цветная плашка статуса: мягкий оттенок фона и насыщенный текст. */
    private fun statusChip(status: String): View {
        val (labelRes, tone) = when (status) {
            "PENDING" -> R.string.status_pending to c(R.color.altyn_gold)
            "PROCESSING" -> R.string.status_processing to c(R.color.altyn_sage_green)
            "SHIPPED" -> R.string.status_shipped to 0xFF2E4A7D.toInt()
            "DELIVERED" -> R.string.status_delivered to c(R.color.altyn_forest_green)
            "CANCELLED" -> R.string.status_cancelled to c(R.color.altyn_warning)
            else -> R.string.status_pending to c(R.color.altyn_graphite)
        }
        return TextView(requireContext()).apply {
            text = getString(labelRes)
            font(12f, 600, R.color.altyn_graphite)
            // В тёмной теме текст осветляем, в светлой — слегка затемняем, чтобы плашка читалась.
            val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            setTextColor(androidx.core.graphics.ColorUtils.blendARGB(tone, if (night) Color.WHITE else Color.BLACK, if (night) 0.45f else 0.15f))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(androidx.core.graphics.ColorUtils.blendARGB(c(R.color.altyn_card_white), tone, 0.16f))
            }
            setPadding(dp(11), dp(6), dp(11), dp(6))
        }
    }

    /** Пусто: прыгающий кролик и подсказка. Анимация останавливается, когда экран закрыт. */
    private fun emptyState(): View {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(20), dp(48), dp(20), dp(28))
        }
        val rabbit = TextView(ctx).apply {
            text = "🐰"
            textSize = 72f
            gravity = android.view.Gravity.CENTER
            contentDescription = getString(R.string.bunny_cd)
        }
        box.addView(rabbit, LinearLayout.LayoutParams(-1, dp(110)))
        val density = resources.displayMetrics.density
        val animator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 950
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            addUpdateListener { animation ->
                val phase = animation.animatedValue as Float
                rabbit.translationY = -8 * density * phase
                rabbit.rotation = -2f * phase
            }
        }
        rabbit.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { if (!animator.isStarted) animator.start() }
            override fun onViewDetachedFromWindow(v: View) { animator.cancel() }
        })
        box.addView(TextView(ctx).apply {
            text = getString(if (showCompleted) R.string.no_completed_orders else R.string.no_active_orders)
            gravity = android.view.Gravity.CENTER
            font(19f, 600, R.color.altyn_graphite)
            setPadding(dp(8), dp(18), dp(8), dp(6))
        })
        box.addView(TextView(ctx).apply {
            text = getString(if (showCompleted) R.string.completed_hint else R.string.active_hint)
            gravity = android.view.Gravity.CENTER
            font(14f, 400, R.color.altyn_field_hint)
        })
        return box
    }

    private fun c(id: Int) = androidx.core.content.ContextCompat.getColor(requireContext(), id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun TextView.font(size: Float, weight: Int, colorRes: Int) {
        textSize = size
        typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.inter)
        setFontVariationSettings("'wght' $weight")
        setTextColor(c(colorRes))
    }
}

/**
 * Детали заказа в стиле Altyn: круглая «Назад», номер и дата, шкала статуса,
 * карточки товаров (нажатие открывает товар), доставка и оплата, итог и отмена.
 */
class OrderDetailFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        view.setBackgroundColor(c(R.color.altyn_warm_white))
        view.setPadding(dp(16), dp(14), dp(16), 0)
        view.findViewById<TextView>(R.id.flow_title).visibility = View.GONE
        view.findViewById<TextView>(R.id.flow_back).visibility = View.GONE
        view.findViewById<Button>(R.id.flow_action).visibility = View.GONE
        val body = view.findViewById<LinearLayout>(R.id.flow_body)
        body.removeAllViews()
        body.setPadding(0, 0, 0, dp(24))

        val orderId = arguments?.getString("orderId").orEmpty()
        body.addView(header(getString(R.string.order_details), null))
        body.addView(TextView(ctx).apply {
            text = getString(R.string.orders_loading_dots)
            font(15f, 400, R.color.altyn_field_hint)
            setPadding(0, dp(24), 0, 0)
        })

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val order = model.buyerOrders.value.firstOrNull { it.orderId == orderId }
                    ?: kz.altyn.market.data.repository.OrderRepository().getOrderById(orderId)
                    ?: throw IllegalStateException(getString(R.string.order_not_found))
                val uid = FirebaseAuth.getInstance().currentUser?.uid
                val existingReviews = if (order.status == "DELIVERED" && uid != null) {
                    runCatching { ReviewRepository().getBuyerReviews(uid) }.getOrDefault(emptyList())
                } else emptyList()
                render(body, order, existingReviews, uid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                body.removeAllViews()
                body.addView(header(getString(R.string.order_details), null))
                body.addView(TextView(ctx).apply {
                    text = ctx.friendlyError(e.localizedMessage, R.string.order_load_failed)
                    font(15f, 400, R.color.altyn_field_hint)
                    setPadding(0, dp(24), 0, 0)
                })
            }
        }
    }

    private fun render(body: LinearLayout, order: Order, reviews: List<Review>, uid: String?) {
        val ctx = requireContext()
        body.removeAllViews()
        val date = SimpleDateFormat("d MMMM yyyy · HH:mm", resources.configuration.locales[0]).format(Date(order.createdAt))
        body.addView(header(getString(R.string.order_n, order.number()), date))

        // ---------- Статус ----------
        body.addView(card().apply {
            addView(TextView(ctx).apply { text = getString(R.string.order_status_title); font(17f, 600, R.color.altyn_graphite) })
            if (order.status == "CANCELLED") {
                addView(statusChip(getString(R.string.status_cancelled), cancelled = true), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
                addView(TextView(ctx).apply {
                    text = getString(R.string.order_cancelled_note)
                    font(14f, 400, R.color.altyn_field_hint)
                    setPadding(0, dp(8), 0, 0)
                })
            } else {
                addView(timeline(order.status), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            }
        }, cardParams())

        // ---------- Товары ----------
        body.addView(sectionTitle(getString(R.string.order_items)))
        order.items.forEach { item ->
            val onSale = model.products.firstOrNull { it.firestoreId == item.productId }
            val itemCard = card()
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            val photo = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(c(R.color.altyn_tab_track)) }
                clipToOutline = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            if (item.imageUrl.isNotBlank()) ProductImageLoader.load(photo, item.imageUrl)
            row.addView(photo, LinearLayout.LayoutParams(dp(76), dp(76)))
            row.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(8), 0)
                addView(TextView(ctx).apply { text = item.name; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; font(15f, 500, R.color.altyn_graphite) })
                addView(TextView(ctx).apply { text = getString(R.string.qty_price, item.quantity, money(item.price)); font(14f, 400, R.color.altyn_field_hint); setPadding(0, dp(4), 0, 0) })
                addView(TextView(ctx).apply { text = money(item.price * item.quantity); font(15f, 600, R.color.altyn_graphite); setPadding(0, dp(4), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (onSale != null) {
                row.addView(ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_line_chevron_right)
                    setColorFilter(c(R.color.altyn_field_hint))
                }, LinearLayout.LayoutParams(dp(20), dp(20)))
                row.setOnClickListener { (activity as? MainActivity)?.openProduct(onSale.id) }
            } else {
                row.setOnClickListener { Toast.makeText(ctx, R.string.not_on_sale, Toast.LENGTH_SHORT).show() }
            }
            itemCard.addView(row)

            // Отзыв — только после доставки
            if (order.status == "DELIVERED") {
                val previous = reviews.firstOrNull { it.orderId == order.orderId && it.productId == item.productId }
                val reviewButton = pill(
                    if (previous != null) getString(R.string.review_sent, previous.rating) else "★  " + getString(R.string.leave_review),
                    filled = false
                ).apply { isEnabled = previous == null; alpha = if (previous == null) 1f else 0.6f }
                reviewButton.setOnClickListener { showReviewDialog(order, item.productId, item.name, uid, reviewButton) }
                itemCard.addView(reviewButton, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(14) })
            }
            body.addView(itemCard, cardParams())
        }

        // ---------- Доставка и оплата ----------
        body.addView(sectionTitle(getString(R.string.delivery_payment_title)))
        body.addView(card().apply {
            addView(infoRow(R.drawable.ic_line_pin, order.address))
            if (order.deliveryMethod.isNotBlank()) {
                val method = getString(if (order.deliveryMethod == "COURIER") R.string.courier else R.string.pickup)
                val fee = if (order.deliveryFee > 0) money(order.deliveryFee) else getString(R.string.free)
                addView(infoRow(if (order.deliveryMethod == "COURIER") R.drawable.ic_line_package else R.drawable.ic_line_store, "$method · $fee"))
            }
            if (order.paymentMethod.isNotBlank()) {
                addView(infoRow(R.drawable.ic_nav_bag,
                    getString(if (order.paymentMethod == "CARD") R.string.pay_card else R.string.pay_on_delivery)))
            }
        }, cardParams())

        // ---------- Итог ----------
        val itemsTotal = if (order.itemsTotal > 0) order.itemsTotal else order.items.sumOf { it.price * it.quantity }
        body.addView(card().apply {
            addView(totalLine(getString(R.string.goods), money(itemsTotal), bold = false))
            addView(totalLine(getString(R.string.delivery), if (order.deliveryFee > 0) money(order.deliveryFee) else getString(R.string.free), bold = false))
            addView(View(ctx).apply { setBackgroundColor(c(R.color.altyn_card_border)) }, LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(10); bottomMargin = dp(4) })
            addView(totalLine(getString(R.string.total), money(order.total), bold = true))
        }, cardParams())

        // ---------- Отмена (пока продавец не взял заказ в работу) ----------
        if (order.status == "PENDING") {
            val cancel = pill(getString(R.string.cancel_order), filled = false, warning = true)
            cancel.setOnClickListener {
                AlertDialog.Builder(ctx)
                    .setTitle(R.string.cancel_order_q)
                    .setMessage(R.string.cancel_order_text)
                    .setNegativeButton(R.string.keep_order, null)
                    .setPositiveButton(R.string.cancel_order) { _, _ ->
                        cancel.isEnabled = false
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                model.cancelOrder(order.orderId)
                                Toast.makeText(requireContext(), R.string.order_cancelled, Toast.LENGTH_SHORT).show()
                                parentFragmentManager.popBackStack()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                cancel.isEnabled = true
                                Toast.makeText(requireContext(), R.string.cancel_failed, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    .show()
            }
            body.addView(cancel, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(18) })
        }
    }

    // ---------- Элементы страницы ----------

    private fun header(title: String, subtitle: String?): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        row.addView(FrameLayout(ctx).apply {
            setBackgroundResource(R.drawable.bg_home_circle)
            contentDescription = getString(R.string.back)
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_line_chevron_left); setColorFilter(c(R.color.altyn_graphite)) },
                FrameLayout.LayoutParams(dp(22), dp(22), android.view.Gravity.CENTER))
            setOnClickListener { parentFragmentManager.popBackStack() }
        }, LinearLayout.LayoutParams(dp(52), dp(52)))
        row.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
            addView(TextView(ctx).apply { text = title; font(21f, 600, R.color.altyn_graphite) })
            if (subtitle != null) addView(TextView(ctx).apply { text = subtitle; font(14f, 400, R.color.altyn_field_hint) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        return row
    }

    /** Шкала: Принят → Собирается → В пути → Доставлен. Пройденные — зелёные, текущий — с золотым ободком. */
    private fun timeline(status: String): View {
        val ctx = requireContext()
        val steps = listOf("PENDING" to R.string.status_pending, "PROCESSING" to R.string.status_processing,
            "SHIPPED" to R.string.status_shipped, "DELIVERED" to R.string.status_delivered)
        val current = steps.indexOfFirst { it.first == status }.coerceAtLeast(0)
        val wrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val track = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        steps.indices.forEach { i ->
            if (i > 0) track.addView(View(ctx).apply {
                setBackgroundColor(c(if (i <= current) R.color.altyn_forest_green else R.color.altyn_card_border))
            }, LinearLayout.LayoutParams(0, dp(3), 1f))
            track.addView(FrameLayout(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c(if (i <= current) R.color.altyn_forest_green else R.color.altyn_card_border))
                    if (i == current) setStroke(dp(3), c(R.color.altyn_gold))
                }
                if (i < current || (i == current && status == "DELIVERED")) addView(TextView(ctx).apply {
                    text = "✓"; gravity = android.view.Gravity.CENTER; textSize = 11f; setTextColor(c(R.color.altyn_on_forest))
                }, FrameLayout.LayoutParams(-1, -1))
            }, LinearLayout.LayoutParams(dp(if (i == current) 22 else 18), dp(if (i == current) 22 else 18)))
        }
        wrap.addView(track)
        val labels = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        steps.forEachIndexed { i, (_, res) ->
            labels.addView(TextView(ctx).apply {
                text = getString(res)
                gravity = when (i) { 0 -> android.view.Gravity.START; steps.lastIndex -> android.view.Gravity.END; else -> android.view.Gravity.CENTER }
                font(12f, if (i == current) 600 else 400, if (i <= current) R.color.altyn_graphite else R.color.altyn_field_hint)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        wrap.addView(labels)
        return wrap
    }

    private fun statusChip(text: String, cancelled: Boolean) = TextView(requireContext()).apply {
        this.text = text
        font(13f, 600, if (cancelled) R.color.altyn_warning else R.color.altyn_forest_green)
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(c(R.color.altyn_tab_track))
        }
        setPadding(dp(12), dp(6), dp(12), dp(6))
    }

    private fun infoRow(icon: Int, text: String) = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(0, dp(6), 0, dp(6))
        addView(ImageView(context).apply { setImageResource(icon); setColorFilter(c(R.color.altyn_forest_green)) }, LinearLayout.LayoutParams(dp(22), dp(22)))
        addView(TextView(context).apply { this.text = text; font(15f, 400, R.color.altyn_graphite); setPadding(dp(12), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun totalLine(label: String, value: String, bold: Boolean) = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(if (bold) 8 else 4), 0, 0)
        addView(TextView(context).apply { text = label; font(if (bold) 18f else 15f, if (bold) 600 else 400, if (bold) R.color.altyn_graphite else R.color.altyn_field_hint) },
            LinearLayout.LayoutParams(0, -2, 1f))
        addView(TextView(context).apply { text = value; font(if (bold) 18f else 15f, if (bold) 600 else 500, R.color.altyn_graphite) })
    }

    private fun sectionTitle(text: String) = TextView(requireContext()).apply {
        this.text = text
        font(18f, 600, R.color.altyn_graphite)
        setPadding(dp(4), dp(22), 0, dp(10))
    }

    private fun card() = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(c(R.color.altyn_card_white))
            setStroke(dp(1), c(R.color.altyn_card_border))
        }
    }

    private fun cardParams() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }

    private fun pill(text: String, filled: Boolean, warning: Boolean = false) = TextView(requireContext()).apply {
        this.text = text
        gravity = android.view.Gravity.CENTER
        val tone = if (warning) R.color.altyn_warning else R.color.altyn_forest_green
        font(15f, 600, if (filled) R.color.altyn_on_forest else tone)
        background = GradientDrawable().apply {
            cornerRadius = dp(26).toFloat()
            if (filled) setColor(c(tone)) else setStroke(dp(1), c(tone))
        }
    }

    /** Отзыв: звёзды 1–5 и текст; после отправки обновляем каталог (рейтинг) и кнопку. */
    private fun showReviewDialog(order: Order, productId: String, name: String, uid: String?, button: TextView) {
        val ctx = requireContext()
        var selectedRating = 5
        val stars = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER }
        fun updateStars(score: Int) {
            for (i in 0 until stars.childCount) {
                (stars.getChildAt(i) as TextView).apply {
                    text = if (i < score) "★" else "☆"
                    setTextColor(if (i < score) c(R.color.altyn_gold) else Color.LTGRAY)
                }
            }
        }
        (1..5).forEach { value ->
            stars.addView(TextView(ctx).apply {
                textSize = 34f
                gravity = android.view.Gravity.CENTER
                setPadding(dp(5), 0, dp(5), 0)
                setOnClickListener { selectedRating = value; updateStars(value) }
            })
        }
        updateStars(selectedRating)
        val reviewText = EditText(ctx).apply { hint = getString(R.string.review_hint); minLines = 3; maxLines = 6 }
        val form = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(label(ctx, getString(R.string.your_rating)))
            addView(stars)
            addView(label(ctx, getString(R.string.your_review)))
            addView(reviewText)
        }
        AlertDialog.Builder(ctx)
            .setTitle(name)
            .setView(form)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.send, null)
            .create()
            .apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val text = reviewText.text.toString().trim()
                        if (text.isBlank()) { reviewText.error = getString(R.string.write_review); return@setOnClickListener }
                        if (uid == null) { Toast.makeText(ctx, R.string.sign_in_required, Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                        val send = getButton(AlertDialog.BUTTON_POSITIVE)
                        send.isEnabled = false
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                ReviewRepository().addReview(Review(productId = productId, buyerId = uid, orderId = order.orderId, rating = selectedRating, text = text))
                                model.loadProducts()
                                button.text = getString(R.string.review_sent, selectedRating)
                                button.isEnabled = false
                                button.alpha = 0.6f
                                Toast.makeText(requireContext(), R.string.review_thanks, Toast.LENGTH_LONG).show()
                                dismiss()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                send.isEnabled = true
                                Toast.makeText(requireContext(), requireContext().friendlyError(e.localizedMessage, R.string.review_failed), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                show()
            }
    }

    private fun money(value: Double) = "%,.0f".format(Locale.US, value).replace(',', ' ') + " ₸"
    private fun c(id: Int) = androidx.core.content.ContextCompat.getColor(requireContext(), id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun TextView.font(size: Float, weight: Int, colorRes: Int) {
        textSize = size
        typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.inter)
        setFontVariationSettings("'wght' $weight")
        setTextColor(c(colorRes))
    }

    companion object {
        fun newInstance(orderId: String) = OrderDetailFragment().apply {
            arguments = Bundle().apply { putString("orderId", orderId) }
        }
    }
}

private class Code39View(context:android.content.Context,private val value:String):View(context) {
    private val codes=mapOf('0' to "nnnwwnwnn",'1' to "wnnwnnnnw",'2' to "nnwwnnnnw",'3' to "wnwwnnnnn",'4' to "nnnwwnnnw",'5' to "wnnwwnnnn",'6' to "nnwwwnnnn",'7' to "nnnwnnwnw",'8' to "wnnwnnwnn",'9' to "nnwwnnwnn",'A' to "wnnnnwnnw",'L' to "wnnwnwnnn",'*' to "nwnnwnwnn")
    override fun onDraw(canvas:android.graphics.Canvas) { super.onDraw(canvas); val text="*${value.uppercase(Locale.ROOT).filter { it in codes.keys }}*"; val units=text.sumOf { ch -> codes[ch].orEmpty().sumOf { if(it=='w') 3 else 1 } }+text.length-1; val narrow=width.toFloat()/units; var x=0f; val paint=android.graphics.Paint().apply { color=Color.BLACK }
        text.forEachIndexed { index,ch -> val pattern=codes[ch]?:return@forEachIndexed; pattern.forEachIndexed { i,w -> val bar=narrow*(if(w=='w')3 else 1); if(i%2==0) canvas.drawRect(x,dp(8).toFloat(),x+bar,height-dp(8).toFloat(),paint); x+=bar }; if(index<text.lastIndex)x+=narrow }
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}

// «О приложении» — в AboutScreen.kt (луг с кроликами и цветами).

private fun label(context: android.content.Context, value: String) = TextView(context).apply {
    text = value; textSize = 17f; setPadding(0, 12, 0, 12)
    // Цвет и шрифт из темы — читается и в тёмной теме
    setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.altyn_graphite))
    typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.inter)
}
private fun rounded(color:Int)=GradientDrawable().apply { cornerRadius=20f; setColor(color) }
private fun Fragment.flowDp(value:Int)=(value*resources.displayMetrics.density).toInt()
