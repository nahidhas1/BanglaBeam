package com.banglabeam.tv.ui

import android.Manifest
import android.app.Dialog
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.util.Rational
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
import androidx.activity.OnBackPressedCallback
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.app.ActivityCompat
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
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: PrefsManager
    private lateinit var repository: RemoteRepository

    // Views
    private lateinit var topBar: FrameLayout
    private lateinit var brandRow: LinearLayout
    private lateinit var tvBrand: TextView
    private lateinit var btnRefresh: ImageButton
    private lateinit var btnSearch: ImageButton
    private lateinit var searchRow: LinearLayout
    private lateinit var etSearch: EditText
    private lateinit var btnCloseSearch: ImageButton

    private lateinit var playerContainer: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var bufferingBar: ProgressBar
    private lateinit var errorContainer: LinearLayout
    private lateinit var tvPlayerError: TextView
    private lateinit var btnRetryStream: MaterialButton
    private lateinit var btnNextStream: MaterialButton

    private lateinit var playerOverlay: FrameLayout
    private lateinit var btnQuickFullscreen: ImageButton
    private lateinit var categoryRightFade: View
    private lateinit var btnFullscreenBack: ImageButton
    private lateinit var tvPlayerChannel: TextView
    private lateinit var tvLiveBadge: TextView
    private lateinit var btnPlayerFav: ImageButton
    private lateinit var btnPlayerQuality: ImageButton
    private lateinit var btnPlayerAspect: ImageButton
    private lateinit var btnPlayerCaptions: ImageButton
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnMute: ImageButton
    private lateinit var playerSeekBar: SeekBar
    private lateinit var btnFullscreen: ImageButton

    private lateinit var rvCategories: RecyclerView
    private lateinit var rvChannels: RecyclerView
    private lateinit var tvEmptyState: TextView
    private lateinit var channelLoadingBar: ProgressBar
    private lateinit var profileContainer: ScrollView
    private lateinit var bottomNav: BottomNavigationView

    // Profile Views
    private lateinit var tvStatChannels: TextView
    private lateinit var tvStatRecents: TextView
    private lateinit var tvStatFavs: TextView
    private lateinit var tvLanguageValue: TextView
    private lateinit var tvSortValue: TextView
    private lateinit var tvSleepValue: TextView
    private lateinit var switchResume: SwitchCompat
    private lateinit var tvVersionFooter: TextView

    // Sleep timer (session-only): pauses playback when it elapses.
    private var sleepTimerMinutes: Int = 0
    private val sleepHandler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable {
        if (isFinishing || isDestroyed || isExiting) return@Runnable
        sleepTimerMinutes = 0
        player?.pause()
        updateProfileValues()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            Toast.makeText(this, R.string.sleep_ended, Toast.LENGTH_LONG).show()
        }
    }

    // Player & Adapters
    private var player: Player? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private lateinit var categoryAdapter: CategoryAdapter
    private lateinit var channelAdapter: ChannelAdapter

    // State
    private var remoteConfig = RemoteAppConfig()
    private var allChannels: List<Channel> = emptyList()
    private var categories: List<String> = listOf(AppConfig.CATEGORY_ALL)
    private var selectedCategory: String = AppConfig.CATEGORY_ALL
    private var currentTab: Tab = Tab.HOME
    private var searchQuery: String = ""
    private var categoryBeforeSearch: String? = null
    private var currentChannel: Channel? = null
    private var loadJob: Job? = null
    private var isMuted: Boolean = false
    private var isFullscreen: Boolean = false
    private var pipSavedErrorVisible: Boolean = false
    private var pipSavedBufferVisible: Boolean = false
    private var isOverlayVisible: Boolean = true
    private var isSearchBarOpen: Boolean = false
    private var isUserSeeking: Boolean = false
    private var retryAttempts: Int = 0
    private var noticeShownThisSession: Boolean = false
    private var isExiting: Boolean = false

    /** Channels currently shown in the grid; auto-advance walks through this list. */
    private var visibleChannels: List<Channel> = emptyList()
    private var consecutiveAutoAdvances: Int = 0
    private var wantsInitialAutoPlay: Boolean = false
    private var initialAutoPlayDone: Boolean = false
    private var pendingPlayChannel: Channel? = null

    /**
     * Channel ids the server-side audit (docs/status.json) marked offline.
     * Combined with the device-local marks in [effectiveDeadIds]; refreshing
     * status.json brings a channel back without any APK update.
     */
    private var serverOfflineIds: Set<String> = emptySet()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val hideOverlayRunnable = Runnable { setOverlayVisible(false) }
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

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    bufferingBar.visibility = View.VISIBLE
                    errorContainer.visibility = View.GONE
                    btnPlayPause.visibility = View.VISIBLE
                }
                Player.STATE_READY -> {
                    bufferingBar.visibility = View.GONE
                    errorContainer.visibility = View.GONE
                    btnPlayPause.visibility = View.VISIBLE
                    retryAttempts = 0
                    consecutiveAutoAdvances = 0
                    // The channel works again → drop the dead/offline marks so it
                    // reappears in its category immediately.
                    val playing = currentChannel
                    if (playing != null) {
                        val hadLocalMark = prefs.isDead(playing.id)
                        if (hadLocalMark) prefs.clearDead(playing.id)
                        val hadServerMark = serverOfflineIds.contains(playing.id)
                        if (hadServerMark) serverOfflineIds = serverOfflineIds - playing.id
                        if (hadLocalMark || hadServerMark) {
                            renderCurrentTab()
                            renderCategoryBar()
                        }
                    }
                    updateSeekBarProgress()
                    updatePlayPauseIcon()
                }
                Player.STATE_ENDED -> {
                    bufferingBar.visibility = View.GONE
                    updatePlayPauseIcon()
                }
                Player.STATE_IDLE -> {
                    bufferingBar.visibility = View.GONE
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlayPauseIcon()
            updatePipParams()
            if (isPlaying) {
                if (isOverlayVisible) scheduleOverlayAutoHide()
            } else {
                // Keep controls visible while paused, and show the quick-fullscreen button.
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

    private enum class Tab { HOME, RECENTS, FAVOURITES, PROFILE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Auto-switch: on Android TV devices always show the TV interface,
        // even when launched through the phone (LAUNCHER) intent.
        if (isTelevisionDevice()) {
            startActivity(android.content.Intent(this, TvMainActivity::class.java))
            finish()
            return
        }

        prefs = PrefsManager(this)
        repository = RemoteRepository(this, prefs)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        bindViews()
        applyBrandGradient()
        applyAspectRatio()
        setupPlayer()
        setupControls()
        setupLists()
        setupSearch()
        setupBottomNav()
        setupProfileSettings()
        setupBackNavigation()
        ensureNotificationPermission()

        loadRemoteData(forceRefresh = false, autoPlayOnLoad = true)
    }

    /** True on Android TV / Fire TV / any leanback device. */
    private fun isTelevisionDevice(): Boolean {
        val uiMode = resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_TYPE_MASK
        if (uiMode == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        return packageManager.hasSystemFeature("android.software.leanback")
    }

    /** Android 13+ needs this for the background playback notification to be visible. */
    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_POST_NOTIFICATIONS
            )
        }
    }

    private fun bindViews() {
        topBar = findViewById(R.id.topBar)
        brandRow = findViewById(R.id.brandRow)
        tvBrand = findViewById(R.id.tvBrand)
        btnRefresh = findViewById(R.id.btnRefresh)
        btnSearch = findViewById(R.id.btnSearch)
        searchRow = findViewById(R.id.searchRow)
        etSearch = findViewById(R.id.etSearch)
        btnCloseSearch = findViewById(R.id.btnCloseSearch)

        playerContainer = findViewById(R.id.playerContainer)
        playerView = findViewById(R.id.playerView)
        bufferingBar = findViewById(R.id.bufferingBar)
        errorContainer = findViewById(R.id.errorContainer)
        tvPlayerError = findViewById(R.id.tvPlayerError)
        btnRetryStream = findViewById(R.id.btnRetryStream)
        btnNextStream = findViewById(R.id.btnNextStream)

        playerOverlay = findViewById(R.id.playerOverlay)
        btnQuickFullscreen = findViewById(R.id.btnQuickFullscreen)
        btnFullscreenBack = findViewById(R.id.btnFullscreenBack)
        tvPlayerChannel = findViewById(R.id.tvPlayerChannel)
        tvLiveBadge = findViewById(R.id.tvLiveBadge)
        btnPlayerFav = findViewById(R.id.btnPlayerFav)
        btnPlayerQuality = findViewById(R.id.btnPlayerQuality)
        btnPlayerAspect = findViewById(R.id.btnPlayerAspect)
        btnPlayerCaptions = findViewById(R.id.btnPlayerCaptions)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnMute = findViewById(R.id.btnMute)
        playerSeekBar = findViewById(R.id.playerSeekBar)
        btnFullscreen = findViewById(R.id.btnFullscreen)

        rvCategories = findViewById(R.id.rvCategories)
        categoryRightFade = findViewById(R.id.categoryRightFade)
        rvChannels = findViewById(R.id.rvChannels)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        channelLoadingBar = findViewById(R.id.channelLoadingBar)
        profileContainer = findViewById(R.id.profileContainer)
        bottomNav = findViewById(R.id.bottomNav)

        tvStatChannels = findViewById(R.id.tvStatChannels)
        tvStatRecents = findViewById(R.id.tvStatRecents)
        tvStatFavs = findViewById(R.id.tvStatFavs)
        tvLanguageValue = findViewById(R.id.tvLanguageValue)
        tvSortValue = findViewById(R.id.tvSortValue)
        tvSleepValue = findViewById(R.id.tvSleepValue)
        switchResume = findViewById(R.id.switchResume)
        tvVersionFooter = findViewById(R.id.tvVersionFooter)
    }

    private fun applyBrandGradient() {
        if (tvBrand.text is Spannable) return
        val brandText = tvBrand.text?.toString().orEmpty()
        val beamStart = brandText.indexOf("Beam")
        if (beamStart < 0) {
            tvBrand.setTextColor(Color.parseColor("#F4F7FF"))
            return
        }
        tvBrand.doOnLayout {
            val paint = tvBrand.paint
            val banglaWidth = paint.measureText(brandText, 0, beamStart)
            val totalWidth = paint.measureText(brandText).coerceAtLeast(banglaWidth + 1f)
            val beamShader = LinearGradient(
                banglaWidth, 0f, totalWidth, 0f,
                intArrayOf(
                    Color.parseColor("#00E0FF"),
                    Color.parseColor("#FF4D94"),
                    Color.parseColor("#FF8A00")
                ),
                null,
                Shader.TileMode.CLAMP
            )
            val spannable = SpannableString(brandText)
            spannable.setSpan(
                ForegroundColorSpan(Color.parseColor("#F4F7FF")),
                0,
                beamStart,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            spannable.setSpan(
                object : CharacterStyle() {
                    override fun updateDrawState(tp: TextPaint) {
                        tp.shader = beamShader
                    }
                },
                beamStart,
                brandText.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            tvBrand.paint.shader = null
            tvBrand.text = spannable
        }
    }

    @OptIn(UnstableApi::class)
    private fun setupPlayer() {
        // The ExoPlayer instance lives inside PlaybackService so audio keeps playing
        // when the app goes to the background; this activity only holds a controller.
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

    /** Called as soon as the service-side player is reachable. */
    private fun onPlayerConnected() {
        updatePipParams()
        pendingPlayChannel?.let { channel ->
            pendingPlayChannel = null
            playChannel(channel, resetRetries = true)
        }
        maybeAutoPlayOnStart()
    }

    private fun setupControls() {
        // Tap player container toggles controls overlay
        playerContainer.setOnClickListener {
            setOverlayVisible(!isOverlayVisible)
        }

        btnQuickFullscreen.setOnClickListener {
            toggleFullscreen()
        }

        btnPlayPause.setOnClickListener {
            val p = player ?: return@setOnClickListener
            if (p.isPlaying) {
                p.pause()
            } else if (p.playbackState == Player.STATE_IDLE) {
                currentChannel?.let { playChannel(it, resetRetries = true) }
            } else {
                if (p.playbackState == Player.STATE_ENDED) {
                    p.seekTo(0)
                }
                p.play()
            }
            updatePlayPauseIcon()
            scheduleOverlayAutoHide()
        }

        btnMute.setOnClickListener {
            isMuted = !isMuted
            player?.volume = if (isMuted) 0f else 1f
            btnMute.setImageResource(
                if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_up
            )
            scheduleOverlayAutoHide()
        }

        btnFullscreen.setOnClickListener {
            toggleFullscreen()
        }

        btnFullscreenBack.setOnClickListener {
            if (isFullscreen) exitFullscreen()
        }

        btnPlayerFav.setOnClickListener {
            val ch = currentChannel ?: return@setOnClickListener
            toggleFavourite(ch)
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
                    val target = (duration * progress) / 1000L
                    p.seekTo(target)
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

        scheduleOverlayAutoHide()
    }

    private fun setupLists() {
        categoryAdapter = CategoryAdapter { category ->
            selectedCategory = category
            // User made an explicit category choice; don't restore the pre-search category on close.
            categoryBeforeSearch = null
            renderCurrentTab()
        }
        rvCategories.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvCategories.adapter = categoryAdapter

        channelAdapter = ChannelAdapter(
            onChannelClick = { ch -> playChannel(ch, resetRetries = true) },
            onChannelLongClick = { ch -> toggleFavourite(ch) },
            onFavouriteToggle = { ch -> toggleFavourite(ch) }
        )
        // 4 channels side by side, vertically scrollable
        rvChannels.layoutManager = GridLayoutManager(this, 4)
        rvChannels.adapter = channelAdapter

        // Show the right-edge fade only when more category chips are off-screen.
        rvCategories.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateCategoryFade()
            }
        })
        rvCategories.post { updateCategoryFade() }
    }

    private fun setupSearch() {
        btnRefresh.setOnClickListener {
            loadRemoteData(forceRefresh = true, autoPlayOnLoad = false, showFeedback = true)
        }
        btnSearch.setOnClickListener {
            // Search is always global: start from All on every tab and remember
            // the previous category filter to restore when search is closed.
            if (selectedCategory != AppConfig.CATEGORY_ALL) {
                categoryBeforeSearch = selectedCategory
                selectedCategory = AppConfig.CATEGORY_ALL
                if (::categoryAdapter.isInitialized) categoryAdapter.setSelected(AppConfig.CATEGORY_ALL)
            }
            if (currentTab != Tab.HOME) {
                bottomNav.selectedItemId = R.id.nav_home
            } else {
                renderCurrentTab()
            }
            showSearchBar()
            etSearch.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT)
        }

        btnCloseSearch.setOnClickListener {
            closeSearch()
        }

        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
                true
            } else {
                false
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                if (currentTab != Tab.HOME) {
                    bottomNav.selectedItemId = R.id.nav_home
                } else {
                    renderCurrentTab()
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun closeSearch() {
        searchQuery = ""
        etSearch.setText("")
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
        hideSearchBar()
        categoryBeforeSearch?.let { prev ->
            categoryBeforeSearch = null
            if (categories.contains(prev)) {
                selectedCategory = prev
                if (::categoryAdapter.isInitialized) categoryAdapter.setSelected(prev)
            }
        }
        renderCurrentTab()
    }

    private fun setupBottomNav() {
        bottomNav.setOnItemSelectedListener { item ->
            currentTab = when (item.itemId) {
                R.id.nav_home -> Tab.HOME
                R.id.nav_recents -> Tab.RECENTS
                R.id.nav_favourites -> Tab.FAVOURITES
                R.id.nav_profile -> Tab.PROFILE
                else -> Tab.HOME
            }
            renderCurrentTab()
            true
        }
        // Tapping Menu again closes the menu card and returns to the channel list.
        bottomNav.setOnItemReselectedListener { item ->
            if (item.itemId == R.id.nav_profile) {
                bottomNav.selectedItemId = R.id.nav_home
            }
        }
    }

    private fun setupProfileSettings() {
        tvVersionFooter.text = "${getString(R.string.app_name)} v${BuildConfig.VERSION_NAME}"
        updateProfileValues()

        findViewById<LinearLayout>(R.id.rowLanguage).setOnClickListener {
            showLanguageDialog()
        }
        findViewById<LinearLayout>(R.id.rowSort).setOnClickListener {
            showSortDialog()
        }
        findViewById<LinearLayout>(R.id.rowSleepTimer).setOnClickListener {
            showSleepTimerDialog()
        }
        switchResume.isChecked = prefs.isResumeChannelEnabled()
        switchResume.setOnCheckedChangeListener { _, isChecked ->
            prefs.setResumeChannelEnabled(isChecked)
        }
        findViewById<TextView>(R.id.rowClearRecents).setOnClickListener {
            prefs.clearRecents()
            updateProfileValues()
            Toast.makeText(this, R.string.recents_cleared, Toast.LENGTH_SHORT).show()
        }
        findViewById<TextView>(R.id.rowCheckUpdate).setOnClickListener {
            checkForUpdate(showUpToDateToast = true)
        }
        findViewById<TextView>(R.id.rowAbout).setOnClickListener {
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
                    isSearchBarOpen -> closeSearch()
                    currentTab != Tab.HOME -> {
                        bottomNav.selectedItemId = R.id.nav_home
                    }
                    else -> exitApp()
                }
            }
        })
    }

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
            // Server-side dead/offline list: dims channels and skips them during
            // auto-advance; clears automatically once the audit recovers them.
            serverOfflineIds = serverOfflineIdsFor(offlineStatus)

            renderCategoryBar(scrollToSelected = true)
            renderCurrentTab()
            updateProfileValues()

            if (showFeedback) {
                Toast.makeText(
                    this@MainActivity,
                    if (catalog.networkOk) R.string.refresh_done else R.string.offline_cache_notice,
                    Toast.LENGTH_SHORT
                ).show()
            }

            // Auto-play a random channel the first time the app is opened.
            if (autoPlayOnLoad) maybeAutoPlayOnStart()
        }
    }

    /** Resolves status.json ids (and legacy numbers) against the loaded catalog. */
    private fun serverOfflineIdsFor(status: OfflineStatus): Set<String> {
        val byNumber = if (status.numbers.isEmpty()) emptySet() else {
            allChannels.filter { status.numbers.contains(it.number) }.map { it.id }
        }
        return status.ids + byNumber
    }

    /**
     * Starts playback once both the catalog and the player controller are ready.
     * Resumes whatever the background service is already playing, otherwise picks
     * a random channel from the whole catalog - and selects its category.
     */
    private fun maybeAutoPlayOnStart() {
        if (!wantsInitialAutoPlay || initialAutoPlayDone) return
        val p = player ?: return
        if (allChannels.isEmpty()) return
        initialAutoPlayDone = true

        val mediaId = p.currentMediaItem?.mediaId
        val resumed = mediaId
            ?.takeIf { it.isNotBlank() }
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

    /** Syncs the UI with a channel that is already playing in the background service. */
    private fun adoptChannel(channel: Channel) {
        currentChannel = channel
        // The grid follows whatever is playing, including after a background resume.
        selectCategoryForChannel(channel)
        tvPlayerChannel.text = channel.name
        errorContainer.visibility = View.GONE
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
        updateProfileValues()
        scheduleOverlayAutoHide()
    }

    /**
     * Selects the category a channel belongs to and scrolls the bar to it, so
     * the grid always shows the list the playing channel came from.
     */
    private fun selectCategoryForChannel(channel: Channel) {
        val category = channel.category
        if (category.isBlank() || !categories.contains(category)) return
        if (selectedCategory != category) {
            selectedCategory = category
            if (::categoryAdapter.isInitialized) categoryAdapter.setSelected(category)
        }
        val index = categories.indexOf(category)
        if (index >= 0) rvCategories.scrollToPosition(index)
        renderCurrentTab()
    }

    private fun filterForCategory(category: String): List<Channel> {
        return if (category == AppConfig.CATEGORY_ALL) {
            allChannels
        } else {
            allChannels.filter { it.category.equals(category, ignoreCase = true) }
        }
    }

    /** Local device marks plus the server-side audit list. */
    private fun effectiveDeadIds(): Set<String> {
        val local = prefs.getDeadIds()
        if (serverOfflineIds.isEmpty()) return local
        if (local.isEmpty()) return serverOfflineIds
        return local + serverOfflineIds
    }

    /** Rebuilds the category chips including live per-category channel counts. */
    private fun renderCategoryBar(scrollToSelected: Boolean = false) {
        if (!::categoryAdapter.isInitialized) return
        categoryAdapter.submit(categories, selectedCategory, categoryCounts())
        if (scrollToSelected) {
            val index = categories.indexOf(selectedCategory)
            if (index >= 0) rvCategories.scrollToPosition(index)
        }
        rvCategories.post { updateCategoryFade() }
    }

    /** "All" counts every channel, a category counts only its own. */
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

    private fun renderCurrentTab() {
        val favs = prefs.getFavouriteIds()
        when (currentTab) {
            Tab.HOME -> {
                rvCategories.visibility = View.VISIBLE
                profileContainer.visibility = View.GONE
                rvChannels.visibility = View.VISIBLE

                val base = filterForCategory(selectedCategory)
                val filtered = applySearch(sortChannels(base))
                visibleChannels = filtered
                channelAdapter.submit(filtered, currentChannel?.id, favs, effectiveDeadIds())
                tvEmptyState.text = getString(R.string.empty_channels)
                tvEmptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
                rvCategories.post { updateCategoryFade() }
            }
            Tab.RECENTS -> {
                rvCategories.visibility = View.GONE
                categoryRightFade.visibility = View.GONE
                profileContainer.visibility = View.GONE
                rvChannels.visibility = View.VISIBLE

                val recentIds = prefs.getRecentIds()
                val channelMap = allChannels.associateBy { it.id }
                val base = recentIds.mapNotNull { channelMap[it] }
                val filtered = applySearch(base)
                visibleChannels = filtered
                channelAdapter.submit(filtered, currentChannel?.id, favs, effectiveDeadIds())
                tvEmptyState.text = getString(R.string.empty_recents)
                tvEmptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            }
            Tab.FAVOURITES -> {
                rvCategories.visibility = View.GONE
                categoryRightFade.visibility = View.GONE
                profileContainer.visibility = View.GONE
                rvChannels.visibility = View.VISIBLE

                val base = sortChannels(allChannels.filter { favs.contains(it.id) })
                val filtered = applySearch(base)
                visibleChannels = filtered
                channelAdapter.submit(filtered, currentChannel?.id, favs, effectiveDeadIds())
                tvEmptyState.text = getString(R.string.empty_favourites)
                tvEmptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            }
            Tab.PROFILE -> {
                rvCategories.visibility = View.GONE
                categoryRightFade.visibility = View.GONE
                rvChannels.visibility = View.GONE
                tvEmptyState.visibility = View.GONE
                profileContainer.visibility = View.VISIBLE
                updateProfileValues()
            }
        }
    }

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

    private fun playChannel(channel: Channel, resetRetries: Boolean) {
        // Always attempt playback directly; failures are reported inside the player.
        mainHandler.removeCallbacks(retryRunnable)
        if (resetRetries) retryAttempts = 0

        currentChannel = channel
        tvPlayerChannel.text = channel.name
        errorContainer.visibility = View.GONE
        btnPlayPause.visibility = View.VISIBLE
        bufferingBar.visibility = View.VISIBLE

        prefs.setLastChannelId(channel.id)
        prefs.addRecent(channel.id)
        updatePlayerFavIcon()
        channelAdapter.updatePlaying(channel.id)
        updateProfileValues()

        val p = player
        if (p == null) {
            // Controller not connected yet — start as soon as the service is reachable.
            pendingPlayChannel = channel
            return
        }
        pendingPlayChannel = null

        QualityHelper.applyQuality(p, prefs.getQuality())
        applyCaptions()
        p.setMediaItem(
            MediaItem.Builder()
                .setMediaId(channel.id)
                .setUri(channel.url)
                .build()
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
            tvPlayerError.text = getString(R.string.stream_error)
            errorContainer.visibility = View.VISIBLE
            btnPlayPause.visibility = View.GONE
            btnRetryStream.visibility = View.GONE
            btnNextStream.visibility = View.GONE
            mainHandler.removeCallbacks(retryRunnable)
            mainHandler.postDelayed(retryRunnable, delayMs)
        } else {
            // Retries exhausted: remember the channel is dead and move on.
            val failed = currentChannel
            if (failed != null) prefs.markDead(failed.id)
            advanceToNextChannel(failed)
            // Hide the channel we just gave up on (it comes back if it recovers).
            renderCurrentTab()
            renderCategoryBar()
        }
    }

    /**
     * Feature: when a channel fails for good, automatically continue with the next
     * one in the list the user is looking at, skipping anything already marked dead.
     */
    private fun advanceToNextChannel(failed: Channel?) {
        val list = visibleChannels.ifEmpty { allChannels }
        val failedIndex = failed
            ?.let { f -> list.indexOfFirst { it.id == f.id } }
            ?: -1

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
        tvPlayerError.text = message
        errorContainer.visibility = View.VISIBLE
        btnPlayPause.visibility = View.GONE
        btnRetryStream.visibility = View.GONE
        btnNextStream.visibility = View.GONE
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        playChannel(next, resetRetries = true)
    }

    /** Everything failed (or every remaining channel is dead) — show a retryable error. */
    private fun showFinalFailure() {
        mainHandler.removeCallbacks(retryRunnable)
        val name = currentChannel?.name
        tvPlayerError.text = if (name.isNullOrBlank()) {
            getString(R.string.stream_failed)
        } else {
            getString(R.string.channel_offline_message, name)
        }
        errorContainer.visibility = View.VISIBLE
        btnPlayPause.visibility = View.GONE
        btnRetryStream.visibility = View.VISIBLE
        btnNextStream.visibility = View.VISIBLE
    }

    private fun toggleFavourite(channel: Channel) {
        val added = prefs.toggleFavourite(channel.id)
        Toast.makeText(
            this,
            if (added) R.string.fav_added else R.string.fav_removed,
            Toast.LENGTH_SHORT
        ).show()
        updatePlayerFavIcon()
        val favs = prefs.getFavouriteIds()
        if (currentTab == Tab.FAVOURITES) {
            renderCurrentTab()
        } else {
            channelAdapter.updateFavourites(favs)
        }
        updateProfileValues()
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

    private fun updateSeekBarProgress() {
        val p = player ?: return
        if (isUserSeeking) return
        val duration = p.duration
        if (p.isCurrentMediaItemLive || duration <= 0L || duration == C.TIME_UNSET) {
            tvLiveBadge.visibility = View.VISIBLE
            playerSeekBar.isEnabled = false
            playerSeekBar.progress = 1000
            playerSeekBar.secondaryProgress = 1000
        } else {
            tvLiveBadge.visibility = View.GONE
            playerSeekBar.isEnabled = true
            val pos = p.currentPosition.coerceAtLeast(0L)
            val buffered = p.bufferedPosition.coerceAtLeast(0L)
            playerSeekBar.progress = ((pos * 1000L) / duration).toInt().coerceIn(0, 1000)
            playerSeekBar.secondaryProgress = ((buffered * 1000L) / duration).toInt().coerceIn(0, 1000)
        }
    }

    private fun setOverlayVisible(visible: Boolean) {
        isOverlayVisible = visible
        playerOverlay.visibility = if (visible) View.VISIBLE else View.GONE
        mainHandler.removeCallbacks(hideOverlayRunnable)
        updateQuickFullscreenVisibility()
        if (visible) {
            scheduleOverlayAutoHide()
        }
    }

    private fun scheduleOverlayAutoHide() {
        mainHandler.removeCallbacks(hideOverlayRunnable)
        if (player?.isPlaying == true && isOverlayVisible) {
            mainHandler.postDelayed(hideOverlayRunnable, AppConfig.OVERLAY_AUTO_HIDE_MS)
        }
    }

    private fun updateQuickFullscreenVisibility() {
        val visible = !isFullscreen && !isOverlayVisible &&
            !isInPictureInPictureMode && currentChannel != null
        btnQuickFullscreen.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun updateCategoryFade() {
        if (!::categoryRightFade.isInitialized) return
        categoryRightFade.visibility =
            if (rvCategories.visibility == View.VISIBLE && rvCategories.canScrollHorizontally(1)) {
                View.VISIBLE
            } else {
                View.GONE
            }
    }

    /** Fades/slides the search bar over the brand row. */
    private fun showSearchBar() {
        isSearchBarOpen = true
        val offset = -8f * resources.displayMetrics.density
        brandRow.animate().cancel()
        searchRow.animate().cancel()
        searchRow.visibility = View.VISIBLE
        searchRow.alpha = 0f
        searchRow.translationY = offset
        searchRow.animate().alpha(1f).translationY(0f).setDuration(180L).start()
        brandRow.animate().alpha(0f).setDuration(120L).withEndAction {
            if (isSearchBarOpen) brandRow.visibility = View.GONE
            brandRow.alpha = 1f
        }.start()
    }

    private fun hideSearchBar() {
        isSearchBarOpen = false
        val offset = -8f * resources.displayMetrics.density
        brandRow.animate().cancel()
        searchRow.animate().cancel()
        brandRow.visibility = View.VISIBLE
        brandRow.alpha = 0f
        brandRow.animate().alpha(1f).setDuration(180L).start()
        searchRow.animate().alpha(0f).translationY(offset).setDuration(140L).withEndAction {
            if (!isSearchBarOpen) {
                searchRow.visibility = View.GONE
                searchRow.alpha = 1f
                searchRow.translationY = 0f
            }
        }.start()
    }

    private fun toggleFullscreen() {
        if (isFullscreen) exitFullscreen() else enterFullscreen()
    }

    private fun enterFullscreen() {
        isFullscreen = true
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        topBar.visibility = View.GONE
        rvCategories.visibility = View.GONE
        categoryRightFade.visibility = View.GONE
        rvChannels.visibility = View.GONE
        profileContainer.visibility = View.GONE
        tvEmptyState.visibility = View.GONE
        bottomNav.visibility = View.GONE

        val lp = playerContainer.layoutParams as ConstraintLayout.LayoutParams
        lp.width = 0
        lp.height = 0
        lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
        lp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
        lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
        lp.dimensionRatio = null
        playerContainer.layoutParams = lp

        playerContainer.setBackgroundColor(Color.BLACK)
        btnFullscreenBack.visibility = View.VISIBLE
        btnFullscreen.setImageResource(R.drawable.ic_fullscreen_exit)
        hideSystemBars()
        setOverlayVisible(true)
    }

    private fun exitFullscreen() {
        isFullscreen = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

        topBar.visibility = View.VISIBLE
        bottomNav.visibility = View.VISIBLE

        val lp = playerContainer.layoutParams as ConstraintLayout.LayoutParams
        lp.width = 0
        lp.height = 0
        lp.topToTop = ConstraintLayout.LayoutParams.UNSET
        lp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
        lp.topToBottom = R.id.topBar
        lp.dimensionRatio = "H,16:9"
        playerContainer.layoutParams = lp

        playerContainer.setBackgroundResource(R.drawable.bg_player_container)
        btnFullscreenBack.visibility = View.GONE
        btnFullscreen.setImageResource(R.drawable.ic_fullscreen)
        showSystemBars()
        renderCurrentTab()
        setOverlayVisible(true)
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

    /** Applies the saved aspect-ratio mode (Fit / Fill / Stretch) to the player. */
    private fun applyAspectRatio() {
        playerView.resizeMode = when (prefs.getAspectRatio()) {
            PrefsManager.ASPECT_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            PrefsManager.ASPECT_STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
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
                updateProfileValues()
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
                updateProfileValues()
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
                updateProfileValues()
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
                updateProfileValues()
                dialog.dismiss()
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
            }
            .show()
    }

    private fun updateProfileValues() {
        tvStatChannels.text = allChannels.size.toString()
        tvStatRecents.text = prefs.getRecentIds().size.toString()
        tvStatFavs.text = prefs.getFavouriteIds().size.toString()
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
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(remoteConfig.updateUrl)))
                    } catch (_: Exception) {
                        // Ignore invalid URL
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
        val btnOk = dialog.findViewById<MaterialButton>(R.id.btnNoticeOk)

        tvTitle.text = notice.title
        tvMessage.text = notice.message
        if (notice.imageUrl.startsWith("https://")) {
            img.visibility = View.VISIBLE
            img.load(notice.imageUrl) {
                crossfade(true)
            }
        }
        btnOk.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
        }
        return builder.build()
    }

    private fun updatePipParams(autoEnter: Boolean = !isExiting && player?.isPlaying == true) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) return
        try {
            setPictureInPictureParams(buildPipParams(autoEnter))
        } catch (_: Exception) {
            // Ignore if PiP disallowed by system
        }
    }

    private fun stopPlaybackAndService() {
        mainHandler.removeCallbacksAndMessages(null)
        sleepHandler.removeCallbacksAndMessages(null)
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
        stopService(Intent(this, PlaybackService::class.java))
    }

    private fun exitApp() {
        if (isExiting) return
        isExiting = true
        updatePipParams(autoEnter = false)
        stopPlaybackAndService()
        finishAndRemoveTask()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isExiting || isFinishing || isInPictureInPictureMode) return
        // On Android 12+, setAutoEnterEnabled(true) handles swipe/button home into PiP.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
            player?.isPlaying == true
        ) {
            try {
                enterPictureInPictureMode(buildPipParams(autoEnter = false))
            } catch (_: Exception) {
                // Ignore if PiP disallowed by system
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            pipSavedErrorVisible = errorContainer.visibility == View.VISIBLE
            pipSavedBufferVisible = bufferingBar.visibility == View.VISIBLE
            playerOverlay.visibility = View.GONE
            btnQuickFullscreen.visibility = View.GONE
            errorContainer.visibility = View.GONE
            bufferingBar.visibility = View.GONE
            tvEmptyState.visibility = View.GONE
            topBar.visibility = View.GONE
            rvCategories.visibility = View.GONE
            categoryRightFade.visibility = View.GONE
            rvChannels.visibility = View.GONE
            profileContainer.visibility = View.GONE
            bottomNav.visibility = View.GONE
        } else if (!isChangingConfigurations && !isExiting &&
            (lifecycle.currentState == Lifecycle.State.CREATED ||
                lifecycle.currentState == Lifecycle.State.DESTROYED)
        ) {
            // User dismissed the floating PiP window: stop playback and exit cleanly.
            // Some OEMs deliver this callback only after the activity is destroyed.
            exitApp()
        } else {
            // Restore UI after PiP. When returning directly to fullscreen,
            // keep the fullscreen chrome hidden but bring back the overlay.
            if (!isFullscreen) {
                topBar.visibility = View.VISIBLE
                bottomNav.visibility = View.VISIBLE
                renderCurrentTab()
            }
            errorContainer.visibility = if (pipSavedErrorVisible) View.VISIBLE else View.GONE
            bufferingBar.visibility = if (pipSavedBufferVisible) View.VISIBLE else View.GONE
            if (!isFullscreen) {
                // renderCurrentTab() already sets tvEmptyState for the active tab.
            } else {
                tvEmptyState.visibility = View.GONE
            }
            setOverlayVisible(true)
        }
    }

    override fun onStart() {
        super.onStart()
        mainHandler.post(progressRunnable)
    }

    override fun onResume() {
        super.onResume()
        updatePipParams()
        if (isFullscreen) hideSystemBars()
    }

    override fun onStop() {
        super.onStop()
        mainHandler.removeCallbacks(progressRunnable)
        mainHandler.removeCallbacks(hideOverlayRunnable)
        mainHandler.removeCallbacks(retryRunnable)
        // Background playback is only allowed in the floating PiP window.
        if (!isInPictureInPictureMode && !isChangingConfigurations && !isExiting) {
            player?.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        sleepHandler.removeCallbacksAndMessages(null)
        playerView.player = null
        player?.removeListener(playerListener)
        player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    private companion object {
        const val REQUEST_POST_NOTIFICATIONS = 1001
    }
}
