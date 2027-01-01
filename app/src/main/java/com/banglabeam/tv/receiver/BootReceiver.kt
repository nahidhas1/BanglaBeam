package com.banglabeam.tv.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.banglabeam.tv.core.PrefsManager
import com.banglabeam.tv.ui.MainActivity

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = PrefsManager(context)
        if (!prefs.isAutoBootEnabled()) return
        try {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(launchIntent)
        } catch (_: Exception) {
            // Android 10+ may restrict background activity launches on some devices
        }
    }
}
