package com.gfit.health

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

class MainActivity : ComponentActivity() {

    private lateinit var status: TextView
    private lateinit var client: HealthConnectClient
    private var generatedRecords: List<GeneratedRecord>? = null

    // 3-day sensor library — app randomly picks one per Generate press
    private val TEMPLATES = listOf(
        "realme_google_fit_steps_2026-12-07.json",  // 589 records, 22 554 steps
        "realme_google_fit_steps_2026-12-08.json",  // 474 records, 18 235 steps
        "realme_google_fit_steps_2026-12-09.json"   // 230 records,  9 282 steps
    )

    private val requiredPermissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class)
    )

    private val permissionLauncher = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(requiredPermissions))
            status.text = "✓ Permissions granted. Tap Generate."
        else
            status.text = "✗ Denied. Open Health Connect → allow Read + Write steps."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (HealthConnectClient.getSdkStatus(this) != HealthConnectClient.SDK_AVAILABLE) {
            status.text = "Health Connect not available."; return
        }
        client = HealthConnectClient.getOrCreate(this)
        val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        status.text = "Fit · Ready · $today\n" +
                "Library: 3 real sensor days (Dec 7/8/9)\n" +
                "1→Grant  2→Generate  3→Push  4→Verify  5→Delete"
    }

    // ── UI ────────────────────────────────────────────────────────────────────

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 48, 28, 32)
            gravity = Gravity.TOP
        }
        status = TextView(this).apply { textSize = 15f; setPadding(0, 8, 0, 20) }
        for (v in listOf<android.view.View>(
            status,
            btn("1 · Grant Health Connect Access") { requestAccess() },
            btn("2 · Generate Today's Data")        { generateTodayData() },
            btn("3 · Push to Health Connect")       { pushToHealthConnect() },
            btn("4 · Verify Records")               { verifyRecords() },
            btn("5 · Delete MY Today's Records")    { deleteTodayRecords() },
            btn("6 · Schedule Daily Auto-Push 8AM") { scheduleAutoPush() },
            btn("7 · Cancel Auto-Push")             { cancelAutoPush() },
            btn("Open Health Connect") {
                runCatching {
                    startActivity(Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"))
                }.onFailure { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
            }
        )) root.addView(v)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun btn(label: String, onClick: () -> Unit) =
        Button(this).apply { text = label; setOnClickListener { onClick() } }

    // ── 1. Grant ─────────────────────────────────────────────────────────────

    private fun requestAccess() {
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (g.containsAll(requiredPermissions)) status.text = "✓ Already granted."
                else permissionLauncher.launch(requiredPermissions)
            }.onFailure { status.text = "Error: ${it.message}" }
        }
    }

    // ── 2. Generate ───────────────────────────────────────────────────────────

    private data class GeneratedRecord(
        val start: Instant, val end: Instant,
        val startOffset: ZoneOffset, val endOffset: ZoneOffset,
        val steps: Long, val clientId: String
    )

    private fun generateTodayData() {
        lifecycleScope.launch {
            status.text = "Building today's data…"
            runCatching {
                val records = withContext(Dispatchers.IO) { buildTodayRecords() }
                generatedRecords = records
                val total = records.sumOf { it.steps }
                val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                status.text = "✓ $today · ${records.size} records · $total steps\nTap Push to write."
            }.onFailure { status.text = "Generate failed: ${it.javaClass.simpleName}: ${it.message}" }
        }
    }

    private fun buildTodayRecords(): List<GeneratedRecord> {
        val rng   = Random(System.nanoTime())
        val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        val zone  = ZoneId.of("Asia/Kolkata")

        // ── Random target: 10 000 – 12 000 steps ─────────────────────────────
        val targetSteps = 10_000L + rng.nextInt(2_001)

        // ── Random template from 3-day library ───────────────────────────────
        val templateFile = TEMPLATES[rng.nextInt(TEMPLATES.size)]
        val json  = JSONObject(assets.open(templateFile).bufferedReader().use { it.readText() })
        val array = json.getJSONArray("records")
        val templateDate = LocalDate.parse(json.getString("date"))

        data class T(val s: OffsetDateTime, val e: OffsetDateTime, val steps: Long)
        val tmpl = ArrayList<T>(array.length())
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            tmpl += T(
                OffsetDateTime.parse(o.getString("start_time")),
                OffsetDateTime.parse(o.getString("end_time")),
                o.getLong("steps")
            )
        }

        // ── Date shift: template date → today ────────────────────────────────
        val dayShiftSec = ChronoUnit.SECONDS.between(
            templateDate.atStartOfDay(zone),
            today.atStartOfDay(zone)
        )

        // ── ±45 min random daily jitter (uniform across all records) ─────────
        val jitterSec = (rng.nextInt(5401) - 2700).toLong()
        val totalShift = dayShiftSec + jitterSec

        // ── Filter to records that fall within today and are in the past ──────
        // HC hard-rejects future timestamps. Dec 7/8 span 24 h so there are
        // always past records available. Dec 9 ends at 15:19 so the same logic
        // also covers it (earlier pullback if opened before the template window).
        val todayMidnight = today.atStartOfDay(zone).toInstant()
        val cutoff        = Instant.now().minusSeconds(120) // 2 min buffer before now

        // Apply shift and keep only records within today and already in the past
        data class Shifted(
            val s: Instant, val e: Instant,
            val sOff: ZoneOffset, val eOff: ZoneOffset,
            val steps: Long
        )

        fun applyShift(shiftSec: Long): List<Shifted> = tmpl.map { t ->
            Shifted(
                t.s.toInstant().plusSeconds(shiftSec),
                t.e.toInstant().plusSeconds(shiftSec),
                t.s.offset, t.e.offset, t.steps
            )
        }.filter { it.s >= todayMidnight && it.s < cutoff }

        var pastRecords = applyShift(totalShift)

        // If jitter pushed records before midnight (rare with Dec 7/8), retry with 0 jitter
        if (pastRecords.size < 20) {
            pastRecords = applyShift(dayShiftSec)
        }

        // Absolute fallback: shift last record to end at cutoff, use whatever fits today
        if (pastRecords.size < 5) {
            val lastEnd = tmpl.last().e.toInstant().plusSeconds(dayShiftSec)
            val pullback = if (lastEnd > cutoff) ChronoUnit.SECONDS.between(cutoff, lastEnd) else 0L
            pastRecords = applyShift(dayShiftSec - pullback)
        }

        // If still empty (shouldn't happen), use first 10 records placed in early morning
        val records = pastRecords.ifEmpty {
            val earlyOffset = dayShiftSec - ChronoUnit.SECONDS.between(
                todayMidnight, tmpl.first().s.toInstant().plusSeconds(dayShiftSec)
            )
            applyShift(earlyOffset).take(10).ifEmpty {
                listOf(Shifted(todayMidnight.plusSeconds(60),
                               todayMidnight.plusSeconds(120),
                               tmpl.first().s.offset, tmpl.first().e.offset, targetSteps))
            }
        }

        // ── Scale steps proportionally to target ──────────────────────────────
        val filteredTotal = records.sumOf { it.steps }.coerceAtLeast(1L)
        val scale         = targetSteps.toDouble() / filteredTotal
        val token         = System.nanoTime()

        var assigned = 0L
        val result = ArrayList<GeneratedRecord>(records.size)
        records.forEachIndexed { idx, r ->
            val scaledSteps = if (idx == records.lastIndex)
                (targetSteps - assigned).coerceAtLeast(1L)
            else
                (r.steps * scale).toLong().coerceAtLeast(1L).also { assigned += it }
            val id = "fit-$today-" + sha256("$token|$idx|${r.s}|$scaledSteps").take(36)
            result += GeneratedRecord(r.s, r.e, r.sOff, r.eOff, scaledSteps, id)
        }
        return result
    }

    // ── 3. Push ───────────────────────────────────────────────────────────────

    private fun pushToHealthConnect() {
        val records = generatedRecords ?: run {
            status.text = "Nothing to push — tap Generate first."; return
        }
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (!g.containsAll(requiredPermissions)) {
                    status.text = "Grant permissions first."
                    permissionLauncher.launch(requiredPermissions); return@launch
                }
                status.text = "Pushing ${records.size} records…"
                var inserted = 0

                // Real sensor data shows ~0.63–0.70 m per step.
                // Use 0.65 m base → 10 000 steps ≈ 6.5 km (matches user expectation of 6-7 km).
                // Small per-record ±5 % variation keeps it looking natural.
                val strideRng = Random(System.nanoTime())

                records.chunked(50).forEach { chunk ->
                    // Build step + distance records together so HC always sees consistent data
                    val stepRecords = chunk.map { r ->
                        StepsRecord(
                            count = r.steps, startTime = r.start, endTime = r.end,
                            startZoneOffset = r.startOffset, endZoneOffset = r.endOffset,
                            metadata = Metadata.autoRecorded(
                                device = Device(manufacturer = "realme", model = "RMX5061",
                                                type = Device.TYPE_PHONE),
                                clientRecordId = r.clientId, clientRecordVersion = 1L
                            )
                        )
                    }
                    val distRecords = chunk.map { r ->
                        // stride 0.6175 – 0.6825 m (±5 % around 0.65 m)
                        val stride = 0.65 * (0.95 + strideRng.nextDouble() * 0.10)
                        val meters = r.steps * stride
                        DistanceRecord(
                            distance = Length.meters(meters),
                            startTime = r.start, endTime = r.end,
                            startZoneOffset = r.startOffset, endZoneOffset = r.endOffset,
                            metadata = Metadata.autoRecorded(
                                device = Device(manufacturer = "realme", model = "RMX5061",
                                                type = Device.TYPE_PHONE),
                                clientRecordId = "d-${r.clientId}", clientRecordVersion = 1L
                            )
                        )
                    }
                    client.insertRecords(stepRecords + distRecords)
                    inserted += chunk.size
                    status.text = "Pushing… $inserted / ${records.size}"
                }
                val total = records.sumOf { it.steps }
                val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                status.text = "✓ Done · $today\n${records.size} records · $total steps\nShows as 'Fit' in Health Connect."
            }.onFailure { status.text = "Push failed: ${it.javaClass.simpleName}: ${it.message}" }
        }
    }

    // ── 4. Verify ─────────────────────────────────────────────────────────────

    private fun verifyRecords() {
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (!g.containsAll(requiredPermissions)) {
                    status.text = "Grant permissions first."; return@launch
                }
                val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                val zone  = ZoneId.of("Asia/Kolkata")
                val start = today.atStartOfDay(zone).toInstant()
                val end   = today.plusDays(1).atStartOfDay(zone).toInstant()
                val filter = TimeRangeFilter.between(start, end)

                // Read steps
                val stepResp = client.readRecords(ReadRecordsRequest(StepsRecord::class, filter))
                val ownSteps    = stepResp.records.filter { it.metadata.dataOrigin.packageName == packageName }
                val ownStepSum  = ownSteps.sumOf { it.count }
                val allStepSum  = stepResp.records.sumOf { it.count }

                // Read distance (now we have READ_DISTANCE permission)
                val distResp = client.readRecords(ReadRecordsRequest(DistanceRecord::class, filter))
                val ownDist    = distResp.records.filter { it.metadata.dataOrigin.packageName == packageName }
                val ownDistKm  = ownDist.sumOf { it.distance.inMeters } / 1000.0
                val allDistKm  = distResp.records.sumOf { it.distance.inMeters } / 1000.0

                val sources = stepResp.records
                    .groupBy { it.metadata.dataOrigin.packageName }
                    .entries.joinToString("\n") { (pkg, recs) ->
                        "  ${pkg.substringAfterLast('.')}: ${recs.sumOf { it.count }} steps"
                    }

                status.text = "Verify · $today\n" +
                        "Fit (this app): ${ownSteps.size} records · $ownStepSum steps · ${"%.2f".format(ownDistKm)} km\n" +
                        "All sources: $allStepSum steps · ${"%.2f".format(allDistKm)} km\n\n" +
                        "Sources:\n$sources"
            }.onFailure { status.text = "Verify failed: ${it.message}" }
        }
    }

    // ── 5. Delete today's OWN records (steps + distance) ─────────────────────

    private fun deleteTodayRecords() {
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (!g.containsAll(requiredPermissions)) {
                    status.text = "Grant permissions first."; return@launch
                }
                val today  = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                val zone   = ZoneId.of("Asia/Kolkata")
                val start  = today.atStartOfDay(zone).toInstant()
                val end    = today.plusDays(1).atStartOfDay(zone).toInstant()
                val filter = TimeRangeFilter.between(start, end)

                // Count what's ours before deleting
                val stepResp = client.readRecords(ReadRecordsRequest(StepsRecord::class, filter))
                val distResp = client.readRecords(ReadRecordsRequest(DistanceRecord::class, filter))
                val ownSteps = stepResp.records.filter { it.metadata.dataOrigin.packageName == packageName }
                val ownDist  = distResp.records.filter { it.metadata.dataOrigin.packageName == packageName }

                if (ownSteps.isEmpty() && ownDist.isEmpty()) {
                    status.text = "No Fit records for $today to delete."; return@launch
                }

                // Delete BOTH step records AND distance records
                client.deleteRecords(StepsRecord::class, filter)
                client.deleteRecords(DistanceRecord::class, filter)

                status.text = "✓ Deleted for $today:\n" +
                        "  ${ownSteps.size} step records\n" +
                        "  ${ownDist.size} distance records\n\n" +
                        "Generate + Push again for a fresh push."
            }.onFailure { status.text = "Delete failed: ${it.message}" }
        }
    }

    // ── 6. Schedule auto-push ─────────────────────────────────────────────────

    private fun scheduleAutoPush() {
        // Request notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
        DailyScheduler.schedule(this)
        // Persist the user's preference so BootReceiver can re-schedule after reboot
        getSharedPreferences("fit_prefs", MODE_PRIVATE)
            .edit().putBoolean("auto_push_enabled", true).apply()
        status.text = "✓ Daily auto-push scheduled!\n" +
                DailyScheduler.nextRunDescription(this) + "\n\n" +
                "Every day at 08:00 IST the app will auto-generate\n" +
                "10,000–12,000 steps and push to Health Connect.\n" +
                "You'll get a notification when it's done."
    }

    // ── 7. Cancel auto-push ───────────────────────────────────────────────────

    private fun cancelAutoPush() {
        DailyScheduler.cancel(this)
        getSharedPreferences("fit_prefs", MODE_PRIVATE)
            .edit().putBoolean("auto_push_enabled", false).apply()
        status.text = "Auto-push cancelled. Use buttons 2+3 to push manually."
    }

    // ── Util ──────────────────────────────────────────────────────────────────

    private fun sha256(v: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(v.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
