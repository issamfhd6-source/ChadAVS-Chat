package com.chadavs.chat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences("chadavs_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("bg_sync_enabled", true)) {
                BackgroundSyncService.start(context)
            }
        }
    }
}

