package com.banglabeam.tv.core

import android.content.Context
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

object NetworkModule {
    @Volatile
    private var clientInstance: OkHttpClient? = null

    fun getClient(context: Context): OkHttpClient {
        return clientInstance ?: synchronized(this) {
            clientInstance ?: buildClient(context.applicationContext).also {
                clientInstance = it
            }
        }
    }

    private fun buildClient(appContext: Context): OkHttpClient {
        val cacheDir = File(appContext.cacheDir, "http_cache")
        val cache = Cache(cacheDir, 10L * 1024L * 1024L) // 10 MB cache
        return OkHttpClient.Builder()
            .cache(cache)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
