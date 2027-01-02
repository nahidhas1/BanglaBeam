package com.banglabeam.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.banglabeam.tv.R
import com.banglabeam.tv.data.Channel

/**
 * Vertical channel list used by the TV "All Channels" split view.
 * Backed by [ListAdapter] + [ChannelRowDiff] so updating playing/favourite
 * states never calls notifyDataSetChanged() or drops D-pad focus.
 */
class ChannelListAdapter(
    private val onChannelClick: (Channel) -> Unit,
    private val onChannelFocused: (Channel) -> Unit = {},
    private val onChannelLongClick: (Channel) -> Unit = {}
) : ListAdapter<ChannelRow, ChannelListAdapter.VH>(ChannelRowDiff) {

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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_tv_channel_row, parent, false)
        val holder = VH(view)
        holder.root.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < itemCount) {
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

        holder.root.isSelected = row.isPlaying
        holder.tvName.text = ch.name
        holder.imgFav.visibility = if (row.isFavourite) View.VISIBLE else View.GONE

        if (row.isOffline) {
            holder.tvLiveBadge.text = ctx.getString(R.string.offline_badge)
            holder.tvLiveBadge.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
            holder.tvLiveBadge.setBackgroundResource(R.drawable.bg_offline_badge)
            holder.tvLiveBadge.alpha = 0.85f
            holder.imgLogo.alpha = 0.55f
            holder.tvName.alpha = 0.65f
        } else {
            holder.tvLiveBadge.text = ctx.getString(R.string.tv_live_label)
            holder.tvLiveBadge.setCompoundDrawablesRelativeWithIntrinsicBounds(
                R.drawable.bg_tv_dot_white, 0, 0, 0
            )
            holder.tvLiveBadge.setBackgroundResource(R.drawable.bg_tv_live_badge)
            holder.tvLiveBadge.alpha = 1f
            holder.imgLogo.alpha = 1f
            holder.tvName.alpha = 1f
        }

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

        holder.root.setOnClickListener { onChannelClick(ch) }
        holder.root.setOnLongClickListener {
            onChannelLongClick(ch)
            true
        }
    }

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val root: LinearLayout = itemView.findViewById(R.id.tvListRowRoot)
        val imgLogo: ImageView = itemView.findViewById(R.id.imgListLogo)
        val tvName: TextView = itemView.findViewById(R.id.tvListName)
        val tvLiveBadge: TextView = itemView.findViewById(R.id.tvListLiveBadge)
        val imgFav: ImageView = itemView.findViewById(R.id.imgListFav)
    }
}
