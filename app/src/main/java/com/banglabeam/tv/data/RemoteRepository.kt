package com.banglabeam.tv.data

import android.content.Context
import com.banglabeam.tv.AppConfig
import com.banglabeam.tv.core.NetworkModule
import com.banglabeam.tv.core.PrefsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Request
import org.json.JSONObject

class RemoteRepository(
    context: Context,
    private val prefs: PrefsManager
) {
    private val client = NetworkModule.getClient(context)

    suspend fun fetchConfig(forceRefresh: Boolean = false): RemoteAppConfig =
        withContext(Dispatchers.IO) {
            val configUrl = AppConfig.CONFIG_URL
            val cacheMatches = prefs.getCachedConfigUrl() == configUrl
            val cachedRaw = prefs.getCachedConfigJson().takeIf { cacheMatches }
            val shouldSkipNetwork = configUrl.contains("YOUR_GITHUB_USERNAME")
            if (!shouldSkipNetwork) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(configUrl)
                        .header("User-Agent", AppConfig.USER_AGENT)
                    if (forceRefresh) {
                        reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
                    } else if (cacheMatches) {
                        prefs.getConfigEtag()?.takeIf { it.isNotBlank() }?.let {
                            reqBuilder.header("If-None-Match", it)
                        }
                    }
                    client.newCall(reqBuilder.build()).execute().use { res ->
                        when {
                            res.code == 304 && !cachedRaw.isNullOrBlank() -> {
                                return@withContext parseConfig(cachedRaw)
                            }
                            res.isSuccessful -> {
                                val body = res.body?.string().orEmpty()
                                if (body.isNotBlank()) {
                                    prefs.saveCachedConfigUrl(configUrl)
                                    prefs.saveCachedConfigJson(body)
                                    prefs.saveConfigEtag(res.header("ETag"))
                                    return@withContext parseConfig(body)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Fall back to cached config below
                }
            }
            if (!cachedRaw.isNullOrBlank()) {
                parseConfig(cachedRaw)
            } else {
                RemoteAppConfig()
            }
        }

    suspend fun fetchChannels(
        channelsUrl: String,
        forceRefresh: Boolean = false
    ): ChannelCatalog = withContext(Dispatchers.IO) {
        val cacheMatches = prefs.getCachedChannelsUrl() == channelsUrl
        val cachedRaw = prefs.getCachedChannelsJson().takeIf { cacheMatches }
        val shouldSkipNetwork = channelsUrl.isBlank() || channelsUrl.contains("YOUR_GITHUB_USERNAME")
        if (!shouldSkipNetwork) {
            try {
                val reqBuilder = Request.Builder()
                    .url(channelsUrl)
                    .header("User-Agent", AppConfig.USER_AGENT)
                if (forceRefresh) {
                    reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
                } else if (cacheMatches) {
                    prefs.getChannelsEtag()?.takeIf { it.isNotBlank() }?.let {
                        reqBuilder.header("If-None-Match", it)
                    }
                }
                client.newCall(reqBuilder.build()).execute().use { res ->
                    when {
                        res.code == 304 && !cachedRaw.isNullOrBlank() -> {
                            return@withContext parseCatalog(cachedRaw, fromCache = true)
                        }
                        res.isSuccessful -> {
                            val body = res.body?.string().orEmpty()
                            if (body.isNotBlank()) {
                                val parsed = parseCatalog(body, fromCache = false)
                                if (parsed.channels.isNotEmpty()) {
                                    prefs.saveCachedChannelsUrl(channelsUrl)
                                    prefs.saveCachedChannelsJson(body)
                                    prefs.saveChannelsEtag(res.header("ETag"))
                                    return@withContext parsed
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Fall back to cache or demo catalog
            }
        }

        if (!cachedRaw.isNullOrBlank()) {
            val cached = parseCatalog(cachedRaw, fromCache = true, networkOk = false)
            if (cached.channels.isNotEmpty()) return@withContext cached
        }

        buildDemoCatalog().copy(networkOk = false)
    }

    /**
     * Channel ids the server-side audit marked offline (docs/status.json).
     * The URL is derived from the channels URL so status.json always sits next
     * to channels.json, whatever host serves them. Failures never hide
     * anything: without a readable file we simply report "nobody offline".
     * Both the ID-based v2 format and legacy number-based v1 are supported.
     */
    suspend fun fetchOfflineStatus(
        channelsUrl: String,
        forceRefresh: Boolean = false
    ): OfflineStatus = withContext(Dispatchers.IO) {
        val statusUrl = statusUrlFor(channelsUrl)
        if (statusUrl.isBlank()) return@withContext OfflineStatus()

        val cacheMatches = prefs.getCachedStatusUrl() == statusUrl
        val cachedRaw = prefs.getCachedStatusJson().takeIf { cacheMatches }
        try {
            val reqBuilder = Request.Builder()
                .url(statusUrl)
                .header("User-Agent", AppConfig.USER_AGENT)
            if (forceRefresh) {
                reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
            } else if (cacheMatches) {
                prefs.getStatusEtag()?.takeIf { it.isNotBlank() }?.let {
                    reqBuilder.header("If-None-Match", it)
                }
            }
            client.newCall(reqBuilder.build()).execute().use { res ->
                when {
                    res.code == 304 && !cachedRaw.isNullOrBlank() -> {
                        return@withContext parseOfflineStatus(cachedRaw)
                    }
                    res.isSuccessful -> {
                        val body = res.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            prefs.saveCachedStatusUrl(statusUrl)
                            prefs.saveCachedStatusJson(body)
                            prefs.saveStatusEtag(res.header("ETag"))
                            return@withContext parseOfflineStatus(body)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Offline / blocked: fall back to the cached list below.
        }

        if (!cachedRaw.isNullOrBlank()) {
            parseOfflineStatus(cachedRaw)
        } else {
            OfflineStatus()
        }
    }

    /** status.json lives beside channels.json: replace the last path segment. */
    private fun statusUrlFor(channelsUrl: String): String {
        // Placeholder config: never hit the network (same rule as fetchChannels).
        if (channelsUrl.contains("YOUR_GITHUB_USERNAME")) return ""
        if (channelsUrl.isBlank()) return AppConfig.DEFAULT_STATUS_URL
        val cut = channelsUrl.lastIndexOf('/')
        return if (cut < 0) {
            AppConfig.DEFAULT_STATUS_URL
        } else {
            channelsUrl.substring(0, cut + 1) + AppConfig.STATUS_FILE_NAME
        }
    }

    private fun parseOfflineStatus(raw: String): OfflineStatus {
        return try {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("offline") ?: return OfflineStatus()
            val ids = HashSet<String>()
            val numbers = HashSet<Int>()
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                when (item) {
                    is String -> if (item.isNotBlank()) ids.add(item)
                    is Number -> {
                        val number = item.toInt()
                        if (number > 0) numbers.add(number)
                    }
                }
            }
            OfflineStatus(ids, numbers)
        } catch (_: Exception) {
            OfflineStatus()
        }
    }

    private fun parseConfig(raw: String): RemoteAppConfig {
        return try {
            val root = JSONObject(raw)
            val app = root.optJSONObject("app")
            val noticeObj = root.optJSONObject("notice")
            val urls = root.optJSONObject("urls")
            RemoteAppConfig(
                enabled = app?.optBoolean("enabled", true) ?: true,
                disabledMessage = app?.optString("message", "").orEmpty(),
                minVersionCode = app?.optInt("minVersionCode", 1) ?: 1,
                latestVersionCode = app?.optInt("latestVersionCode", 1) ?: 1,
                latestVersionName = app?.optString("latestVersionName", "1.0.0").orEmpty(),
                forceUpdate = app?.optBoolean("forceUpdate", false) ?: false,
                updateUrl = app?.optString("updateUrl", "").orEmpty(),
                updateMessage = app?.optString("updateMessage", "").orEmpty(),
                channelsUrl = urls?.optString("channels", AppConfig.DEFAULT_CHANNELS_URL)
                    ?.takeIf { it.isNotBlank() } ?: AppConfig.DEFAULT_CHANNELS_URL,
                notice = NoticeConfig(
                    enabled = noticeObj?.optBoolean("enabled", false) ?: false,
                    title = noticeObj?.optString("title", "").orEmpty(),
                    message = noticeObj?.optString("message", "").orEmpty(),
                    imageUrl = noticeObj?.optString("imageUrl", "").orEmpty()
                )
            )
        } catch (_: Exception) {
            RemoteAppConfig()
        }
    }

    private fun parseCatalog(
        raw: String,
        fromCache: Boolean,
        networkOk: Boolean = true
    ): ChannelCatalog {
        return try {
            val root = JSONObject(raw)
            val defaultCat = root.optString("defaultCategory", AppConfig.CATEGORY_ALL)
                .ifBlank { AppConfig.CATEGORY_ALL }

            val channelsArr = root.optJSONArray("channels") ?: return ChannelCatalog(networkOk = networkOk)
            val channels = ArrayList<Channel>(channelsArr.length())

            for (i in 0 until channelsArr.length()) {
                val obj = channelsArr.optJSONObject(i) ?: continue
                val url = obj.optString("url", "").trim()
                val name = obj.optString("name", "").trim()
                if (url.isBlank() || name.isBlank()) continue
                val num = obj.optInt("number", i + 1)
                val cat = normalizeCategory(obj.optString("category", "General"))
                val region = obj.optString("region", "International").trim()
                    .ifBlank { "International" }
                val logo = obj.optString("logo", "").trim()
                // Catalogs always ship stable ids; older ones fall back to a
                // number-based id so renaming a channel never breaks saved state.
                val id = obj.optString("id", "").trim()
                    .ifBlank { "ch_${num.toString().padStart(4, '0')}" }
                channels.add(Channel(id, num, name, cat, logo, url, region))
            }

            channels.sortBy { it.number }

            // Keep the fixed category order; never let catalog data add extra chips.
            val categories = AppConfig.FIXED_CATEGORIES.toList()

            ChannelCatalog(
                defaultCategory = if (categories.contains(defaultCat)) defaultCat else AppConfig.CATEGORY_ALL,
                categories = categories,
                channels = channels,
                fromCache = fromCache,
                networkOk = networkOk
            )
        } catch (_: Exception) {
            ChannelCatalog(networkOk = networkOk)
        }
    }

    /** Maps legacy category names from an older catalog onto the fixed set. */
    private fun normalizeCategory(raw: String): String = when (raw.trim()) {
        "Bangladesh", "India", "Pakistan" -> "General"
        "Infotainment" -> "Documentary"
        in AppConfig.FIXED_CATEGORIES -> {
            val trimmed = raw.trim()
            if (trimmed == AppConfig.CATEGORY_ALL) "General" else trimmed
        }
        else -> "Others"
    }

    private fun buildDemoCatalog(): ChannelCatalog {
        val demoChannels = listOf(
            Channel("1_demo_hls_1", 1, "Demo HLS 1", "General", "", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"),
            Channel("2_demo_hls_2", 2, "Demo HLS 2", "News", "", "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"),
            Channel("3_demo_sports", 3, "Demo Sports", "Sports", "", "https://test-streams.mux.dev/test_001/stream.m3u8"),
            Channel("4_demo_movie", 4, "Demo Movie", "Movies", "", "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8"),
            Channel("5_demo_kids", 5, "Demo Kids", "Kids", "", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"),
            Channel("6_demo_bangla_2", 6, "Demo Bangla 2", "General", "", "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_4x3/bipbop_4x3_variant.m3u8"),
            Channel("7_demo_news_2", 7, "Demo News 2", "News", "", "https://test-streams.mux.dev/test_001/stream.m3u8"),
            Channel("8_demo_live_8", 8, "Demo Live 8", "Others", "", "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8")
        )
        return ChannelCatalog(
            defaultCategory = AppConfig.CATEGORY_ALL,
            categories = AppConfig.FIXED_CATEGORIES,
            channels = demoChannels,
            fromCache = true
        )
    }
}
