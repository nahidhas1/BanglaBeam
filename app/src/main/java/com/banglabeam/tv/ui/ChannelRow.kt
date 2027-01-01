package com.banglabeam.tv.ui

import androidx.recyclerview.widget.DiffUtil
import com.banglabeam.tv.data.Channel

/** Immutable row state so DiffUtil can update playing/favourite/offline flags individually. */
data class ChannelRow(
    val channel: Channel,
    val isPlaying: Boolean = false,
    val isFavourite: Boolean = false,
    val isOffline: Boolean = false
)

object ChannelRowDiff : DiffUtil.ItemCallback<ChannelRow>() {
    override fun areItemsTheSame(oldItem: ChannelRow, newItem: ChannelRow): Boolean =
        oldItem.channel.id == newItem.channel.id

    override fun areContentsTheSame(oldItem: ChannelRow, newItem: ChannelRow): Boolean =
        oldItem == newItem
}
