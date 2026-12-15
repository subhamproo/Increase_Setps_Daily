package com.sec.android.app.shealth

import android.content.Context
import androidx.work.*
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object DailyScheduler {

    private const val WORK_NAME = "fit_daily_auto_push"
    private val ZONE = ZoneId.of("Asia/Kolkata")

    /** Schedule (or reschedule) the daily 8 AM auto-push. Idempotent — safe to call multiple times. */
    fun schedule(context: Context) {
        val now    = ZonedDateTime.now(ZONE)
        var target = now.toLocalDate().atTime(LocalTime.of(8, 0)).atZone(ZONE)
        // If 8 AM already passed today, aim for tomorrow
        if (!now.isBefore(target)) target = target.plusDays(1)

        val delayMs = Duration.between(now, target).toMillis().coerceAtLeast(0L)

        val request = PeriodicWorkRequestBuilder<DailyStepWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,   // reschedule with new delay if already set
            request
        )
    }

    fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)

    /** Check via SharedPreferences instead of ListenableFuture (avoids Guava dependency). */
    fun isScheduled(context: Context): Boolean =
        context.getSharedPreferences("fit_prefs", Context.MODE_PRIVATE)
            .getBoolean("auto_push_enabled", false)

    /** Human-readable string of when the next run is targeted. */
    fun nextRunDescription(context: Context): String {
        val now    = ZonedDateTime.now(ZONE)
        var target = now.toLocalDate().atTime(LocalTime.of(8, 0)).atZone(ZONE)
        if (!now.isBefore(target)) target = target.plusDays(1)
        val hours  = Duration.between(now, target).toHours()
        return "Next auto-push: tomorrow at 08:00 IST (~${hours}h from now)"
    }
}
