package kz.altyn.market.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kz.altyn.market.MainActivity
import kz.altyn.market.R
import kz.altyn.market.data.ShopProduct
import kz.altyn.market.viewmodel.ShopViewModel
import org.json.JSONArray
import org.json.JSONObject

/**
 * Коллекции сохранённого (как доски в Pinterest). Хранятся на устройстве, как и избранное.
 * Формат: [{"name": "Подарки маме", "ids": [12, 45]}].
 */
object SavedCollections {
    data class Collection(val name: String, val ids: List<Int>)

    private const val PREFS = "altyn_shopping"
    private const val KEY = "collections"

    fun all(context: Context): List<Collection> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val ids = item.getJSONArray("ids")
                Collection(item.getString("name"), (0 until ids.length()).map { ids.getInt(it) })
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, collections: List<Collection>) {
        val array = JSONArray()
        collections.forEach { c ->
            array.put(JSONObject().put("name", c.name).put("ids", JSONArray(c.ids)))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    fun add(context: Context, name: String, ids: List<Int>) =
        save(context, all(context).filterNot { it.name == name } + Collection(name, ids))

    fun remove(context: Context, name: String) =
        save(context, all(context).filterNot { it.name == name })
}

/**
 * «Сохранённое» в стиле Shop: сверху коллекции и карточка «Создать коллекцию»,
 * ниже сетка всех сохранённых товаров. С аргументом collection показывает одну коллекцию.
 */
class SavedProductsFragment : Fragment(R.layout.fragment_saved) {

    private val model: ShopViewModel by activityViewModels()
    private val collectionName: String? by lazy { arguments?.getString(ARG_COLLECTION) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.saved_back).setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }

        collectionName?.let { name ->
            view.findViewById<TextView>(R.id.saved_title).text = name
            view.findViewById<View>(R.id.saved_collections_section).visibility = View.GONE
            view.findViewById<View>(R.id.saved_grid_title).visibility = View.GONE
            view.findViewById<View>(R.id.saved_delete_collection).apply {
                visibility = View.VISIBLE
                setOnClickListener { confirmDelete(name) { parentFragmentManager.popBackStack() } }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.productsFlow.collect { render(view) }
            }
        }
    }

    private fun render(root: View) {
        val products = model.products
        val byId = products.associateBy { it.id }
        val saved = products.filter { it.id in model.favorites }

        val shown = collectionName?.let { name ->
            SavedCollections.all(requireContext()).firstOrNull { it.name == name }?.ids.orEmpty().mapNotNull { byId[it] }
        } ?: saved

        if (collectionName == null) renderCollections(root, saved, byId)
        renderGrid(root, shown)
    }

    // ---------- Коллекции ----------

    private fun renderCollections(root: View, saved: List<ShopProduct>, byId: Map<Int, ShopProduct>) {
        val row = root.findViewById<LinearLayout>(R.id.saved_collections)
        row.removeAllViews()
        val collections = SavedCollections.all(requireContext())
        val fullWidth = resources.displayMetrics.widthPixels - dp(32)

        // Карточка «Создать коллекцию»: на всю ширину, пока коллекций нет.
        row.addView(createCard(saved), LinearLayout.LayoutParams(if (collections.isEmpty()) fullWidth else dp(200), dp(220)).apply {
            marginEnd = dp(12)
        })
        collections.forEach { collection ->
            row.addView(collectionCard(collection, collection.ids.mapNotNull { byId[it] }), LinearLayout.LayoutParams(dp(200), dp(220)).apply {
                marginEnd = dp(12)
            })
        }
    }

    private fun createCard(saved: List<ShopProduct>): View {
        val context = requireContext()
        val card = FrameLayout(context).apply {
            background = rounded(R.color.altyn_tab_track, 24, withBorder = true)
            clipToOutline = true
            contentDescription = getString(R.string.create_collection)
            setOnClickListener { startCreateCollection(saved) }
        }
        // Наклонённые превью сохранённого, выглядывающие снизу.
        saved.take(4).forEachIndexed { i, product ->
            val thumb = photo(product, 16).apply {
                rotation = listOf(-6f, 4f, -3f, 6f)[i]
            }
            card.addView(thumb, FrameLayout.LayoutParams(dp(70), dp(70), Gravity.BOTTOM or Gravity.START).apply {
                setMargins(dp(8 + i * 74), 0, 0, -dp(14))
            })
        }
        val label = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        label.addView(TextView(context).apply {
            text = "+"
            font(28f, 400, R.color.altyn_graphite)
        })
        label.addView(TextView(context).apply {
            text = getString(R.string.create_collection)
            font(17f, 500, R.color.altyn_graphite)
            setPadding(dp(8), 0, 0, 0)
        })
        card.addView(label, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply {
            bottomMargin = if (saved.isEmpty()) 0 else dp(40)
        })
        return card
    }

    private fun collectionCard(collection: SavedCollections.Collection, items: List<ShopProduct>): View {
        val context = requireContext()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { openCollection(collection.name) }
            setOnLongClickListener { confirmDelete(collection.name) { view?.let(::render) }; true }
        }
        // Мозаика 2×2 из первых товаров коллекции.
        val mosaic = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(R.color.altyn_tab_track, 24, withBorder = true)
            clipToOutline = true
        }
        (0 until 2).forEach { r ->
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            (0 until 2).forEach { c ->
                val product = items.getOrNull(r * 2 + c)
                val cell: View = if (product != null) photo(product, 0) else View(context)
                line.addView(cell, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    if (c == 0) marginEnd = dp(1) else marginStart = dp(1)
                })
            }
            mosaic.addView(line, LinearLayout.LayoutParams(-1, 0, 1f).apply {
                if (r == 0) bottomMargin = dp(1) else topMargin = dp(1)
            })
        }
        card.addView(mosaic, LinearLayout.LayoutParams(-1, dp(160)))
        card.addView(TextView(context).apply {
            text = collection.name
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            font(16f, 600, R.color.altyn_graphite)
            setPadding(dp(4), dp(10), dp(4), 0)
        })
        card.addView(TextView(context).apply {
            text = resources.getQuantityString(R.plurals.products, items.size, items.size)
            font(13f, 400, R.color.altyn_field_hint)
            setPadding(dp(4), dp(2), dp(4), 0)
        })
        return card
    }

    private fun startCreateCollection(saved: List<ShopProduct>) {
        if (saved.isEmpty()) {
            Toast.makeText(requireContext(), R.string.save_first, Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(requireContext()).apply { hint = getString(R.string.collection_hint) }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.new_collection)
            .setView(input)
            .setPositiveButton(R.string.next) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) {
                    Toast.makeText(requireContext(), R.string.enter_collection_name, Toast.LENGTH_SHORT).show()
                } else {
                    pickProducts(name, saved)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pickProducts(name: String, saved: List<ShopProduct>) {
        val checked = BooleanArray(saved.size)
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.what_to_add, name))
            .setMultiChoiceItems(saved.map { "${it.name} · ${it.seller}" }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(R.string.create) { _, _ ->
                val ids = saved.filterIndexed { i, _ -> checked[i] }.map { it.id }
                SavedCollections.add(requireContext(), name, ids)
                view?.let(::render)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDelete(name: String, after: () -> Unit) {
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.delete_collection_q, name))
            .setMessage(R.string.products_stay_saved)
            .setPositiveButton(R.string.delete) { _, _ ->
                SavedCollections.remove(requireContext(), name)
                after()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openCollection(name: String) {
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.fragment_container, newInstance(name))
            addToBackStack("collection")
        }
    }

    // ---------- Сетка товаров ----------

    private fun renderGrid(root: View, products: List<ShopProduct>) {
        val grid = root.findViewById<LinearLayout>(R.id.saved_grid)
        grid.removeAllViews()
        if (products.isEmpty()) {
            grid.addView(TextView(requireContext()).apply {
                text = getString(if (collectionName != null) R.string.collection_empty else R.string.saved_empty_grid)
                font(15f, 400, R.color.altyn_field_hint)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(36), dp(16), dp(36))
            }, LinearLayout.LayoutParams(-1, -2))
            return
        }
        val cell = (resources.displayMetrics.widthPixels - dp(32) - dp(12)) / 2
        products.chunked(2).forEachIndexed { index, pair ->
            val row = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { i, product ->
                row.addView(productCard(product, cell), LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i == 0) marginEnd = dp(6) else marginStart = dp(6)
                })
            }
            if (pair.size == 1) row.addView(View(requireContext()), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(6) })
            grid.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (index > 0) topMargin = dp(20) })
        }
    }

    private fun productCard(product: ShopProduct, sizePx: Int): View {
        val context = requireContext()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { (activity as? MainActivity)?.openProduct(product.id) }
        }
        val frame = photo(product, 24, withBorder = true, swipeable = true)
        // Заполненное сердечко: товар сохранён. Нажатие убирает его из сохранённого.
        frame.addView(FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color(R.color.altyn_forest_green))
            }
            contentDescription = getString(R.string.unsave_item)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_fill_heart)
                setColorFilter(color(R.color.altyn_on_forest))
            }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            setOnClickListener {
                model.toggleFavorite(product)
                view?.let(::render)
            }
        }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(10), dp(10))
        })
        card.addView(frame, LinearLayout.LayoutParams(-1, sizePx))

        card.addView(TextView(context).apply {
            text = product.seller
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            font(14f, 400, R.color.altyn_field_hint)
            setPadding(dp(4), dp(10), dp(4), 0)
        })
        card.addView(TextView(context).apply {
            text = product.name
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            font(15f, 500, R.color.altyn_graphite)
            setPadding(dp(4), dp(2), dp(4), 0)
        })
        card.addView(TextView(context).apply {
            text = product.price
            font(16f, 600, R.color.altyn_graphite)
            setPadding(dp(4), dp(2), dp(4), 0)
        })
        return card
    }

    // ---------- Общие элементы ----------

    /** swipeable = true: несколько фото листаются прямо в карточке, без перехода в товар. */
    private fun photo(product: ShopProduct, cornerDp: Int, withBorder: Boolean = false, swipeable: Boolean = false): FrameLayout {
        val context = requireContext()
        val frame = FrameLayout(context).apply {
            background = rounded(R.color.altyn_tab_track, cornerDp, withBorder)
            clipToOutline = true
            contentDescription = product.name
        }
        val placeholder = TextView(context).apply {
            text = product.emoji
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(color(R.color.altyn_sage_green))
        }
        frame.addView(placeholder, FrameLayout.LayoutParams(-1, -1))
        val gallery = product.imageUrls.filter(String::isNotBlank).distinct()
        if (swipeable && gallery.size > 1) {
            val pager = PhotoPager(context).apply { contentDescription = product.name }
            frame.addView(pager, FrameLayout.LayoutParams(-1, -1))
            pager.setPhotos(gallery) { loaded -> placeholder.visibility = if (loaded) View.GONE else View.VISIBLE }
            return frame
        }
        if (!product.imageUrl.isNullOrBlank()) {
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                visibility = View.GONE
            }
            frame.addView(image, FrameLayout.LayoutParams(-1, -1))
            ProductImageLoader.load(image, product.imageUrl) { loaded ->
                image.visibility = if (loaded) View.VISIBLE else View.GONE
                placeholder.visibility = if (loaded) View.GONE else View.VISIBLE
            }
        }
        return frame
    }

    private fun rounded(colorRes: Int, cornerDp: Int, withBorder: Boolean = false) = GradientDrawable().apply {
        cornerRadius = dp(cornerDp).toFloat()
        setColor(color(colorRes))
        if (withBorder) setStroke(dp(1), color(R.color.altyn_card_border))
    }

    /** Inter с нужным весом и цветом из палитры. */
    private fun TextView.font(sizeSp: Float, weight: Int, colorRes: Int) {
        textSize = sizeSp
        typeface = ResourcesCompat.getFont(context, R.font.inter)
        setFontVariationSettings("'wght' $weight")
        setTextColor(color(colorRes))
    }


    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val ARG_COLLECTION = "collection"
        fun newInstance(collection: String) = SavedProductsFragment().apply {
            arguments = Bundle().apply { putString(ARG_COLLECTION, collection) }
        }
    }
}
