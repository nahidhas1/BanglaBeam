package com.banglabeam.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.banglabeam.tv.core.PrefsManager

object QualityHelper {

    val options = listOf(
        PrefsManager.QUALITY_AUTO,
        PrefsManager.QUALITY_LOW,
        PrefsManager.QUALITY_NORMAL,
        PrefsManager.QUALITY_HIGH
    )

    /** Applies the quality preset inside [PlaybackService] (player owned by the service). */
    @OptIn(UnstableApi::class)
    fun applyQuality(trackSelector: DefaultTrackSelector, quality: String) {
        val builder = trackSelector.buildUponParameters().clearOverrides()
        applyPreset(builder, quality)
        trackSelector.setParameters(builder.build())
    }

    /**
     * Applies the quality preset through a [Player] handle. Works for both a plain
     * ExoPlayer and a remote [androidx.media3.session.MediaController], because
     * [Player.setTrackSelectionParameters] is forwarded to the session's player.
     */
    fun applyQuality(player: Player, quality: String) {
        val builder = player.trackSelectionParameters.buildUpon().clearOverrides()
        applyPreset(builder, quality)
        player.trackSelectionParameters = builder.build()
    }

    private fun applyPreset(builder: TrackSelectionParameters.Builder, quality: String) {
        builder
            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .setForceLowestBitrate(false)
            .setForceHighestSupportedBitrate(false)

        when (quality) {
            PrefsManager.QUALITY_LOW -> {
                builder.setMaxVideoSize(640, 360)
                builder.setForceLowestBitrate(true)
            }
            PrefsManager.QUALITY_NORMAL -> {
                builder.setMaxVideoSize(1280, 720)
                builder.setMaxVideoBitrate(2_500_000)
            }
            PrefsManager.QUALITY_HIGH -> {
                builder.setForceHighestSupportedBitrate(true)
            }
            else -> {
                // Auto adaptive streaming
            }
        }
    }
}
