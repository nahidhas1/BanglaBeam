package com.banglabeam.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.banglabeam.tv.AppConfig
import com.banglabeam.tv.R

class CategoryAdapter(
    private val onCategorySelected: (String) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.VH>() {

    private val items = mutableListOf<String>()
    private var selectedCategory: String = AppConfig.CATEGORY_ALL
    private var counts: Map<String, Int> = emptyMap()

    fun submit(
        categories: List<String>,
        selected: String,
        channelCounts: Map<String, Int> = emptyMap()
    ) {
        items.clear()
        items.addAll(categories)
        selectedCategory = selected
        counts = channelCounts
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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_category, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val category = items[position]
        val isSelected = category == selectedCategory
        val ctx = holder.itemView.context

        val label = when (category) {
            AppConfig.CATEGORY_ALL -> ctx.getString(R.string.category_all)
            "General" -> ctx.getString(R.string.category_general)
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
        holder.tvName.text = label

        val count = counts[category]
        if (count != null) {
            holder.tvCount.visibility = View.VISIBLE
            holder.tvCount.text = count.toString()
        } else {
            holder.tvCount.visibility = View.GONE
        }

        // Background is a selector (bg_tv_chip_selector): selected + focused
        // states are driven by the view's selected/focused flags.
        holder.itemView.isSelected = isSelected
        val selectedContentColor = ContextCompat.getColor(ctx, R.color.bg_root)
        holder.tvName.setTextColor(
            if (isSelected) selectedContentColor else ContextCompat.getColor(ctx, R.color.text_primary)
        )
        holder.tvCount.setBackgroundResource(
            if (isSelected) R.drawable.bg_category_count_selected else R.drawable.bg_category_count
        )
        holder.tvCount.setTextColor(
            if (isSelected) selectedContentColor else ContextCompat.getColor(ctx, R.color.text_secondary)
        )
        holder.itemView.setOnClickListener {
            setSelected(category)
            onCategorySelected(category)
        }
    }

    override fun getItemCount(): Int = items.size

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvName: TextView = itemView.findViewById(R.id.tvCategoryName)
        val tvCount: TextView = itemView.findViewById(R.id.tvCategoryCount)
    }
}
