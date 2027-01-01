package com.banglabeam.tv.core

import android.content.Context
import android.content.SharedPreferences
import com.banglabeam.tv.AppConfig
import org.json.JSONArray
import org.json.JSONObject

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var deadCache: Map<String, Long>? = null

    fun getQuality(): String = prefs.getString(KEY_QUALITY, QUALITY_AUTO) ?: QUALITY_AUTO

    fun setQuality(quality: String) {
        prefs.edit().putString(KEY_QUALITY, quality).apply()
    }

    fun getLanguageTag(): String = prefs.getString(KEY_LANGUAGE, "en") ?: "en"

    fun setLanguageTag(tag: String) {
        prefs.edit().putString(KEY_LANGUAGE, tag).apply()
    }

    fun isAutoBootEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_BOOT, false)

    fun setAutoBootEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BOOT, enabled).apply()
    }

    /** Player aspect ratio: Fit / Fill / Stretch. */
    fun getAspectRatio(): String = prefs.getString(KEY_ASPECT_RATIO, ASPECT_FIT) ?: ASPECT_FIT

    fun setAspectRatio(mode: String) {
        prefs.edit().putString(KEY_ASPECT_RATIO, mode).apply()
    }

    /** Channel list ordering: Number / Name / Category. */
    fun getChannelSort(): String = prefs.getString(KEY_CHANNEL_SORT, SORT_NUMBER) ?: SORT_NUMBER

    fun setChannelSort(sort: String) {
        prefs.edit().putString(KEY_CHANNEL_SORT, sort).apply()
    }

    /** Whether closed captions (subtitles) are shown when the stream has any. */
    fun isCaptionsEnabled(): Boolean = prefs.getBoolean(KEY_CAPTIONS, false)

    fun setCaptionsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CAPTIONS, enabled).apply()
    }

    /** Whether app start resumes the last watched channel instead of a random one. */
    fun isResumeChannelEnabled(): Boolean = prefs.getBoolean(KEY_RESUME_CHANNEL, true)

    fun setResumeChannelEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RESUME_CHANNEL, enabled).apply()
    }

    fun getLastChannelId(): String? = prefs.getString(KEY_LAST_CHANNEL, null)

    fun setLastChannelId(id: String) {
        prefs.edit().putString(KEY_LAST_CHANNEL, id).apply()
    }

    fun getFavouriteIds(): LinkedHashSet<String> {
        val raw = prefs.getString(KEY_FAVOURITES, null) ?: return linkedSetOf()
        return try {
            val arr = JSONArray(raw)
            val result = linkedSetOf<String>()
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) result.add(id)
            }
            result
        } catch (_: Exception) {
            linkedSetOf()
        }
    }

    fun isFavourite(channelId: String): Boolean = getFavouriteIds().contains(channelId)

    fun toggleFavourite(channelId: String): Boolean {
        val set = getFavouriteIds()
        val added = if (set.contains(channelId)) {
            set.remove(channelId)
            false
        } else {
            set.add(channelId)
            true
        }
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        prefs.edit().putString(KEY_FAVOURITES, arr.toString()).apply()
        return added
    }

    fun getRecentIds(): List<String> {
        val raw = prefs.getString(KEY_RECENTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) list.add(id)
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addRecent(channelId: String) {
        val current = getRecentIds().toMutableList()
        current.remove(channelId)
        current.add(0, channelId)
        val trimmed = current.take(AppConfig.MAX_RECENTS)
        val arr = JSONArray()
        trimmed.forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENTS, arr.toString()).apply()
    }

    fun clearRecents() {
        prefs.edit().remove(KEY_RECENTS).apply()
    }

    /**
     * Channels that failed all retries. They are dimmed in the list and the app
     * skips them while auto-advancing. Marks expire after [DEAD_TTL_MS] so a
     * channel that recovers on its own gets retried without any manual action;
     * successful playback clears the mark immediately.
     */
    fun getDeadIds(): Set<String> {
        val marks = getDeadMarks()
        val now = System.currentTimeMillis()
        val expired = marks.filter { now - it.value >= DEAD_TTL_MS }.keys
        if (expired.isEmpty()) return marks.keys
        val fresh = marks.filterKeys { it !in expired }
        saveDeadMarks(fresh)
        return fresh.keys
    }

    private fun getDeadMarks(): Map<String, Long> {
        deadCache?.let { return it }
        val raw = prefs.getString(KEY_DEAD_CHANNELS, null)
        val parsed: Map<String, Long> = if (raw.isNullOrBlank()) {
            emptyMap()
        } else {
            try {
                val trimmed = raw.trim()
                if (trimmed.startsWith("[")) {
                    // Migrate legacy id arrays as already expired so they are retried.
                    val arr = JSONArray(trimmed)
                    val map = LinkedHashMap<String, Long>()
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i)
                        if (id.isNotBlank()) map[id] = 0L
                    }
                    map
                } else {
                    val obj = JSONObject(trimmed)
                    val map = LinkedHashMap<String, Long>()
                    for (key in obj.keys()) map[key] = obj.optLong(key, 0L)
                    map
                }
            } catch (_: Exception) {
                emptyMap()
            }
        }
        deadCache = parsed
        return parsed
    }

    fun isDead(channelId: String): Boolean = getDeadIds().contains(channelId)

    fun markDead(channelId: String) {
        val marks = getDeadMarks().toMutableMap()
        val now = System.currentTimeMillis()
        val previous = marks[channelId]
        if (previous != null && now - previous < DEAD_TTL_MS) return
        marks[channelId] = now
        saveDeadMarks(marks)
    }

    fun clearDead(channelId: String) {
        val marks = getDeadMarks().toMutableMap()
        if (marks.remove(channelId) == null) return
        saveDeadMarks(marks)
    }

    private fun saveDeadMarks(marks: Map<String, Long>) {
        val obj = JSONObject()
        marks.forEach { (id, at) -> obj.put(id, at) }
        deadCache = marks.toMap()
        prefs.edit().putString(KEY_DEAD_CHANNELS, obj.toString()).apply()
    }

    /** Update prompt version the user chose "Later" for. */
    fun getDismissedUpdateCode(): Int = prefs.getInt(KEY_DISMISSED_UPDATE_CODE, -1)

    fun setDismissedUpdateCode(versionCode: Int) {
        prefs.edit().putInt(KEY_DISMISSED_UPDATE_CODE, versionCode).apply()
    }

    /** Cached payloads are bound to the endpoint URL so an account/domain
     *  migration never resurrects a stale catalog from a previous endpoint. */
    fun getCachedConfigUrl(): String? = prefs.getString(KEY_CACHE_CONFIG_URL, null)

    fun saveCachedConfigUrl(url: String) {
        prefs.edit().putString(KEY_CACHE_CONFIG_URL, url).apply()
    }

    fun getCachedConfigJson(): String? = prefs.getString(KEY_CACHE_CONFIG, null)

    fun saveCachedConfigJson(json: String) {
        prefs.edit().putString(KEY_CACHE_CONFIG, json).apply()
    }

    fun getConfigEtag(): String? = prefs.getString(KEY_ETAG_CONFIG, null)

    fun saveConfigEtag(etag: String?) {
        prefs.edit().putString(KEY_ETAG_CONFIG, etag).apply()
    }

    fun getCachedChannelsUrl(): String? = prefs.getString(KEY_CACHE_CHANNELS_URL, null)

    fun saveCachedChannelsUrl(url: String) {
        prefs.edit().putString(KEY_CACHE_CHANNELS_URL, url).apply()
    }

    fun getCachedChannelsJson(): String? = prefs.getString(KEY_CACHE_CHANNELS, null)

    fun saveCachedChannelsJson(json: String) {
        prefs.edit().putString(KEY_CACHE_CHANNELS, json).apply()
    }

    fun getChannelsEtag(): String? = prefs.getString(KEY_ETAG_CHANNELS, null)

    fun saveChannelsEtag(etag: String?) {
        prefs.edit().putString(KEY_ETAG_CHANNELS, etag).apply()
    }

    fun getCachedStatusUrl(): String? = prefs.getString(KEY_CACHE_STATUS_URL, null)

    fun saveCachedStatusUrl(url: String) {
        prefs.edit().putString(KEY_CACHE_STATUS_URL, url).apply()
    }

    fun getCachedStatusJson(): String? = prefs.getString(KEY_CACHE_STATUS, null)

    fun saveCachedStatusJson(json: String) {
        prefs.edit().putString(KEY_CACHE_STATUS, json).apply()
    }

    fun getStatusEtag(): String? = prefs.getString(KEY_ETAG_STATUS, null)

    fun saveStatusEtag(etag: String?) {
        prefs.edit().putString(KEY_ETAG_STATUS, etag).apply()
    }

    companion object {
        private const val PREFS_NAME = "banglabeam_prefs"
        private const val KEY_QUALITY = "video_quality"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_AUTO_BOOT = "auto_boot"
        private const val KEY_ASPECT_RATIO = "aspect_ratio"
        private const val KEY_CHANNEL_SORT = "channel_sort"
        private const val KEY_RESUME_CHANNEL = "resume_last_channel"
        private const val KEY_CAPTIONS = "captions_enabled"
        private const val KEY_LAST_CHANNEL = "last_channel_id"
        private const val KEY_FAVOURITES = "favourites_json"
        private const val KEY_RECENTS = "recents_json"
        private const val KEY_CACHE_CONFIG_URL = "cache_config_url"
        private const val KEY_CACHE_CONFIG = "cache_config_json"
        private const val KEY_ETAG_CONFIG = "etag_config"
        private const val KEY_CACHE_CHANNELS_URL = "cache_channels_url"
        private const val KEY_CACHE_CHANNELS = "cache_channels_json"
        private const val KEY_ETAG_CHANNELS = "etag_channels"
        private const val KEY_CACHE_STATUS_URL = "cache_status_url"
        private const val KEY_CACHE_STATUS = "cache_status_json"
        private const val KEY_ETAG_STATUS = "etag_status"
        private const val KEY_DEAD_CHANNELS = "dead_channels_json"
        private const val KEY_DISMISSED_UPDATE_CODE = "dismissed_update_code"

        /** Dead-channel marks are retried automatically after 24 hours. */
        const val DEAD_TTL_MS = 24L * 60 * 60 * 1000

        const val QUALITY_AUTO = "Auto"
        const val QUALITY_LOW = "Low"
        const val QUALITY_NORMAL = "Normal"
        const val QUALITY_HIGH = "High"

        const val ASPECT_FIT = "Fit"
        const val ASPECT_FILL = "Fill"
        const val ASPECT_STRETCH = "Stretch"

        const val SORT_NUMBER = "Number"
        const val SORT_NAME = "Name"
        const val SORT_CATEGORY = "Category"
    }
}
