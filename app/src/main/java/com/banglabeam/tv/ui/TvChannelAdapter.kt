package com.banglabeam.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.banglabeam.tv.R
import com.banglabeam.tv.data.Channel

/**
 * Adapter for the TV channel row / grid. Larger cards than the phone
 * [ChannelAdapter], with D-pad focus handled by the framework
 * (each card is focusable, background switches via bg_tv_card_selector).
 */
class TvChannelAdapter(
    private val onChannelClick: (Channel) -> Unit,
    private val onChannelFocused: (Channel) -> Unit = {},
    private val onChannelLongClick: (Channel) -> Unit = {}
) : ListAdapter<ChannelRow, TvChannelAdapter.VH>(ChannelRowDiff) {

    private var fixedWidthDp: Int? = 140
    private var source: List<Channel> = emptyList()
    private var playingChannelId: String? = null
    private var favouriteIds: Set<String> = emptySet()
    private var deadIds: Set<String> = emptySet()

    fun submit(
        channels: List<Channel>,
        playingId: String?,
        favourites: Set<String>,
        deadIds: Set<String> = emptySet()
    ) {
        source = channels
        playingChannelId = playingId
        favouriteIds = favourites
        this.deadIds = deadIds
        submitRows()
    }

    private fun submitRows() {
        submitList(
            source.map { ch ->
                ChannelRow(
                    channel = ch,
                    isPlaying = ch.id == playingChannelId,
                    isFavourite = favouriteIds.contains(ch.id),
                    isOffline = deadIds.contains(ch.id)
                )
            }
        )
    }

    fun updatePlaying(channelId: String?) {
        if (playingChannelId == channelId) return
        playingChannelId = channelId
        submitRows()
    }

    fun updateFavourites(favourites: Set<String>) {
        favouriteIds = favourites
        submitRows()
    }

    /** Fixed card width for horizontal rows; null stretches cards in grid cells. */
    fun setFixedWidth(widthDp: Int?) {
        if (fixedWidthDp != widthDp) {
            fixedWidthDp = widthDp
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_tv_channel, parent, false)
        val holder = VH(view)
        val density = view.resources.displayMetrics.density
        holder.cardRoot.setOnFocusChangeListener { v, hasFocus ->
            v.animate()
                .scaleX(if (hasFocus) 1.04f else 1f)
                .scaleY(if (hasFocus) 1.04f else 1f)
                .setDuration(140L)
                .start()
            v.translationZ = if (hasFocus) 6f * density else 0f
            if (hasFocus) {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onChannelFocused(getItem(pos).channel)
                }
            }
        }
        return holder
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val row = getItem(position)
        val ch = row.channel
        val ctx = holder.itemView.context

        if (!holder.cardRoot.isFocused) {
            holder.cardRoot.animate().cancel()
            holder.cardRoot.scaleX = 1f
            holder.cardRoot.scaleY = 1f
            holder.cardRoot.translationZ = 0f
        }

        // Offline channels stay visible but are dimmed with a clear badge.
        holder.imgLogo.alpha = if (row.isOffline) 0.45f else 1f
        holder.tvName.alpha = if (row.isOffline) 0.55f else 1f
        holder.tvOfflineBadge.visibility = if (row.isOffline) View.VISIBLE else View.GONE
        holder.tvPlayingBadge.visibility = if (row.isPlaying) View.VISIBLE else View.GONE

        val widthDp = fixedWidthDp
        val targetWidth = if (widthDp != null) {
            (widthDp * ctx.resources.displayMetrics.density).toInt()
        } else {
            ViewGroup.LayoutParams.MATCH_PARENT
        }
        if (holder.itemView.layoutParams.width != targetWidth) {
            holder.itemView.layoutParams.width = targetWidth
        }

        // Selected state drives the red playing border (bg_tv_card_selector).
        holder.cardRoot.isSelected = row.isPlaying

        holder.tvName.text = ch.name
        holder.tvName.setTextColor(ContextCompat.getColor(ctx, R.color.tv_text_primary))

        holder.imgFavBadge.visibility = if (row.isFavourite) View.VISIBLE else View.GONE

        if (ch.logo.isNotBlank()) {
            holder.imgLogo.load(ch.logo) {
                crossfade(true)
                placeholder(R.drawable.ic_tv_placeholder)
                error(R.drawable.ic_tv_placeholder)
            }
        } else {
            holder.imgLogo.dispose()
            holder.imgLogo.setImageResource(R.drawable.ic_tv_placeholder)
        }

        holder.cardRoot.setOnClickListener { onChannelClick(ch) }
        holder.cardRoot.setOnLongClickListener {
            onChannelLongClick(ch)
            true
        }
    }

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardRoot: LinearLayout = itemView.findViewById(R.id.tvCardRoot)
        val imgLogo: ImageView = itemView.findViewById(R.id.imgTvChannelLogo)
        val imgFavBadge: ImageView = itemView.findViewById(R.id.imgTvFavBadge)
        val tvOfflineBadge: TextView = itemView.findViewById(R.id.tvTvOfflineBadge)
        val tvPlayingBadge: TextView = itemView.findViewById(R.id.tvTvPlayingBadge)
        val tvName: TextView = itemView.findViewById(R.id.tvTvChannelName)
    }
}
