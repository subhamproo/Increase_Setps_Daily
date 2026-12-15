package com.sec.android.app.shealth

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.units.Energy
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
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Random

class MainActivity : ComponentActivity() {

    // ═══════════════════════════════════════════════════════════════════════════
    //  DESIGN TOKENS
    // ═══════════════════════════════════════════════════════════════════════════
    private val C_BG       = Color.parseColor("#06090F")
    private val C_SURFACE  = Color.parseColor("#0D1421")
    private val C_SURFACE2 = Color.parseColor("#111827")
    private val C_BLUE     = Color.parseColor("#4B9EFF")
    private val C_TEAL     = Color.parseColor("#00D4B8")
    private val C_SUCCESS  = Color.parseColor("#22C55E")
    private val C_ERROR    = Color.parseColor("#F87171")
    private val C_TEXT1    = Color.parseColor("#EDF2FF")
    private val C_TEXT2    = Color.parseColor("#5B7399")
    private val C_TRACK    = Color.parseColor("#0E1E35")
    private val C_BORDER   = Color.parseColor("#162032")

    // ═══════════════════════════════════════════════════════════════════════════
    //  BACKEND STATE  (untouched from working version)
    // ═══════════════════════════════════════════════════════════════════════════
    private lateinit var status: TextView
    private lateinit var client: HealthConnectClient
    private var generatedRecords: List<GeneratedRecord>? = null
    private var generatedTemplateFile: String = "realme_google_fit_steps_2026-12-09.json"

    private val TEMPLATES = listOf(
        "realme_google_fit_steps_2026-12-07.json",
        "realme_google_fit_steps_2026-12-08.json",
        "realme_google_fit_steps_2026-12-09.json"
    )

    private val CAL_TEMPLATES = mapOf(
        "realme_google_fit_steps_2026-12-07.json" to "realme_calories_2026-12-07.json",
        "realme_google_fit_steps_2026-12-08.json" to "realme_calories_2026-12-08.json",
        "realme_google_fit_steps_2026-12-09.json" to "realme_calories_2026-12-09.json"
    )

    private val requiredPermissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class)
    )

    private val permissionLauncher = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(requiredPermissions))
            setStatus("✓ Permissions granted. Tap Generate.", C_SUCCESS)
        else
            setStatus("✗ Denied. Open Health Connect → allow all permissions.", C_ERROR)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  UI REFS  (populated in buildUi)
    // ═══════════════════════════════════════════════════════════════════════════
    private var ringView:    StepRingView? = null
    private var tvSteps:     TextView?     = null
    private var tvKm:        TextView?     = null
    private var tvRecs:      TextView?     = null
    private var tvAutoChip:  TextView?     = null

    // display state mirrored into the ring / stat cards
    private var dSteps = 0L
    private var dKm    = 0.0
    private var dRecs  = 0

    // ═══════════════════════════════════════════════════════════════════════════
    //  LIFECYCLE
    // ═══════════════════════════════════════════════════════════════════════════
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor  = C_BG
        window.navigationBarColor = C_BG
        buildUi()

        if (HealthConnectClient.getSdkStatus(this) != HealthConnectClient.SDK_AVAILABLE) {
            setStatus("Health Connect not available on this device.", C_ERROR); return
        }
        client = HealthConnectClient.getOrCreate(this)
        val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        setStatus("Ready · ${today.format(DateTimeFormatter.ofPattern("MMM d"))}", C_TEXT2)

        val prefs = getSharedPreferences("fit_prefs", MODE_PRIVATE)
        refreshAutoChip(prefs.getBoolean("auto_push_enabled", false))
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  UI  BUILD
    // ═══════════════════════════════════════════════════════════════════════════
    private fun px(dp: Float) = (dp * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(C_BG)
            isVerticalScrollBarEnabled = false
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20f), px(20f), px(20f), px(40f))
        }

        root.addView(headerView())
        root.addView(gap(px(24f)))
        root.addView(heroCard())
        root.addView(gap(px(16f)))
        root.addView(statsRow())
        root.addView(gap(px(20f)))
        root.addView(sectionLabel("DAILY ACTIONS"))
        root.addView(gap(px(10f)))
        root.addView(grantButton())
        root.addView(gap(px(10f)))
        root.addView(generateButton())
        root.addView(gap(px(10f)))
        root.addView(pushButton())
        root.addView(gap(px(20f)))
        root.addView(sectionLabel("MANAGE"))
        root.addView(gap(px(10f)))
        root.addView(manageRow())
        root.addView(gap(px(10f)))
        root.addView(exportCsvButton())
        root.addView(gap(px(20f)))
        root.addView(automationCard())
        root.addView(gap(px(24f)))
        root.addView(footerButton())

        scroll.addView(root)
        setContentView(scroll)
    }

    // ── Header ────────────────────────────────────────────────────────────────
    private fun headerView(): View {
        val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val lCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        // "FIT" with gradient effect via SpannableString + shader trick
        val titleTv = TextView(this).apply {
            text = "FIT"
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(C_TEXT1)
            letterSpacing = 0.12f
        }
        val dateTv = TextView(this).apply {
            text = today.format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))
            textSize = 13f
            setTextColor(C_TEXT2)
            setPadding(0, px(3f), 0, 0)
        }
        // Live dot
        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(px(9f), px(9f))
            background = oval(C_SUCCESS)
        }
        lCol.addView(titleTv); lCol.addView(dateTv)
        row.addView(lCol); row.addView(dot)
        return row
    }

    // ── Hero card  ─────────────────────────────────────────────────────────────
    private fun heroCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(px(28f), px(36f), px(28f), px(28f))
            background = roundedRect(C_SURFACE, px(24f).toFloat(), C_BORDER, px(1f))
        }

        ringView = StepRingView(this).apply {
            layoutParams = LinearLayout.LayoutParams(px(220f), px(220f))
        }
        card.addView(ringView)
        card.addView(gap(px(20f)))

        // Status text
        status = TextView(this).apply {
            textSize = 13f
            setTextColor(C_TEXT2)
            gravity = Gravity.CENTER
        }
        card.addView(status)
        card.addView(gap(px(8f)))

        // Auto chip
        tvAutoChip = TextView(this).apply {
            text = "⏰  Auto-push OFF"
            textSize = 11f
            setTextColor(C_TEXT2)
            gravity = Gravity.CENTER
            setPadding(px(10f), px(4f), px(10f), px(4f))
            background = roundedRect(C_TRACK, px(20f).toFloat(), C_BORDER, px(1f))
        }
        card.addView(tvAutoChip)

        return card
    }

    // ── Stats row ─────────────────────────────────────────────────────────────
    private fun statsRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun stat(label: String, ref: (TextView) -> Unit): View {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(px(12f), px(16f), px(12f), px(16f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also {
                    it.marginStart = px(4f); it.marginEnd = px(4f)
                }
                background = roundedRect(C_SURFACE, px(14f).toFloat(), C_BORDER, px(1f))
            }
            val num = TextView(this).apply {
                text = "—"; textSize = 20f; gravity = Gravity.CENTER
                setTextColor(C_TEXT1)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val lbl = TextView(this).apply {
                text = label; textSize = 11f; gravity = Gravity.CENTER
                setTextColor(C_TEXT2); setPadding(0, px(4f), 0, 0)
            }
            ref(num); card.addView(num); card.addView(lbl)
            return card
        }
        row.addView(stat("Steps")    { tvSteps = it })
        row.addView(stat("Distance") { tvKm    = it })
        row.addView(stat("Records")  { tvRecs  = it })
        return row
    }

    // ── Section label ─────────────────────────────────────────────────────────
    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text; textSize = 11f
        setTextColor(C_TEXT2); letterSpacing = 0.12f
    }

    // ── Action buttons ────────────────────────────────────────────────────────
    private fun grantButton() = outlineBtn("Grant Health Connect Access", C_BLUE)   { requestAccess() }
    private fun generateButton() = surfaceBtn("⚡  Generate Today's Data")           { generateTodayData() }
    private fun pushButton()     = gradientBtn("→  Push to Health Connect")          { pushToHealthConnect() }

    private fun manageRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun halfBtn(label: String, tint: Int, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; textSize = 13f
            setTextColor(tint)
            layoutParams = LinearLayout.LayoutParams(0, px(48f), 1f).also {
                it.marginStart = px(4f); it.marginEnd = px(4f)
            }
            background = roundedRect(C_SURFACE, px(12f).toFloat(),
                Color.argb(80, Color.red(tint), Color.green(tint), Color.blue(tint)), px(1f))
            setOnClickListener { onClick() }
        }
        row.addView(halfBtn("Verify",       C_TEAL)    { verifyRecords() })
        row.addView(halfBtn("Delete Today", C_ERROR)   { deleteTodayRecords() })
        return row
    }

    // ── Export CSV ────────────────────────────────────────────────────────────
    private fun exportCsvButton() = Button(this).apply {
        text = "⬇  Export Today's HC Data (CSV)"
        isAllCaps = false; textSize = 14f
        setTextColor(C_TEAL)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(52f))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = px(14f).toFloat()
            setColor(C_SURFACE)
            setStroke(px(1f), Color.argb(80, Color.red(C_TEAL), Color.green(C_TEAL), Color.blue(C_TEAL)))
        }
        setOnClickListener { exportTodayToCSV() }
    }

    // ── Automation card ───────────────────────────────────────────────────────
    private fun automationCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20f), px(20f), px(20f), px(20f))
            background = roundedRect(C_SURFACE, px(18f).toFloat(), C_BORDER, px(1f))
        }
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, px(8f))
        }
        val hdrTitle = TextView(this).apply {
            text = "Daily Automation"
            textSize = 15f; setTextColor(C_TEXT1)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val hdrTime = TextView(this).apply {
            text = "08:00 IST"; textSize = 12f; setTextColor(C_BLUE)
        }
        hdr.addView(hdrTitle); hdr.addView(hdrTime)

        val desc = TextView(this).apply {
            text = "Automatically generates 10,000–12,000 steps and pushes to Health Connect every morning. You'll get a notification when done."
            textSize = 12f; setTextColor(C_TEXT2); setLineSpacing(px(2f).toFloat(), 1f)
            setPadding(0, 0, 0, px(16f))
        }

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val schedBtn = Button(this).apply {
            text = "Schedule"; isAllCaps = false; textSize = 14f
            setTextColor(Color.parseColor("#06090F"))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, px(44f), 1f).also { it.marginEnd = px(6f) }
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(C_BLUE, C_TEAL)).apply { cornerRadius = px(10f).toFloat() }
            setOnClickListener { scheduleAutoPush() }
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"; isAllCaps = false; textSize = 14f; setTextColor(C_TEXT2)
            layoutParams = LinearLayout.LayoutParams(0, px(44f), 1f).also { it.marginStart = px(6f) }
            background = roundedRect(C_SURFACE2, px(10f).toFloat(), C_BORDER, px(1f))
            setOnClickListener { cancelAutoPush() }
        }
        btnRow.addView(schedBtn); btnRow.addView(cancelBtn)

        card.addView(hdr); card.addView(desc); card.addView(btnRow)
        return card
    }

    // ── Footer ────────────────────────────────────────────────────────────────
    private fun footerButton() = Button(this).apply {
        text = "Open Health Connect  ↗"
        isAllCaps = false; textSize = 13f; setTextColor(C_BLUE); background = null
        gravity = Gravity.CENTER
        setOnClickListener {
            runCatching { startActivity(Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS")) }
                .onFailure { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  UI HELPERS
    // ═══════════════════════════════════════════════════════════════════════════
    private fun gap(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h)
    }

    private fun roundedRect(fill: Int, radius: Float, strokeColor: Int, strokeWidth: Int) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE; cornerRadius = radius
            setColor(fill); setStroke(strokeWidth, strokeColor)
        }

    private fun oval(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(color)
    }

    private fun outlineBtn(label: String, tint: Int, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 15f; setTextColor(tint)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(52f))
        background = roundedRect(Color.TRANSPARENT, px(14f).toFloat(), tint, px(1f))
        setOnClickListener { onClick() }
    }

    private fun surfaceBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 15f; setTextColor(C_TEXT1)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(52f))
        background = roundedRect(C_SURFACE2, px(14f).toFloat(), C_BORDER, px(1f))
        setOnClickListener { onClick() }
    }

    private fun gradientBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 16f
        setTextColor(Color.parseColor("#06090F"))
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(56f))
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(C_BLUE, C_TEAL)).apply { cornerRadius = px(16f).toFloat() }
        setOnClickListener { onClick() }
    }

    // ── Status helper: updates text in hero card ───────────────────────────────
    private fun setStatus(text: String, color: Int = C_TEXT2) {
        status.text = text; status.setTextColor(color)
    }

    // ── Display update: ring + stat cards ─────────────────────────────────────
    private fun updateDisplay(steps: Long = dSteps, km: Double = dKm, recs: Int = dRecs) {
        dSteps = steps; dKm = km; dRecs = recs
        ringView?.steps      = steps
        ringView?.distanceKm = km
        tvSteps?.text = if (steps > 0) "%,d".format(steps)   else "—"
        tvKm?.text    = if (km    > 0) "${"%.1f".format(km)} km" else "—"
        tvRecs?.text  = if (recs  > 0) recs.toString()        else "—"
    }

    private fun refreshAutoChip(enabled: Boolean) {
        tvAutoChip?.text = if (enabled) "⏰  Auto-push ON · 08:00 IST" else "⏰  Auto-push OFF"
        tvAutoChip?.setTextColor(if (enabled) C_SUCCESS else C_TEXT2)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  STEP RING  (custom canvas view)
    // ═══════════════════════════════════════════════════════════════════════════
    inner class StepRingView(ctx: Context) : View(ctx) {

        var steps: Long = 0L
            set(v) { field = v; invalidate() }
        var distanceKm: Double = 0.0
            set(v) { field = v; invalidate() }

        private val d = ctx.resources.displayMetrics.density
        private fun dp(v: Float) = v * d

        private val trackP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = dp(14f)
            color = C_TRACK; strokeCap = Paint.Cap.ROUND
        }
        private val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = dp(14f); strokeCap = Paint.Cap.ROUND
        }
        private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = dp(26f); strokeCap = Paint.Cap.ROUND
            alpha = 25
        }
        private val bigP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = C_TEXT1; textAlign = Paint.Align.CENTER; isFakeBoldText = true
        }
        private val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = C_TEXT2; textAlign = Paint.Align.CENTER
        }
        private val accentP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = C_TEAL; textAlign = Paint.Align.CENTER
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f;  val cy = height / 2f
            val pad = dp(18f)
            val r   = (minOf(width, height) / 2f) - pad
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)

            // Track ring
            canvas.drawArc(oval, -90f, 360f, false, trackP)

            val pct = (steps / 12_000f).coerceIn(0f, 1f)

            if (pct > 0f) {
                // Glow pass
                val gShader = SweepGradient(cx, cy, intArrayOf(C_BLUE, C_TEAL), null)
                val gm = Matrix(); gm.preRotate(-90f, cx, cy); gShader.setLocalMatrix(gm)
                glowP.shader = gShader
                canvas.drawArc(oval, -90f, 360f * pct, false, glowP)

                // Ring pass
                val rShader = SweepGradient(cx, cy,
                    intArrayOf(C_BLUE, C_TEAL, C_BLUE), floatArrayOf(0f, 0.5f, 1f))
                val rm = Matrix(); rm.preRotate(-90f, cx, cy); rShader.setLocalMatrix(rm)
                ringP.shader = rShader
                canvas.drawArc(oval, -90f, 360f * pct, false, ringP)

                // Tip dot at progress end
                val ang = Math.toRadians(-90.0 + 360.0 * pct)
                val tx  = (cx + r * Math.cos(ang)).toFloat()
                val ty  = (cy + r * Math.sin(ang)).toFloat()
                canvas.drawCircle(tx, ty, dp(8f),
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                canvas.drawCircle(tx, ty, dp(4.5f),
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_TEAL })
            }

            // ── Centre text ──────────────────────────────────────────────────
            val stepStr  = if (steps > 0) "%,d".format(steps) else "0"
            bigP.textSize = dp(if (steps >= 10_000) 36f else 40f)
            canvas.drawText(stepStr, cx, cy - dp(6f), bigP)

            subP.textSize = dp(11f)
            canvas.drawText("STEPS", cx, cy + dp(12f), subP)

            if (distanceKm > 0.0) {
                accentP.textSize = dp(14f)
                canvas.drawText("${"%.2f".format(distanceKm)} km", cx, cy + dp(32f), accentP)
            } else {
                subP.textSize = dp(11f)
                canvas.drawText("Goal: 12,000", cx, cy + dp(32f), subP)
            }

            // Percentage label above ring track
            if (pct > 0f) {
                accentP.textSize = dp(11f)
                canvas.drawText("${(pct * 100).toInt()}%", cx, cy - r + dp(28f), accentP)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  ─── BACKEND (untouched) ──────────────────────────────────────────────────
    // ═══════════════════════════════════════════════════════════════════════════

    // ── 1. Grant ──────────────────────────────────────────────────────────────
    private fun requestAccess() {
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (g.containsAll(requiredPermissions))
                    setStatus("✓ Permissions already granted.", C_SUCCESS)
                else
                    permissionLauncher.launch(requiredPermissions)
            }.onFailure { setStatus("Error: ${it.message}", C_ERROR) }
        }
    }

    // ── Data class ────────────────────────────────────────────────────────────
    private data class GeneratedRecord(
        val start: Instant, val end: Instant,
        val startOffset: ZoneOffset, val endOffset: ZoneOffset,
        val steps: Long, val clientId: String
    )

    // ── 2. Generate ───────────────────────────────────────────────────────────
    private fun generateTodayData() {
        lifecycleScope.launch {
            setStatus("Building today's data…", C_TEXT2)
            runCatching {
                val records = withContext(Dispatchers.IO) { buildTodayRecords() }
                generatedRecords = records
                val total = records.sumOf { it.steps }
                val estKm = total * 0.65 / 1000.0
                val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                setStatus("✓ ${records.size} records · $total steps · Tap Push", C_SUCCESS)
                // UI-only — update ring & stat cards (estimated km before push)
                updateDisplay(steps = total, km = estKm, recs = records.size)
            }.onFailure { setStatus("Generate failed: ${it.message}", C_ERROR) }
        }
    }

    private fun buildTodayRecords(): List<GeneratedRecord> {
        val rng   = Random(System.nanoTime())
        val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        val zone  = ZoneId.of("Asia/Kolkata")
        val targetSteps = 10_000L + rng.nextInt(2_001)

        val file  = TEMPLATES[rng.nextInt(TEMPLATES.size)]
        generatedTemplateFile = file
        val json  = JSONObject(assets.open(file).bufferedReader().use { it.readText() })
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
        // How many seconds of today have already passed (minimum 30 min)
        val availableSec  = ChronoUnit.SECONDS.between(todayMidnight, cutoff).coerceAtLeast(1800L)

        val firstTmpl    = tmpl.first().s.toInstant()
        val tmplSpanSec  = ChronoUnit.SECONDS.between(firstTmpl, tmpl.last().e.toInstant())
                              .coerceAtLeast(1L)

        // Try natural shift first
        val naturalFirst = firstTmpl.plusSeconds(dayShiftSec + jitterSec)
        val naturalLast  = tmpl.last().e.toInstant().plusSeconds(dayShiftSec + jitterSec)

        // Decide base anchor and time compression factor
        // timeCompression < 1.0 means we compress the template to fit available time
        // timeCompression = 1.0 means natural spacing is preserved
        val (baseInstant, timeCompression) = when {
            // ✓ Best case: all records fall naturally within today's past window
            naturalFirst >= todayMidnight && naturalLast <= cutoff ->
                Pair(naturalFirst, 1.0)

            // Template span fits in available window — reposition with small margin
            tmplSpanSec <= availableSec -> {
                val startOffset = availableSec / 10   // 10% margin from midnight
                Pair(todayMidnight.plusSeconds(startOffset), 1.0)
            }

            // Need to compress: template wider than past time available today
            // e.g. it's 7 AM but template runs 05:27–15:19 (too long for 7 h window)
            // Compress proportionally so ALL records still fit — step scale stays ~1.27x
            else -> {
                val compress = availableSec.toDouble() / tmplSpanSec.toDouble()
                val startOffset = availableSec / 20   // 5% margin
                Pair(todayMidnight.plusSeconds(startOffset), compress)
            }
        }

        // Always use ALL template records — step scale stays realistic (≈1.27×)
        val stepScale = targetSteps.toDouble() / tmpl.sumOf { it.steps }.coerceAtLeast(1L)
        val token     = System.nanoTime()
        var assigned  = 0L

        return tmpl.mapIndexed { idx, t ->
            val relStartSec = ChronoUnit.SECONDS.between(firstTmpl, t.s.toInstant())
            val relEndSec   = ChronoUnit.SECONDS.between(firstTmpl, t.e.toInstant())

            val ns = baseInstant.plusSeconds((relStartSec * timeCompression).toLong())
                         .coerceIn(todayMidnight, cutoff.minusSeconds(2))
            val ne = baseInstant.plusSeconds((relEndSec   * timeCompression).toLong())
                         .coerceAtMost(cutoff)
                         .let { if (it <= ns) ns.plusSeconds(1) else it }

            val sc = if (idx == tmpl.lastIndex)
                (targetSteps - assigned).coerceAtLeast(1L)
            else
                (t.steps * stepScale).toLong().coerceAtLeast(1L).also { assigned += it }

            val id = "fit-$today-" + sha256("$token|$idx|$ns|$sc").take(36)
            GeneratedRecord(ns, ne, t.s.offset, t.e.offset, sc, id)
        }
    }

    // ── 3. Push ───────────────────────────────────────────────────────────────
    private fun pushToHealthConnect() {
        val records = generatedRecords ?: run {
            setStatus("Generate data first.", C_TEXT2); return
        }
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (!g.containsAll(requiredPermissions)) {
                    setStatus("Grant permissions first.", C_TEXT2)
                    permissionLauncher.launch(requiredPermissions); return@launch
                }
                setStatus("Pushing ${records.size} records…", C_TEXT2)
                val strideRng = Random(System.nanoTime()); var inserted = 0
                records.chunked(50).forEach { chunk ->
                    client.insertRecords(chunk.map { r ->
                        StepsRecord(count = r.steps, startTime = r.start, endTime = r.end,
                            startZoneOffset = r.startOffset, endZoneOffset = r.endOffset,
                            metadata = Metadata.autoRecorded(
                                device = Device(manufacturer = "samsung", model = "SM-S918B",
                                                type = Device.TYPE_PHONE),
                                clientRecordId = r.clientId, clientRecordVersion = 1L))
                    } + chunk.map { r ->
                        val meters = r.steps * 0.65 * (0.95 + strideRng.nextDouble() * 0.10)
                        DistanceRecord(distance = Length.meters(meters),
                            startTime = r.start, endTime = r.end,
                            startZoneOffset = r.startOffset, endZoneOffset = r.endOffset,
                            metadata = Metadata.autoRecorded(
                                device = Device(manufacturer = "samsung", model = "SM-S918B",
                                                type = Device.TYPE_PHONE),
                                clientRecordId = "d-${r.clientId}", clientRecordVersion = 1L))
                    })
                    inserted += chunk.size
                    setStatus("Pushing… $inserted / ${records.size}", C_TEXT2)
                }
                // Push real calorie records for the same template date
                try {
                    val cals = loadCaloriesForToday(generatedTemplateFile)
                    if (cals.isNotEmpty()) {
                        cals.chunked(30).forEach { client.insertRecords(it) }
                    }
                } catch (_: Exception) { /* calories optional — skip on error */ }

                val total = records.sumOf { it.steps }
                val km    = total * 0.65 / 1000.0
                val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                setStatus("✓ $today · $total steps · ${"%.1f".format(km)} km", C_SUCCESS)
                updateDisplay(steps = total, km = km, recs = records.size)
            }.onFailure { setStatus("Push failed: ${it.javaClass.simpleName}: ${it.message}", C_ERROR) }
        }
    }

    // ── 4. Verify ─────────────────────────────────────────────────────────────
    private fun verifyRecords() {
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (!g.containsAll(requiredPermissions)) { setStatus("Grant permissions first.", C_TEXT2); return@launch }
                val today  = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                val zone   = ZoneId.of("Asia/Kolkata")
                val filter = TimeRangeFilter.between(today.atStartOfDay(zone).toInstant(),
                                                     today.plusDays(1).atStartOfDay(zone).toInstant())
                val stepR = client.readRecords(ReadRecordsRequest(StepsRecord::class,  filter))
                val distR = client.readRecords(ReadRecordsRequest(DistanceRecord::class, filter))
                val own      = stepR.records.filter { it.metadata.dataOrigin.packageName == packageName }
                val ownSum   = own.sumOf { it.count }
                val ownDistR = distR.records.filter { it.metadata.dataOrigin.packageName == packageName }
                val ownKm    = ownDistR.sumOf { it.distance.inMeters } / 1000.0
                val allSum   = stepR.records.sumOf { it.count }
                setStatus("✓ Fit: ${own.size} rec · $ownSum steps · ${"%.2f".format(ownKm)} km" +
                          "\nAll HC today: $allSum steps", C_SUCCESS)
                updateDisplay(steps = ownSum, km = ownKm, recs = own.size)
            }.onFailure { setStatus("Verify failed: ${it.message}", C_ERROR) }
        }
    }

    // ── 5. Delete (steps + distance) ─────────────────────────────────────────
    private fun deleteTodayRecords() {
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (!g.containsAll(requiredPermissions)) { setStatus("Grant permissions first.", C_TEXT2); return@launch }
                val today  = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                val zone   = ZoneId.of("Asia/Kolkata")
                val filter = TimeRangeFilter.between(today.atStartOfDay(zone).toInstant(),
                                                     today.plusDays(1).atStartOfDay(zone).toInstant())
                val stepR = client.readRecords(ReadRecordsRequest(StepsRecord::class,    filter))
                val distR = client.readRecords(ReadRecordsRequest(DistanceRecord::class, filter))
                val ownS = stepR.records.filter { it.metadata.dataOrigin.packageName == packageName }
                val ownD = distR.records.filter { it.metadata.dataOrigin.packageName == packageName }
                if (ownS.isEmpty() && ownD.isEmpty()) { setStatus("No records to delete for $today.", C_TEXT2); return@launch }
                client.deleteRecords(StepsRecord::class,    filter)
                client.deleteRecords(DistanceRecord::class, filter)
                setStatus("✓ Deleted: ${ownS.size} step + ${ownD.size} dist records", C_SUCCESS)
                updateDisplay(0L, 0.0, 0)
            }.onFailure { setStatus("Delete failed: ${it.message}", C_ERROR) }
        }
    }

    // ── 6. Schedule ───────────────────────────────────────────────────────────
    private fun scheduleAutoPush() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        DailyScheduler.schedule(this)
        getSharedPreferences("fit_prefs", MODE_PRIVATE).edit()
            .putBoolean("auto_push_enabled", true).apply()
        refreshAutoChip(true)
        setStatus("✓ Auto-push scheduled for 08:00 IST daily", C_SUCCESS)
    }

    // ── 7. Cancel ─────────────────────────────────────────────────────────────
    private fun cancelAutoPush() {
        DailyScheduler.cancel(this)
        getSharedPreferences("fit_prefs", MODE_PRIVATE).edit()
            .putBoolean("auto_push_enabled", false).apply()
        refreshAutoChip(false)
        setStatus("Auto-push cancelled.", C_TEXT2)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  EXPORT  — reads ALL sources from HC, saves CSV to Downloads
    // ═══════════════════════════════════════════════════════════════════════════
    private fun exportTodayToCSV() {
        lifecycleScope.launch {
            runCatching {
                val g = client.permissionController.getGrantedPermissions()
                if (!g.containsAll(requiredPermissions)) {
                    setStatus("Grant permissions first.", C_TEXT2); return@launch
                }
                setStatus("Reading all HC data for today…", C_TEXT2)

                val today  = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                val zone   = ZoneId.of("Asia/Kolkata")
                val filter = TimeRangeFilter.between(
                    today.atStartOfDay(zone).toInstant(),
                    today.plusDays(1).atStartOfDay(zone).toInstant()
                )

                // Read ALL steps + ALL distance (every source)
                val stepResp = withContext(Dispatchers.IO) {
                    client.readRecords(ReadRecordsRequest(StepsRecord::class,    filter))
                }
                val distResp = withContext(Dispatchers.IO) {
                    client.readRecords(ReadRecordsRequest(DistanceRecord::class, filter))
                }

                val stepRecs = stepResp.records
                val distRecs = distResp.records

                setStatus("Building CSV: ${stepRecs.size} step + ${distRecs.size} dist records…", C_TEXT2)

                val csv = withContext(Dispatchers.IO) { buildCsv(today, stepRecs, distRecs) }
                val filename = "fit_hc_export_$today.csv"

                val savedPath = withContext(Dispatchers.IO) { saveToDownloads(csv, filename) }

                val totalSteps = stepRecs.sumOf { it.count }
                val totalKm    = distRecs.sumOf { it.distance.inMeters } / 1000.0
                val sources    = (stepRecs.map { it.metadata.dataOrigin.packageName } +
                                  distRecs.map { it.metadata.dataOrigin.packageName })
                                     .toSet().size

                setStatus("✓ Exported!\n" +
                    "${stepRecs.size} step + ${distRecs.size} dist records\n" +
                    "$totalSteps steps · ${"%.2f".format(totalKm)} km · $sources sources\n" +
                    "Saved: Downloads/$filename", C_SUCCESS)

            }.onFailure { setStatus("Export failed: ${it.message}", C_ERROR) }
        }
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(
            packageManager.getApplicationInfo(pkg, 0)
        ).toString()
    } catch (_: Exception) { pkg.substringAfterLast('.') }

    private fun buildCsv(
        today: LocalDate,
        stepRecs: List<StepsRecord>,
        distRecs: List<DistanceRecord>
    ): String {
        val sb = StringBuilder()
        val now = java.time.ZonedDateTime.now(ZoneId.of("Asia/Kolkata"))
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"))

        sb.appendLine("Fit Health Connect Export — $today")
        sb.appendLine("Generated: $now")
        sb.appendLine("Device: realme RMX5061")
        sb.appendLine()

        // ── STEP RECORDS ──────────────────────────────────────────────────────
        sb.appendLine("=== STEP RECORDS (${stepRecs.size} total) ===")
        sb.appendLine("#,App Name,Package,Start Time,End Time,Steps,Recording Method,Device Manufacturer,Device Model")

        stepRecs.sortedBy { it.startTime }.forEachIndexed { i, r ->
            val pkg  = r.metadata.dataOrigin.packageName
            val app  = appLabel(pkg)
            val stz  = r.startZoneOffset ?: ZoneOffset.of("+05:30")
            val etz  = r.endZoneOffset   ?: ZoneOffset.of("+05:30")
            val st   = r.startTime.atOffset(stz)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx"))
            val et   = r.endTime.atOffset(etz)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx"))
            val mfr  = r.metadata.device?.manufacturer ?: ""
            val mdl  = r.metadata.device?.model        ?: ""
            val recM = when (r.metadata.recordingMethod) {
                1    -> "actively_recorded"
                2    -> "auto_recorded"
                3    -> "manual_entry"
                else -> "unknown"
            }
            sb.appendLine("${i + 1},\"$app\",\"$pkg\",\"$st\",\"$et\",${r.count},\"$recM\",\"$mfr\",\"$mdl\"")
        }

        sb.appendLine()

        // ── DISTANCE RECORDS ──────────────────────────────────────────────────
        sb.appendLine("=== DISTANCE RECORDS (${distRecs.size} total) ===")
        sb.appendLine("#,App Name,Package,Start Time,End Time,Distance (m),Recording Method,Device Manufacturer,Device Model")

        distRecs.sortedBy { it.startTime }.forEachIndexed { i, r ->
            val pkg  = r.metadata.dataOrigin.packageName
            val app  = appLabel(pkg)
            val stz  = r.startZoneOffset ?: ZoneOffset.of("+05:30")
            val etz  = r.endZoneOffset   ?: ZoneOffset.of("+05:30")
            val st   = r.startTime.atOffset(stz)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx"))
            val et   = r.endTime.atOffset(etz)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx"))
            val mfr  = r.metadata.device?.manufacturer ?: ""
            val mdl  = r.metadata.device?.model        ?: ""
            val recM = when (r.metadata.recordingMethod) {
                1    -> "actively_recorded"
                2    -> "auto_recorded"
                3    -> "manual_entry"
                else -> "unknown"
            }
            sb.appendLine("${i + 1},\"$app\",\"$pkg\",\"$st\",\"$et\",${"%.4f".format(r.distance.inMeters)},\"$recM\",\"$mfr\",\"$mdl\"")
        }

        sb.appendLine()

        // ── SUMMARY BY SOURCE ─────────────────────────────────────────────────
        sb.appendLine("=== SUMMARY BY SOURCE ===")
        sb.appendLine("App Name,Package,Step Records,Total Steps,Distance Records,Total Distance (km)")
        val allPkgs = (stepRecs.map { it.metadata.dataOrigin.packageName } +
                       distRecs.map { it.metadata.dataOrigin.packageName }).toSet()
        allPkgs.sorted().forEach { pkg ->
            val app    = appLabel(pkg)
            val sRecs  = stepRecs.filter { it.metadata.dataOrigin.packageName == pkg }
            val dRecs  = distRecs.filter { it.metadata.dataOrigin.packageName == pkg }
            val sTotal = sRecs.sumOf { it.count }
            val dTotal = dRecs.sumOf { it.distance.inMeters } / 1000.0
            sb.appendLine("\"$app\",\"$pkg\",${sRecs.size},$sTotal,${dRecs.size},${"%.3f".format(dTotal)}")
        }

        sb.appendLine()
        sb.appendLine("GRAND TOTAL,ALL SOURCES,${stepRecs.size},${stepRecs.sumOf { it.count }},${distRecs.size},${"%.3f".format(distRecs.sumOf { it.distance.inMeters } / 1000.0)}")

        return sb.toString()
    }

    @Suppress("DEPRECATION")
    private fun saveToDownloads(content: String, filename: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+ — MediaStore (no WRITE permission needed)
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, filename)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/csv")
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/Fit Exports/")
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
            )!!
            contentResolver.openOutputStream(uri)!!.use { os ->
                os.write(content.toByteArray(Charsets.UTF_8))
            }
            values.clear()
            values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            "Download/Fit Exports/$filename"
        } else {
            // Android 9 — legacy external storage
            val dir = android.os.Environment
                .getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            val sub = java.io.File(dir, "Fit Exports").also { it.mkdirs() }
            val file = java.io.File(sub, filename)
            file.writeText(content, Charsets.UTF_8)
            file.absolutePath
        }
    }


    // ── Load real calorie records (re-dated to today) ─────────────────────────
    private fun loadCaloriesForToday(templateFile: String): List<TotalCaloriesBurnedRecord> {
        val calFile = CAL_TEMPLATES[templateFile] ?: return emptyList()
        val json = JSONObject(assets.open(calFile).bufferedReader().use { it.readText() })
        val array = json.getJSONArray("records")
        val templateDate = LocalDate.parse(json.getString("date"))
        val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        val zone  = ZoneId.of("Asia/Kolkata")
        val dayShiftSec = ChronoUnit.SECONDS.between(
            templateDate.atStartOfDay(zone), today.atStartOfDay(zone))
        val token = System.nanoTime()
        val result = ArrayList<TotalCaloriesBurnedRecord>(array.length())
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val sOdt = OffsetDateTime.parse(o.getString("start_time"))
            val eOdt = OffsetDateTime.parse(o.getString("end_time"))
            val kcal = o.getDouble("kcal")
            val ns   = sOdt.toInstant().plusSeconds(dayShiftSec)
            val ne   = eOdt.toInstant().plusSeconds(dayShiftSec)
            if (ns < Instant.now()) {
                result.add(TotalCaloriesBurnedRecord(
                    energy         = Energy.kilocalories(kcal),
                    startTime      = ns, endTime = ne,
                    startZoneOffset = sOdt.offset, endZoneOffset = eOdt.offset,
                    metadata       = Metadata.autoRecorded(
                        device = Device(manufacturer = "samsung", model = "SM-S918B",
                                        type = Device.TYPE_PHONE),
                        clientRecordId = "cal-$today-$token-$i", clientRecordVersion = 1L
                    )
                ))
            }
        }
        return result
    }

    // ── Util ──────────────────────────────────────────────────────────────────
    private fun sha256(v: String) =
        MessageDigest.getInstance("SHA-256")
            .digest(v.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
