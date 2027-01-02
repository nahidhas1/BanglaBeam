package com.banglabeam.tv.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.banglabeam.tv.AppConfig
import com.banglabeam.tv.R

/**
 * Android TV category tiles: 3x3 colourful gradient cards matching the TV
 * reference design while keeping all 9 fixed categories (including Documentary).
 */
class TvCategoryTileAdapter(
    private val onCategorySelected: (String) -> Unit
) : RecyclerView.Adapter<TvCategoryTileAdapter.VH>() {

    private val items = mutableListOf<String>()
    private var selectedCategory: String = AppConfig.CATEGORY_ALL

    fun submit(categories: List<String>, selected: String) {
        val ordered = orderForTv(categories.filter { it != AppConfig.CATEGORY_ALL })
        if (ordered == items) {
            setSelected(selected)
            return
        }
        items.clear()
        items.addAll(ordered)
        selectedCategory = selected
        notifyDataSetChanged()
    }

    fun setSelected(category: String) {
        if (selectedCategory == category) return
        val oldIndex = items.indexOf(selectedCategory)
        val newIndex = items.indexOf(category)
        selectedCategory = category
        if (oldIndex >= 0) notifyItemChanged(oldIndex)
        if (newIndex >= 0) notifyItemChanged(newIndex)
    }

    fun currentCategories(): List<String> = items.toList()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_tv_category_tile, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val category = items[position]
        holder.tvName.text = categoryLabel(holder.itemView.context, category)
        holder.imgIcon.setImageResource(categoryIcon(category))

        // Reset recycled view transform so unfocused tiles never stay zoomed in.
        if (!holder.itemView.isFocused) {
            holder.itemView.animate().cancel()
            holder.itemView.scaleX = 1f
            holder.itemView.scaleY = 1f
        }

        styleTile(holder.itemView, category, category == selectedCategory, holder.itemView.isFocused)

        holder.itemView.setOnFocusChangeListener { view, hasFocus ->
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION && pos < items.size) {
                val bound = items[pos]
                styleTile(view, bound, bound == selectedCategory, hasFocus)
            }
            view.animate()
                .scaleX(if (hasFocus) 1.03f else 1f)
                .scaleY(if (hasFocus) 1.03f else 1f)
                .setDuration(130L)
                .start()
        }
        holder.itemView.setOnClickListener {
            setSelected(category)
            onCategorySelected(category)
        }
    }

    private fun styleTile(view: View, category: String, selected: Boolean, focused: Boolean) {
        val density = view.resources.displayMetrics.density
        val (startColor, endColor) = categoryColors(category)
        val bg = (view.background as? GradientDrawable) ?: GradientDrawable().also {
            view.background = it
        }
        bg.orientation = GradientDrawable.Orientation.TL_BR
        bg.colors = intArrayOf(startColor, endColor)
        bg.cornerRadius = 15f * density
        bg.setStroke(
            ((if (focused) 2.5f else if (selected) 2f else 1f) * density).toInt(),
            when {
                focused -> Color.parseColor("#FFF0F2")
                selected -> Color.parseColor("#FF5A6A")
                else -> Color.parseColor("#2FFFFFFF")
            }
        )
        view.isSelected = selected
    }

    private fun categoryLabel(ctx: Context, category: String): String = when (category) {
        AppConfig.CATEGORY_ALL -> ctx.getString(R.string.category_all)
        "General" -> ctx.getString(R.string.tv_entertainment)
        "Movies" -> ctx.getString(R.string.category_movies)
        "Music" -> ctx.getString(R.string.category_music)
        "Sports" -> ctx.getString(R.string.category_sports)
        "News" -> ctx.getString(R.string.category_news)
        "Kids" -> ctx.getString(R.string.category_kids)
        "Islamic" -> ctx.getString(R.string.category_islamic)
        "Documentary" -> ctx.getString(R.string.category_documentary)
        "Others" -> ctx.getString(R.string.category_others)
        else -> category
    }

    private fun categoryIcon(category: String): Int = when (category) {
        "General" -> R.drawable.ic_category_entertainment
        "Movies" -> R.drawable.ic_category_movies
        "Music" -> R.drawable.ic_category_music
        "Sports" -> R.drawable.ic_category_sports
        "News" -> R.drawable.ic_category_news
        "Kids" -> R.drawable.ic_category_kids
        "Islamic" -> R.drawable.ic_category_islamic
        "Documentary" -> R.drawable.ic_category_documentary
        "Others" -> R.drawable.ic_category_others
        else -> R.drawable.ic_category_general
    }

    private fun categoryColors(category: String): Pair<Int, Int> = when (category) {
        "News" -> Color.parseColor("#1D62E0") to Color.parseColor("#2899F7")
        "Sports" -> Color.parseColor("#139352") to Color.parseColor("#3BC06D")
        "General" -> Color.parseColor("#6126DE") to Color.parseColor("#8D44F5")
        "Movies" -> Color.parseColor("#D45610") to Color.parseColor("#F58927")
        "Kids" -> Color.parseColor("#D91E63") to Color.parseColor("#F4538E")
        "Islamic" -> Color.parseColor("#2B8735") to Color.parseColor("#62B653")
        "Music" -> Color.parseColor("#1D72CC") to Color.parseColor("#36A8F0")
        "Documentary" -> Color.parseColor("#3E4BB5") to Color.parseColor("#6572D4")
        "Others" -> Color.parseColor("#54607A") to Color.parseColor("#7E8AA4")
        else -> Color.parseColor("#5524D4") to Color.parseColor("#773AF0")
    }

    override fun getItemCount(): Int = items.size

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val imgIcon: ImageView = itemView.findViewById(R.id.imgCategoryIcon)
        val tvName: TextView = itemView.findViewById(R.id.tvCategoryName)
    }

    companion object {
        private val TV_ORDER = listOf(
            "News", "Sports", "General",
            "Movies", "Kids", "Islamic",
            "Music", "Documentary", "Others"
        )

        /** Orders categories to match the TV mockup while preserving any extra ones. */
        fun orderForTv(categories: List<String>): List<String> =
            categories.sortedWith(compareBy { cat ->
                val idx = TV_ORDER.indexOf(cat)
                if (idx >= 0) idx else Int.MAX_VALUE
            })
    }
}
