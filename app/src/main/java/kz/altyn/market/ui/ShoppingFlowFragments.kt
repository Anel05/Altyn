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

        fun fee() = if (courier) 1500L else 0L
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
            option(deliveryHolder, R.drawable.ic_line_package, getString(R.string.courier), getString(R.string.courier_sub), courier) { courier = true; renderDelivery(); renderTotals() }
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
            setText(ctx.getSharedPreferences("altyn_shopping", 0).getString("address", ""))
        }
        deliveryAddress = address
        addressCard.addView(address, LinearLayout.LayoutParams(-1, -2).apply { topMargin = flowDp(12) })
        addressCard.addView(TextView(ctx).apply {
            text = getString(R.string.detect_location)
            font(15f, 500, R.color.altyn_forest_green)
            setPadding(flowDp(4), flowDp(14), 0, flowDp(2))
            setOnClickListener {
                if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), LOCATION_REQUEST)
                else fillCurrentAddress()
            }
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
                ctx.getSharedPreferences("altyn_shopping", 0).edit().putString("address", addr).apply()
                parentFragmentManager.commit { replace(R.id.fragment_container, PaymentFragment.newInstance(addr, fee())); addToBackStack("payment") }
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

            try {
                val orders = model.checkoutWithFirestore(addr)
                val orderId = if (orders.size == 1) orders.first().orderId else getString(R.string.orders_multi, resources.getQuantityString(R.plurals.orders, orders.size, orders.size), orders.joinToString { it.orderId })

                prefs.edit()
                    .putString("address", addr)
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
                    e.localizedMessage ?: getString(R.string.order_failed),
                    Toast.LENGTH_LONG
                ).show()

                actionButton.isEnabled = true
            }
        }
    }


    private fun fillCurrentAddress() {
        val context = requireContext()

        val fineGranted =
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        val coarseGranted =
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            requestPermissions(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                LOCATION_REQUEST
            )
            return
        }

        try {
            val manager = context.getSystemService(
                android.content.Context.LOCATION_SERVICE
            ) as android.location.LocationManager

            val location = manager.getProviders(true)
                .asSequence()
                .mapNotNull { provider ->
                    try {
                        manager.getLastKnownLocation(provider)
                    } catch (_: SecurityException) {
                        null
                    }
                }
                .maxByOrNull { it.time }

            if (location == null) {
                Toast.makeText(
                    context,
                    getString(R.string.geo_failed),
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            val addresses = android.location.Geocoder(
                context,
                Locale("ru")
            ).getFromLocation(
                location.latitude,
                location.longitude,
                1
            )

            val result = addresses?.firstOrNull()?.getAddressLine(0)
                ?: "Алматы, ${location.latitude}, ${location.longitude}"

            deliveryAddress?.setText(result)

        } catch (_: SecurityException) {
            Toast.makeText(
                context,
                getString(R.string.geo_no_permission),
                Toast.LENGTH_LONG
            ).show()

        } catch (_: Exception) {
            Toast.makeText(
                context,
                getString(R.string.geo_address_failed),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==LOCATION_REQUEST && grantResults.any { it==android.content.pm.PackageManager.PERMISSION_GRANTED }) fillCurrentAddress()
        else if(requestCode==LOCATION_REQUEST) Toast.makeText(context,getString(R.string.geo_manual),Toast.LENGTH_LONG).show()
    }
    companion object { private const val LOCATION_REQUEST=4102 }
}

// Старая форма карты заменена на PaymentFragment и AddCardFragment (DemoPayment.kt).

class OrderSuccessFragment : Fragment(R.layout.fragment_shopping_flow) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.flow_title).text = getString(R.string.order_placed)
        val body=view.findViewById<LinearLayout>(R.id.flow_body).apply { gravity=android.view.Gravity.CENTER }
        val check=TextView(requireContext()).apply { text="✓"; textSize=64f; setTypeface(null,android.graphics.Typeface.BOLD); includeFontPadding=false; gravity=android.view.Gravity.CENTER; setTextColor(Color.WHITE); background=GradientDrawable().apply { shape=GradientDrawable.OVAL; setColor(Color.rgb(31,134,91)) }; alpha=0f; scaleX=.25f; scaleY=.25f; rotation=-25f }
        body.addView(check,LinearLayout.LayoutParams((112*resources.displayMetrics.density).toInt(),(112*resources.displayMetrics.density).toInt()).apply { gravity=android.view.Gravity.CENTER; bottomMargin=24 })
        check.animate().alpha(1f).rotation(0f).scaleX(1f).scaleY(1f).setDuration(900).setInterpolator(OvershootInterpolator(1.4f)).start()
        body.addView(label(requireContext(), getString(R.string.order_thanks, arguments?.getString("id").orEmpty())).apply { gravity=android.view.Gravity.CENTER; textSize=18f })
        view.findViewById<Button>(R.id.flow_action).apply { text = getString(R.string.my_orders); setOnClickListener { parentFragmentManager.commit { replace(R.id.fragment_container, OrdersFragment()); addToBackStack("orders") } } }
    }
    companion object { fun newInstance(id: String) = OrderSuccessFragment().apply { arguments = Bundle().apply { putString("id", id) } } }
}

class OrdersFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<TextView>(R.id.flow_title).text = getString(R.string.my_orders)
        view.findViewById<TextView>(R.id.flow_back).apply {
            visibility = View.VISIBLE
            setOnClickListener {
                (activity as? MainActivity)?.returnToProfile()
            }
        }
        val body = view.findViewById<LinearLayout>(R.id.flow_body)
        body.removeAllViews()

        val tabs = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4, 4, 4, 4)
            background = rounded(0xFFEFEDE8.toInt())
        }
        val active = TextView(requireContext()).apply {
            text = getString(R.string.orders_active); gravity = android.view.Gravity.CENTER
            textSize = 15f; setPadding(12, 12, 12, 12)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val completed = TextView(requireContext()).apply {
            text = getString(R.string.orders_completed); gravity = android.view.Gravity.CENTER
            textSize = 15f; setPadding(12, 12, 12, 12)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        tabs.addView(active); tabs.addView(completed); body.addView(tabs)
        val list = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)
        var showCompleted = false

        fun statusLabel(status: String) = when (status) {
            "PENDING" -> getString(R.string.status_pending)
            "PROCESSING" -> getString(R.string.status_processing)
            "SHIPPED" -> getString(R.string.status_shipped)
            "DELIVERED" -> getString(R.string.status_delivered)
            "CANCELLED" -> getString(R.string.status_cancelled)
            else -> status
        }

        var emptyRabbitAnimator: android.animation.ValueAnimator? = null
        fun render() {
            emptyRabbitAnimator?.cancel()
            emptyRabbitAnimator = null
            list.removeAllViews()
            val filtered = model.buyerOrders.value.filter {
                if (showCompleted) it.status == "DELIVERED" || it.status == "CANCELLED"
                else it.status != "DELIVERED" && it.status != "CANCELLED"
            }
            if (filtered.isEmpty()) {
                val empty = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    setPadding(20, 26, 20, 28)
                    minimumHeight = (440 * resources.displayMetrics.density).toInt()
                }
                val rabbit = TextView(requireContext()).apply {
                    text = "🐰"
                    textSize = 76f
                    gravity = android.view.Gravity.CENTER
                    contentDescription = getString(R.string.bunny_cd)
                }
                empty.addView(rabbit, LinearLayout.LayoutParams(-1, (112 * resources.displayMetrics.density).toInt()))
                emptyRabbitAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 950
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    repeatMode = android.animation.ValueAnimator.REVERSE
                    addUpdateListener { animation ->
                        val phase = animation.animatedValue as Float
                        rabbit.translationY = -8 * resources.displayMetrics.density * phase
                        rabbit.rotation = -2f * phase
                    }
                    start()
                }
                empty.addView(label(requireContext(), getString(if (showCompleted)
                    R.string.no_completed_orders else R.string.no_active_orders)).apply {
                    gravity = android.view.Gravity.CENTER
                    setTextColor(Color.rgb(49, 93, 73))
                    textSize = 19f
                    setPadding(8, 18, 8, 8)
                })
                empty.addView(label(requireContext(), getString(if (showCompleted)
                    R.string.completed_hint
                else R.string.active_hint)).apply {
                    gravity = android.view.Gravity.CENTER
                    setTextColor(0xFF77776F.toInt())
                    textSize = 14f
                    setPadding(12, 0, 12, 0)
                })
                list.addView(empty, LinearLayout.LayoutParams(-1, -2))
                return
            }
            filtered.forEach { order ->
                val card = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(16, 14, 16, 14)
                    background = rounded(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 }
                }
                val head = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
                }
                head.addView(TextView(requireContext()).apply {
                    text = getString(R.string.order_n, order.orderId.take(10)); textSize = 15f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(Color.rgb(38, 61, 48))
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                })
                head.addView(TextView(requireContext()).apply {
                    text = statusLabel(order.status).uppercase(); textSize = 11f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(Color.rgb(31, 77, 58)); background = rounded(0xFFE6F3E9.toInt())
                    setPadding(10, 6, 10, 6)
                })
                card.addView(head)
                card.addView(TextView(requireContext()).apply {
                    text = SimpleDateFormat("dd MMMM yyyy · HH:mm", resources.configuration.locales[0]).format(Date(order.createdAt))
                    textSize = 12f; setTextColor(0xFF77776F.toInt()); setPadding(0, 6, 0, 10)
                })
                card.addView(TextView(requireContext()).apply {
                    text = order.items.joinToString("\n") { "• ${it.name} ×${it.quantity}" }
                    textSize = 15f; setTextColor(0xFF303B34.toInt()); setPadding(0, 4, 0, 10)
                })
                card.addView(TextView(requireContext()).apply {
                    text = order.address; textSize = 12f
                    setTextColor(0xFF77776F.toInt()); setPadding(0, 10, 0, 8)
                })
                card.addView(TextView(requireContext()).apply {
                    text = getString(R.string.total_amount, "%,.0f".format(Locale.US, order.total).replace(',', ' ') + " ₸")
                    textSize = 16f; setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(Color.rgb(38, 61, 48)); gravity = android.view.Gravity.END
                })
                card.setOnClickListener {
                    parentFragmentManager.commit {
                        replace(R.id.fragment_container, OrderDetailFragment.newInstance(order.orderId))
                        addToBackStack("order_detail")
                    }
                }
                list.addView(card)
            }
        }

        fun select(done: Boolean) {
            showCompleted = done
            active.background = if (done) null else rounded(Color.WHITE)
            completed.background = if (done) rounded(Color.WHITE) else null
            render()
        }
        active.setOnClickListener { select(false) }
        completed.setOnClickListener { select(true) }
        view.findViewById<Button>(R.id.flow_action).visibility = View.GONE
        select(false)
        list.addView(label(requireContext(), getString(R.string.orders_loading_dots)).apply { gravity = android.view.Gravity.CENTER })

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                model.loadBuyerOrders()
                render()
            } catch (e: Exception) {
                list.removeAllViews()
                list.addView(label(requireContext(), e.localizedMessage ?: getString(R.string.orders_load_failed)).apply {
                    gravity = android.view.Gravity.CENTER
                })
            }
        }
    }
}

class OrderDetailFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()


    class OrderDetailFragment : Fragment(R.layout.fragment_shopping_flow) {

        private val model: ShopViewModel by activityViewModels()

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)

            view.findViewById<TextView>(R.id.flow_title).text = getString(R.string.order_details)

            val body = view.findViewById<LinearLayout>(R.id.flow_body)
            body.removeAllViews()

            val orderId = arguments?.getString("orderId").orEmpty()
            view.findViewById<Button>(R.id.flow_action).visibility = View.GONE

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val order = model.buyerOrders.value.firstOrNull {
                        it.orderId == orderId
                    } ?: kz.altyn.market.data.repository.OrderRepository()
                        .getOrderById(orderId)
                    ?: throw IllegalStateException(getString(R.string.order_not_found))

                    body.removeAllViews()

                    body.addView(label(requireContext(), getString(R.string.order_n, order.orderId)).apply {
                        textSize = 22f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })

                    val status = when (order.status) {
                        "PENDING" -> getString(R.string.status_pending)
                        "PROCESSING" -> getString(R.string.status_processing)
                        "SHIPPED" -> getString(R.string.status_shipped)
                        "DELIVERED" -> getString(R.string.status_delivered)
                        "CANCELLED" -> getString(R.string.status_cancelled)
                        else -> order.status
                    }

                    body.addView(label(requireContext(), getString(R.string.status_label, status)))

                    body.addView(label(requireContext(),
                        getString(R.string.date_label, SimpleDateFormat("dd MMMM yyyy · HH:mm", resources.configuration.locales[0]).format(Date(order.createdAt)))
                    ))

                    body.addView(label(requireContext(), getString(R.string.order_items)))

                    // Проверяем ранее оставленные отзывы.
                    val uid = FirebaseAuth.getInstance().currentUser?.uid

                    val existingReviews = if (
                        order.status == "DELIVERED" && uid != null
                    ) {
                        ReviewRepository().getBuyerReviews(uid)
                    } else {
                        emptyList()
                    }

                    order.items.forEach { item ->

                        val row = LinearLayout(requireContext()).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = android.view.Gravity.CENTER_VERTICAL
                            setPadding(12, 12, 12, 12)
                            background = rounded(Color.WHITE)
                            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                                bottomMargin = 8
                            }
                        }

                        val image = ImageView(requireContext()).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            layoutParams = LinearLayout.LayoutParams(dp(76), dp(82))
                            clipToOutline = true
                        }

                        if (item.imageUrl.isNotBlank()) {
                            ProductImageLoader.load(image, item.imageUrl)
                        }

                        row.addView(image)

                        row.addView(label(
                            requireContext(),
                            getString(R.string.item_line, item.name, item.quantity,
                                "%,.0f".format(Locale.US, item.price).replace(',', ' ') + " ₸")
                        ).apply {
                            textSize = 14f
                            setPadding(dp(12), 0, 0, 0)
                        })

                        body.addView(row)

                        // Отзывы доступны только после доставки.
                        if (order.status == "DELIVERED") {

                            val previousReview = existingReviews.firstOrNull {
                                it.orderId == order.orderId &&
                                        it.productId == item.productId
                            }

                            val reviewButton = Button(requireContext()).apply {
                                text = if (previousReview != null) {
                                    getString(R.string.review_sent, previousReview.rating)
                                } else {
                                    getString(R.string.leave_review)
                                }

                                isEnabled = previousReview == null

                                layoutParams = LinearLayout.LayoutParams(
                                    -1, -2
                                ).apply {
                                    bottomMargin = dp(12)
                                }
                            }

                            reviewButton.setOnClickListener {

                                var selectedRating = 5

                                val stars = LinearLayout(requireContext()).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    gravity = android.view.Gravity.CENTER
                                }

                                fun updateStars(score: Int) {
                                    for (i in 0 until stars.childCount) {
                                        val star = stars.getChildAt(i) as TextView
                                        star.text = if (i < score) "★" else "☆"
                                        star.setTextColor(
                                            if (i < score) {
                                                Color.rgb(143, 171, 139)
                                            } else {
                                                Color.LTGRAY
                                            }
                                        )
                                    }
                                }

                                (1..5).forEach { value ->
                                    stars.addView(TextView(requireContext()).apply {
                                        textSize = 34f
                                        gravity = android.view.Gravity.CENTER
                                        setPadding(dp(5), 0, dp(5), 0)

                                        setOnClickListener {
                                            selectedRating = value
                                            updateStars(value)
                                        }
                                    })
                                }

                                updateStars(selectedRating)

                                val reviewText = EditText(requireContext()).apply {
                                    hint = getString(R.string.review_hint)
                                    minLines = 3
                                    maxLines = 6
                                }

                                val form = LinearLayout(requireContext()).apply {
                                    orientation = LinearLayout.VERTICAL
                                    setPadding(dp(20), dp(8), dp(20), 0)
                                    addView(label(requireContext(), getString(R.string.your_rating)))
                                    addView(stars)
                                    addView(label(requireContext(), getString(R.string.your_review)))
                                    addView(reviewText)
                                }

                                AlertDialog.Builder(requireContext())
                                    .setTitle(item.name)
                                    .setView(form)
                                    .setNegativeButton(R.string.cancel, null)
                                    .setPositiveButton(R.string.send, null)
                                    .create()
                                    .apply {
                                        setOnShowListener {
                                            getButton(AlertDialog.BUTTON_POSITIVE)
                                                .setOnClickListener {

                                                    val text = reviewText.text.toString().trim()

                                                    if (text.isBlank()) {
                                                        reviewText.error = getString(R.string.write_review)
                                                        return@setOnClickListener
                                                    }

                                                    if (uid == null) {
                                                        Toast.makeText(
                                                            requireContext(),
                                                            getString(R.string.sign_in_required),
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                        return@setOnClickListener
                                                    }

                                                    val sendButton =
                                                        getButton(AlertDialog.BUTTON_POSITIVE)

                                                    sendButton.isEnabled = false

                                                    viewLifecycleOwner.lifecycleScope.launch {
                                                        try {
                                                            ReviewRepository().addReview(
                                                                Review(
                                                                    productId = item.productId,
                                                                    buyerId = uid,
                                                                    orderId = order.orderId,
                                                                    rating = selectedRating,
                                                                    text = text
                                                                )
                                                            )

                                                            model.loadProducts()
                                                            reviewButton.text =
                                                                getString(R.string.review_sent, selectedRating)

                                                            reviewButton.isEnabled = false

                                                            Toast.makeText(
                                                                requireContext(),
                                                                getString(R.string.review_thanks),
                                                                Toast.LENGTH_LONG
                                                            ).show()

                                                            dismiss()

                                                        } catch (e: Exception) {
                                                            sendButton.isEnabled = true

                                                            Toast.makeText(
                                                                requireContext(),
                                                                e.localizedMessage
                                                                    ?: getString(R.string.review_failed),
                                                                Toast.LENGTH_LONG
                                                            ).show()
                                                        }
                                                    }
                                                }
                                        }
                                        show()
                                    }
                            }

                            body.addView(reviewButton)
                        }
                    }

                    body.addView(label(requireContext(), getString(R.string.address_label, order.address)))

                    body.addView(label(
                        requireContext(),
                        getString(R.string.total_colon, "%,.0f".format(Locale.US, order.total).replace(',', ' ') + " ₸")
                    ).apply {
                        textSize = 19f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })

                } catch (e: Exception) {
                    body.removeAllViews()
                    body.addView(label(
                        requireContext(),
                        e.localizedMessage ?: getString(R.string.order_load_failed)
                    ))
                }
            }
        }

        private fun dp(value: Int) =
            (value * resources.displayMetrics.density).toInt()

        companion object {
            fun newInstance(orderId: String) =
                OrderDetailFragment().apply {
                    arguments = Bundle().apply {
                        putString("orderId", orderId)
                    }
                }
        }
    }


    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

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

class AboutFragment : Fragment(R.layout.fragment_shopping_flow) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.flow_title).text = getString(R.string.about_app)
        view.findViewById<LinearLayout>(R.id.flow_body).addView(label(requireContext(), getString(R.string.about_text, getString(R.string.about_authors))))
        view.findViewById<Button>(R.id.flow_action).visibility = View.GONE
    }
}

private fun label(context: android.content.Context, value: String) = TextView(context).apply { text = value; textSize = 17f; setTextColor(0xFF263D30.toInt()); setPadding(0,12,0,12) }
private fun rounded(color:Int)=GradientDrawable().apply { cornerRadius=20f; setColor(color) }
private fun Fragment.flowDp(value:Int)=(value*resources.displayMetrics.density).toInt()
