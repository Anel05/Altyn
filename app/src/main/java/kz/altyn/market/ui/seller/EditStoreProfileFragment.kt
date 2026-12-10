package kz.altyn.market.ui.seller

import android.graphics.Color
import kz.altyn.market.ui.friendlyError
import android.net.Uri
import android.os.Bundle
import androidx.core.widget.doAfterTextChanged
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import kz.altyn.market.ui.countryFlag
import java.util.Locale
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kz.altyn.market.R
import kz.altyn.market.data.remote.CloudinaryUploader
import kz.altyn.market.data.model.Store
import kz.altyn.market.ui.ProductImageLoader
import kz.altyn.market.viewmodel.StoreViewModel

class EditStoreProfileFragment :
    Fragment(R.layout.fragment_edit_store_profile) {

    private val storeViewModel: StoreViewModel by viewModels()

    private var currentStore: Store? = null
    private var selectedLogoUri: Uri? = null
    private var selectedCoverUri: Uri? = null
    private var isSaving = false

    private lateinit var logoPreview: ImageView
    private lateinit var nameInput: TextInputEditText
    private lateinit var descriptionInput: TextInputEditText
    private lateinit var saveButton: MaterialButton
    private lateinit var logoButton: MaterialButton
    private lateinit var coverPreview: ImageView
    private lateinit var coverButton: MaterialButton
    private lateinit var accentColorLayout: TextInputLayout
    private lateinit var accentColorInput: TextInputEditText
    private lateinit var palette: LinearLayout
    private lateinit var countryLayout: TextInputLayout
    private lateinit var countryInput: MaterialAutoCompleteTextView

    /** Страны для списка: «🇰🇿 Казахстан» ↔ «KZ». Казахстан первым, остальные по алфавиту. */
    private val countries: List<Pair<String, String>> by lazy {
        val locale = resources.configuration.locales[0]
        val all = Locale.getISOCountries().mapNotNull { code ->
            val name = Locale("", code).getDisplayCountry(locale)
            val flag = countryFlag(code)
            if (name.isBlank() || name == code || flag.isEmpty()) null else code to "$flag $name"
        }
        all.filter { it.first == "KZ" } + all.filter { it.first != "KZ" }.sortedBy { it.second.substringAfter(' ') }
    }

    private val logoPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                selectedLogoUri = uri
                logoPreview.setImageURI(uri)
            }
        }

    private val coverPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                selectedCoverUri = uri
                coverPreview.setImageURI(uri)
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        logoPreview =
            view.findViewById(R.id.edit_store_logo_preview)

        nameInput =
            view.findViewById(R.id.edit_store_name)

        descriptionInput =
            view.findViewById(R.id.edit_store_description)

        saveButton =
            view.findViewById(R.id.edit_store_save)

        logoButton =
            view.findViewById(R.id.edit_store_logo_button)

        coverPreview = view.findViewById(R.id.edit_store_cover_preview)
        coverButton = view.findViewById(R.id.edit_store_cover_button)
        accentColorLayout = view.findViewById(R.id.edit_store_accent_color_layout)
        accentColorInput = view.findViewById(R.id.edit_store_accent_color)
        palette = view.findViewById(R.id.edit_store_palette)
        countryLayout = view.findViewById(R.id.edit_store_country_layout)
        countryInput = view.findViewById(R.id.edit_store_country)

        // Логотип круглый, как на витрине
        logoPreview.clipToOutline = true

        accentColorInput.doAfterTextChanged { updateSwatch(it?.toString().orEmpty()) }
        updateSwatch("")

        countryInput.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, countries.map { it.second }))
        countryInput.setOnClickListener { countryInput.showDropDown() }
        countryInput.setOnItemClickListener { _, _, _, _ -> countryLayout.error = null }

        val userId = FirebaseAuth.getInstance().currentUser?.uid

        if (userId == null) {
            parentFragmentManager.popBackStack()
            return
        }

        view.findViewById<MaterialButton>(R.id.edit_store_back)
            .setOnClickListener {
                parentFragmentManager.popBackStack()
            }

        logoButton.setOnClickListener {
            logoPicker.launch("image/*")
        }

        coverButton.setOnClickListener {
            coverPicker.launch("image/*")
        }

        saveButton.setOnClickListener {
            saveStore()
        }

        storeViewModel.loadStore(userId)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                storeViewModel.uiState.collect { state ->

                    saveButton.isEnabled = !state.isLoading
                    logoButton.isEnabled = !state.isLoading
                    coverButton.isEnabled = !state.isLoading

                    if (state.isLoading) {
                        saveButton.text = getString(R.string.seller_saving)
                    } else {
                        saveButton.text = getString(R.string.seller_save_changes)
                    }

                    state.store?.let { store ->
                        if (currentStore?.storeId != store.storeId) {
                            currentStore = store

                            nameInput.setText(store.name)
                            descriptionInput.setText(store.description)
                            accentColorInput.setText(store.accentColor)
                            countryInput.setText(countryLabel(store.country), false)

                            if (store.coverUrl.isNotBlank()) {
                                ProductImageLoader.load(
                                    coverPreview,
                                    store.coverUrl
                                )
                            }

                            if (store.logoUrl.isNotBlank()) {
                                ProductImageLoader.load(
                                    logoPreview,
                                    store.logoUrl
                                )
                            }
                        }
                    }

                    if (!state.error.isNullOrBlank()) {
                        isSaving = false
                        Toast.makeText(
                            requireContext(),
                            requireContext().friendlyError(state.error),
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    if (state.isSuccess && isSaving) {
                        isSaving = false

                        Toast.makeText(
                            requireContext(),
                            getString(R.string.seller_profile_updated),
                            Toast.LENGTH_SHORT
                        ).show()

                        storeViewModel.resetState()
                        parentFragmentManager.popBackStack()
                    }
                }
            }
        }
    }

    private fun saveStore() {
        val store = currentStore ?: run {
            Toast.makeText(
                requireContext(),
                getString(R.string.seller_store_still_loading),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val name = nameInput.text?.toString()?.trim().orEmpty()
        val description =
            descriptionInput.text?.toString()?.trim().orEmpty()

        val accentColor = accentColorInput.text?.toString()?.trim()?.uppercase().orEmpty()
            .let { if (it.isNotEmpty() && !it.startsWith("#")) "#$it" else it }
        val countryText = countryInput.text?.toString()?.trim().orEmpty()
        val country = countryCode(countryText)

        nameInput.error = null
        accentColorLayout.error = null
        countryLayout.error = null

        if (accentColor.isNotEmpty() && !HEX_COLOR.matches(accentColor)) {
            accentColorLayout.error = getString(R.string.seller_color_format)
            return
        }

        if (countryText.isNotEmpty() && country == null) {
            countryLayout.error = getString(R.string.seller_country_pick_error)
            return
        }

        if (name.isBlank()) {
            nameInput.error = getString(R.string.seller_enter_store_name)
            return
        }

        if (name.length > 60) {
            nameInput.error = getString(R.string.seller_max_60)
            return
        }

        if (description.length > 500) {
            descriptionInput.error = getString(R.string.seller_max_500)
            return
        }

        saveButton.isEnabled = false
        logoButton.isEnabled = false
        coverButton.isEnabled = false
        isSaving = true

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val logoUrl = selectedLogoUri?.let { uri ->
                    CloudinaryUploader.uploadImage(
                        requireContext(),
                        uri
                    )
                } ?: store.logoUrl

                val coverUrl = selectedCoverUri?.let { uri ->
                    CloudinaryUploader.uploadImage(
                        requireContext(),
                        uri
                    )
                } ?: store.coverUrl

                storeViewModel.updateStore(
                    store.copy(
                        name = name,
                        description = description,
                        logoUrl = logoUrl,
                        coverUrl = coverUrl,
                        accentColor = accentColor,
                        country = country.orEmpty()
                    )
                )
            } catch (e: Exception) {
                isSaving = false
                saveButton.isEnabled = true
                logoButton.isEnabled = true
                coverButton.isEnabled = true
                saveButton.text = getString(R.string.seller_save_changes)

                Toast.makeText(
                    requireContext(),
                    requireContext().friendlyError(e.message, R.string.seller_image_upload_failed),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /** Код страны по тексту поля: «🇹🇷 Турция», «Турция» или «TR». null — такой страны нет. */
    private fun countryCode(text: String): String? {
        if (text.isEmpty()) return ""
        val clean = text.trim()
        countries.firstOrNull { it.second.equals(clean, true) || it.second.substringAfter(' ').equals(clean, true) }
            ?.let { return it.first }
        val code = clean.uppercase(Locale.ROOT)
        return countries.firstOrNull { it.first == code }?.first
    }

    private fun countryLabel(code: String): String =
        countries.firstOrNull { it.first == code.trim().uppercase(Locale.ROOT) }?.second ?: code

    // ---------- Фирменный цвет ----------

    /** Текущий цвет из поля HEX или null. */
    private fun currentColor(raw: String = accentColorInput.text?.toString().orEmpty()): Int? {
        val value = raw.trim().let { if (it.isNotEmpty() && !it.startsWith("#")) "#$it" else it }
        return if (HEX_COLOR.matches(value)) Color.parseColor(value) else null
    }

    /** Кружок цвета слева в поле HEX и отметка выбранного цвета в палитре. */
    private fun updateSwatch(raw: String) {
        val color = currentColor(raw)
        accentColorLayout.startIconDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize(dp(22), dp(22))
            setColor(color ?: ContextCompat.getColor(requireContext(), R.color.altyn_card_border))
            setStroke(dp(1), ContextCompat.getColor(requireContext(), R.color.altyn_field_stroke))
        }
        accentColorLayout.setStartIconTintList(null)
        renderPalette(color)
    }

    private fun renderPalette(selected: Int?) {
        palette.removeAllViews()
        PALETTE.forEach { hex ->
            val color = Color.parseColor(hex)
            palette.addView(swatch(color, selected == color) { setHex(color) })
        }
        // «Свой цвет»: радужный кружок с плюсом открывает подбор оттенка.
        val custom = FrameLayout(requireContext()).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.SWEEP_GRADIENT
                colors = intArrayOf(
                    Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
                )
            }
            contentDescription = getString(R.string.seller_color_custom)
            addView(TextView(context).apply {
                text = "+"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setShadowLayer(4f, 0f, 1f, 0x66000000)
            }, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener { showColorPicker(selected ?: Color.parseColor(PALETTE.first())) }
        }
        palette.addView(custom, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) })
    }

    private fun swatch(color: Int, selected: Boolean, onClick: () -> Unit): View =
        View(requireContext()).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                if (selected) setStroke(dp(3), ContextCompat.getColor(context, R.color.altyn_graphite))
                else setStroke(dp(1), ContextCompat.getColor(context, R.color.altyn_card_border))
            }
            contentDescription = hex(color)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) }
        }

    private fun setHex(color: Int) {
        accentColorInput.setText(hex(color))
        accentColorInput.setSelection(accentColorInput.text?.length ?: 0)
        accentColorLayout.error = null
    }

    /** Подбор своего цвета: оттенок, насыщенность, яркость; HEX подставляется в поле. */
    private fun showColorPicker(start: Int) {
        val context = requireContext()
        val hsv = FloatArray(3).also { Color.colorToHSV(start, it) }
        val preview = View(context)
        val hexLabel = TextView(context).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.altyn_graphite))
            setPadding(0, dp(8), 0, dp(4))
        }
        fun refresh() {
            val color = Color.HSVToColor(hsv)
            preview.background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(color) }
            hexLabel.text = hex(color)
        }
        fun slider(titleRes: Int, max: Int, value: Int, onChange: (Int) -> Unit) = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
            addView(TextView(context).apply {
                text = getString(titleRes)
                textSize = 13f
                setTextColor(ContextCompat.getColor(context, R.color.altyn_field_hint))
            })
            addView(SeekBar(context).apply {
                this.max = max
                progress = value
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, p: Int, fromUser: Boolean) { onChange(p); refresh() }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            })
        }
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(preview, LinearLayout.LayoutParams(-1, dp(72)))
            addView(hexLabel)
            addView(slider(R.string.seller_color_hue, 360, hsv[0].toInt()) { hsv[0] = it.toFloat() })
            addView(slider(R.string.seller_color_saturation, 100, (hsv[1] * 100).toInt()) { hsv[1] = it / 100f })
            addView(slider(R.string.seller_color_brightness, 100, (hsv[2] * 100).toInt()) { hsv[2] = it / 100f })
        }
        refresh()
        AlertDialog.Builder(context)
            .setTitle(R.string.seller_color_custom)
            .setView(form)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.seller_color_choose) { _, _ -> setHex(Color.HSVToColor(hsv)) }
            .show()
    }

    private fun hex(color: Int) = String.format(Locale.ROOT, "#%06X", 0xFFFFFF and color)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        val HEX_COLOR = Regex("^#[0-9A-Fa-f]{6}$")

        /** Готовые фирменные цвета: спокойные, хорошо смотрятся на витрине Altyn. */
        val PALETTE = listOf(
            "#1F4D3A", "#C9A24B", "#5B3E36", "#8FAA8B", "#E8B9AD", "#D97757",
            "#2E4A7D", "#3F7F8C", "#7A4E9B", "#B23A48", "#E9D8A8", "#2B2B2B"
        )
    }
}
