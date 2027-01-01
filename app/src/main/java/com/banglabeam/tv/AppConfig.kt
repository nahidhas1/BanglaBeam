package com.banglabeam.tv

object AppConfig {
    // Replace YOUR_GITHUB_USERNAME with your GitHub username after uploading the repo
    const val GITHUB_PAGES_BASE_URL = "https://nahidhas1.github.io/BanglaBeam"

    const val CONFIG_URL = "$GITHUB_PAGES_BASE_URL/config.json"
    const val DEFAULT_CHANNELS_URL = "$GITHUB_PAGES_BASE_URL/channels.json"

    /**
     * Machine-written list of dead/offline channel ids, produced by
     * scripts/audit_channels.py. Lives next to channels.json so the app can
     * derive its URL from whatever channels URL the config points at.
     */
    const val STATUS_FILE_NAME = "status.json"
    const val DEFAULT_STATUS_URL = "$GITHUB_PAGES_BASE_URL/$STATUS_FILE_NAME"

    const val USER_AGENT = "BanglaBeam/1.0 (Android; Media3)"
    const val CATEGORY_ALL = "All"

    /** Fixed category order; remote catalogs with legacy categories are normalized to these. */
    val FIXED_CATEGORIES = listOf(
        "General", "Movies", "Music", "Sports", "News",
        "Kids", "Islamic", "Documentary", "Others", CATEGORY_ALL
    )

    const val MAX_RECENTS = 24
    const val OVERLAY_AUTO_HIDE_MS = 4000L

    /**
     * Failed playback attempts before a channel is declared dead and the app moves
     * on to the next one. Kept low on purpose: auto-advance should feel quick.
     */
    const val MAX_RETRY_ATTEMPTS = 2

    /** How many channels in a row may be skipped automatically after a hard failure. */
    const val MAX_AUTO_ADVANCE = 5
}
