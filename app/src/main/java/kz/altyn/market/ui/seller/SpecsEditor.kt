package kz.altyn.market.ui.seller

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kz.altyn.market.R

/**
 * Редактор характеристик товара для продавца: строки «Название — Значение», подсказки-чипы
 * («Материал», «Объём»…) и кнопка «+ Добавить характеристику». Покупатель увидит их в карточке товара.
 */
class SpecsEditor(context: Context) : LinearLayout(context) {

    private val rows = LinearLayout(context).apply { orientation = VERTICAL }
    private val chips = LinearLayout(context).apply { orientation = HORIZONTAL }
    private val addButton = TextView(context)

    init {
        orientation = VERTICAL
        addView(TextView(context).apply {
            text = context.getString(R.string.seller_specs_hint)
            textSize = 13f
            setTextColor(color(R.color.altyn_field_hint))
        })
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }, LayoutParams(-1, -2).apply { topMargin = dp(10) })
        addView(rows, LayoutParams(-1, -2).apply { topMargin = dp(4) })
        addButton.apply {
            text = context.getString(R.string.seller_spec_add)
            textSize = 15f
            setTextColor(color(R.color.altyn_forest_green))
            setPadding(0, dp(12), 0, dp(6))
            setOnClickListener { addRow("", "", focus = true) }
        }
        addView(addButton)
        renderChips()
    }

    /** Заполнить готовыми характеристиками (при редактировании товара). */
    fun setSpecs(specs: List<Map<String, String>>) {
        rows.removeAllViews()
        specs.forEach { addRow(it["name"].orEmpty(), it["value"].orEmpty()) }
        refresh()
    }

    /** Заполненные строки в формате для Firestore; пустые пропускаются. */
    fun specs(): List<Map<String, String>> = (0 until rows.childCount).mapNotNull { i ->
        val row = rows.getChildAt(i) as LinearLayout
        val name = (row.getChildAt(0) as EditText).text.toString().trim()
        val value = (row.getChildAt(1) as EditText).text.toString().trim()
        if (name.isEmpty() || value.isEmpty()) null else mapOf("name" to name.take(40), "value" to value.take(80))
    }.take(MAX_SPECS)

    private fun addRow(name: String, value: String, focus: Boolean = false) {
        if (rows.childCount >= MAX_SPECS) return
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameInput = field(context.getString(R.string.seller_spec_name), name)
        val valueInput = field(context.getString(R.string.seller_spec_value), value)
        row.addView(nameInput, LayoutParams(0, -2, 0.42f))
        row.addView(valueInput, LayoutParams(0, -2, 0.58f).apply { marginStart = dp(8) })
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_line_close)
            setColorFilter(color(R.color.altyn_field_hint))
            contentDescription = context.getString(R.string.seller_spec_remove)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                rows.removeView(row)
                refresh()
            }
        }, LayoutParams(dp(38), dp(38)))
        rows.addView(row, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        refresh()
        if (focus) (if (name.isEmpty()) nameInput else valueInput).requestFocus()
    }

    private fun field(hintText: String, value: String) = EditText(context).apply {
        hint = hintText
        setText(value)
        textSize = 15f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        maxLines = 2
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), color(R.color.altyn_field_stroke))
        }
        setPadding(dp(12), dp(11), dp(12), dp(11))
    }

    /** Подсказки: нажатие добавляет строку с этим названием. Уже добавленные не показываем. */
    private fun renderChips() {
        chips.removeAllViews()
        val used = (0 until rows.childCount).map {
            ((rows.getChildAt(it) as LinearLayout).getChildAt(0) as EditText).text.toString().trim().lowercase()
        }.toSet()
        SUGGESTIONS.map { context.getString(it) }.filter { it.lowercase() !in used }.forEach { label ->
            chips.addView(TextView(context).apply {
                text = label
                textSize = 13f
                setTextColor(color(R.color.altyn_graphite))
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(color(R.color.altyn_card_border))
                }
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setOnClickListener { addRow(label, "", focus = true) }
            }, LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
    }

    private fun refresh() {
        addButton.visibility = if (rows.childCount >= MAX_SPECS) GONE else VISIBLE
        renderChips()
    }

    private fun color(id: Int) = ContextCompat.getColor(context, id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val MAX_SPECS = 12
        val SUGGESTIONS = listOf(
            R.string.spec_sugg_material,
            R.string.spec_sugg_composition,
            R.string.spec_sugg_volume,
            R.string.spec_sugg_size,
            R.string.spec_sugg_color,
            R.string.spec_sugg_weight,
            R.string.spec_sugg_origin
        )
    }
}
