package com.sec.android.app.shealth

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Random

class DailyStepWorker(
    private val ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    companion object {
        private const val CHANNEL_ID = "fit_auto_channel"
        private const val NOTIF_ID   = 2001

        private val TEMPLATES = listOf(
            "realme_google_fit_steps_2026-12-07.json",
            "realme_google_fit_steps_2026-12-08.json",
            "realme_google_fit_steps_2026-12-09.json"
        )

        private val REQUIRED_PERMISSIONS = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getWritePermission(StepsRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            HealthPermission.getWritePermission(DistanceRecord::class)
        )
    }

    override suspend fun doWork(): Result {
        return try {
            // Health Connect must be available
            if (HealthConnectClient.getSdkStatus(ctx) != HealthConnectClient.SDK_AVAILABLE) {
                notify("Fit Auto-Push skipped", "Health Connect not available on this device.")
                return Result.failure()
            }

            val client = HealthConnectClient.getOrCreate(ctx)

            // Check permissions — user must have granted them in the main app first
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.containsAll(REQUIRED_PERMISSIONS)) {
                notify(
                    "Fit: Permissions needed",
                    "Open Fit app → Grant Health Connect Access, then auto-push will work."
                )
                return Result.failure()
            }

            // Build today's records (10 000 – 12 000 steps)
            val records = withContext(Dispatchers.IO) { buildRecords() }

            val strideRng = Random(System.nanoTime())

            records.chunked(50).forEach { chunk ->
                val stepRecords = chunk.map { r ->
                    StepsRecord(
                        count = r.steps, startTime = r.start, endTime = r.end,
                        startZoneOffset = r.startOffset, endZoneOffset = r.endOffset,
                        metadata = Metadata.autoRecorded(
                            device = Device(manufacturer = "samsung", model = "SM-S918B",
                                            type = Device.TYPE_PHONE),
                            clientRecordId = r.clientId, clientRecordVersion = 1L
                        )
                    )
                }
                val distRecords = chunk.map { r ->
                    val stride  = 0.65 * (0.95 + strideRng.nextDouble() * 0.10)
                    val meters  = r.steps * stride
                    DistanceRecord(
                        distance = Length.meters(meters),
                        startTime = r.start, endTime = r.end,
                        startZoneOffset = r.startOffset, endZoneOffset = r.endOffset,
                        metadata = Metadata.autoRecorded(
                            device = Device(manufacturer = "samsung", model = "SM-S918B",
                                            type = Device.TYPE_PHONE),
                            clientRecordId = "d-${r.clientId}", clientRecordVersion = 1L
                        )
                    )
                }
                client.insertRecords(stepRecords + distRecords)
            }

            val total = records.sumOf { it.steps }
            val km    = "%.1f".format(total * 0.65 / 1000.0)
            val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
            notify(
                "✓ Fit: $total steps pushed",
                "$today · ~$km km · ${records.size} records in Health Connect"
            )
            Result.success()

        } catch (e: Exception) {
            notify("Fit Auto-Push failed", e.javaClass.simpleName + ": " + (e.message ?: "unknown"))
            Result.retry()   // WorkManager will retry with backoff
        }
    }

    // ── Build records (10 000 – 12 000 steps) ────────────────────────────────

    private data class Rec(
        val start: Instant, val end: Instant,
        val startOffset: ZoneOffset, val endOffset: ZoneOffset,
        val steps: Long, val clientId: String
    )

    private fun buildRecords(): List<Rec> {
        val rng          = Random(System.nanoTime())
        val today        = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        val zone         = ZoneId.of("Asia/Kolkata")
        val targetSteps  = 10_000L + rng.nextInt(2_001)

        val file  = TEMPLATES[rng.nextInt(TEMPLATES.size)]
        val json  = JSONObject(ctx.assets.open(file).bufferedReader().use { it.readText() })
        val array = json.getJSONArray("records")
        val templateDate = LocalDate.parse(json.getString("date"))

        data class T(val s: OffsetDateTime, val e: OffsetDateTime, val steps: Long)
        val tmpl = ArrayList<T>(array.length())
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            tmpl += T(OffsetDateTime.parse(o.getString("start_time")),
                      OffsetDateTime.parse(o.getString("end_time")),
                      o.getLong("steps"))
        }

        val dayShiftSec = ChronoUnit.SECONDS.between(
            templateDate.atStartOfDay(zone), today.atStartOfDay(zone))
        val jitterSec   = (rng.nextInt(5401) - 2700).toLong()

        val todayMidnight = today.atStartOfDay(zone).toInstant()
        val cutoff        = Instant.now().minusSeconds(120)
        val availableSec  = ChronoUnit.SECONDS.between(todayMidnight, cutoff).coerceAtLeast(1800L)

        val firstTmpl   = tmpl.first().s.toInstant()
        val tmplSpanSec = ChronoUnit.SECONDS.between(firstTmpl, tmpl.last().e.toInstant())
                              .coerceAtLeast(1L)

        val naturalFirst = firstTmpl.plusSeconds(dayShiftSec + jitterSec)
        val naturalLast  = tmpl.last().e.toInstant().plusSeconds(dayShiftSec + jitterSec)

        val (baseInstant, timeCompression) = when {
            naturalFirst >= todayMidnight && naturalLast <= cutoff ->
                Pair(naturalFirst, 1.0)
            tmplSpanSec <= availableSec ->
                Pair(todayMidnight.plusSeconds(availableSec / 10), 1.0)
            else -> {
                val compress = availableSec.toDouble() / tmplSpanSec.toDouble()
                Pair(todayMidnight.plusSeconds(availableSec / 20), compress)
            }
        }

        val stepScale = targetSteps.toDouble() / tmpl.sumOf { it.steps }.coerceAtLeast(1L)
        val token = System.nanoTime()
        var assigned = 0L

        return tmpl.mapIndexed { idx, t ->
            val relStartSec = ChronoUnit.SECONDS.between(firstTmpl, t.s.toInstant())
            val relEndSec   = ChronoUnit.SECONDS.between(firstTmpl, t.e.toInstant())

            val ns = baseInstant.plusSeconds((relStartSec * timeCompression).toLong())
                         .coerceIn(todayMidnight, cutoff.minusSeconds(2))
            val ne = baseInstant.plusSeconds((relEndSec   * timeCompression).toLong())
                         .coerceAtMost(cutoff)
                         .let { if (it <= ns) ns.plusSeconds(1) else it }

            val sc = if (idx == tmpl.lastIndex) (targetSteps - assigned).coerceAtLeast(1L)
                     else (t.steps * stepScale).toLong().coerceAtLeast(1L).also { assigned += it }
            val id = "auto-$today-" + sha256("$token|$idx|$ns|$sc").take(36)
            Rec(ns, ne, t.s.offset, t.e.offset, sc, id)
        }
    }

    // ── Notification ──────────────────────────────────────────────────────────

    private fun notify(title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Fit Daily Auto-Push",
                                    NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setAutoCancel(true)
            .build()
        try { nm.notify(NOTIF_ID, n) } catch (_: SecurityException) { /* notif permission not granted */ }
    }

    private fun sha256(v: String) =
        MessageDigest.getInstance("SHA-256")
            .digest(v.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
