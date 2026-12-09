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

class CheckoutFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()
    private var deliveryAddress: EditText? = null
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.flow_title).visibility=View.GONE
        val body = view.findViewById<LinearLayout>(R.id.flow_body)
        body.removeAllViews()
        val header = LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; gravity=android.view.Gravity.CENTER_VERTICAL }
        header.addView(TextView(requireContext()).apply { text="‹"; textSize=32f; setTextColor(Color.rgb(31,77,58)); setOnClickListener { parentFragmentManager.popBackStack() } })
        val sumText = "${"%,d".format(Locale.US, model.cartTotal()).replace(',', ' ')} ₸"
        header.addView(TextView(requireContext()).apply { text="Оформление заказа\n${model.getCartItemCount()} товара · $sumText"; textSize=20f; setTextColor(Color.rgb(38,61,48)); setPadding(16,0,0,12) })
        body.addView(header)
        fun panel(): LinearLayout = LinearLayout(requireContext()).apply { orientation=LinearLayout.VERTICAL; setPadding(16,12,16,12); background=GradientDrawable().apply { cornerRadius=22f; setColor(Color.WHITE) }; layoutParams=LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=12 } }
        body.addView(label(requireContext(), "Доставка"))
        val deliveryPanel=panel(); val delivery = Spinner(requireContext()).apply { adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, listOf("Курьер — 1 500 ₸", "Пункт выдачи — бесплатно")) }
        deliveryPanel.addView(delivery); body.addView(deliveryPanel)
        val addressPanel=panel(); addressPanel.addView(label(requireContext(), "⌖  Адрес доставки"))
        val address = EditText(requireContext()).apply { hint = "Город, улица, дом, квартира"; setSingleLine(true); setText(requireContext().getSharedPreferences("altyn_shopping", 0).getString("address", "")) }
        deliveryAddress=address
        addressPanel.addView(address)
        addressPanel.addView(Button(requireContext()).apply { text="Выбрать точку на карте Алматы"; setOnClickListener {
            if(androidx.core.content.ContextCompat.checkSelfPermission(requireContext(),android.Manifest.permission.ACCESS_FINE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED && androidx.core.content.ContextCompat.checkSelfPermission(requireContext(),android.Manifest.permission.ACCESS_COARSE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION), LOCATION_REQUEST)
            else fillCurrentAddress()
        } })
        body.addView(addressPanel)
        body.addView(label(requireContext(), "Ваш заказ · ${model.getCartItemCount()} шт."))
        model.cart.forEach { product ->
            val line=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; gravity=android.view.Gravity.CENTER_VERTICAL; setPadding(10,10,10,10); background=GradientDrawable().apply { cornerRadius=18f; setColor(Color.WHITE) }; layoutParams=LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=8 } }
            val photo=ImageView(requireContext()).apply { scaleType=ImageView.ScaleType.CENTER_CROP; background=GradientDrawable().apply { cornerRadius=12f; setColor(0xFFEFEAE2.toInt()) }; clipToOutline=true; layoutParams=LinearLayout.LayoutParams(flowDp(68),flowDp(72)) }
            product.imageUrl?.takeIf(String::isNotBlank)?.let { ProductImageLoader.load(photo, it) }
            val title=TextView(requireContext()).apply { text="${product.name}\n×${model.getCartQuantity(product)}"; textSize=14f; setTextColor(Color.rgb(38,61,48)); setPadding(12,0,8,0); layoutParams=LinearLayout.LayoutParams(0,-2,1f) }
            line.addView(photo); line.addView(title); line.addView(TextView(requireContext()).apply { text=product.price; textSize=14f; setTextColor(Color.rgb(38,61,48)) }); body.addView(line)
        }
        body.addView(label(requireContext(), "Оплата"))
        val paymentPanel=panel(); val payment = Spinner(requireContext()).apply { adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, listOf("При получении · учебная оплата", "Карта · демо-режим")) }; paymentPanel.addView(payment); body.addView(paymentPanel)
        body.addView(label(requireContext(), "Итого к оплате     $sumText"))
        body.addView(Button(requireContext()).apply { text="Продолжить · $sumText"; setOnClickListener { view.findViewById<Button>(R.id.flow_action).performClick() } })
        view.findViewById<Button>(R.id.flow_action).visibility=View.GONE
        view.findViewById<Button>(R.id.flow_action).apply { text = "Продолжить · $sumText"; setOnClickListener {
            val addr = address.text.toString().trim()
            if (addr.isBlank()) { address.error = "Укажите адрес"; return@setOnClickListener }
            if(payment.selectedItemPosition==1) {
                parentFragmentManager.commit { replace(R.id.fragment_container, DemoCardFragment.newInstance(addr, delivery.selectedItem.toString())); addToBackStack("demo_card") }
                return@setOnClickListener
            }
            createOrder(addr,delivery.selectedItem.toString(),payment.selectedItem.toString())
        } }
    }

    private fun createOrder(
        addr: String,
        delivery: String,
        payment: String
    )
    {
        val prefs = requireContext()
            .getSharedPreferences("altyn_shopping", 0)

        viewLifecycleOwner.lifecycleScope.launch {
            val actionButton = view?.findViewById<Button>(R.id.flow_action)
                ?: return@launch

            actionButton.isEnabled = false

            try {
                val orders = model.checkoutWithFirestore(addr)
                val orderId = if (orders.size == 1) orders.first().orderId else "${orders.size} заказа: ${orders.joinToString { it.orderId }}"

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
                    e.localizedMessage ?: "Не удалось оформить заказ",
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
                    "Не удалось определить геопозицию. Проверьте GPS и попробуйте ещё раз.",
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
                "Нет разрешения на доступ к геопозиции.",
                Toast.LENGTH_LONG
            ).show()

        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Адрес не удалось получить. Введите его вручную.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==LOCATION_REQUEST && grantResults.any { it==android.content.pm.PackageManager.PERMISSION_GRANTED }) fillCurrentAddress()
        else if(requestCode==LOCATION_REQUEST) Toast.makeText(context,"Без разрешения адрес можно ввести вручную.",Toast.LENGTH_LONG).show()
    }
    companion object { private const val LOCATION_REQUEST=4102 }
}

class DemoCardFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()
    override fun onViewCreated(view:View,savedInstanceState:Bundle?) {
        view.findViewById<TextView>(R.id.flow_title).text="Новая карта"
        val body=view.findViewById<LinearLayout>(R.id.flow_body); body.removeAllViews()
        val number=EditText(requireContext()).apply { hint="Номер карты"; inputType=2; filters=arrayOf(InputFilter.LengthFilter(19)); textSize=20f; setSingleLine(); background=fieldBackground(); setPadding(dp(20),dp(18),dp(20),dp(18)) }
        val expiration=EditText(requireContext()).apply { hint="ММ/ГГ"; inputType=2; filters=arrayOf(InputFilter.LengthFilter(5)); textSize=16f; setSingleLine(); background=fieldBackground(); setPadding(dp(16),dp(16),dp(16),dp(16)) }
        val cvv=EditText(requireContext()).apply { hint="CVV / CVC"; inputType=2 or 0x80; filters=arrayOf(InputFilter.LengthFilter(4)); textSize=16f; setSingleLine(); background=fieldBackground(); setPadding(dp(16),dp(16),dp(16),dp(16)) }
        fun formatField(field:EditText, formatter:(String)->String) { var changing=false; field.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
            override fun afterTextChanged(s:Editable?) { if(changing)return; val old=field.selectionStart; val value=formatter(s?.toString().orEmpty()); if(value!=s.toString()) { changing=true; field.setText(value); field.setSelection(value.length.coerceAtMost(old+(value.length-(s?.length?:0))).coerceAtLeast(0)); changing=false } }
        }) }
        formatField(number) { raw -> raw.filter(Char::isDigit).take(16).chunked(4).joinToString(" ") }
        formatField(expiration) { raw -> val digits=raw.filter(Char::isDigit).take(4); if(digits.length>2) digits.substring(0,2)+"/"+digits.substring(2) else digits }
        val row=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(14) } }
        row.addView(expiration,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8) }); row.addView(cvv,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(8) })
        val panel=LinearLayout(requireContext()).apply { orientation=LinearLayout.VERTICAL; background=rounded(Color.WHITE); setPadding(dp(18),dp(18),dp(18),dp(20)) }
        panel.addView(number); panel.addView(row)
        panel.addView(label(requireContext(),"VISA     ● Mastercard     ● UnionPay     Humo").apply { gravity=android.view.Gravity.CENTER; textSize=13f; setTextColor(0xFF68736D.toInt()); setPadding(0,dp(20),0,0) })
        body.addView(panel)
        body.addView(label(requireContext(),"Демонстрационная форма оплаты. Используйте вымышленные данные: они не сохраняются и не отправляются, платёж не выполняется."))

        view.findViewById<Button>(R.id.flow_action).apply {
            text = "Привязать"

            setOnClickListener {
                if (
                    number.text.filter(Char::isDigit).length != 16 ||
                    expiration.text.length != 5 ||
                    cvv.text.length !in 3..4
                ) {
                    Toast.makeText(
                        context,
                        "Введите 16 цифр карты, срок ММ/ГГ и 3–4 цифры CVV",
                        Toast.LENGTH_SHORT
                    ).show()

                    return@setOnClickListener
                }

                val address = arguments?.getString("address").orEmpty()

                if (address.isBlank()) {
                    Toast.makeText(
                        context,
                        "Адрес доставки не указан",
                        Toast.LENGTH_SHORT
                    ).show()

                    return@setOnClickListener
                }

                // Карточные данные не сохраняются и не отправляются.
                val actionButton = this
                actionButton.isEnabled = false

                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        requireContext()
                            .getSharedPreferences("altyn_shopping", 0)
                            .edit()
                            .putString("address", address)
                            .apply()

                        val orders = model.checkoutWithFirestore(address)
                        val orderId = if (orders.size == 1) orders.first().orderId else "${orders.size} заказа: ${orders.joinToString { it.orderId }}"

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
                            "Ошибка оформления заказа через демо-карту",
                            e
                        )

                        Toast.makeText(
                            requireContext(),
                            e.localizedMessage ?: "Не удалось оформить заказ",
                            Toast.LENGTH_LONG
                        ).show()

                        actionButton.isEnabled = true
                    }
                }
            }
        }

    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun fieldBackground()=GradientDrawable().apply { cornerRadius=28f; setColor(0xFFF5F4F7.toInt()); setStroke(dp(1),0xFFE6E3EA.toInt()) }
    companion object { fun newInstance(address:String,delivery:String)=DemoCardFragment().apply { arguments=Bundle().apply { putString("address",address); putString("delivery",delivery) } } }
}

class OrderSuccessFragment : Fragment(R.layout.fragment_shopping_flow) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.flow_title).text = "Заказ оформлен!"
        val body=view.findViewById<LinearLayout>(R.id.flow_body).apply { gravity=android.view.Gravity.CENTER }
        val check=TextView(requireContext()).apply { text="✓"; textSize=64f; setTypeface(null,android.graphics.Typeface.BOLD); includeFontPadding=false; gravity=android.view.Gravity.CENTER; setTextColor(Color.WHITE); background=GradientDrawable().apply { shape=GradientDrawable.OVAL; setColor(Color.rgb(31,134,91)) }; alpha=0f; scaleX=.25f; scaleY=.25f; rotation=-25f }
        body.addView(check,LinearLayout.LayoutParams((112*resources.displayMetrics.density).toInt(),(112*resources.displayMetrics.density).toInt()).apply { gravity=android.view.Gravity.CENTER; bottomMargin=24 })
        check.animate().alpha(1f).rotation(0f).scaleX(1f).scaleY(1f).setDuration(900).setInterpolator(OvershootInterpolator(1.4f)).start()
        body.addView(label(requireContext(), "Заказ ${arguments?.getString("id")}\nСпасибо за покупку! Мы уже начали его собирать.").apply { gravity=android.view.Gravity.CENTER; textSize=18f })
        view.findViewById<Button>(R.id.flow_action).apply { text = "Мои заказы"; setOnClickListener { parentFragmentManager.commit { replace(R.id.fragment_container, OrdersFragment()); addToBackStack("orders") } } }
    }
    companion object { fun newInstance(id: String) = OrderSuccessFragment().apply { arguments = Bundle().apply { putString("id", id) } } }
}

class OrdersFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<TextView>(R.id.flow_title).text = "Мои заказы"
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
            text = "Активные"; gravity = android.view.Gravity.CENTER
            textSize = 15f; setPadding(12, 12, 12, 12)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val completed = TextView(requireContext()).apply {
            text = "Завершённые"; gravity = android.view.Gravity.CENTER
            textSize = 15f; setPadding(12, 12, 12, 12)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        tabs.addView(active); tabs.addView(completed); body.addView(tabs)
        val list = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)
        var showCompleted = false

        fun statusLabel(status: String) = when (status) {
            "PENDING" -> "Принят"
            "PROCESSING" -> "Собирается"
            "SHIPPED" -> "В пути"
            "DELIVERED" -> "Доставлен"
            "CANCELLED" -> "Отменён"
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
                    contentDescription = "Милый кролик"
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
                empty.addView(label(requireContext(), if (showCompleted)
                    "Завершённых заказов пока нет" else "Активных заказов пока нет").apply {
                    gravity = android.view.Gravity.CENTER
                    setTextColor(Color.rgb(49, 93, 73))
                    textSize = 19f
                    setPadding(8, 18, 8, 8)
                })
                empty.addView(label(requireContext(), if (showCompleted)
                    "Когда заказ будет доставлен, он появится здесь."
                else "Здесь появятся ваши покупки и их статус.").apply {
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
                    text = "Заказ ${order.orderId.take(10)}"; textSize = 15f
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
                    text = SimpleDateFormat("dd MMMM yyyy · HH:mm", Locale("ru")).format(Date(order.createdAt))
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
                    text = "Итого     ${"%,.0f".format(Locale.US, order.total).replace(',', ' ')} ₸"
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
        list.addView(label(requireContext(), "Загрузка заказов...").apply { gravity = android.view.Gravity.CENTER })

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                model.loadBuyerOrders()
                render()
            } catch (e: Exception) {
                list.removeAllViews()
                list.addView(label(requireContext(), e.localizedMessage ?: "Не удалось загрузить заказы").apply {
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

            view.findViewById<TextView>(R.id.flow_title).text = "Детали заказа"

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
                    ?: throw IllegalStateException("Заказ не найден")

                    body.removeAllViews()

                    body.addView(label(requireContext(), "Заказ ${order.orderId}").apply {
                        textSize = 22f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })

                    val status = when (order.status) {
                        "PENDING" -> "Принят"
                        "PROCESSING" -> "Собирается"
                        "SHIPPED" -> "В пути"
                        "DELIVERED" -> "Доставлен"
                        "CANCELLED" -> "Отменён"
                        else -> order.status
                    }

                    body.addView(label(requireContext(), "Статус: $status"))

                    body.addView(label(requireContext(),
                        "Дата: ${SimpleDateFormat("dd MMMM yyyy · HH:mm", Locale("ru")).format(Date(order.createdAt))}"
                    ))

                    body.addView(label(requireContext(), "Состав заказа"))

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
                            "${item.name}\n${item.quantity} шт. × ${
                                "%,.0f".format(Locale.US, item.price).replace(',', ' ')
                            } ₸"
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
                                    "Отзыв отправлен · ★ ${previousReview.rating}"
                                } else {
                                    "Оставить отзыв"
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
                                    hint = "Расскажите о товаре"
                                    minLines = 3
                                    maxLines = 6
                                }

                                val form = LinearLayout(requireContext()).apply {
                                    orientation = LinearLayout.VERTICAL
                                    setPadding(dp(20), dp(8), dp(20), 0)
                                    addView(label(requireContext(), "Ваша оценка"))
                                    addView(stars)
                                    addView(label(requireContext(), "Ваш отзыв"))
                                    addView(reviewText)
                                }

                                AlertDialog.Builder(requireContext())
                                    .setTitle(item.name)
                                    .setView(form)
                                    .setNegativeButton("Отмена", null)
                                    .setPositiveButton("Отправить", null)
                                    .create()
                                    .apply {
                                        setOnShowListener {
                                            getButton(AlertDialog.BUTTON_POSITIVE)
                                                .setOnClickListener {

                                                    val text = reviewText.text.toString().trim()

                                                    if (text.isBlank()) {
                                                        reviewText.error = "Напишите отзыв"
                                                        return@setOnClickListener
                                                    }

                                                    if (uid == null) {
                                                        Toast.makeText(
                                                            requireContext(),
                                                            "Необходимо войти в аккаунт",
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
                                                                "Отзыв отправлен · ★ $selectedRating"

                                                            reviewButton.isEnabled = false

                                                            Toast.makeText(
                                                                requireContext(),
                                                                "Спасибо! Ваш отзыв сохранён.",
                                                                Toast.LENGTH_LONG
                                                            ).show()

                                                            dismiss()

                                                        } catch (e: Exception) {
                                                            sendButton.isEnabled = true

                                                            Toast.makeText(
                                                                requireContext(),
                                                                e.localizedMessage
                                                                    ?: "Не удалось отправить отзыв",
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

                    body.addView(label(requireContext(), "Адрес доставки: ${order.address}"))

                    body.addView(label(
                        requireContext(),
                        "Итого: ${"%,.0f".format(Locale.US, order.total).replace(',', ' ')} ₸"
                    ).apply {
                        textSize = 19f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })

                } catch (e: Exception) {
                    body.removeAllViews()
                    body.addView(label(
                        requireContext(),
                        e.localizedMessage ?: "Не удалось загрузить заказ"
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
        view.findViewById<TextView>(R.id.flow_title).text = "О приложении"
        view.findViewById<LinearLayout>(R.id.flow_body).addView(label(requireContext(), "Altyn — маркетплейс товаров локальных брендов.\n\nАвторы\nСексенбаева Анжелина\nТоктасын Анель"))
        view.findViewById<Button>(R.id.flow_action).visibility = View.GONE
    }
}

private fun label(context: android.content.Context, value: String) = TextView(context).apply { text = value; textSize = 17f; setTextColor(0xFF263D30.toInt()); setPadding(0,12,0,12) }
private fun rounded(color:Int)=GradientDrawable().apply { cornerRadius=20f; setColor(color) }
private fun Fragment.flowDp(value:Int)=(value*resources.displayMetrics.density).toInt()
