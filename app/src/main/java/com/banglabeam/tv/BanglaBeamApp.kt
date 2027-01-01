package com.banglabeam.tv

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.banglabeam.tv.core.PrefsManager
import java.io.File

/**
 * Application entry point.
 *
 * Provides the singleton Coil [ImageLoader] with an explicit disk cache so channel
 * logos, once downloaded, keep rendering while the device is offline.
 */
class BanglaBeamApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        // Restore saved language if AppCompat has no stored locale yet (e.g. after upgrade or API <= 32).
        if (AppCompatDelegate.getApplicationLocales().isEmpty) {
            val savedTag = PrefsManager(this).getLanguageTag()
            if (savedTag != "en") {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(savedTag))
            }
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.20)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                // Kept outside of the generic http cache so logos survive cache trims.
                .directory(File(cacheDir, "logo_cache"))
                .maxSizeBytes(LOGO_CACHE_BYTES)
                .build()
        }
        .crossfade(true)
        .build()

    private companion object {
        const val LOGO_CACHE_BYTES = 128L * 1024L * 1024L
    }
}
