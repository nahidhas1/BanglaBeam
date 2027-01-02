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
import coil.dispose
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
    private lateinit var tvRoot: ConstraintLayout
    private lateinit var tvHeaderDivider: View
    private lateinit var sidebar: LinearLayout
    private lateinit var tvContent: ConstraintLayout
    private lateinit var navHome: LinearLayout
    private lateinit var navLiveTv: LinearLayout
    private lateinit var navCategories: LinearLayout
    private lateinit var navFavourite: LinearLayout
    private lateinit var navSearch: LinearLayout
    private lateinit var navSettings: LinearLayout
    private lateinit var navAbout: LinearLayout
    private lateinit var tvRailClock: TextView
    private lateinit var tvRailVersion: TextView
    private lateinit var tvHeader: LinearLayout
    private lateinit var btnHeaderBack: ImageButton
    private lateinit var imgTopBrand: ImageView
    private lateinit var tvHeaderTitle: TextView
    private lateinit var tvCategoriesTitle: TextView

    private lateinit var playerContainer: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var heroInfo: LinearLayout
    private lateinit var heroScrim: View
    private lateinit var heroScrimLeft: View
    private lateinit var heroDotsContainer: LinearLayout
    private lateinit var heroDots: List<View>
    private lateinit var imgHeroLogo: ImageView
    private lateinit var tvHeroName: TextView
    private lateinit var tvHeroLive: TextView
    private lateinit var overlayTopBar: LinearLayout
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
    private lateinit var btnBottomPlayPause: ImageButton
    private lateinit var btnMute: ImageButton
    private lateinit var playerSeekBar: SeekBar
    private lateinit var playerLiveDot: View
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
    private lateinit var tvEmptyState: TextView
    private lateinit var channelLoadingBar: ProgressBar
    private lateinit var settingsPanel: ScrollView
    private lateinit var settingsLeftCol: LinearLayout

    // Favourites mini now-playing card
    private lateinit var favNowPlaying: LinearLayout
    private lateinit var tvFavMiniLogo: ImageView
    private lateinit var tvFavMiniName: TextView
    private lateinit var tvFavMiniDot: View
    private lateinit var tvFavMiniLive: TextView
    private lateinit var btnFavMiniPlay: ImageButton
    private lateinit var tvFavMiniSeek: SeekBar

    // Bottom pill toast (matching TV reference design)
    private lateinit var toastPill: LinearLayout
    private lateinit var imgToastIcon: ImageView
    private lateinit var tvToastText: TextView
    private val hideToastRunnable = Runnable {
        if (::toastPill.isInitialized) {
            toastPill.animate().alpha(0f).setDuration(180L).withEndAction {
                toastPill.visibility = View.GONE
            }.start()
        }
    }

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
    private lateinit var channelListAdapter: ChannelListAdapter
    private lateinit var categoryAdapter: TvCategoryTileAdapter

    // State
    private var remoteConfig = RemoteAppConfig()
    private var allChannels: List<Channel> = emptyList()
    private var categories: List<String> = listOf(AppConfig.CATEGORY_ALL)
    private var selectedCategory: String = AppConfig.CATEGORY_ALL
    private var userForcedAspectFit: Boolean = false
    private var allChannelsFilter: String = AppConfig.CATEGORY_ALL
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

    private val clockFormat by lazy { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val hideOverlayRunnable = Runnable {
        // In All Channels split view keep the slim bottom bar visible (matching mockup).
        if (!isFullscreen && currentTab == TvTab.LIVE_TV) {
            overlayTopBar.visibility = View.GONE
            return@Runnable
        }
        if (errorMode != ErrorMode.NONE || player?.isPlaying != true) return@Runnable
        setOverlayVisible(false)
    }
    private val clockRunnable = object : Runnable {
        override fun run() {
            if (::tvRailClock.isInitialized) {
                tvRailClock.text = clockFormat.format(Date())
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
                    setPlayPauseVisible(true)
                }
                Player.STATE_READY -> {
                    bufferingBar.visibility = View.GONE
                    setErrorMode(ErrorMode.NONE)
                    setPlayPauseVisible(true)
                    retryAttempts = 0
                    consecutiveAutoAdvances = 0
                    val playing = currentChannel
                    if (playing != null) {
                        val hadLocalMark = prefs.isDead(playing.id)
                        if (hadLocalMark) prefs.clearDead(playing.id)
                        val hadServerMark = serverOfflineIds.contains(playing.id)
                        if (hadServerMark) serverOfflineIds = serverOfflineIds - playing.id
                        if (hadLocalMark || hadServerMark) {
                            refreshAdaptersDeadState()
                        }
                    }
                    updateLiveStatusBadges()
                    updateSeekBarProgress()
                    updatePlayPauseIcon()
                }
                Player.STATE_ENDED -> {
                    bufferingBar.visibility = View.GONE
                    updateLiveStatusBadges()
                    updatePlayPauseIcon()
                }
                Player.STATE_IDLE -> {
                    bufferingBar.visibility = View.GONE
                    updateLiveStatusBadges()
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlayPauseIcon()
            updateLiveStatusBadges()
            if (isPlaying && isOverlayVisible) {
                scheduleOverlayAutoHide()
            } else if (!isPlaying) {
                mainHandler.removeCallbacks(hideOverlayRunnable)
            }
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
        userForcedAspectFit = getSharedPreferences(TV_UI_PREFS, MODE_PRIVATE)
            .getBoolean(KEY_TV_FORCED_FIT, false)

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
        // Re-constrain top bar / sidebar / content on the root ConstraintLayout.
        val rootCs = ConstraintSet()
        rootCs.clone(tvRoot)
        val showHeader = !isFullscreen
        val showSidebar = !isFullscreen &&
            (currentTab == TvTab.HOME || currentTab == TvTab.FAVOURITE || currentTab == TvTab.SETTINGS)
        tvHeader.visibility = if (showHeader) View.VISIBLE else View.GONE
        tvHeaderDivider.visibility = if (showHeader) View.VISIBLE else View.GONE
        sidebar.visibility = if (showSidebar) View.VISIBLE else View.GONE
        rootCs.setVisibility(R.id.tvHeader, if (showHeader) View.VISIBLE else View.GONE)
        rootCs.setVisibility(R.id.tvHeaderDivider, if (showHeader) View.VISIBLE else View.GONE)
        rootCs.setVisibility(R.id.tvSidebar, if (showSidebar) View.VISIBLE else View.GONE)
        rootCs.clear(R.id.tvContent, ConstraintSet.START)
        rootCs.clear(R.id.tvContent, ConstraintSet.TOP)
        if (showSidebar) {
            rootCs.connect(R.id.tvContent, ConstraintSet.START, R.id.tvSidebar, ConstraintSet.END)
        } else {
            rootCs.connect(R.id.tvContent, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
        }
        if (showHeader) {
            rootCs.connect(R.id.tvContent, ConstraintSet.TOP, R.id.tvHeaderDivider, ConstraintSet.BOTTOM)
        } else {
            rootCs.connect(R.id.tvContent, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
        }
        rootCs.applyTo(tvRoot)

        tvContent.setPadding(
            if (isFullscreen) 0 else dp(18),
            if (isFullscreen) 0 else dp(12),
            if (isFullscreen) 0 else dp(18),
            if (isFullscreen) 0 else dp(12)
        )

        val cs = ConstraintSet()
        cs.clone(tvContent)

        fun clearAll(id: Int) {
            cs.clear(id, ConstraintSet.START)
            cs.clear(id, ConstraintSet.END)
            cs.clear(id, ConstraintSet.TOP)
            cs.clear(id, ConstraintSet.BOTTOM)
        }

        applyPlayerResizeMode()

        // Hide everything first; each branch reveals exactly what it needs.
        cs.setVisibility(R.id.tvCategoriesTitle, View.GONE)
        cs.setVisibility(R.id.tvPlayerContainer, View.GONE)
        cs.setVisibility(R.id.tvChannelsHeader, View.GONE)
        cs.setVisibility(R.id.rvTvCategories, View.GONE)
        cs.setVisibility(R.id.tvChannelRowContainer, View.GONE)
        cs.setVisibility(R.id.favNowPlaying, View.GONE)
        cs.setVisibility(R.id.tvSettingsPanel, View.GONE)
        cs.setDimensionRatio(R.id.tvPlayerContainer, null)

        if (isFullscreen) {
            cs.setVisibility(R.id.tvPlayerContainer, View.VISIBLE)
            clearAll(R.id.tvPlayerContainer)
            cs.connect(R.id.tvPlayerContainer, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
            cs.connect(R.id.tvPlayerContainer, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
            cs.connect(R.id.tvPlayerContainer, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
            cs.connect(R.id.tvPlayerContainer, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
            cs.constrainWidth(R.id.tvPlayerContainer, 0)
            cs.constrainHeight(R.id.tvPlayerContainer, 0)
            cs.applyTo(tvContent)
            return
        }

        when (currentTab) {
            TvTab.SETTINGS -> {
                cs.setVisibility(R.id.tvSettingsPanel, View.VISIBLE)
                clearAll(R.id.tvSettingsPanel)
                cs.connect(R.id.tvSettingsPanel, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvSettingsPanel, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvSettingsPanel, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
                cs.connect(R.id.tvSettingsPanel, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
                cs.constrainWidth(R.id.tvSettingsPanel, 0)
                cs.constrainHeight(R.id.tvSettingsPanel, 0)
            }

            TvTab.HOME -> {
                cs.setVisibility(R.id.tvPlayerContainer, View.VISIBLE)
                cs.setVisibility(R.id.tvChannelsHeader, View.VISIBLE)
                cs.setVisibility(R.id.tvChannelRowContainer, View.VISIBLE)

                clearAll(R.id.tvPlayerContainer)
                cs.connect(R.id.tvPlayerContainer, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvPlayerContainer, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvPlayerContainer, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
                cs.constrainWidth(R.id.tvPlayerContainer, 0)
                cs.constrainHeight(R.id.tvPlayerContainer, computeHomeHeroHeight())

                clearAll(R.id.tvChannelsHeader)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.TOP, R.id.tvPlayerContainer, ConstraintSet.BOTTOM, dp(8))
                cs.constrainWidth(R.id.tvChannelsHeader, 0)
                cs.constrainHeight(R.id.tvChannelsHeader, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)

                clearAll(R.id.tvChannelRowContainer)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.TOP, R.id.tvChannelsHeader, ConstraintSet.BOTTOM, dp(2))
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
                cs.constrainWidth(R.id.tvChannelRowContainer, 0)
                cs.constrainHeight(R.id.tvChannelRowContainer, 0)
            }

            TvTab.LIVE_TV -> {
                // Full-width split view (no sidebar): channel list left, full-height live player right.
                cs.setGuidelinePercent(R.id.tvSplitGuideline, 0.32f)
                cs.setVisibility(R.id.tvChannelRowContainer, View.VISIBLE)
                cs.setVisibility(R.id.tvPlayerContainer, View.VISIBLE)

                clearAll(R.id.tvChannelRowContainer)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.END, R.id.tvSplitGuideline, ConstraintSet.START)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
                cs.constrainWidth(R.id.tvChannelRowContainer, 0)
                cs.constrainHeight(R.id.tvChannelRowContainer, 0)

                clearAll(R.id.tvPlayerContainer)
                cs.connect(R.id.tvPlayerContainer, ConstraintSet.START, R.id.tvSplitGuideline, ConstraintSet.START, dp(14))
                cs.connect(R.id.tvPlayerContainer, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvPlayerContainer, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
                cs.connect(R.id.tvPlayerContainer, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
                cs.constrainWidth(R.id.tvPlayerContainer, 0)
                cs.constrainHeight(R.id.tvPlayerContainer, 0)
            }

            TvTab.CATEGORIES -> {
                // Full-width (no sidebar): Categories heading + 3x3 grid + horizontal Popular Channels row.
                cs.setVisibility(R.id.tvCategoriesTitle, View.VISIBLE)
                cs.setVisibility(R.id.rvTvCategories, View.VISIBLE)
                cs.setVisibility(R.id.tvChannelsHeader, View.VISIBLE)
                cs.setVisibility(R.id.tvChannelRowContainer, View.VISIBLE)

                val catCount = categories.count { it != AppConfig.CATEGORY_ALL }
                val catRows = ((catCount + 2) / 3).coerceAtLeast(1)
                val tilePitch = dp(86) // 76dp tile + 10dp vertical margin
                val availH = if (tvContent.height > 0) tvContent.height else dp(488)
                val reservedBelow = dp(30) + dp(8) + dp(10) + dp(34) + dp(138)
                val maxTilesH = (availH - reservedBelow).coerceAtLeast(tilePitch)
                val tilesH = (catRows * tilePitch).coerceAtMost(maxTilesH)

                clearAll(R.id.tvCategoriesTitle)
                cs.connect(R.id.tvCategoriesTitle, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvCategoriesTitle, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvCategoriesTitle, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
                cs.constrainWidth(R.id.tvCategoriesTitle, 0)
                cs.constrainHeight(R.id.tvCategoriesTitle, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)

                clearAll(R.id.rvTvCategories)
                cs.connect(R.id.rvTvCategories, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.rvTvCategories, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.rvTvCategories, ConstraintSet.TOP, R.id.tvCategoriesTitle, ConstraintSet.BOTTOM, dp(6))
                cs.constrainWidth(R.id.rvTvCategories, 0)
                cs.constrainHeight(R.id.rvTvCategories, tilesH)

                clearAll(R.id.tvChannelsHeader)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.TOP, R.id.rvTvCategories, ConstraintSet.BOTTOM, dp(8))
                cs.constrainWidth(R.id.tvChannelsHeader, 0)
                cs.constrainHeight(R.id.tvChannelsHeader, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)

                clearAll(R.id.tvChannelRowContainer)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.TOP, R.id.tvChannelsHeader, ConstraintSet.BOTTOM, dp(2))
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
                cs.constrainWidth(R.id.tvChannelRowContainer, 0)
                cs.constrainHeight(R.id.tvChannelRowContainer, 0)
            }

            TvTab.FAVOURITE -> {
                // Sidebar visible: "My Favourites" header + 4-col grid + bottom now-playing mini card.
                cs.setVisibility(R.id.tvChannelsHeader, View.VISIBLE)
                cs.setVisibility(R.id.tvChannelRowContainer, View.VISIBLE)
                cs.setVisibility(R.id.favNowPlaying, View.VISIBLE)

                clearAll(R.id.tvChannelsHeader)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvChannelsHeader, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
                cs.constrainWidth(R.id.tvChannelsHeader, 0)
                cs.constrainHeight(R.id.tvChannelsHeader, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)

                clearAll(R.id.tvChannelRowContainer)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.TOP, R.id.tvChannelsHeader, ConstraintSet.BOTTOM, dp(6))
                cs.connect(R.id.tvChannelRowContainer, ConstraintSet.BOTTOM, R.id.favNowPlaying, ConstraintSet.TOP, dp(10))
                cs.constrainWidth(R.id.tvChannelRowContainer, 0)
                cs.constrainHeight(R.id.tvChannelRowContainer, 0)

                clearAll(R.id.favNowPlaying)
                cs.connect(R.id.favNowPlaying, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START)
                cs.connect(R.id.favNowPlaying, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END)
                cs.connect(R.id.favNowPlaying, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
                cs.constrainWidth(R.id.favNowPlaying, 0)
                cs.constrainHeight(R.id.favNowPlaying, dp(108))
            }
        }
        cs.applyTo(tvContent)
        applyPlayerAspectRatio()
    }

    /**
     * Home hero banner height for a cinematic ~2.35:1 wide banner that fills
     * edge-to-edge (RESIZE_MODE_ZOOM), always leaving room for the header,
     * "Popular Channels" bar and at least one full row of channel cards.
     */
    private fun computeHomeHeroHeight(): Int {
        val totalH = if (tvContent.height > 0) tvContent.height else dp(488)
        val availW = (tvContent.width - tvContent.paddingLeft - tvContent.paddingRight)
            .takeIf { it > 0 } ?: (tvContent.resources.displayMetrics.widthPixels - dp(174) - dp(36)).coerceAtLeast(dp(400))

        val contentTopPad = if (tvContent.paddingTop > 0) tvContent.paddingTop else dp(12)
        val contentBottomPad = if (tvContent.paddingBottom > 0) tvContent.paddingBottom else dp(12)
        // Below hero: 8dp gap + 36dp section header + 2dp gap + 138dp card row block.
        val reservedBelow = dp(8) + dp(36) + dp(2) + dp(138)
        val maxH = (totalH - contentTopPad - contentBottomPad - reservedBelow).coerceAtLeast(dp(140))
        val targetH = (availW / 2.4f).toInt()
        return targetH.coerceIn(dp(140), maxH)
    }

    private fun applyPlayerAspectRatio() {
        if (isFullscreen || currentTab != TvTab.HOME) return
        val h = computeHomeHeroHeight()
        val lp = playerContainer.layoutParams
        if (lp.width != 0 || lp.height != h) {
            lp.width = 0
            lp.height = h
            playerContainer.layoutParams = lp
        }
    }

    // ==================== Error / retry UI ====================

    private fun isFullControlsMode(): Boolean =
        isFullscreen || currentTab == TvTab.HOME || currentTab == TvTab.LIVE_TV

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
                setPlayPauseVisible(false)
                applyOverlayMode()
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
                setPlayPauseVisible(false)
                applyOverlayMode()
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
        tvRoot = findViewById(R.id.tvRoot)
        tvHeaderDivider = findViewById(R.id.tvHeaderDivider)
        sidebar = findViewById(R.id.tvSidebar)
        tvContent = findViewById(R.id.tvContent)
        navHome = findViewById(R.id.navHome)
        navLiveTv = findViewById(R.id.navLiveTv)
        navCategories = findViewById(R.id.navCategories)
        navFavourite = findViewById(R.id.navFavourite)
        navSearch = findViewById(R.id.navSearch)
        navSettings = findViewById(R.id.navSettings)
        navAbout = findViewById(R.id.navAbout)
        tvRailClock = findViewById(R.id.tvRailClock)
        tvRailVersion = findViewById(R.id.tvRailVersion)
        tvHeader = findViewById(R.id.tvHeader)
        btnHeaderBack = findViewById(R.id.btnHeaderBack)
        imgTopBrand = findViewById(R.id.imgTopBrand)
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle)
        tvCategoriesTitle = findViewById(R.id.tvCategoriesTitle)

        playerContainer = findViewById(R.id.tvPlayerContainer)
        playerView = findViewById(R.id.tvPlayerView)
        heroInfo = findViewById(R.id.tvHeroInfo)
        heroScrim = findViewById(R.id.tvHeroScrim)
        heroScrimLeft = findViewById(R.id.tvHeroScrimLeft)
        heroDotsContainer = findViewById(R.id.tvHeroDots)
        heroDots = listOf(
            findViewById(R.id.heroDot0),
            findViewById(R.id.heroDot1),
            findViewById(R.id.heroDot2),
            findViewById(R.id.heroDot3),
            findViewById(R.id.heroDot4)
        )
        imgHeroLogo = findViewById(R.id.imgHeroLogo)
        tvHeroName = findViewById(R.id.tvHeroName)
        tvHeroLive = findViewById(R.id.tvHeroLive)
        overlayTopBar = findViewById(R.id.tvOverlayTopBar)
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
        btnBottomPlayPause = findViewById(R.id.tvBtnBottomPlayPause)
        btnMute = findViewById(R.id.tvBtnMute)
        playerSeekBar = findViewById(R.id.tvPlayerSeekBar)
        playerLiveDot = findViewById(R.id.tvPlayerLiveDot)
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
        tvEmptyState = findViewById(R.id.tvEmptyState)
        channelLoadingBar = findViewById(R.id.tvChannelLoadingBar)
        settingsPanel = findViewById(R.id.tvSettingsPanel)
        settingsLeftCol = findViewById(R.id.settingsLeftCol)

        favNowPlaying = findViewById(R.id.favNowPlaying)
        tvFavMiniLogo = findViewById(R.id.tvFavMiniLogo)
        tvFavMiniName = findViewById(R.id.tvFavMiniName)
        tvFavMiniDot = findViewById(R.id.tvFavMiniDot)
        tvFavMiniLive = findViewById(R.id.tvFavMiniLive)
        btnFavMiniPlay = findViewById(R.id.btnFavMiniPlay)
        tvFavMiniSeek = findViewById(R.id.tvFavMiniSeek)

        toastPill = findViewById(R.id.tvToastPill)
        imgToastIcon = findViewById(R.id.imgTvToastIcon)
        tvToastText = findViewById(R.id.tvToastText)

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
                // Preview player: OK toggles controls if hidden, else goes fullscreen.
                if (!isOverlayVisible) {
                    setOverlayVisible(true)
                    btnPlayPause.requestFocus()
                } else {
                    enterFullscreen()
                }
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

        btnBottomPlayPause.setOnClickListener { btnPlayPause.performClick() }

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

        tvSeeAll.setOnClickListener {
            // "See All" opens the All Channels split view.
            selectTab(TvTab.LIVE_TV)
        }
        btnHeaderBack.setOnClickListener { selectTab(TvTab.HOME) }
        imgTopBrand.setOnClickListener {
            if (currentTab != TvTab.HOME) selectTab(TvTab.HOME)
        }
        btnRefresh.setOnClickListener {
            when (currentTab) {
                TvTab.LIVE_TV -> showCategoryFilterDialog()
                TvTab.SETTINGS -> loadRemoteData(
                    forceRefresh = true, autoPlayOnLoad = false, showFeedback = true
                )
                else -> selectTab(TvTab.SETTINGS)
            }
        }
        btnSearch.setOnClickListener { showSearchDialog() }

        favNowPlaying.setOnClickListener {
            if (!isFullscreen) enterFullscreen()
        }
        btnFavMiniPlay.setOnClickListener {
            btnPlayPause.performClick()
        }
        favNowPlaying.setOnFocusChangeListener { v, hasFocus ->
            v.animate()
                .scaleX(if (hasFocus) 1.01f else 1f)
                .scaleY(if (hasFocus) 1.01f else 1f)
                .setDuration(120L)
                .start()
        }

        scheduleOverlayAutoHide()
    }

    private fun setupSidebar() {
        navHome.setOnClickListener { selectTab(TvTab.HOME) }
        navLiveTv.setOnClickListener { selectTab(TvTab.LIVE_TV) }
        navCategories.setOnClickListener { selectTab(TvTab.CATEGORIES) }
        navFavourite.setOnClickListener { selectTab(TvTab.FAVOURITE) }
        navSearch.setOnClickListener { showSearchDialog() }
        navSettings.setOnClickListener { selectTab(TvTab.SETTINGS) }
        navAbout.setOnClickListener { showAboutDialog() }
        tvRailVersion.text = "v${BuildConfig.VERSION_NAME}"
        selectTab(TvTab.HOME, focus = false)
    }

    private fun setupLists() {
        categoryAdapter = TvCategoryTileAdapter { category ->
            selectedCategory = category
            renderCurrentTab()
        }
        rvCategories.layoutManager = GridLayoutManager(this, 3)
        rvCategories.adapter = categoryAdapter

        channelAdapter = TvChannelAdapter(
            onChannelClick = { ch -> playChannel(ch, resetRetries = true) },
            onChannelFocused = { ch -> lastFocusedChannelByTab[currentTab] = ch.id },
            onChannelLongClick = { ch -> toggleFavourite(ch) }
        )
        channelListAdapter = ChannelListAdapter(
            onChannelClick = { ch -> playChannel(ch, resetRetries = true) },
            onChannelFocused = { ch -> lastFocusedChannelByTab[currentTab] = ch.id },
            onChannelLongClick = { ch -> toggleFavourite(ch) }
        )
        // Home and Categories use a horizontal row, Favourites a 4-column
        // grid and All Channels swaps to the vertical list adapter.
        rvChannels.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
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
            AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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
            showAboutDialog()
        }
    }

    private fun showAboutDialog() {
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
            .setTitle(R.string.setting_about)
            .setMessage(getString(R.string.about_message, BuildConfig.VERSION_NAME))
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isFullscreen -> exitFullscreen()
                    !isFullscreen && isOverlayVisible && currentTab == TvTab.HOME -> setOverlayVisible(false)
                    channelNumberOverlay.visibility == View.VISIBLE -> hideChannelNumberOverlay()
                    searchQuery.isNotBlank() && currentTab != TvTab.SETTINGS -> {
                        searchQuery = ""
                        renderCurrentTab()
                    }
                    currentTab != TvTab.HOME -> selectTab(TvTab.HOME)
                    sidebar.visibility == View.VISIBLE &&
                        currentFocus != null && !isChildOf(currentFocus, sidebar) -> focusSelectedNav()
                    else -> exitApp()
                }
            }
        })
    }

    // ==================== Tabs ====================

    private fun selectTab(tab: TvTab, focus: Boolean = true) {
        currentTab = tab
        if (tab == TvTab.CATEGORIES && selectedCategory == AppConfig.CATEGORY_ALL) {
            selectedCategory = categories.firstOrNull { it == "News" }
                ?: categories.firstOrNull { it != AppConfig.CATEGORY_ALL }
                ?: AppConfig.CATEGORY_ALL
        }

        // Sidebar selected state.
        navHome.isSelected = tab == TvTab.HOME
        navLiveTv.isSelected = tab == TvTab.LIVE_TV
        navCategories.isSelected = tab == TvTab.CATEGORIES
        navFavourite.isSelected = tab == TvTab.FAVOURITE
        navSearch.isSelected = false
        navSettings.isSelected = tab == TvTab.SETTINGS
        navAbout.isSelected = false

        renderCurrentTab()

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
            TvTab.CATEGORIES -> focusCategoryTileWhenReady()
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

    private fun focusCategoryTileWhenReady() {
        val pos = categoryAdapterPosForSelection()
        rvCategories.scrollToPosition(pos)
        val target = {
            val vh = rvCategories.findViewHolderForAdapterPosition(pos)
            val view = vh?.itemView
            if (view != null && view.isAttachedToWindow) {
                view.requestFocus()
                true
            } else false
        }
        if (target()) return
        rvCategories.doOnLayout {
            if (!target()) focusFirstItemWhenReady(rvCategories, rvChannels)
        }
    }

    private fun categoryAdapterPosForSelection(): Int {
        val tiles = categoryAdapter.currentCategories()
            .ifEmpty { TvCategoryTileAdapter.orderForTv(categories.filter { it != AppConfig.CATEGORY_ALL }) }
        return tiles.indexOf(selectedCategory).coerceAtLeast(0)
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
        if (rvWidth <= 0) return 4
        val available = rvWidth - rvChannels.paddingLeft - rvChannels.paddingRight
        return when {
            available >= dp(1400) -> 5
            available < dp(660) -> 3
            else -> 4
        }
    }

    /** Recomputes the grid column count once the RecyclerView has a real width. */
    private fun applyGridSpan() {
        if (currentTab != TvTab.FAVOURITE) return
        val glm = rvChannels.layoutManager as? GridLayoutManager ?: return
        val span = gridSpanCount()
        if (glm.spanCount != span) glm.spanCount = span
    }

    private fun renderCurrentTab() {
        val favs = prefs.getFavouriteIds()

        tvHeaderTitle.text = when {
            currentTab == TvTab.SETTINGS -> getString(R.string.tv_settings)
            searchQuery.isNotBlank() -> "${getString(R.string.tv_search)}: $searchQuery"
            currentTab == TvTab.LIVE_TV && allChannelsFilter != AppConfig.CATEGORY_ALL ->
                "${getString(R.string.tv_all_channels)} · ${categoryLabel(allChannelsFilter)}"
            currentTab == TvTab.LIVE_TV -> getString(R.string.tv_all_channels)
            else -> getString(R.string.tv_live_tv)
        }
        val showBackInTopBar = currentTab == TvTab.LIVE_TV
        btnHeaderBack.visibility = if (showBackInTopBar) View.VISIBLE else View.GONE
        imgTopBrand.visibility = if (showBackInTopBar) View.GONE else View.VISIBLE
        when (currentTab) {
            TvTab.LIVE_TV -> {
                btnRefresh.setImageResource(R.drawable.ic_filter)
                btnRefresh.contentDescription = getString(R.string.tv_categories)
            }
            TvTab.SETTINGS -> {
                btnRefresh.setImageResource(R.drawable.ic_refresh)
                btnRefresh.contentDescription = getString(R.string.cd_refresh)
            }
            else -> {
                btnRefresh.setImageResource(R.drawable.ic_settings)
                btnRefresh.contentDescription = getString(R.string.tv_settings)
            }
        }

        tvChannelsTitle.text = getString(
            when (currentTab) {
                TvTab.HOME, TvTab.CATEGORIES -> R.string.tv_popular_channels
                TvTab.FAVOURITE -> R.string.tv_my_favourites
                else -> R.string.tv_channels
            }
        )

        applyTvLayout()
        schedulePlayerResize()

        if (currentTab == TvTab.SETTINGS) {
            tvSeeAll.visibility = View.GONE
            updateSettingsValues()
            setOverlayVisible(false)
            return
        }

        // Determine the channel list for this tab (ordered by the sort setting).
        val base: List<Channel> = sortChannels(
            when (currentTab) {
                TvTab.HOME -> allChannels
                TvTab.LIVE_TV -> filterForCategory(allChannelsFilter)
                TvTab.CATEGORIES -> filterForCategory(selectedCategory)
                TvTab.FAVOURITE -> allChannels.filter { favs.contains(it.id) }
                TvTab.SETTINGS -> emptyList()
            }
        )

        // Apply the active search query (if any) on top of the tab list.
        val visible = applySearch(base)

        // Row vs grid vs vertical list.
        val isHome = currentTab == TvTab.HOME
        val isAllChannels = currentTab == TvTab.LIVE_TV
        val isCategories = currentTab == TvTab.CATEGORIES
        val isFavourite = currentTab == TvTab.FAVOURITE

        tvSeeAll.visibility = if (isHome || isCategories || isFavourite) View.VISIBLE else View.GONE
        channelAdapter.setFixedWidth(if (isFavourite) null else 140)

        if (rvChannels.paddingStart != 0 || rvChannels.paddingEnd != 0) {
            rvChannels.setPaddingRelative(0, rvChannels.paddingTop, 0, rvChannels.paddingBottom)
        }

        when {
            isAllChannels -> {
                val lm = rvChannels.layoutManager
                if (lm !is LinearLayoutManager || lm.orientation != LinearLayoutManager.VERTICAL) {
                    rvChannels.layoutManager =
                        LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
                }
                if (rvChannels.adapter !== channelListAdapter) {
                    rvChannels.adapter = channelListAdapter
                }
            }
            isFavourite -> {
                val span = gridSpanCount()
                val lm = rvChannels.layoutManager
                if (lm !is GridLayoutManager || lm.orientation != GridLayoutManager.VERTICAL) {
                    rvChannels.layoutManager = GridLayoutManager(this, span)
                } else if (lm.spanCount != span) {
                    lm.spanCount = span
                }
                if (rvChannels.width <= 0) rvChannels.doOnLayout { applyGridSpan() }
                if (rvChannels.adapter !== channelAdapter) {
                    rvChannels.adapter = channelAdapter
                }
            }
            else -> {
                // Home and Categories both show a single horizontal row of Popular Channels.
                val lm = rvChannels.layoutManager
                if (lm !is LinearLayoutManager || lm.orientation != LinearLayoutManager.HORIZONTAL) {
                    rvChannels.layoutManager =
                        LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
                }
                if (rvChannels.adapter !== channelAdapter) {
                    rvChannels.adapter = channelAdapter
                }
            }
        }

        visibleChannels = visible
        if (isAllChannels) {
            channelListAdapter.submit(visible, currentChannel?.id, favs, effectiveDeadIds())
        } else {
            channelAdapter.submit(visible, currentChannel?.id, favs, effectiveDeadIds())
        }
        tvEmptyState.text = when {
            searchQuery.isNotBlank() -> getString(R.string.tv_no_results)
            currentTab == TvTab.FAVOURITE -> getString(R.string.empty_favourites)
            else -> getString(R.string.empty_channels)
        }
        tvEmptyState.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE

        if (isCategories) {
            categoryAdapter.submit(categories, selectedCategory)
        }

        updateNowPlayingUi()
        applyOverlayMode()
        when {
            isFullscreen -> {
                setOverlayVisible(true)
                refreshErrorMode()
            }
            isAllChannels -> {
                // Keep the slim bottom control bar visible (matching mockup); top bar auto-hides.
                setOverlayVisible(true)
                overlayTopBar.visibility = View.GONE
                refreshErrorMode()
            }
            isHome -> {
                setOverlayVisible(false)
                refreshErrorMode()
            }
            else -> {
                setOverlayVisible(false)
                refreshErrorMode()
            }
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
        input.setTextColor(ContextCompat.getColor(this, R.color.tv_text_primary))
        input.setHintTextColor(ContextCompat.getColor(this, R.color.tv_text_muted))
        input.highlightColor = ContextCompat.getColor(this, R.color.tv_red_dark)
        input.setBackgroundResource(R.drawable.bg_tv_search_box_selector)
        input.setPadding(dp(16), dp(12), dp(16), dp(12))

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

        val dialog = AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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

    private fun refreshAdaptersDeadState() {
        val favs = prefs.getFavouriteIds()
        val dead = effectiveDeadIds()
        if (currentTab == TvTab.LIVE_TV) {
            channelListAdapter.submit(visibleChannels, currentChannel?.id, favs, dead)
        } else {
            channelAdapter.submit(visibleChannels, currentChannel?.id, favs, dead)
        }
    }

    private fun showTvToast(messageRes: Int, showCheck: Boolean = false) {
        mainHandler.removeCallbacks(hideToastRunnable)
        tvToastText.text = getString(messageRes)
        imgToastIcon.visibility = if (showCheck) View.VISIBLE else View.GONE
        toastPill.animate().cancel()
        toastPill.alpha = 0f
        toastPill.visibility = View.VISIBLE
        toastPill.animate().alpha(1f).setDuration(150L).start()
        mainHandler.postDelayed(hideToastRunnable, 2200L)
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
            if (selectedCategory == AppConfig.CATEGORY_ALL || !categories.contains(selectedCategory)) {
                selectedCategory = categories.firstOrNull { it == "News" }
                    ?: categories.firstOrNull { it != AppConfig.CATEGORY_ALL }
                    ?: catalog.defaultCategory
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
                playChannel(last, resetRetries = true)
                return
            }
        }

        val dead = effectiveDeadIds()
        val pool = allChannels.filter { !dead.contains(it.id) }.ifEmpty { allChannels }
        val picked = pool.random()
        playChannel(picked, resetRetries = true)
    }

    private fun adoptChannel(channel: Channel) {
        currentChannel = channel
        updateNowPlayingUi()
        setErrorMode(ErrorMode.NONE)
        setPlayPauseVisible(true)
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
        updateAdaptersPlaying(channel.id)
        updateSettingsValues()
        scheduleOverlayAutoHide()
    }

    // ==================== Playback ====================

    private fun playChannel(channel: Channel, resetRetries: Boolean) {
        // Always attempt playback directly; failures are reported inside the player.
        mainHandler.removeCallbacks(retryRunnable)
        if (resetRetries) retryAttempts = 0

        currentChannel = channel
        updateNowPlayingUi()
        stopRetryCountdown()
        setErrorMode(ErrorMode.NONE)
        setPlayPauseVisible(true)
        bufferingBar.visibility = View.VISIBLE

        prefs.setLastChannelId(channel.id)
        prefs.addRecent(channel.id)
        updatePlayerFavIcon()
        updateAdaptersPlaying(channel.id)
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

            // Wake the Home hero controls from the remote MENU key when hidden.
            if (!isFullscreen && currentTab == TvTab.HOME && !isOverlayVisible &&
                event.keyCode == KeyEvent.KEYCODE_MENU
            ) {
                setOverlayVisible(true)
                btnPlayPause.requestFocus()
                return true
            }

            // Reset overlay auto-hide countdown whenever the user interacts with controls.
            if (isOverlayVisible && playerOverlay.findFocus() != null) {
                scheduleOverlayAutoHide()
            }

            // D-pad: sidebar <-> content focus handoff at the edges.
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                val focus = currentFocus
                if (sidebar.visibility == View.VISIBLE && focus != null && isChildOf(focus, sidebar)) {
                    focusContentForCurrentTab()
                    return true
                }
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && sidebar.visibility == View.VISIBLE) {
                val focus = currentFocus
                val atLeftEdge = when {
                    focus == null -> false
                    isChildOf(focus, rvChannels) -> isLeftmostChannelCard(focus)
                    isChildOf(focus, rvCategories) ->
                        directRecyclerChild(focus, rvCategories)?.let { child ->
                            val pos = rvCategories.getChildAdapterPosition(child)
                            if (pos == RecyclerView.NO_POSITION) false
                            else {
                                val span = (child.layoutParams as? GridLayoutManager.LayoutParams)?.spanIndex
                                    ?: (pos % 3)
                                span == 0
                            }
                        } == true
                    currentTab == TvTab.SETTINGS && isChildOf(focus, settingsLeftCol) -> true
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
            is LinearLayoutManager -> pos == 0 || lm.orientation == LinearLayoutManager.VERTICAL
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
        showTvToast(
            if (added) R.string.fav_added else R.string.fav_removed,
            showCheck = added
        )
        updatePlayerFavIcon()
        val favs = prefs.getFavouriteIds()
        updateAdaptersFavourites(favs)
        if (currentTab == TvTab.FAVOURITE) renderCurrentTab()
        updateSettingsValues()
    }

    private fun updateAdaptersPlaying(channelId: String?) {
        channelAdapter.updatePlaying(channelId)
        if (::channelListAdapter.isInitialized) channelListAdapter.updatePlaying(channelId)
    }

    private fun updateAdaptersFavourites(favourites: Set<String>) {
        channelAdapter.updateFavourites(favourites)
        if (::channelListAdapter.isInitialized) channelListAdapter.updateFavourites(favourites)
    }

    private fun updateNowPlayingUi() {
        if (!::tvPlayerChannel.isInitialized) return
        val ch = currentChannel
        val name = ch?.name.orEmpty()
        tvPlayerChannel.text = name
        tvHeroName.text = name.ifBlank { getString(R.string.tv_connecting) }
        tvFavMiniName.text = name.ifBlank { getString(R.string.tv_connecting) }
        val logo = ch?.logo.orEmpty()
        listOf(imgHeroLogo, tvFavMiniLogo).forEach { iv ->
            if (logo.isNotBlank()) {
                iv.load(logo) {
                    crossfade(true)
                    placeholder(R.drawable.ic_tv_placeholder)
                    error(R.drawable.ic_tv_placeholder)
                }
            } else {
                iv.dispose()
                iv.setImageResource(R.drawable.ic_tv_placeholder)
            }
        }
        updateHeroDots()
        updateLiveStatusBadges()
        updatePlayPauseIcon()
    }

    private fun updateHeroDots() {
        if (!::heroDots.isInitialized) return
        val idx = currentChannel?.let { ch ->
            val list = visibleChannels.ifEmpty { allChannels }
            list.indexOfFirst { it.id == ch.id }.takeIf { it >= 0 } ?: 0
        } ?: 0
        val activeDot = idx % heroDots.size
        heroDots.forEachIndexed { i, dot ->
            val active = i == activeDot
            dot.setBackgroundResource(
                if (active) R.drawable.bg_tv_hero_dot_active else R.drawable.bg_tv_hero_dot_inactive
            )
            val size = if (active) dp(7) else dp(6)
            val lp = dot.layoutParams
            if (lp.width != size || lp.height != size) {
                lp.width = size
                lp.height = size
                dot.layoutParams = lp
            }
        }
    }

    private fun updateLiveStatusBadges() {
        if (!::tvHeroLive.isInitialized) return
        val ch = currentChannel
        val isOffline = ch != null && (errorMode == ErrorMode.FINAL || effectiveDeadIds().contains(ch.id))
        val isPaused = player?.isPlaying == false && player?.playbackState == Player.STATE_READY

        when {
            isOffline -> {
                tvHeroLive.text = getString(R.string.offline_badge)
                tvHeroLive.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                tvHeroLive.setBackgroundResource(R.drawable.bg_offline_badge)
                tvFavMiniLive.text = getString(R.string.offline_badge)
                tvFavMiniDot.alpha = 0.35f
            }
            isPaused -> {
                tvHeroLive.text = getString(R.string.tv_paused)
                tvHeroLive.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
                tvHeroLive.setBackgroundResource(R.drawable.bg_offline_badge)
                tvFavMiniLive.text = getString(R.string.tv_paused)
                tvFavMiniDot.alpha = 0.45f
            }
            else -> {
                tvHeroLive.text = getString(R.string.tv_live_now_pill)
                tvHeroLive.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.bg_tv_dot_white, 0, 0, 0
                )
                tvHeroLive.setBackgroundResource(R.drawable.bg_tv_live_badge)
                tvFavMiniLive.text = getString(R.string.tv_live_now)
                tvFavMiniDot.alpha = 1f
            }
        }
    }

    private fun applyOverlayMode() {
        val inSplitLive = !isFullscreen && currentTab == TvTab.LIVE_TV
        overlayTopBar.visibility = if (inSplitLive && playerOverlay.findFocus() == null) {
            View.GONE
        } else {
            View.VISIBLE
        }
        val showHero = !isFullscreen && currentTab == TvTab.HOME && !isOverlayVisible
        heroInfo.visibility = if (showHero) View.VISIBLE else View.GONE
        heroScrim.visibility = if (showHero) View.VISIBLE else View.GONE
        heroScrimLeft.visibility = if (showHero) View.VISIBLE else View.GONE
        heroDotsContainer.visibility = if (showHero) View.VISIBLE else View.GONE
        btnBottomPlayPause.visibility = if (inSplitLive) View.VISIBLE else View.GONE
        setPlayPauseVisible(errorMode == ErrorMode.NONE)
    }

    private fun setPlayPauseVisible(requested: Boolean) {
        val inSplitLive = !isFullscreen && currentTab == TvTab.LIVE_TV
        btnPlayPause.visibility = if (requested && !inSplitLive) View.VISIBLE else View.GONE
        if (::btnBottomPlayPause.isInitialized) {
            btnBottomPlayPause.visibility = if (inSplitLive && requested) View.VISIBLE else View.GONE
        }
    }

    private fun categoryLabel(category: String): String = when (category) {
        AppConfig.CATEGORY_ALL -> getString(R.string.category_all)
        "General" -> getString(R.string.category_general)
        "Movies" -> getString(R.string.category_movies)
        "Music" -> getString(R.string.category_music)
        "Sports" -> getString(R.string.category_sports)
        "News" -> getString(R.string.category_news)
        "Kids" -> getString(R.string.category_kids)
        "Islamic" -> getString(R.string.category_islamic)
        "Documentary" -> getString(R.string.category_documentary)
        "Others" -> getString(R.string.category_others)
        else -> category
    }

    private fun showCategoryFilterDialog() {
        val options = (listOf(AppConfig.CATEGORY_ALL) + categories)
            .distinct()
        val labels = options.map { categoryLabel(it) }.toTypedArray()
        val checked = options.indexOf(allChannelsFilter).coerceAtLeast(0)
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
            .setTitle(R.string.tv_categories)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                allChannelsFilter = options[which]
                renderCurrentTab()
                dialog.dismiss()
            }
            .show()
    }

    private fun updatePlayerFavIcon() {
        val ch = currentChannel
        val isFav = ch != null && prefs.isFavourite(ch.id)
        btnPlayerFav.setImageResource(
            if (isFav) R.drawable.ic_favorite else R.drawable.ic_favorite_border
        )
        btnPlayerFav.setColorFilter(
            if (isFav) Color.parseColor("#FF3347") else Color.WHITE
        )
    }

    private fun updatePlayPauseIcon() {
        val isPlaying = player?.isPlaying == true
        val icon = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        btnPlayPause.setImageResource(icon)
        if (::btnBottomPlayPause.isInitialized) btnBottomPlayPause.setImageResource(icon)
        if (::btnFavMiniPlay.isInitialized) btnFavMiniPlay.setImageResource(icon)
    }

    private fun updateSettingsValues() {
        tvQualityValue.text = when (prefs.getQuality()) {
            PrefsManager.QUALITY_LOW -> getString(R.string.quality_low)
            PrefsManager.QUALITY_NORMAL -> getString(R.string.quality_normal)
            PrefsManager.QUALITY_HIGH -> getString(R.string.quality_high)
            else -> getString(R.string.quality_auto)
        }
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
            playerSeekBar.visibility = View.VISIBLE
            playerSeekBar.isEnabled = false
            playerSeekBar.alpha = 1f
            playerSeekBar.progress = 1000
            playerSeekBar.secondaryProgress = 1000
            tvFavMiniSeek.progress = 1000
            playerLiveDot.visibility = View.VISIBLE
            tvPlayerTime.visibility = View.VISIBLE
            tvPlayerTime.text = getString(R.string.tv_live_label)
        } else {
            tvLiveBadge.visibility = View.GONE
            playerSeekBar.visibility = View.VISIBLE
            playerSeekBar.isEnabled = true
            playerLiveDot.visibility = View.GONE
            tvPlayerTime.visibility = View.VISIBLE
            val pos = p.currentPosition.coerceAtLeast(0L)
            val buffered = p.bufferedPosition.coerceAtLeast(0L)
            val progress = ((pos * 1000L) / duration).toInt().coerceIn(0, 1000)
            playerSeekBar.progress = progress
            playerSeekBar.secondaryProgress = ((buffered * 1000L) / duration).toInt().coerceIn(0, 1000)
            tvFavMiniSeek.progress = progress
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
        applyOverlayMode()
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
        btnFullscreen.setImageResource(R.drawable.ic_fullscreen)
        showSystemBars()
        renderCurrentTab()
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
        applyPlayerResizeMode()
    }

    /**
     * Applies the user's aspect-ratio preference. On the Home hero banner, the
     * default "Fit" maps to ZOOM so 16:9 video fills the wide cinematic card
     * edge-to-edge (no pillarbox bars under the hero text); an explicit Fit
     * chosen in the aspect dialog is still honoured.
     */
    private fun applyPlayerResizeMode() {
        if (!::playerView.isInitialized) return
        val pref = prefs.getAspectRatio()
        playerView.resizeMode = when {
            !isFullscreen && currentTab == TvTab.HOME &&
                pref == PrefsManager.ASPECT_FIT && !userForcedAspectFit ->
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            pref == PrefsManager.ASPECT_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            pref == PrefsManager.ASPECT_STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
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
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
            .setTitle(R.string.setting_aspect)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.setAspectRatio(options[which])
                userForcedAspectFit = options[which] == PrefsManager.ASPECT_FIT
                getSharedPreferences(TV_UI_PREFS, MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_TV_FORCED_FIT, userForcedAspectFit)
                    .apply()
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
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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

        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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

        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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

        val builder = AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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
        AlertDialog.Builder(this, R.style.Theme_BanglaBeam_TvDialog)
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
        btnOk.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(this, R.color.tv_red)
        )
        btnOk.setTextColor(ContextCompat.getColor(this, R.color.white))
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

    private companion object {
        const val TV_UI_PREFS = "banglabeam_tv_ui_prefs"
        const val KEY_TV_FORCED_FIT = "tv_forced_aspect_fit"
    }
}
