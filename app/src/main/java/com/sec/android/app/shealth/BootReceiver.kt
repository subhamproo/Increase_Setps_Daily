package com.sec.android.app.shealth

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Reschedules the daily WorkManager job after device reboot or app update,
 * since WorkManager's PeriodicWork survives reboots automatically.
 * This receiver is a safety net to re-enqueue if for any reason it was lost.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (DailyScheduler.isScheduled(context)) {
                // Already enqueued — WorkManager persisted it. Nothing to do.
                return
            }
            // Re-schedule only if the user had previously enabled auto-push
            val prefs = context.getSharedPreferences("fit_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("auto_push_enabled", false)) {
                DailyScheduler.schedule(context)
            }
        }
    }
}
