package com.banglabeam.tv.data

import com.banglabeam.tv.AppConfig

data class Channel(
    val id: String,
    val number: Int,
    val name: String,
    val category: String,
    val logo: String,
    val url: String,
    val region: String = "International"
)

/** Region order inside every category: Bangladesh, India, Pakistan, International. */
object RegionOrder {
    fun rank(region: String): Int = when (region.trim().lowercase()) {
        "bangladesh" -> 0
        "india", "indian" -> 1
        "pakistan" -> 2
        else -> 3
    }
}

data class ChannelCatalog(
    val defaultCategory: String = AppConfig.CATEGORY_ALL,
    val categories: List<String> = listOf(AppConfig.CATEGORY_ALL),
    val channels: List<Channel> = emptyList(),
    val fromCache: Boolean = false,
    val networkOk: Boolean = true
)

/**
 * Offline marks from status.json. Version 2 uses stable channel [ids]; version 1
 * used channel [numbers], which are still understood for older cached/hosted files.
 */
data class OfflineStatus(
    val ids: Set<String> = emptySet(),
    val numbers: Set<Int> = emptySet()
) {
    val isEmpty: Boolean get() = ids.isEmpty() && numbers.isEmpty()
}

data class NoticeConfig(
    val enabled: Boolean = false,
    val title: String = "",
    val message: String = "",
    val imageUrl: String = ""
)

data class RemoteAppConfig(
    val enabled: Boolean = true,
    val disabledMessage: String = "",
    val minVersionCode: Int = 1,
    val latestVersionCode: Int = 1,
    val latestVersionName: String = "1.0.0",
    val forceUpdate: Boolean = false,
    val updateUrl: String = "",
    val updateMessage: String = "",
    val channelsUrl: String = AppConfig.DEFAULT_CHANNELS_URL,
    val notice: NoticeConfig = NoticeConfig()
)
