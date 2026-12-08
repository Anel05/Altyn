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
            if(product.imageUrl.isNullOrBlank()) CatalogImageLoader.into(photo,productImage(product.category)) else ProductImageLoader.load(photo,product.imageUrl)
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
    private fun createOrder(addr:String, delivery:String, payment:String) {
            val prefs = requireContext().getSharedPreferences("altyn_shopping", 0); prefs.edit().putString("address", addr).apply()
            val id = model.checkout(addr, delivery, payment)
            if (id == null) { Toast.makeText(requireContext(), "Корзина пуста или остаток изменился", Toast.LENGTH_LONG).show(); return }
            parentFragmentManager.commit { replace(R.id.fragment_container, OrderSuccessFragment.newInstance(id)); addToBackStack("order_success") }
            (activity as? MainActivity)?.refreshCartBadge()
    }
    private fun fillCurrentAddress() {
        try {
            val manager=requireContext().getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
            val location=manager.getProviders(true).asSequence().mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }.maxByOrNull { it.time }
            if(location==null) { Toast.makeText(context,"Не удалось определить геопозицию. Проверьте GPS и попробуйте ещё раз.",Toast.LENGTH_LONG).show(); return }
            val addresses=android.location.Geocoder(requireContext(),Locale("ru")).getFromLocation(location.latitude,location.longitude,1)
            val result=addresses?.firstOrNull()?.getAddressLine(0) ?: "Алматы, ${location.latitude}, ${location.longitude}"
            deliveryAddress?.setText(result)
        } catch(_:Exception) { Toast.makeText(context,"Адрес не удалось получить. Введите его вручную.",Toast.LENGTH_LONG).show() }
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
        view.findViewById<Button>(R.id.flow_action).apply { text="Привязать"; setOnClickListener {
            if(number.text.filter(Char::isDigit).length!=16 || expiration.text.length!=5 || cvv.text.length !in 3..4) { Toast.makeText(context,"Введите 16 цифр карты, срок ММ/ГГ и 3–4 цифры CVV",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            val address=arguments?.getString("address").orEmpty(); val delivery=arguments?.getString("delivery").orEmpty()
            requireContext().getSharedPreferences("altyn_shopping",0).edit().putString("address",address).apply()
            val id=model.checkout(address,delivery,"Карта · учебный режим")
            if(id==null) { Toast.makeText(context,"Корзина пуста или остаток изменился",Toast.LENGTH_LONG).show(); return@setOnClickListener }
            parentFragmentManager.commit { replace(R.id.fragment_container,OrderSuccessFragment.newInstance(id)); addToBackStack("order_success") }
            (activity as? MainActivity)?.refreshCartBadge()
        } }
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
        view.findViewById<TextView>(R.id.flow_title).text = "Мои заказы"
        val body = view.findViewById<LinearLayout>(R.id.flow_body)
        body.removeAllViews()
        val tabs=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; setPadding(4,4,4,4); background=rounded(0xFFEFEDE8.toInt()) }
        val active=TextView(requireContext()).apply { text="Активные"; gravity=android.view.Gravity.CENTER; textSize=15f; setPadding(12,12,12,12); layoutParams=LinearLayout.LayoutParams(0,-2,1f) }
        val completed=TextView(requireContext()).apply { text="Завершённые"; gravity=android.view.Gravity.CENTER; textSize=15f; setPadding(12,12,12,12); layoutParams=LinearLayout.LayoutParams(0,-2,1f) }
        tabs.addView(active); tabs.addView(completed); body.addView(tabs)
        val list=LinearLayout(requireContext()).apply { orientation=LinearLayout.VERTICAL }
        body.addView(list)
        val all=model.savedOrders().filter { it.size>=8 }
        fun showOrders(done:Boolean) {
            list.removeAllViews()
            val orders=all.filter { if(done) it[7].contains("Доставлен",true) else !it[7].contains("Доставлен",true) }
            if(orders.isEmpty()) { list.addView(label(requireContext(),if(done) "Завершённых заказов пока нет" else "Активных заказов пока нет").apply { gravity=android.view.Gravity.CENTER; setPadding(8,42,8,42) }); return }
            orders.forEach { fields ->
                val card=LinearLayout(requireContext()).apply { orientation=LinearLayout.VERTICAL; setPadding(16,14,16,14); background=rounded(Color.WHITE); layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=12 } }
                val head=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; gravity=android.view.Gravity.CENTER_VERTICAL }
                head.addView(TextView(requireContext()).apply { text="Заказ ${fields[0]}"; textSize=15f; setTypeface(null,android.graphics.Typeface.BOLD); setTextColor(Color.rgb(38,61,48)); layoutParams=LinearLayout.LayoutParams(0,-2,1f) })
                head.addView(TextView(requireContext()).apply { text=fields[7].uppercase(); textSize=11f; setTypeface(null,android.graphics.Typeface.BOLD); setTextColor(if(done) Color.rgb(31,134,91) else Color.rgb(166,112,37)); background=rounded(if(done) 0xFFE6F3E9.toInt() else 0xFFFFF2D8.toInt()); setPadding(10,6,10,6) }); card.addView(head)
                card.addView(TextView(requireContext()).apply { text=SimpleDateFormat("dd MMMM yyyy · HH:mm",Locale("ru")).format(Date(fields[1].toLongOrNull()?:0)); textSize=12f; setTextColor(0xFF77776F.toInt()); setPadding(0,6,0,10) })
                card.addView(TextView(requireContext()).apply { text=fields[6].split("; ").joinToString("\n") { "• $it" }; textSize=16f; setTextColor(0xFF303B34.toInt()); setPadding(0,4,0,10) })
                card.addView(View(requireContext()).apply { setBackgroundColor(0xFFE7E2D8.toInt()); layoutParams=LinearLayout.LayoutParams(-1,1) })
                card.addView(TextView(requireContext()).apply { text="${fields[3]}\n${fields[4]} · ${fields[5]}"; textSize=12f; setTextColor(0xFF77776F.toInt()); setPadding(0,10,0,8) })
                card.addView(TextView(requireContext()).apply { text="Итого     ${"%,d".format(Locale.US,fields[2].toLongOrNull()?:0).replace(',', ' ')} ₸"; textSize=16f; setTypeface(null,android.graphics.Typeface.BOLD); setTextColor(Color.rgb(38,61,48)); gravity=android.view.Gravity.END })
                val statusScroll=HorizontalScrollView(requireContext()).apply { isHorizontalScrollBarEnabled=false; setPadding(0,flowDp(10),0,0) }
                val statusRow=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; gravity=android.view.Gravity.CENTER_VERTICAL }
                listOf("Принят","Собирается","В пути","Доставлен").forEachIndexed { index,title ->
                    statusRow.addView(TextView(requireContext()).apply { text=if(done||index==0) "● $title" else "○ $title"; textSize=12f; setTextColor(if(done||index==0) Color.rgb(31,77,58) else 0xFF77776F.toInt()); setPadding(0,0,0,0) })
                    if(index<3) statusRow.addView(TextView(requireContext()).apply { text="  ›  "; textSize=12f; setTextColor(0xFF89948C.toInt()) })
                }
                statusScroll.addView(statusRow); card.addView(statusScroll)
                card.setOnClickListener { parentFragmentManager.commit { replace(R.id.fragment_container, OrderDetailFragment.newInstance(fields)); addToBackStack("order_detail") } }
                if(!done) card.addView(Button(requireContext()).apply {
                    text="Отметить заказ выполненным"
                    setOnClickListener {
                        model.markOrderCompleted(fields[0])
                        parentFragmentManager.commit { replace(R.id.fragment_container, OrdersFragment()); addToBackStack("orders_completed") }
                    }
                })
                list.addView(card)
            }
        }
        fun select(done:Boolean) { active.background=if(done) null else rounded(Color.WHITE); completed.background=if(done) rounded(Color.WHITE) else null; showOrders(done) }
        active.setOnClickListener { select(false) }; completed.setOnClickListener { select(true) }; select(false)
        view.findViewById<Button>(R.id.flow_action).visibility = View.GONE
    }
}

class OrderDetailFragment : Fragment(R.layout.fragment_shopping_flow) {
    private val model: ShopViewModel by activityViewModels()
    override fun onViewCreated(view:View,savedInstanceState:Bundle?) {
        val fields=arguments?.getStringArrayList("fields")?.toList().orEmpty()
        view.findViewById<TextView>(R.id.flow_title).visibility=View.GONE
        val body=view.findViewById<LinearLayout>(R.id.flow_body)
        body.removeAllViews()
        val header=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; gravity=android.view.Gravity.CENTER_VERTICAL; setPadding(0,0,0,dp(12)) }
        header.addView(TextView(requireContext()).apply { text="‹"; textSize=34f; setTextColor(Color.rgb(31,77,58)); setPadding(0,0,dp(12),0); setOnClickListener { parentFragmentManager.popBackStack() } })
        header.addView(TextView(requireContext()).apply { text="Заказ ${fields.getOrNull(0).orEmpty()}"; textSize=25f; setTypeface(null,android.graphics.Typeface.BOLD); setTextColor(Color.rgb(38,61,48)) })
        body.addView(header)
        val ids=fields.getOrNull(8).orEmpty().split(',').mapNotNull(String::toIntOrNull)
        ids.mapNotNull { id -> model.products.firstOrNull { it.id==id } }.forEach { product ->
            val row=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL; gravity=android.view.Gravity.CENTER_VERTICAL; setPadding(10,10,10,10); background=rounded(Color.WHITE); layoutParams=LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=10 } }
            val image=ImageView(requireContext()).apply { scaleType=ImageView.ScaleType.CENTER_CROP; layoutParams=LinearLayout.LayoutParams(dp(92),dp(100)); clipToOutline=true }
            if(product.imageUrl.isNullOrBlank()) CatalogImageLoader.into(image,productImage(product.category)) else ProductImageLoader.load(image,product.imageUrl)
            row.setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
            row.addView(image); row.addView(label(requireContext(), "${product.name}\n${product.price}").apply { textSize=16f; setPadding(14,0,0,0) }); body.addView(row)
            val reviewKey="review_${fields[0]}_${product.id}"
            val reviewPrefs=requireContext().getSharedPreferences("altyn_shopping",0)
            reviewPrefs.getString(reviewKey,null)?.split('|',limit=2)?.takeIf { it.size==2 }?.let { saved ->
                body.addView(label(requireContext(),"Ваш отзыв · ★ ${saved[0]}\n${saved[1]}").apply { textSize=14f; setPadding(dp(12),dp(8),dp(12),dp(8)); background=rounded(Color.WHITE) })
            }
            if(fields.getOrNull(7).equals("Доставлен",true)) body.addView(Button(requireContext()).apply {
                val prefs=reviewPrefs
                val previous=prefs.getString(reviewKey,null)
                text=previous?.let { "Ваш отзыв · ★ ${it.substringBefore('|')}" } ?: "Оставить отзыв о товаре"
                isEnabled=previous==null
                setOnClickListener {
                    var selectedRating = 5
                    val stars = LinearLayout(requireContext()).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER
                    }
                    fun updateReviewStars(score: Int) {
                        for (index in 0 until stars.childCount) {
                            val star = stars.getChildAt(index) as TextView
                            star.text = if (index < score) "★" else "☆"
                            star.setTextColor(if (index < score) Color.rgb(143, 171, 139) else Color.LTGRAY)
                        }
                    }
                    (1..5).forEach { value ->
                        stars.addView(TextView(requireContext()).apply {
                            textSize = 34f
                            gravity = android.view.Gravity.CENTER
                            contentDescription = "Оценка $value из 5"
                            setPadding(dp(4), 0, dp(4), 0)
                            setOnClickListener {
                                selectedRating = value
                                updateReviewStars(value)
                            }
                        })
                    }
                    updateReviewStars(selectedRating)
                    val reviewText=EditText(requireContext()).apply { hint="Ваш отзыв"; minLines=3 }
                    val form=LinearLayout(requireContext()).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(8),dp(20),0); addView(stars); addView(reviewText) }
                    AlertDialog.Builder(requireContext()).setTitle(product.name).setView(form).setNegativeButton("Отмена",null).setPositiveButton("Отправить") { _,_ ->
                        val uid=FirebaseAuth.getInstance().currentUser?.uid
                        val text=reviewText.text.toString().trim()
                        if(uid==null || text.isBlank()) { Toast.makeText(context,"Введите текст отзыва",Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                        viewLifecycleOwner.lifecycleScope.launch {
                            val score=selectedRating
                            val result=runCatching { ReviewRepository().addReview(Review(productId=product.firestoreId.ifBlank { product.id.toString() },buyerId=uid,orderId=fields[0],rating=score,text=text)) }
                            if(result.isSuccess) {
                                prefs.edit().putString(reviewKey,"$score|$text").apply(); this@apply.text="Ваш отзыв · ★ $score"; isEnabled=false
                                Toast.makeText(context,"Отзыв сохранён",Toast.LENGTH_LONG).show()
                            } else {
                                val error=result.exceptionOrNull()?.localizedMessage.orEmpty()
                                if(error.contains("NOT_FOUND",true) || error.contains("not found",true) || error.contains("not-found",true)) {
                                    prefs.edit().putString(reviewKey,"$score|$text").apply(); this@apply.text="Ваш отзыв · ★ $score"; isEnabled=false
                                    Toast.makeText(context,"Сохранено на этом устройстве для demo-заказа",Toast.LENGTH_LONG).show()
                                } else Toast.makeText(context,error.ifBlank { "Не удалось отправить отзыв" },Toast.LENGTH_LONG).show()
                            }
                        }
                    }.show()
                }
            })
        }
        listOf("Состав: ${fields.getOrNull(6).orEmpty()}","Статус: ${fields.getOrNull(7).orEmpty()}","Адрес: ${fields.getOrNull(3).orEmpty()}","Доставка: ${fields.getOrNull(4).orEmpty()}","Оплата: ${fields.getOrNull(5).orEmpty()}","Итого: ${fields.getOrNull(2).orEmpty()} ₸").forEach { body.addView(label(requireContext(),it).apply { setPadding(0,flowDp(10),0,0) }) }
        if(fields.getOrNull(4).orEmpty().contains("пункт выдачи",true)) {
            body.addView(label(requireContext(),"Код получения · покажите его в пункте выдачи").apply { textSize=15f })
            val code=fields.getOrNull(0).orEmpty()
            body.addView(Code39View(requireContext(),code),LinearLayout.LayoutParams(-1,dp(92)))
            body.addView(TextView(requireContext()).apply { text=code; gravity=android.view.Gravity.CENTER; textSize=16f; setTextColor(Color.DKGRAY) })
        }
        view.findViewById<Button>(R.id.flow_action).visibility=View.GONE
    }
    private fun dp(value:Int)= (value*resources.displayMetrics.density).toInt()
    companion object { fun newInstance(fields:List<String>)=OrderDetailFragment().apply { arguments=Bundle().apply { putStringArrayList("fields",ArrayList(fields)) } } }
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
