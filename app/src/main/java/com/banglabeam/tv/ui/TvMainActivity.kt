package com.banglabeam.tv.ui

import android.app.Dialog
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.annotation.OptIn
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.banglabeam.tv.AppConfig
import com.banglabeam.tv.BuildConfig
import com.banglabeam.tv.R
import com.banglabeam.tv.core.PrefsManager
import com.banglabeam.tv.data.Channel
import com.banglabeam.tv.data.NoticeConfig
import com.banglabeam.tv.data.OfflineStatus
import com.banglabeam.tv.data.RemoteAppConfig
import com.banglabeam.tv.data.RemoteRepository
import com.banglabeam.tv.data.RegionOrder
import com.banglabeam.tv.player.PlaybackService
import com.banglabeam.tv.player.QualityHelper
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Android TV interface: left sidebar navigation + 16:9 player + horizontal
 * channel row. Remote-control friendly (D-pad, CH+/-, number keys).
 *
 * Reuses the phone app's data layer ([RemoteRepository], [PrefsManager],
 * [PlaybackService]) so both UIs stay in sync.
 */
@OptIn(UnstableApi::class)
class TvMainActivity : AppCompatActivity() {

    private lateinit var prefs: PrefsManager
    private lateinit var repository: RemoteRepository

    // Views
    private lateinit var sidebar: LinearLayout
    private lateinit var tvContent: ConstraintLayout
    private lateinit var navHome: LinearLayout
    private lateinit var navLiveTv: LinearLayout
    private lateinit var navCategories: LinearLayout
    private lateinit var navFavourite: LinearLayout
    private lateinit var navSettings: LinearLayout
    private lateinit var tvRailClock: TextView
    private lateinit var tvRailVersion: TextView

    private lateinit var playerContainer: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var bufferingBar: ProgressBar
    private lateinit var errorContainer: LinearLayout
    private lateinit var tvPlayerError: TextView
    private lateinit var tvErrorSpinner: ProgressBar
    private lateinit var tvRetryCountdown: TextView
    private lateinit var btnRetryStream: TextView
    private lateinit var btnNextStream: TextView

    private lateinit var playerOverlay: FrameLayout
    private lateinit var tvPlayerChannel: TextView
    private lateinit var tvLiveBadge: TextView
    private lateinit var btnPlayerFav: ImageButton
    private lateinit var btnPlayerQuality: ImageButton
    private lateinit var btnPlayerAspect: ImageButton
    private lateinit var btnPlayerCaptions: ImageButton
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnMute: ImageButton
    private lateinit var playerSeekBar: SeekBar
    private lateinit var tvPlayerTime: TextView
    private lateinit var btnFullscreen: ImageButton

    private lateinit var channelsHeader: LinearLayout
    private lateinit var tvChannelsTitle: TextView
    private lateinit var tvSeeAll: TextView
    private lateinit var btnRefresh: ImageButton
    private lateinit var btnSearch: ImageButton
    private lateinit var rvCategories: RecyclerView
    private lateinit var channelRowContainer: FrameLayout
    private lateinit var rvChannels: RecyclerView
    private lateinit var btnRowPrev: ImageButton
    private lateinit var btnRowNext: ImageButton
    private lateinit var tvEmptyState: TextView
    private lateinit var channelLoadingBar: ProgressBar
    private lateinit var settingsPanel: ScrollView

    // Settings views
    private lateinit var tvQualityValue: TextView
    private lateinit var tvLanguageValue: TextView
    private lateinit var tvSortValue: TextView
    private lateinit var tvSleepValue: TextView
    private lateinit var tvResumeValue: TextView
    private lateinit var tvAutoBootValue: TextView
    private lateinit var tvVersionFooter: TextView

    // Channel search query applied to the visible lists (empty = no filter).
    private var searchQuery: String = ""

    // Sleep timer (session-only): pauses playback when it elapses.
    private var sleepTimerMinutes: Int = 0
    private val sleepHandler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable {
        if (isFinishing || isDestroyed || isExiting) return@Runnable
        sleepTimerMinutes = 0
        player?.pause()
        updateSettingsValues()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            Toast.makeText(this, R.string.sleep_ended, Toast.LENGTH_LONG).show()
        }
    }

    // Channel number overlay
    private lateinit var channelNumberOverlay: FrameLayout
    private lateinit var tvChannelNumberInput: TextView

    // Player & adapters
    private var player: Player? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private lateinit var channelAdapter: TvChannelAdapter
    private lateinit var categoryAdapter: CategoryAdapter

    // State
    private var remoteConfig = RemoteAppConfig()
    private var allChannels: List<Channel> = emptyList()
    private var categories: List<String> = listOf(AppConfig.CATEGORY_ALL)
    private var selectedCategory: String = AppConfig.CATEGORY_ALL
    private var currentTab: TvTab = TvTab.HOME
    private var currentChannel: Channel? = null
    private var isMuted: Boolean = false
    private var isFullscreen: Boolean = false
    private var isOverlayVisible: Boolean = true
    private var isUserSeeking: Boolean = false
    private var retryAttempts: Int = 0
    private var noticeShownThisSession: Boolean = false
    private var isExiting: Boolean = false
    private var loadJob: Job? = null

    // Layout / focus state
    private var initialFocusDone: Boolean = false
    private val lastFocusedChannelByTab = mutableMapOf<TvTab, String>()

    // Player error / retry state
    private enum class ErrorMode { NONE, RETRYING, FINAL }
    private var errorMode: ErrorMode = ErrorMode.NONE
    private var errorMessage: String = ""
    private var retryDeadline: Long = 0L

    /** Channels currently shown in the row; CH+/- walks through this list. */
    private var visibleChannels: List<Channel> = emptyList()
    private var consecutiveAutoAdvances: Int = 0
    private var wantsInitialAutoPlay: Boolean = false
    private var initialAutoPlayDone: Boolean = false
    private var pendingPlayChannel: Channel? = null
    private var serverOfflineIds: Set<String> = emptySet()

    // Channel number input buffer
    private val channelNumberBuffer = StringBuilder()
    private val channelNumberHandler = Handler(Looper.getMainLooper())
    private val channelNumberTimeout = Runnable { commitChannelNumber() }

    private var resizeListener: ViewTreeObserver.OnGlobalLayoutListener? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val hideOverlayRunnable = Runnable {
        if (playerOverlay.findFocus() != null) {
            scheduleOverlayAutoHide()
        } else {
            setOverlayVisible(false)
        }
    }
    private val clockRunnable = object : Runnable {
        override fun run() {
            if (::tvRailClock.isInitialized) {
                tvRailClock.text =
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            }
            mainHandler.postDelayed(this, 30_000L)
        }
    }
    private val retryCountdownRunnable = object : Runnable {
        override fun run() {
            if (!::tvRetryCountdown.isInitialized) return
            val remaining = retryDeadline - SystemClock.uptimeMillis()
            if (remaining <= 0L) {
                tvRetryCountdown.text = ""
                return
            }
            val seconds = ((remaining + 999L) / 1000L).toInt()
            tvRetryCountdown.text = getString(R.string.tv_retrying_in, seconds)
            mainHandler.postDelayed(this, 250L)
        }
    }
    private val progressRunnable = object : Runnable {
        override fun run() {
            updateSeekBarProgress()
            mainHandler.postDelayed(this, 1000L)
        }
    }
    private val retryRunnable = Runnable {
        val channel = currentChannel ?: return@Runnable
        // Ignore a retry left over from a channel the user already switched away from.
        if (player?.currentMediaItem?.mediaId == channel.id) {
            playChannel(channel, resetRetries = false)
        }
    }

    private enum class TvTab { HOME, LIVE_TV, CATEGORIES, FAVOURITE, SETTINGS }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    bufferingBar.visibility = View.VISIBLE
                    setErrorMode(ErrorMode.NONE)
                    btnPlayPause.visibility = View.VISIBLE
                }
                Player.STATE_READY -> {
                    bufferingBar.visibility = View.GONE
                    setErrorMode(ErrorMode.NONE)
                    btnPlayPause.visibility = View.VISIBLE
                    retryAttempts = 0
                    consecutiveAutoAdvances = 0
                    val playing = currentChannel
                    if (playing != null) {
                        val hadLocalMark = prefs.isDead(playing.id)
                        if (hadLocalMark) prefs.clearDead(playing.id)
                        val hadServerMark = serverOfflineIds.contains(playing.id)
                        if (hadServerMark) serverOfflineIds = serverOfflineIds - playing.id
                        if (hadLocalMark || hadServerMark) renderCurrentTab()
                    }
                    updateSeekBarProgress()
                    updatePlayPauseIcon()
                }
                Player.STATE_ENDED -> {
                    bufferingBar.visibility = View.GONE
                    updatePlayPauseIcon()
                }
                Player.STATE_IDLE -> bufferingBar.visibility = View.GONE
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlayPauseIcon()
        }

        override fun onPlayerError(error: PlaybackException) {
            bufferingBar.visibility = View.GONE
            // A late error from a previous channel must not retry or mark the
            // channel the user switched to as dead.
            val currentId = currentChannel?.id
            if (currentId != null && player?.currentMediaItem?.mediaId != currentId) return
            scheduleRetryWithBackoff()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        repository = RemoteRepository(this, prefs)

        // TV is always landscape.
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_tv_main)

        bindViews()
        applyAspectRatio()
        setupPlayer()
        setupControls()
        // Lists must be ready before setupSidebar(): the initial selectTab()
        // call renders the channel list through the adapters.
        setupLists()
        setupSidebar()
        setupSettings()
        setupBackNavigation()

        // Exact 16:9 player size, computed after the first layout pass.
        schedulePlayerResize()

        loadRemoteData(forceRefresh = false, autoPlayOnLoad = true)
    }

    /**
     * Sizes the player to an exact 16:9 that fits the content area, reserving
     * room for the channels header + row below it (nothing reserved in
     * fullscreen, where the player can use the full width/height).
     *
     * Runs after a real layout pass because the content width/height are only
     * correct once the sidebar hide/show has been laid out.
     */
    private fun schedulePlayerResize() {
        resizeListener?.let { tvContent.viewTreeObserver.removeOnGlobalLayoutListener(it) }
        val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                // Wait until the content has real dimensions; otherwise the
                // player would be skipped and stay at its default height.
                if (tvContent.width <= 0 || tvContent.height <= 0) return
                tvContent.viewTreeObserver.removeOnGlobalLayoutListener(this)
                resizeListener = null
                applyPlayerAspectRatio()
            }
        }
        resizeListener = listener
        tvContent.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    /**
     * Switches the content area between the three layouts:
     *  - Home: big 16:9 player above the horizontal channel row.
     *  - Browse (Live TV / Categories / Favourite): small 240x135dp
     *    picture-in-picture style player at top-right with a full-height grid.
     *  - Settings: no player, full-height two-column settings list.
     *  - Fullscreen: player centered using the whole content area.
     */
    private fun applyTvLayout() {
        val cs = ConstraintSet()
        cs.clone(tvContent)

        if (isFullscreen) {
            cs.setVisibility(R.id.tvPlayerContainer, View.VISIBLE)
            cs.setVisibility(R.id.rvTvCategories, View.GONE)
            cs.setVisibility(R.id.tvChannelsHeader, View.GONE)
            cs.setVisibility(R.id.tvChannelRowContainer, View.GONE)
            cs.setVisibility(R.id.tvSettingsPanel, View.GONE)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.START)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.END)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.TOP)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.BOTTOM)
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.START,
                ConstraintSet.PARENT_ID, ConstraintSet.START
            )
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.END,
                ConstraintSet.PARENT_ID, ConstraintSet.END
            )
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.TOP,
                ConstraintSet.PARENT_ID, ConstraintSet.TOP
            )
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.BOTTOM,
                ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM
            )
            cs.setHorizontalBias(R.id.tvPlayerContainer, 0.5f)
            cs.setVerticalBias(R.id.tvPlayerContainer, 0.5f)
            cs.constrainWidth(R.id.tvPlayerContainer, 0)
            cs.constrainHeight(R.id.tvPlayerContainer, 0)
            cs.applyTo(tvContent)
            applyPlayerAspectRatio()
            return
        }

        val isHome = currentTab == TvTab.HOME
        val isSettings = currentTab == TvTab.SETTINGS

        if (isSettings) {
            cs.setVisibility(R.id.tvPlayerContainer, View.GONE)
            cs.setVisibility(R.id.rvTvCategories, View.GONE)
            cs.setVisibility(R.id.tvChannelsHeader, View.GONE)
            cs.setVisibility(R.id.tvChannelRowContainer, View.GONE)
            cs.setVisibility(R.id.tvSettingsPanel, View.VISIBLE)
            cs.clear(R.id.tvSettingsPanel, ConstraintSet.START)
            cs.clear(R.id.tvSettingsPanel, ConstraintSet.END)
            cs.clear(R.id.tvSettingsPanel, ConstraintSet.TOP)
            cs.clear(R.id.tvSettingsPanel, ConstraintSet.BOTTOM)
            cs.connect(
                R.id.tvSettingsPanel, ConstraintSet.START,
                ConstraintSet.PARENT_ID, ConstraintSet.START
            )
            cs.connect(
                R.id.tvSettingsPanel, ConstraintSet.END,
                ConstraintSet.PARENT_ID, ConstraintSet.END
            )
            cs.connect(
                R.id.tvSettingsPanel, ConstraintSet.TOP,
                ConstraintSet.PARENT_ID, ConstraintSet.TOP
            )
            cs.connect(
                R.id.tvSettingsPanel, ConstraintSet.BOTTOM,
                ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM
            )
            cs.constrainWidth(R.id.tvSettingsPanel, 0)
            cs.constrainHeight(R.id.tvSettingsPanel, 0)
            cs.applyTo(tvContent)
            return
        }

        cs.setVisibility(R.id.tvPlayerContainer, View.VISIBLE)
        cs.setVisibility(R.id.tvChannelsHeader, View.VISIBLE)
        cs.setVisibility(R.id.tvChannelRowContainer, View.VISIBLE)
        cs.setVisibility(R.id.tvSettingsPanel, View.GONE)

        if (isHome) {
            cs.setVisibility(R.id.rvTvCategories, View.GONE)

            cs.clear(R.id.tvPlayerContainer, ConstraintSet.START)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.END)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.TOP)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.BOTTOM)
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.TOP,
                ConstraintSet.PARENT_ID, ConstraintSet.TOP
            )
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.START,
                ConstraintSet.PARENT_ID, ConstraintSet.START
            )
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.END,
                ConstraintSet.PARENT_ID, ConstraintSet.END
            )
            cs.setHorizontalBias(R.id.tvPlayerContainer, 0.5f)
            cs.constrainWidth(R.id.tvPlayerContainer, 0)
            cs.constrainHeight(R.id.tvPlayerContainer, 0)

            cs.clear(R.id.tvChannelsHeader, ConstraintSet.TOP)
            cs.clear(R.id.tvChannelsHeader, ConstraintSet.BOTTOM)
            cs.clear(R.id.tvChannelsHeader, ConstraintSet.START)
            cs.clear(R.id.tvChannelsHeader, ConstraintSet.END)
            cs.connect(
                R.id.tvChannelsHeader, ConstraintSet.TOP,
                R.id.tvPlayerContainer, ConstraintSet.BOTTOM, dp(4)
            )
            cs.connect(
                R.id.tvChannelsHeader, ConstraintSet.START,
                ConstraintSet.PARENT_ID, ConstraintSet.START
            )
            cs.connect(
                R.id.tvChannelsHeader, ConstraintSet.END,
                ConstraintSet.PARENT_ID, ConstraintSet.END
            )
            cs.constrainWidth(R.id.tvChannelsHeader, 0)
            cs.constrainHeight(R.id.tvChannelsHeader, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)

            cs.clear(R.id.tvChannelRowContainer, ConstraintSet.TOP)
            cs.clear(R.id.tvChannelRowContainer, ConstraintSet.BOTTOM)
            cs.connect(
                R.id.tvChannelRowContainer, ConstraintSet.TOP,
                R.id.tvChannelsHeader, ConstraintSet.BOTTOM
            )
            cs.connect(
                R.id.tvChannelRowContainer, ConstraintSet.BOTTOM,
                ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM
            )
            cs.constrainHeight(R.id.tvChannelRowContainer, 0)
        } else {
            // Browse tabs: mini player pinned top-right, header on its left.
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.START)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.BOTTOM)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.TOP)
            cs.clear(R.id.tvPlayerContainer, ConstraintSet.END)
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.TOP,
                ConstraintSet.PARENT_ID, ConstraintSet.TOP
            )
            cs.connect(
                R.id.tvPlayerContainer, ConstraintSet.END,
                ConstraintSet.PARENT_ID, ConstraintSet.END
            )
            cs.constrainWidth(R.id.tvPlayerContainer, dp(240))
            cs.constrainHeight(R.id.tvPlayerContainer, dp(135))

            cs.clear(R.id.tvChannelsHeader, ConstraintSet.TOP)
            cs.clear(R.id.tvChannelsHeader, ConstraintSet.BOTTOM)
            cs.clear(R.id.tvChannelsHeader, ConstraintSet.START)
            cs.clear(R.id.tvChannelsHeader, ConstraintSet.END)
            cs.connect(
                R.id.tvChannelsHeader, ConstraintSet.TOP,
                R.id.tvPlayerContainer, ConstraintSet.TOP
            )
            cs.connect(
                R.id.tvChannelsHeader, ConstraintSet.BOTTOM,
                R.id.tvPlayerContainer, ConstraintSet.BOTTOM
            )
            cs.connect(
                R.id.tvChannelsHeader, ConstraintSet.START,
                ConstraintSet.PARENT_ID, ConstraintSet.START
            )
            cs.connect(
                R.id.tvChannelsHeader, ConstraintSet.END,
                R.id.tvPlayerContainer, ConstraintSet.START, dp(16)
            )
            cs.constrainWidth(R.id.tvChannelsHeader, 0)
            cs.constrainHeight(R.id.tvChannelsHeader, 0)

            cs.clear(R.id.tvChannelRowContainer, ConstraintSet.TOP)
            cs.clear(R.id.tvChannelRowContainer, ConstraintSet.BOTTOM)
            cs.connect(
                R.id.tvChannelRowContainer, ConstraintSet.BOTTOM,
                ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM
            )
            cs.constrainHeight(R.id.tvChannelRowContainer, 0)

            if (currentTab == TvTab.CATEGORIES) {
                cs.setVisibility(R.id.rvTvCategories, View.VISIBLE)
                cs.clear(R.id.rvTvCategories, ConstraintSet.TOP)
                cs.clear(R.id.rvTvCategories, ConstraintSet.START)
                cs.clear(R.id.rvTvCategories, ConstraintSet.END)
                cs.connect(
                    R.id.rvTvCategories, ConstraintSet.TOP,
                    R.id.tvPlayerContainer, ConstraintSet.BOTTOM, dp(8)
                )
                cs.connect(
                    R.id.rvTvCategories, ConstraintSet.START,
                    ConstraintSet.PARENT_ID, ConstraintSet.START
                )
                cs.connect(
                    R.id.rvTvCategories, ConstraintSet.END,
                    ConstraintSet.PARENT_ID, ConstraintSet.END
                )
                cs.constrainWidth(R.id.rvTvCategories, 0)
                cs.constrainHeight(R.id.rvTvCategories, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                cs.connect(
                    R.id.tvChannelRowContainer, ConstraintSet.TOP,
                    R.id.rvTvCategories, ConstraintSet.BOTTOM, dp(4)
                )
            } else {
                cs.setVisibility(R.id.rvTvCategories, View.GONE)
                cs.connect(
                    R.id.tvChannelRowContainer, ConstraintSet.TOP,
                    R.id.tvPlayerContainer, ConstraintSet.BOTTOM, dp(8)
                )
            }
        }
        cs.applyTo(tvContent)
        applyPlayerAspectRatio()
    }

    private fun applyPlayerAspectRatio() {
        val availW = tvContent.width - tvContent.paddingLeft - tvContent.paddingRight
        val availH = tvContent.height - tvContent.paddingTop - tvContent.paddingBottom
        if (availW <= 0 || availH <= 0) return

        if (!isFullscreen && currentTab != TvTab.HOME) return

        val density = resources.displayMetrics.density
        val maxH = if (isFullscreen) {
            availH.toFloat()
        } else {
            // Header (~58dp) + one compact channel strip (~156dp).
            val reserved = dp(58) + dp(156)
            (availH - reserved).coerceAtLeast(dp(120)).toFloat()
        }

        var w = availW.toFloat()
        var h = w * 9f / 16f
        if (h > maxH) {
            h = maxH
            w = h * 16f / 9f
        }

        val lp = playerContainer.layoutParams
        lp.width = w.toInt()
        lp.height = h.toInt()
        playerContainer.layoutParams = lp
    }

    // ==================== Error / retry UI ====================

    private fun isFullControlsMode(): Boolean =
        isFullscreen || currentTab == TvTab.HOME

    private fun applyErrorPanelStyle(compact: Boolean) {
        if (compact) {
            errorContainer.setPadding(dp(8), dp(6), dp(8), dp(6))
            tvErrorSpinner.layoutParams =
                tvErrorSpinner.layoutParams.apply { width = dp(20); height = dp(20) }
            tvPlayerError.textSize = 11f
            tvRetryCountdown.textSize = 10f
            (btnRetryStream.layoutParams as? android.view.ViewGroup.MarginLayoutParams)
                ?.topMargin = dp(6)
        } else {
            errorContainer.setPadding(dp(24), dp(16), dp(24), dp(16))
            tvErrorSpinner.layoutParams =
                tvErrorSpinner.layoutParams.apply { width = dp(32); height = dp(32) }
            tvPlayerError.textSize = 16f
            tvRetryCountdown.textSize = 13f
            (btnRetryStream.layoutParams as? android.view.ViewGroup.MarginLayoutParams)
                ?.topMargin = dp(10)
        }
    }

    private fun setErrorMode(mode: ErrorMode, message: String? = null) {
        errorMode = mode
        if (mode != ErrorMode.NONE) applyErrorPanelStyle(!isFullControlsMode())
        when (mode) {
            ErrorMode.NONE -> {
                stopRetryCountdown()
                errorContainer.visibility = View.GONE
                tvErrorSpinner.visibility = View.GONE
                tvRetryCountdown.visibility = View.GONE
            }
            ErrorMode.RETRYING -> {
                if (message != null) errorMessage = message
                errorContainer.visibility = View.VISIBLE
                tvPlayerError.text =
                    message ?: errorMessage.ifBlank { getString(R.string.tv_connecting) }
                tvErrorSpinner.visibility = View.VISIBLE
                tvRetryCountdown.visibility = View.VISIBLE
                btnRetryStream.visibility = View.GONE
                btnNextStream.visibility = View.GONE
                btnPlayPause.visibility = View.GONE
            }
            ErrorMode.FINAL -> {
                stopRetryCountdown()
                if (message != null) errorMessage = message
                errorContainer.visibility = View.VISIBLE
                tvPlayerError.text = errorMessage
                tvErrorSpinner.visibility = View.GONE
                tvRetryCountdown.visibility = View.GONE
                val showButtons = isFullControlsMode()
                btnRetryStream.visibility = if (showButtons) View.VISIBLE else View.GONE
                btnNextStream.visibility = if (showButtons) View.VISIBLE else View.GONE
                btnPlayPause.visibility = View.GONE
                if (showButtons) {
                    btnRetryStream.post {
                        if (errorMode == ErrorMode.FINAL && isFullControlsMode()) {
                            btnRetryStream.requestFocus()
                        }
                    }
                }
            }
        }
    }

    private fun refreshErrorMode() {
        if (errorMode == ErrorMode.NONE) return
        setErrorMode(errorMode, errorMessage.ifBlank { null })
    }

    private fun startRetryCountdown(delayMs: Long) {
        retryDeadline = SystemClock.uptimeMillis() + delayMs
        mainHandler.removeCallbacks(retryCountdownRunnable)
        retryCountdownRunnable.run()
    }

    private fun stopRetryCountdown() {
        mainHandler.removeCallbacks(retryCountdownRunnable)
        if (::tvRetryCountdown.isInitialized) {
            tvRetryCountdown.text = ""
        }
    }

    private fun bindViews() {
        sidebar = findViewById(R.id.tvSidebar)
        tvContent = findViewById(R.id.tvContent)
        navHome = findViewById(R.id.navHome)
        navLiveTv = findViewById(R.id.navLiveTv)
        navCategories = findViewById(R.id.navCategories)
        navFavourite = findViewById(R.id.navFavourite)
        navSettings = findViewById(R.id.navSettings)
        tvRailClock = findViewById(R.id.tvRailClock)
        tvRailVersion = findViewById(R.id.tvRailVersion)

        playerContainer = findViewById(R.id.tvPlayerContainer)
        playerView = findViewById(R.id.tvPlayerView)
        bufferingBar = findViewById(R.id.tvBufferingBar)
        errorContainer = findViewById(R.id.tvErrorContainer)
        tvPlayerError = findViewById(R.id.tvPlayerError)
        tvErrorSpinner = findViewById(R.id.tvErrorSpinner)
        tvRetryCountdown = findViewById(R.id.tvRetryCountdown)
        btnRetryStream = findViewById(R.id.tvBtnRetryStream)
        btnNextStream = findViewById(R.id.tvBtnNextStream)

        playerOverlay = findViewById(R.id.tvPlayerOverlay)
        tvPlayerChannel = findViewById(R.id.tvPlayerChannel)
        tvLiveBadge = findViewById(R.id.tvLiveBadge)
        btnPlayerFav = findViewById(R.id.tvBtnPlayerFav)
        btnPlayerQuality = findViewById(R.id.tvBtnPlayerQuality)
        btnPlayerAspect = findViewById(R.id.tvBtnPlayerAspect)
        btnPlayerCaptions = findViewById(R.id.tvBtnPlayerCaptions)
        btnPlayPause = findViewById(R.id.tvBtnPlayPause)
        btnMute = findViewById(R.id.tvBtnMute)
        playerSeekBar = findViewById(R.id.tvPlayerSeekBar)
        tvPlayerTime = findViewById(R.id.tvPlayerTime)
        btnFullscreen = findViewById(R.id.tvBtnFullscreen)

        channelsHeader = findViewById(R.id.tvChannelsHeader)
        tvChannelsTitle = findViewById(R.id.tvChannelsTitle)
        tvSeeAll = findViewById(R.id.tvSeeAll)
        btnRefresh = findViewById(R.id.tvBtnRefresh)
        btnSearch = findViewById(R.id.tvBtnSearch)
        rvCategories = findViewById(R.id.rvTvCategories)
        channelRowContainer = findViewById(R.id.tvChannelRowContainer)
        rvChannels = findViewById(R.id.rvTvChannels)
        btnRowPrev = findViewById(R.id.tvBtnRowPrev)
        btnRowNext = findViewById(R.id.tvBtnRowNext)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        channelLoadingBar = findViewById(R.id.tvChannelLoadingBar)
        settingsPanel = findViewById(R.id.tvSettingsPanel)

        tvQualityValue = findViewById(R.id.tvQualityValue)
        tvLanguageValue = findViewById(R.id.tvLanguageValue)
        tvSortValue = findViewById(R.id.tvSortValue)
        tvSleepValue = findViewById(R.id.tvSleepValue)
        tvResumeValue = findViewById(R.id.tvResumeValue)
        tvAutoBootValue = findViewById(R.id.tvAutoBootValue)
        tvVersionFooter = findViewById(R.id.tvVersionFooter)

        channelNumberOverlay = findViewById(R.id.tvChannelNumberOverlay)
        tvChannelNumberInput = findViewById(R.id.tvChannelNumberInput)
    }

    @OptIn(UnstableApi::class)
    private fun setupPlayer() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future

        future.addListener({
            val controller = try {
                future.get()
            } catch (_: Exception) {
                null
            }
            if (controller == null || isFinishing || isDestroyed || isExiting) {
                controller?.release()
                return@addListener
            }
            player = controller
            controller.addListener(playerListener)
            playerView.player = controller
            QualityHelper.applyQuality(controller, prefs.getQuality())
            applyCaptions()
            onPlayerConnected()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun onPlayerConnected() {
        pendingPlayChannel?.let { channel ->
            pendingPlayChannel = null
            playChannel(channel, resetRetries = true)
        }
        maybeAutoPlayOnStart()
    }

    private fun setupControls() {
        playerContainer.setOnClickListener {
            if (!isFullscreen && currentTab != TvTab.HOME && currentTab != TvTab.SETTINGS) {
                // Mini player in browse mode: OK opens fullscreen playback.
                enterFullscreen()
            } else {
                val show = !isOverlayVisible
                setOverlayVisible(show)
                if (show) btnPlayPause.requestFocus()
            }
        }

        btnPlayPause.setOnClickListener {
            val p = player ?: return@setOnClickListener
            if (p.isPlaying) {
                p.pause()
            } else if (p.playbackState == Player.STATE_IDLE) {
                currentChannel?.let { playChannel(it, resetRetries = true) }
            } else {
                if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
                p.play()
            }
            updatePlayPauseIcon()
            scheduleOverlayAutoHide()
        }

        btnMute.setOnClickListener {
            isMuted = !isMuted
            player?.volume = if (isMuted) 0f else 1f
            btnMute.setImageResource(if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_up)
            scheduleOverlayAutoHide()
        }

        btnFullscreen.setOnClickListener { toggleFullscreen() }
        btnPlayerFav.setOnClickListener {
            currentChannel?.let { toggleFavourite(it) }
            scheduleOverlayAutoHide()
        }
        btnPlayerQuality.setOnClickListener {
            showQualityDialog()
            scheduleOverlayAutoHide()
        }
        btnPlayerAspect.setOnClickListener {
            showAspectDialog()
            scheduleOverlayAutoHide()
        }
        btnPlayerCaptions.setOnClickListener {
            toggleCaptions()
            scheduleOverlayAutoHide()
        }
        btnRetryStream.setOnClickListener {
            currentChannel?.let { playChannel(it, resetRetries = true) }
        }
        btnNextStream.setOnClickListener {
            currentChannel?.let { advanceToNextChannel(it) }
        }

        playerSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val p = player ?: return
                val duration = p.duration
                if (!p.isCurrentMediaItemLive && duration > 0L && duration != C.TIME_UNSET) {
                    p.seekTo((duration * progress) / 1000L)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isUserSeeking = true
                mainHandler.removeCallbacks(hideOverlayRunnable)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isUserSeeking = false
                scheduleOverlayAutoHide()
            }
        })

        btnRowPrev.setOnClickListener { stepChannel(-1) }
        btnRowNext.setOnClickListener { stepChannel(+1) }
        tvSeeAll.setOnClickListener {
            // "See All" jumps to the Live TV tab (full channel grid).
            selectTab(TvTab.LIVE_TV)
        }
        btnRefresh.setOnClickListener {
            loadRemoteData(forceRefresh = true, autoPlayOnLoad = false, showFeedback = true)
        }
        btnSearch.setOnClickListener { showSearchDialog() }

        scheduleOverlayAutoHide()
    }

    private fun setupSidebar() {
        navHome.setOnClickListener { selectTab(TvTab.HOME) }
        navLiveTv.setOnClickListener { selectTab(TvTab.LIVE_TV) }
        navCategories.setOnClickListener { selectTab(TvTab.CATEGORIES) }
        navFavourite.setOnClickListener { selectTab(TvTab.FAVOURITE) }
        navSettings.setOnClickListener { selectTab(TvTab.SETTINGS) }
        tvRailVersion.text = "v${BuildConfig.VERSION_NAME}"
        selectTab(TvTab.HOME, focus = false)
    }

    private fun setupLists() {
        categoryAdapter = CategoryAdapter { category ->
            selectedCategory = category
            renderCurrentTab()
        }
        rvCategories.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvCategories.adapter = categoryAdapter

        channelAdapter = TvChannelAdapter(
            onChannelClick = { ch -> playChannel(ch, resetRetries = true) },
            onChannelFocused = { ch -> lastFocusedChannelByTab[currentTab] = ch.id }
        )
        // TV: responsive grid (Live TV / Categories / Favourite) and a
        // horizontal row on Home; the real span count is recalculated once
        // the RecyclerView has a measured width.
        rvChannels.layoutManager = GridLayoutManager(this, 4)
        rvChannels.adapter = channelAdapter
    }

    private fun setupSettings() {
        tvVersionFooter.text = "${getString(R.string.app_name)} v${BuildConfig.VERSION_NAME}"
        updateSettingsValues()

        findViewById<LinearLayout>(R.id.rowTvQuality).setOnClickListener { showQualityDialog() }
        findViewById<LinearLayout>(R.id.rowTvLanguage).setOnClickListener { showLanguageDialog() }
        findViewById<LinearLayout>(R.id.rowTvSort).setOnClickListener { showSortDialog() }
        findViewById<LinearLayout>(R.id.rowTvSleepTimer).setOnClickListener { showSleepTimerDialog() }
        findViewById<LinearLayout>(R.id.rowTvResume).setOnClickListener {
            prefs.setResumeChannelEnabled(!prefs.isResumeChannelEnabled())
            updateSettingsValues()
        }
        findViewById<LinearLayout>(R.id.rowTvAutoBoot).setOnClickListener {
            prefs.setAutoBootEnabled(!prefs.isAutoBootEnabled())
            updateSettingsValues()
        }
        findViewById<TextView>(R.id.rowTvRemoteGuide).setOnClickListener {
            AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
                .setTitle(R.string.setting_remote_guide)
                .setMessage(R.string.remote_guide_message)
                .setPositiveButton(R.string.ok, null)
                .show()
        }
        findViewById<TextView>(R.id.rowTvClearRecents).setOnClickListener {
            prefs.clearRecents()
            updateSettingsValues()
            Toast.makeText(this, R.string.recents_cleared, Toast.LENGTH_SHORT).show()
        }
        findViewById<TextView>(R.id.rowTvCheckUpdate).setOnClickListener {
            checkForUpdate(showUpToDateToast = true)
        }
        findViewById<TextView>(R.id.rowTvAbout).setOnClickListener {
            AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
                .setTitle(R.string.setting_about)
                .setMessage(getString(R.string.about_message, BuildConfig.VERSION_NAME))
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isFullscreen -> exitFullscreen()
                    channelNumberOverlay.visibility == View.VISIBLE -> hideChannelNumberOverlay()
                    currentTab != TvTab.HOME -> selectTab(TvTab.HOME)
                    currentFocus != null && !isChildOf(currentFocus, sidebar) -> focusSelectedNav()
                    else -> exitApp()
                }
            }
        })
    }

    // ==================== Tabs ====================

    private fun selectTab(tab: TvTab, focus: Boolean = true) {
        currentTab = tab

        // Sidebar selected state.
        navHome.isSelected = tab == TvTab.HOME
        navLiveTv.isSelected = tab == TvTab.LIVE_TV
        navCategories.isSelected = tab == TvTab.CATEGORIES
        navFavourite.isSelected = tab == TvTab.FAVOURITE
        navSettings.isSelected = tab == TvTab.SETTINGS

        renderCurrentTab()
        if (tab == TvTab.HOME) setOverlayVisible(true)

        if (focus) {
            // Move focus into the content area for the new tab. RecyclerView
            // children only exist after the next layout pass, so focus them
            // once ready instead of synchronously.
            focusContentForCurrentTab()
        }
    }

    private fun focusContentForCurrentTab() {
        when (currentTab) {
            TvTab.SETTINGS -> findViewById<View>(R.id.rowTvQuality)?.requestFocus()
            TvTab.CATEGORIES -> focusFirstItemWhenReady(rvCategories, rvChannels)
            else -> focusChannelWhenReady(lastFocusedChannelByTab[currentTab])
        }
    }

    private fun selectedNavView(): View = when (currentTab) {
        TvTab.HOME -> navHome
        TvTab.LIVE_TV -> navLiveTv
        TvTab.CATEGORIES -> navCategories
        TvTab.FAVOURITE -> navFavourite
        TvTab.SETTINGS -> navSettings
    }

    private fun focusSelectedNav() {
        selectedNavView().requestFocus()
    }

    /** Focuses the remembered / playing channel card, or the first card. */
    private fun focusChannelWhenReady(channelId: String?) {
        if (visibleChannels.isEmpty()) {
            playerContainer.requestFocus()
            return
        }
        val rememberedPos = channelId?.let { id ->
            visibleChannels.indexOfFirst { it.id == id }
        } ?: -1
        val playingPos = currentChannel?.id?.let { id ->
            visibleChannels.indexOfFirst { it.id == id }
        } ?: -1
        val targetPos = when {
            rememberedPos >= 0 -> rememberedPos
            playingPos >= 0 -> playingPos
            else -> 0
        }
        rvChannels.scrollToPosition(targetPos)
        val focusTarget = {
            val vh = rvChannels.findViewHolderForAdapterPosition(targetPos)
            val view = vh?.itemView
            if (view != null && view.isAttachedToWindow) {
                view.requestFocus()
                true
            } else false
        }
        if (focusTarget()) return
        rvChannels.doOnLayout {
            if (!focusTarget()) {
                focusFirstItemWhenReady(rvChannels, playerContainer)
            }
        }
    }

    private fun ensureInitialFocus() {
        if (initialFocusDone || currentTab == TvTab.SETTINGS || allChannels.isEmpty()) return
        initialFocusDone = true
        rvChannels.post {
            if (isFinishing || isDestroyed || currentTab == TvTab.SETTINGS) return@post
            // Don't steal focus if the user has already moved somewhere
            // meaningful (sidebar items are still treated as "initial").
            val focus = currentFocus
            if (focus == null || isChildOf(focus, sidebar)) {
                focusChannelWhenReady(lastFocusedChannelByTab[currentTab])
            }
        }
    }

    /**
     * Focuses the first card of [recycler] after it has laid out its children
     * (they don't exist until the frame following submit()), or [fallback]
     * when the list turns out to be empty.
     */
    private fun focusFirstItemWhenReady(recycler: RecyclerView, fallback: View) {
        if (recycler.childCount > 0) {
            recycler.getChildAt(0)?.requestFocus()
            return
        }
        recycler.viewTreeObserver.addOnGlobalLayoutListener(
            object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    recycler.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    if (recycler.childCount > 0) recycler.getChildAt(0)?.requestFocus()
                    else fallback.requestFocus()
                }
            }
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun gridSpanCount(): Int {
        val rvWidth = rvChannels.width
        if (rvWidth <= 0) return 3
        val cardPx = dp(186) // 170dp card + 8dp margin on each side
        val available = rvWidth - rvChannels.paddingLeft - rvChannels.paddingRight
        return maxOf(2, available / cardPx)
    }

    /** Recomputes the grid column count once the RecyclerView has a real width. */
    private fun applyGridSpan() {
        if (currentTab == TvTab.HOME) return
        val glm = rvChannels.layoutManager as? GridLayoutManager ?: return
        val span = gridSpanCount()
        if (glm.spanCount != span) glm.spanCount = span
    }

    private fun renderCurrentTab() {
        val favs = prefs.getFavouriteIds()

        tvChannelsTitle.text = getString(
            when (currentTab) {
                TvTab.HOME -> R.string.tv_channels
                TvTab.LIVE_TV -> R.string.tv_live_tv
                TvTab.CATEGORIES -> R.string.tv_categories
                TvTab.FAVOURITE -> R.string.tv_favourite_channels
                TvTab.SETTINGS -> R.string.tv_settings
            }
        )

        applyTvLayout()
        schedulePlayerResize()

        if (currentTab == TvTab.SETTINGS) {
            btnRowPrev.visibility = View.GONE
            btnRowNext.visibility = View.GONE
            updateSettingsValues()
            setOverlayVisible(false)
            return
        }

        // Determine the channel list for this tab (ordered by the sort setting).
        val base: List<Channel> = sortChannels(
            when (currentTab) {
                TvTab.HOME -> allChannels
                TvTab.LIVE_TV -> allChannels
                TvTab.CATEGORIES -> filterForCategory(selectedCategory)
                TvTab.FAVOURITE -> allChannels.filter { favs.contains(it.id) }
                TvTab.SETTINGS -> emptyList()
            }
        )

        // Apply the active search query (if any) on top of the tab list.
        val visible = applySearch(base)

        // Grid vs row: Home uses horizontal row with arrows; other tabs use a grid.
        val isHome = currentTab == TvTab.HOME
        btnRowPrev.visibility = if (isHome) View.VISIBLE else View.GONE
        btnRowNext.visibility = if (isHome) View.VISIBLE else View.GONE
        tvSeeAll.visibility = if (isHome) View.VISIBLE else View.GONE
        val horizontalPadding = dp(if (isHome) 56 else 24)
        if (rvChannels.paddingStart != horizontalPadding || rvChannels.paddingEnd != horizontalPadding) {
            rvChannels.setPaddingRelative(
                horizontalPadding,
                rvChannels.paddingTop,
                horizontalPadding,
                rvChannels.paddingBottom
            )
        }

        val lm = rvChannels.layoutManager
        if (isHome && lm is GridLayoutManager) {
            rvChannels.layoutManager = LinearLayoutManager(
                this, LinearLayoutManager.HORIZONTAL, false
            )
        } else if (!isHome) {
            val span = gridSpanCount()
            val glm = lm as? GridLayoutManager
            if (glm == null || glm.orientation != GridLayoutManager.VERTICAL) {
                rvChannels.layoutManager = GridLayoutManager(this, span)
            } else if (glm.spanCount != span) {
                glm.spanCount = span
            }
            // The first render happens before layout, when width is still 0.
            if (rvChannels.width <= 0) rvChannels.doOnLayout { applyGridSpan() }
        }

        visibleChannels = visible
        channelAdapter.submit(visible, currentChannel?.id, favs, effectiveDeadIds())
        tvEmptyState.text = when {
            searchQuery.isNotBlank() -> getString(R.string.tv_no_results)
            currentTab == TvTab.FAVOURITE -> getString(R.string.empty_favourites)
            else -> getString(R.string.empty_channels)
        }
        tvEmptyState.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE

        if (currentTab == TvTab.CATEGORIES) {
            categoryAdapter.submit(categories, selectedCategory, categoryCounts())
        }

        if (!isFullscreen && !isHome) {
            // Mini player: hide the player controls; OK opens fullscreen.
            setOverlayVisible(false)
            refreshErrorMode()
        } else {
            applyPlayerAspectRatio()
            refreshErrorMode()
        }
    }

    private fun filterForCategory(category: String): List<Channel> {
        return if (category == AppConfig.CATEGORY_ALL) allChannels
        else allChannels.filter { it.category.equals(category, ignoreCase = true) }
    }

    /** Filters a channel list by the current search query (name / category / number). */
    private fun applySearch(list: List<Channel>): List<Channel> {
        if (searchQuery.isBlank()) return list
        val q = searchQuery.lowercase()
        return list.filter {
            it.name.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.region.lowercase().contains(q) ||
                it.number.toString() == q
        }
    }

    /**
     * Search dialog for TVs: the system on-screen keyboard opens on the EditText
     * and OK applies the filter, Clear resets it. Number keys typed here go to
     * the dialog window, not to the channel-number overlay.
     */
    private fun showSearchDialog() {
        val input = EditText(this)
        input.setText(searchQuery)
        input.hint = getString(R.string.search_hint)
        input.inputType = InputType.TYPE_CLASS_TEXT
        input.setSelectAllOnFocus(true)

        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(pad, pad / 2, pad, 0)
        container.addView(
            input,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val dialog = AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.tv_search)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                searchQuery = input.text.toString().trim()
                renderCurrentTab()
            }
            .setNeutralButton(R.string.search_clear) { _, _ ->
                searchQuery = ""
                renderCurrentTab()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            input.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
        dialog.show()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun effectiveDeadIds(): Set<String> {
        val local = prefs.getDeadIds()
        if (serverOfflineIds.isEmpty()) return local
        if (local.isEmpty()) return serverOfflineIds
        return local + serverOfflineIds
    }

    private fun categoryCounts(): Map<String, Int> {
        val counts = HashMap<String, Int>(categories.size + 1)
        counts[AppConfig.CATEGORY_ALL] = allChannels.size
        for (channel in allChannels) {
            counts[channel.category] = (counts[channel.category] ?: 0) + 1
        }
        for (category in categories) {
            if (!counts.containsKey(category)) counts[category] = 0
        }
        return counts
    }

    // ==================== Data ====================

    private fun loadRemoteData(
        forceRefresh: Boolean,
        autoPlayOnLoad: Boolean,
        showFeedback: Boolean = false
    ) {
        if (autoPlayOnLoad) wantsInitialAutoPlay = true
        loadJob?.cancel()
        channelLoadingBar.visibility = View.VISIBLE
        loadJob = lifecycleScope.launch {
            remoteConfig = repository.fetchConfig(forceRefresh)
            if (!remoteConfig.enabled) {
                channelLoadingBar.visibility = View.GONE
                wantsInitialAutoPlay = false
                showServiceDisabledDialog(remoteConfig.disabledMessage)
                return@launch
            }
            // Fetch the catalog and the offline list in parallel so the first
            // render already has both marks applied.
            val catalogDeferred = async {
                repository.fetchChannels(remoteConfig.channelsUrl, forceRefresh)
            }
            val statusDeferred = async {
                repository.fetchOfflineStatus(remoteConfig.channelsUrl, forceRefresh)
            }
            val catalog = catalogDeferred.await()
            val offlineStatus = statusDeferred.await()
            channelLoadingBar.visibility = View.GONE

            checkForUpdate(showUpToDateToast = false)
            if (!noticeShownThisSession && remoteConfig.notice.enabled) {
                noticeShownThisSession = true
                showNoticeDialog(remoteConfig.notice)
            }

            allChannels = catalog.channels
            categories = catalog.categories
            if (!categories.contains(selectedCategory)) {
                selectedCategory = catalog.defaultCategory
            }
            serverOfflineIds = serverOfflineIdsFor(offlineStatus)

            renderCurrentTab()
            updateSettingsValues()

            if (showFeedback) {
                Toast.makeText(
                    this@TvMainActivity,
                    if (catalog.networkOk) R.string.refresh_done else R.string.offline_cache_notice,
                    Toast.LENGTH_SHORT
                ).show()
            }

            if (autoPlayOnLoad) maybeAutoPlayOnStart()
            ensureInitialFocus()
        }
    }

    /** Resolves status.json ids (and legacy numbers) against the loaded catalog. */
    private fun serverOfflineIdsFor(status: OfflineStatus): Set<String> {
        val byNumber = if (status.numbers.isEmpty()) emptySet() else {
            allChannels.filter { status.numbers.contains(it.number) }.map { it.id }
        }
        return status.ids + byNumber
    }

    private fun maybeAutoPlayOnStart() {
        if (!wantsInitialAutoPlay || initialAutoPlayDone) return
        val p = player ?: return
        if (allChannels.isEmpty()) return
        initialAutoPlayDone = true

        val mediaId = p.currentMediaItem?.mediaId
        val resumed = mediaId?.takeIf { it.isNotBlank() }
            ?.let { id -> allChannels.find { it.id == id } }
        if (resumed != null && p.playbackState != Player.STATE_IDLE) {
            adoptChannel(resumed)
            return
        }

        // Resume the last watched channel (setting can be turned off).
        if (prefs.isResumeChannelEnabled()) {
            val lastId = prefs.getLastChannelId()
            val last = lastId?.takeIf { it.isNotBlank() }
                ?.let { id -> allChannels.find { it.id == id } }
            if (last != null && !effectiveDeadIds().contains(last.id)) {
                selectCategoryForChannel(last)
                playChannel(last, resetRetries = true)
                return
            }
        }

        val dead = effectiveDeadIds()
        val pool = allChannels.filter { !dead.contains(it.id) }.ifEmpty { allChannels }
        val picked = pool.random()
        selectCategoryForChannel(picked)
        playChannel(picked, resetRetries = true)
    }

    private fun adoptChannel(channel: Channel) {
        currentChannel = channel
        selectCategoryForChannel(channel)
        tvPlayerChannel.text = channel.name
        setErrorMode(ErrorMode.NONE)
        btnPlayPause.visibility = View.VISIBLE
        bufferingBar.visibility =
            if (player?.playbackState == Player.STATE_READY) View.GONE else View.VISIBLE

        isMuted = (player?.volume ?: 1f) == 0f
        btnMute.setImageResource(
            if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_up
        )

        prefs.setLastChannelId(channel.id)
        prefs.addRecent(channel.id)
        updatePlayerFavIcon()
        updatePlayPauseIcon()
        channelAdapter.updatePlaying(channel.id)
        updateSettingsValues()
        scheduleOverlayAutoHide()
    }

    private fun selectCategoryForChannel(channel: Channel) {
        val category = channel.category
        if (category.isBlank() || !categories.contains(category)) return
        if (selectedCategory != category) {
            selectedCategory = category
            if (::categoryAdapter.isInitialized) categoryAdapter.setSelected(category)
        }
        renderCurrentTab()
    }

    // ==================== Playback ====================

    private fun playChannel(channel: Channel, resetRetries: Boolean) {
        // Always attempt playback directly; failures are reported inside the player.
        mainHandler.removeCallbacks(retryRunnable)
        if (resetRetries) retryAttempts = 0

        currentChannel = channel
        tvPlayerChannel.text = channel.name
        stopRetryCountdown()
        setErrorMode(ErrorMode.NONE)
        btnPlayPause.visibility = View.VISIBLE
        bufferingBar.visibility = View.VISIBLE

        prefs.setLastChannelId(channel.id)
        prefs.addRecent(channel.id)
        updatePlayerFavIcon()
        channelAdapter.updatePlaying(channel.id)
        updateSettingsValues()

        val p = player
        if (p == null) {
            pendingPlayChannel = channel
            return
        }
        pendingPlayChannel = null

        QualityHelper.applyQuality(p, prefs.getQuality())
        applyCaptions()
        p.setMediaItem(
            MediaItem.Builder().setMediaId(channel.id).setUri(channel.url).build()
        )
        p.prepare()
        p.playWhenReady = true
        p.volume = if (isMuted) 0f else 1f
        scheduleOverlayAutoHide()
    }

    private fun scheduleRetryWithBackoff() {
        if (isFinishing || isDestroyed || isExiting ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        ) return
        if (retryAttempts < AppConfig.MAX_RETRY_ATTEMPTS) {
            val delayMs = 1500L * (1L shl retryAttempts)
            retryAttempts++
            setErrorMode(ErrorMode.RETRYING, getString(R.string.tv_connecting))
            startRetryCountdown(delayMs)
            mainHandler.removeCallbacks(retryRunnable)
            mainHandler.postDelayed(retryRunnable, delayMs)
        } else {
            val failed = currentChannel
            if (failed != null) prefs.markDead(failed.id)
            advanceToNextChannel(failed)
            renderCurrentTab()
        }
    }

    private fun advanceToNextChannel(failed: Channel?) {
        val list = visibleChannels.ifEmpty { allChannels }
        val failedIndex = failed?.let { f -> list.indexOfFirst { it.id == f.id } } ?: -1

        val dead = effectiveDeadIds()
        var next: Channel? = null
        if (list.isNotEmpty()) {
            for (offset in 1..list.size) {
                val candidate = list[(failedIndex + offset).mod(list.size)]
                if (!dead.contains(candidate.id)) {
                    next = candidate
                    break
                }
            }
        }

        if (next == null || consecutiveAutoAdvances >= AppConfig.MAX_AUTO_ADVANCE) {
            consecutiveAutoAdvances = 0
            showFinalFailure()
            if (next == null) {
                Toast.makeText(this, R.string.no_next_channel, Toast.LENGTH_SHORT).show()
            }
            return
        }

        consecutiveAutoAdvances++
        val message = getString(R.string.playing_next)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        playChannel(next, resetRetries = true)
    }

    private fun showFinalFailure() {
        mainHandler.removeCallbacks(retryRunnable)
        val name = currentChannel?.name
        val message = if (name.isNullOrBlank()) {
            getString(R.string.stream_failed)
        } else {
            getString(R.string.channel_offline_message, name)
        }
        setErrorMode(ErrorMode.FINAL, message)
    }

    // ==================== Channel stepping (CH+/- & row arrows) ====================

    /**
     * Moves [delta] channels through the visible list (wraps around).
     * Dead/offline channels stay visible in the row, but CH+/- and D-pad
     * surfing steps over them (a tap on them attempts playback directly).
     */
    private fun stepChannel(delta: Int) {
        val list = visibleChannels.ifEmpty { allChannels }
        if (list.isEmpty()) return
        val currentId = currentChannel?.id
        // Find current position in the visible list; start at 0 if not found.
        val idx = if (currentId != null) {
            list.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
        } else 0

        val dead = effectiveDeadIds()
        var next: Channel? = null
        if (list.isNotEmpty()) {
            for (offset in 1..list.size) {
                // Euclidean modulo so negative steps (delta = -1) wrap safely instead
                // of throwing ArrayIndexOutOfBoundsException (list[-1]).
                val index = ((idx + delta * offset) % list.size + list.size) % list.size
                val candidate = list[index]
                if (!dead.contains(candidate.id)) {
                    next = candidate
                    break
                }
            }
        }
        // Everything in this direction is dead → fall back to the immediate
        // next one so playChannel() can show the offline dialog.
        val target = next ?: list[((idx + delta) % list.size + list.size) % list.size]

        playChannel(target, resetRetries = true)
        // Keep the row scrolled to the playing card.
        val pos = channelAdapterPositionFor(target.id)
        if (pos >= 0) rvChannels.scrollToPosition(pos)
    }

    private fun channelAdapterPositionFor(id: String): Int {
        // visibleChannels mirrors what the adapter submitted.
        return visibleChannels.indexOfFirst { it.id == id }
    }

    // ==================== Remote control keys ====================

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            // Channel number input (0-9) while the overlay is open.
            if (channelNumberOverlay.visibility == View.VISIBLE) {
                val code = event.keyCode
                if (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
                    appendChannelNumber((code - KeyEvent.KEYCODE_0).toString())
                    return true
                }
                if (code == KeyEvent.KEYCODE_ENTER ||
                    code == KeyEvent.KEYCODE_DPAD_CENTER
                ) {
                    commitChannelNumber()
                    return true
                }
                // Back corrects the entry: delete the last digit, or close
                // the overlay when nothing is typed yet.
                if (code == KeyEvent.KEYCODE_BACK) {
                    if (channelNumberBuffer.isNotEmpty()) {
                        channelNumberBuffer.deleteCharAt(channelNumberBuffer.length - 1)
                        tvChannelNumberInput.text = channelNumberBuffer.toString()
                        scheduleChannelNumberCommit()
                    } else {
                        hideChannelNumberOverlay()
                    }
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            // CH+ / CH- : channel up / down (works anywhere).
            when (event.keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    stepChannel(+1)
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    stepChannel(-1)
                    return true
                }
                // Number keys start a channel-number jump.
                KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2,
                KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5,
                KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_8,
                KeyEvent.KEYCODE_9 -> {
                    showChannelNumberOverlay()
                    appendChannelNumber((event.keyCode - KeyEvent.KEYCODE_0).toString())
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    btnPlayPause.performClick()
                    setOverlayVisible(true)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    val p = player
                    if (p != null && p.playbackState == Player.STATE_IDLE) {
                        currentChannel?.let { playChannel(it, resetRetries = true) }
                    } else {
                        p?.play()
                    }
                    updatePlayPauseIcon()
                    setOverlayVisible(true)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    player?.pause()
                    updatePlayPauseIcon()
                    setOverlayVisible(true)
                    return true
                }
            }

            // In fullscreen with the overlay hidden, any D-pad/Menu press wakes the controls.
            if (isFullscreen && !isOverlayVisible && errorContainer.visibility != View.VISIBLE) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_MENU -> {
                        setOverlayVisible(true)
                        btnPlayPause.requestFocus()
                        return true
                    }
                }
            }

            // D-pad: sidebar <-> content focus handoff at the edges.
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                val focus = currentFocus
                if (focus != null && isChildOf(focus, sidebar)) {
                    focusContentForCurrentTab()
                    return true
                }
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                val focus = currentFocus
                val atLeftEdge = when {
                    focus == null -> false
                    isChildOf(focus, rvChannels) -> isLeftmostChannelCard(focus)
                    isChildOf(focus, rvCategories) ->
                        directRecyclerChild(focus, rvCategories)
                            ?.let { rvCategories.getChildAdapterPosition(it) == 0 } == true
                    currentTab == TvTab.SETTINGS && isChildOf(focus, settingsPanel) -> true
                    else -> false
                }
                if (atLeftEdge) {
                    focusSelectedNav()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun directRecyclerChild(view: View, recycler: RecyclerView): View? {
        var v: View? = view
        while (v != null && v.parent !== recycler) {
            v = v.parent as? View
        }
        return v
    }

    private fun isLeftmostChannelCard(focused: View): Boolean {
        val child = directRecyclerChild(focused, rvChannels) ?: return false
        val pos = rvChannels.getChildAdapterPosition(child)
        if (pos == RecyclerView.NO_POSITION) return false
        return when (val lm = rvChannels.layoutManager) {
            is GridLayoutManager -> {
                val params = child.layoutParams as? GridLayoutManager.LayoutParams
                val spanIndex = params?.spanIndex ?: (pos % lm.spanCount)
                spanIndex == 0
            }
            is LinearLayoutManager -> pos == 0
            else -> false
        }
    }

    private fun isChildOf(view: View?, parent: View): Boolean {
        var v = view
        while (v != null) {
            if (v === parent) return true
            v = v.parent as? View
        }
        return false
    }

    // ==================== Channel number overlay ====================

    private fun showChannelNumberOverlay() {
        channelNumberBuffer.clear()
        tvChannelNumberInput.text = ""
        channelNumberOverlay.visibility = View.VISIBLE
        scheduleChannelNumberCommit()
    }

    private fun appendChannelNumber(digit: String) {
        if (channelNumberBuffer.length >= 4) return
        channelNumberBuffer.append(digit)
        tvChannelNumberInput.text = channelNumberBuffer.toString()
        scheduleChannelNumberCommit()
    }

    /** Auto-commits after a short pause so "12" then pause jumps to ch 12. */
    private fun scheduleChannelNumberCommit() {
        channelNumberHandler.removeCallbacks(channelNumberTimeout)
        channelNumberHandler.postDelayed(channelNumberTimeout, 2500L)
    }

    private fun commitChannelNumber() {
        channelNumberHandler.removeCallbacks(channelNumberTimeout)
        val raw = channelNumberBuffer.toString()
        hideChannelNumberOverlay()
        if (raw.isBlank()) return
        val number = raw.toIntOrNull() ?: return
        // Dead channels are not hidden: jumping to one behaves like tapping
        // it (the offline dialog appears). Only unknown numbers report "not found".
        val match = allChannels.find { it.number == number }
        if (match != null) {
            selectCategoryForChannel(match)
            playChannel(match, resetRetries = true)
            Toast.makeText(this, getString(R.string.tv_channel_number, number), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, getString(R.string.tv_no_channel_found, number), Toast.LENGTH_LONG).show()
        }
    }

    private fun hideChannelNumberOverlay() {
        channelNumberHandler.removeCallbacks(channelNumberTimeout)
        channelNumberOverlay.visibility = View.GONE
    }

    // ==================== Favourites / settings helpers ====================

    private fun toggleFavourite(channel: Channel) {
        val added = prefs.toggleFavourite(channel.id)
        Toast.makeText(
            this,
            if (added) R.string.fav_added else R.string.fav_removed,
            Toast.LENGTH_SHORT
        ).show()
        updatePlayerFavIcon()
        val favs = prefs.getFavouriteIds()
        channelAdapter.updateFavourites(favs)
        if (currentTab == TvTab.FAVOURITE) renderCurrentTab()
        updateSettingsValues()
    }

    private fun updatePlayerFavIcon() {
        val ch = currentChannel
        val isFav = ch != null && prefs.isFavourite(ch.id)
        btnPlayerFav.setImageResource(
            if (isFav) R.drawable.ic_favorite else R.drawable.ic_favorite_border
        )
        btnPlayerFav.setColorFilter(
            if (isFav) Color.parseColor("#FF4D94") else Color.WHITE
        )
    }

    private fun updatePlayPauseIcon() {
        val isPlaying = player?.isPlaying == true
        btnPlayPause.setImageResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
    }

    private fun updateSettingsValues() {
        tvQualityValue.text = prefs.getQuality()
        tvLanguageValue.text = if (prefs.getLanguageTag() == "bn") {
            getString(R.string.lang_bangla)
        } else {
            getString(R.string.lang_english)
        }
        tvSortValue.text = when (prefs.getChannelSort()) {
            PrefsManager.SORT_NAME -> getString(R.string.sort_name)
            PrefsManager.SORT_CATEGORY -> getString(R.string.sort_category)
            else -> getString(R.string.sort_number)
        }
        tvSleepValue.text = if (sleepTimerMinutes > 0) {
            getString(R.string.sleep_minutes, sleepTimerMinutes)
        } else {
            getString(R.string.sleep_off)
        }
        tvResumeValue.text = if (prefs.isResumeChannelEnabled()) {
            getString(R.string.state_on)
        } else {
            getString(R.string.state_off)
        }
        tvAutoBootValue.text = if (prefs.isAutoBootEnabled()) {
            getString(R.string.state_on)
        } else {
            getString(R.string.state_off)
        }
    }

    private fun updateSeekBarProgress() {
        val p = player ?: return
        if (isUserSeeking) return
        val duration = p.duration
        if (p.isCurrentMediaItemLive || duration <= 0L || duration == C.TIME_UNSET) {
            tvLiveBadge.visibility = View.VISIBLE
            playerSeekBar.visibility = View.GONE
            playerSeekBar.isEnabled = false
            tvPlayerTime.visibility = View.VISIBLE
            tvPlayerTime.text = getString(R.string.live_badge)
        } else {
            tvLiveBadge.visibility = View.GONE
            playerSeekBar.visibility = View.VISIBLE
            playerSeekBar.isEnabled = true
            tvPlayerTime.visibility = View.VISIBLE
            val pos = p.currentPosition.coerceAtLeast(0L)
            val buffered = p.bufferedPosition.coerceAtLeast(0L)
            playerSeekBar.progress = ((pos * 1000L) / duration).toInt().coerceIn(0, 1000)
            playerSeekBar.secondaryProgress = ((buffered * 1000L) / duration).toInt().coerceIn(0, 1000)
            tvPlayerTime.text = "${formatTime(pos)} / ${formatTime(duration)}"
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
        else String.format("%d:%02d", m, s)
    }

    private fun setOverlayVisible(visible: Boolean) {
        val hadOverlayFocus = playerOverlay.findFocus() != null
        isOverlayVisible = visible
        playerOverlay.visibility = if (visible) View.VISIBLE else View.GONE
        mainHandler.removeCallbacks(hideOverlayRunnable)
        if (visible) {
            scheduleOverlayAutoHide()
        } else if (hadOverlayFocus && playerContainer.visibility == View.VISIBLE) {
            playerContainer.requestFocus()
        }
    }

    private fun scheduleOverlayAutoHide() {
        mainHandler.removeCallbacks(hideOverlayRunnable)
        if (isOverlayVisible && player?.isPlaying == true) {
            mainHandler.postDelayed(hideOverlayRunnable, AppConfig.OVERLAY_AUTO_HIDE_MS)
        }
    }

    private fun toggleFullscreen() {
        if (isFullscreen) exitFullscreen() else enterFullscreen()
    }

    private fun enterFullscreen() {
        isFullscreen = true
        sidebar.visibility = View.GONE
        btnFullscreen.setImageResource(R.drawable.ic_fullscreen_exit)
        hideSystemBars()
        applyTvLayout()
        schedulePlayerResize()
        setOverlayVisible(true)
        refreshErrorMode()
        when (errorMode) {
            ErrorMode.FINAL -> Unit
            ErrorMode.RETRYING -> playerContainer.requestFocus()
            ErrorMode.NONE -> btnPlayPause.requestFocus()
        }
    }

    private fun exitFullscreen() {
        isFullscreen = false
        sidebar.visibility = View.VISIBLE
        btnFullscreen.setImageResource(R.drawable.ic_fullscreen)
        showSystemBars()
        renderCurrentTab()
        if (currentTab == TvTab.HOME) setOverlayVisible(true) else setOverlayVisible(false)
        focusContentForCurrentTab()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        WindowInsetsControllerCompat(window, window.decorView)
            .show(WindowInsetsCompat.Type.systemBars())
    }

    /**
     * Enables/disables the text (caption) track. Streams without subtitles are
     * unaffected; the choice is remembered across sessions.
     */
    private fun applyCaptions() {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !prefs.isCaptionsEnabled())
            .build()
        // Dim the button while captions are off so the state is visible.
        btnPlayerCaptions.alpha = if (prefs.isCaptionsEnabled()) 1f else 0.45f
    }

    private fun toggleCaptions() {
        prefs.setCaptionsEnabled(!prefs.isCaptionsEnabled())
        applyCaptions()
        Toast.makeText(
            this,
            if (prefs.isCaptionsEnabled()) R.string.captions_on else R.string.captions_off,
            Toast.LENGTH_SHORT
        ).show()
    }

    /** Applies the saved aspect-ratio mode (Fit / Fill / Stretch) to the player. */
    private fun applyAspectRatio() {
        playerView.resizeMode = when (prefs.getAspectRatio()) {
            PrefsManager.ASPECT_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            PrefsManager.ASPECT_STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }

    private fun showAspectDialog() {
        val options = listOf(
            PrefsManager.ASPECT_FIT, PrefsManager.ASPECT_FILL, PrefsManager.ASPECT_STRETCH
        )
        val labels = options.map {
            when (it) {
                PrefsManager.ASPECT_FILL -> getString(R.string.aspect_fill)
                PrefsManager.ASPECT_STRETCH -> getString(R.string.aspect_stretch)
                else -> getString(R.string.aspect_fit)
            }
        }.toTypedArray()
        val checked = options.indexOf(prefs.getAspectRatio()).coerceAtLeast(0)
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.setting_aspect)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.setAspectRatio(options[which])
                applyAspectRatio()
                dialog.dismiss()
            }
            .show()
    }

    /** Orders by region (Bangladesh, India, Pakistan, International), then by the user's sort preference. */
    private fun sortChannels(list: List<Channel>): List<Channel> {
        val byPref: Comparator<Channel> = when (prefs.getChannelSort()) {
            PrefsManager.SORT_NAME -> compareBy { it.name.lowercase() }
            PrefsManager.SORT_CATEGORY ->
                compareBy({ it.category.lowercase() }, { it.number })
            else -> compareBy { it.number }
        }
        return list.sortedWith(compareBy<Channel> { RegionOrder.rank(it.region) }.then(byPref))
    }

    private fun showSortDialog() {
        val options = listOf(
            PrefsManager.SORT_NUMBER, PrefsManager.SORT_NAME, PrefsManager.SORT_CATEGORY
        )
        val labels = options.map {
            when (it) {
                PrefsManager.SORT_NAME -> getString(R.string.sort_name)
                PrefsManager.SORT_CATEGORY -> getString(R.string.sort_category)
                else -> getString(R.string.sort_number)
            }
        }.toTypedArray()
        val checked = options.indexOf(prefs.getChannelSort()).coerceAtLeast(0)
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.setting_sort)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.setChannelSort(options[which])
                updateSettingsValues()
                renderCurrentTab()
                dialog.dismiss()
            }
            .show()
    }

    private fun showSleepTimerDialog() {
        val minutes = intArrayOf(0, 15, 30, 60, 90)
        val labels = minutes.map {
            if (it == 0) getString(R.string.sleep_off) else getString(R.string.sleep_minutes, it)
        }.toTypedArray()
        val checked = minutes.indexOf(sleepTimerMinutes).coerceAtLeast(0)
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.setting_sleep_timer)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                sleepTimerMinutes = minutes[which]
                sleepHandler.removeCallbacks(sleepRunnable)
                if (sleepTimerMinutes > 0) {
                    sleepHandler.postDelayed(sleepRunnable, sleepTimerMinutes * 60_000L)
                }
                updateSettingsValues()
                dialog.dismiss()
            }
            .show()
    }

    private fun showQualityDialog() {
        val current = prefs.getQuality()
        val options = QualityHelper.options
        val labels = options.map {
            when (it) {
                PrefsManager.QUALITY_LOW -> getString(R.string.quality_low)
                PrefsManager.QUALITY_NORMAL -> getString(R.string.quality_normal)
                PrefsManager.QUALITY_HIGH -> getString(R.string.quality_high)
                else -> getString(R.string.quality_auto)
            }
        }.toTypedArray()
        val checkedIdx = options.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.setting_quality)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val chosen = options[which]
                prefs.setQuality(chosen)
                player?.let { QualityHelper.applyQuality(it, chosen) }
                updateSettingsValues()
                dialog.dismiss()
            }
            .show()
    }

    private fun showLanguageDialog() {
        val labels = arrayOf(getString(R.string.lang_english), getString(R.string.lang_bangla))
        val tags = arrayOf("en", "bn")
        val checkedIdx = if (prefs.getLanguageTag() == "bn") 1 else 0

        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.setting_language)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val tag = tags[which]
                prefs.setLanguageTag(tag)
                updateSettingsValues()
                dialog.dismiss()
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
            }
            .show()
    }

    private fun checkForUpdate(showUpToDateToast: Boolean) {
        val currentCode = BuildConfig.VERSION_CODE
        val mustForce = remoteConfig.forceUpdate || remoteConfig.minVersionCode > currentCode
        val hasUpdate = remoteConfig.latestVersionCode > currentCode || mustForce

        if (!hasUpdate) {
            if (showUpToDateToast) {
                Toast.makeText(this, R.string.up_to_date, Toast.LENGTH_SHORT).show()
            }
            return
        }

        val builder = AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.update_title)
            .setMessage(remoteConfig.updateMessage.ifBlank { getString(R.string.update_title) })
            .setCancelable(!mustForce)
            .setPositiveButton(R.string.update_now) { _, _ ->
                if (remoteConfig.updateUrl.isNotBlank()) {
                    try {
                        startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(remoteConfig.updateUrl)
                            )
                        )
                    } catch (_: Exception) {
                    }
                }
            }
        if (!mustForce) {
            if (!showUpToDateToast &&
                prefs.getDismissedUpdateCode() == remoteConfig.latestVersionCode
            ) return
            builder.setNegativeButton(R.string.later) { _, _ ->
                prefs.setDismissedUpdateCode(remoteConfig.latestVersionCode)
            }
        }
        builder.show()
    }

    private fun showServiceDisabledDialog(message: String) {
        mainHandler.removeCallbacks(retryRunnable)
        sleepHandler.removeCallbacks(sleepRunnable)
        sleepTimerMinutes = 0
        player?.pause()
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_Dialog)
            .setTitle(R.string.app_unavailable_title)
            .setMessage(message.ifBlank { getString(R.string.stream_failed) })
            .setCancelable(false)
            .setPositiveButton(R.string.ok) { _, _ -> exitApp() }
            .show()
    }

    private fun showNoticeDialog(notice: NoticeConfig) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_notice)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val img = dialog.findViewById<ImageView>(R.id.imgNotice)
        val tvTitle = dialog.findViewById<TextView>(R.id.tvNoticeTitle)
        val tvMessage = dialog.findViewById<TextView>(R.id.tvNoticeMessage)
        val btnOk = dialog.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnNoticeOk)

        tvTitle.text = notice.title
        tvMessage.text = notice.message
        if (notice.imageUrl.startsWith("https://")) {
            img.visibility = View.VISIBLE
            img.load(notice.imageUrl) { crossfade(true) }
        }
        btnOk.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    // ==================== Lifecycle ====================

    private fun stopPlaybackAndService() {
        mainHandler.removeCallbacksAndMessages(null)
        sleepHandler.removeCallbacksAndMessages(null)
        channelNumberHandler.removeCallbacksAndMessages(null)
        val p = player
        playerView.player = null
        if (p != null) {
            p.removeListener(playerListener)
            p.playWhenReady = false
            p.stop()
            p.clearMediaItems()
        }
        player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        stopService(android.content.Intent(this, PlaybackService::class.java))
    }

    private fun exitApp() {
        if (isExiting) return
        isExiting = true
        stopPlaybackAndService()
        finishAndRemoveTask()
    }

    override fun onStart() {
        super.onStart()
        mainHandler.post(progressRunnable)
        mainHandler.post(clockRunnable)
    }

    override fun onResume() {
        super.onResume()
        if (isFullscreen) hideSystemBars()
    }

    override fun onStop() {
        super.onStop()
        mainHandler.removeCallbacks(progressRunnable)
        mainHandler.removeCallbacks(clockRunnable)
        mainHandler.removeCallbacks(hideOverlayRunnable)
        mainHandler.removeCallbacks(retryRunnable)
        mainHandler.removeCallbacks(retryCountdownRunnable)
        if (!isChangingConfigurations && !isExiting) {
            player?.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        sleepHandler.removeCallbacksAndMessages(null)
        channelNumberHandler.removeCallbacksAndMessages(null)
        resizeListener?.let { tvContent.viewTreeObserver.removeOnGlobalLayoutListener(it) }
        resizeListener = null
        playerView.player = null
        player?.removeListener(playerListener)
        player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }
}
