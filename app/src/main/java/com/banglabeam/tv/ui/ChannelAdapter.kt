package com.banglabeam.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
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

class ChannelAdapter(
    private val onChannelClick: (Channel) -> Unit,
    private val onChannelLongClick: (Channel) -> Unit,
    private val onFavouriteToggle: (Channel) -> Unit = onChannelLongClick
) : ListAdapter<ChannelRow, ChannelAdapter.VH>(ChannelRowDiff) {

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
            .inflate(R.layout.item_channel, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val row = getItem(position)
        val ch = row.channel
        val ctx = holder.itemView.context

        // Offline channels stay visible but are dimmed with a clear badge.
        holder.imgLogo.alpha = if (row.isOffline) 0.45f else 1f
        holder.tvName.alpha = if (row.isOffline) 0.55f else 1f
        holder.tvOfflineBadge.visibility = if (row.isOffline) View.VISIBLE else View.GONE
        holder.tvPlayingBadge.visibility = if (row.isPlaying) View.VISIBLE else View.GONE

        holder.tvName.text = ch.name
        holder.tvName.setTextColor(
            ContextCompat.getColor(
                ctx,
                if (row.isPlaying) R.color.accent_cyan else R.color.channel_name
            )
        )
        holder.cardRoot.setBackgroundResource(
            if (row.isPlaying) R.drawable.bg_channel_card_active else R.drawable.bg_channel_card
        )
        holder.btnFavourite.setImageResource(
            if (row.isFavourite) R.drawable.ic_favorite else R.drawable.ic_favorite_border
        )
        holder.btnFavourite.setColorFilter(
            ContextCompat.getColor(
                ctx,
                if (row.isFavourite) R.color.accent_pink else R.color.white
            )
        )
        holder.btnFavourite.setOnClickListener { onFavouriteToggle(ch) }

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
        val cardRoot: LinearLayout = itemView.findViewById(R.id.cardChannelRoot)
        val imgLogo: ImageView = itemView.findViewById(R.id.imgChannelLogo)
        val tvOfflineBadge: TextView = itemView.findViewById(R.id.tvOfflineBadge)
        val tvPlayingBadge: TextView = itemView.findViewById(R.id.tvPlayingBadge)
        val btnFavourite: ImageButton = itemView.findViewById(R.id.btnCardFavourite)
        val tvName: TextView = itemView.findViewById(R.id.tvChannelName)
    }
}
