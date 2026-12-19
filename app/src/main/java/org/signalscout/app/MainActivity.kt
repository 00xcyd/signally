package org.signalscout.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var scanner: SignalScanner
    private lateinit var adapter: ObservationAdapter
    private lateinit var status: TextView
    private lateinit var summaryWifi: TextView
    private lateinit var summaryCell: TextView
    private lateinit var summaryWeak: TextView
    private lateinit var sectionCount: TextView
    private lateinit var emptyState: View
    private lateinit var results: RecyclerView
    private lateinit var scanPulse: ScanPulseView
    private lateinit var scanProgress: View
    private lateinit var scanWifiTile: View
    private lateinit var scanCellTile: View
    private lateinit var mapTile: View
    private lateinit var exportTile: View
    private lateinit var scanWifiIcon: ImageView
    private lateinit var scanCellIcon: ImageView
    private lateinit var bgSwitch: SwitchCompat
    private lateinit var bgState: TextView

    private var scanTickerJob: Job? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var updatingSwitch = false
    private var pendingAction = PendingAction.NONE

    private enum class PendingAction { NONE, SCAN_WIFI, SCAN_CELL, OPEN_MAP, START_LOGGING, AUTO_SCAN }

    private val observations = mutableListOf<Observation>()

    private val privacyPrefs by lazy { getSharedPreferences(PREFS_PRIVACY, MODE_PRIVATE) }

    private fun hasPrivacyAck(): Boolean = privacyPrefs.getBoolean(KEY_PRIVACY_ACK, false)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onPermissionResult(scanner.hasLocationPermission())
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(this, R.string.bg_notification_denied, Toast.LENGTH_LONG).show()
            }
            startLogging()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        scanner = SignalScanner(this)
        adapter = ObservationAdapter()
        status = findViewById(R.id.status)
        summaryWifi = findViewById(R.id.summary_wifi_count)
        summaryCell = findViewById(R.id.summary_cell_count)
        summaryWeak = findViewById(R.id.summary_weak_count)
        sectionCount = findViewById(R.id.section_count)
        emptyState = findViewById(R.id.empty_state)
        results = findViewById(R.id.results)
        scanPulse = findViewById(R.id.scan_pulse)
        scanProgress = findViewById(R.id.scan_progress)
        scanWifiTile = findViewById(R.id.scan_wifi)
        scanCellTile = findViewById(R.id.scan_cell)
        mapTile = findViewById(R.id.open_map)
        exportTile = findViewById(R.id.export_csv)
        scanWifiIcon = findViewById(R.id.scan_wifi_icon)
        scanCellIcon = findViewById(R.id.scan_cell_icon)
        bgSwitch = findViewById(R.id.bg_log_switch)
        bgState = findViewById(R.id.bg_log_state)

        results.layoutManager = LinearLayoutManager(this)
        results.adapter = adapter
        results.itemAnimator = null

        scanWifiTile.setOnClickListener { scanWifi() }
        scanCellTile.setOnClickListener { scanCell() }
        mapTile.setOnClickListener { openMap() }
        findViewById<View>(R.id.sponsor_link).setOnClickListener { openSponsorPage() }
        findViewById<View>(R.id.bg_log_view).setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }
        exportTile.setOnClickListener { showExportDialog() }
        bgSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            if (checked) enableLogging() else disableLogging()
        }

        // Resume logging if the app was left with logging on (for example
        // after the process was killed); the user's choice persists.
        if (SurveyLogService.isEnabled(this) && !SurveyLogService.isRunning()) {
            SurveyLogService.start(this)
        }

        lifecycleScope.launch(Dispatchers.IO) {
            OuiDatabase.load(this@MainActivity)
            withContext(Dispatchers.Main) { adapter.refresh() }
            AreaLookup.load(this@MainActivity)
            withContext(Dispatchers.Main) { adapter.refresh() }
        }

        updateSummary()

        val demo = intent.getBooleanExtra(EXTRA_DEMO, false)
        val autoScan = intent.getBooleanExtra(EXTRA_AUTO_SCAN, false)
        if (!hasPrivacyAck()) {
            if (autoScan) pendingAction = PendingAction.AUTO_SCAN
            showPrivacyNotice()
        } else if (!scanner.hasLocationPermission()) {
            status.text = getString(R.string.status_permission_denied)
        }

        when {
            demo -> loadDemoData()
            autoScan && hasPrivacyAck() && scanner.hasLocationPermission() -> autoScan()
        }
    }

    override fun onResume() {
        super.onResume()
        updateLogStrip()
    }

    /**
     * In-app disclosure shown before Android's permission prompts or any access
     * to location / phone state. Continue records the acknowledgement and then
     * lets Android ask for the runtime permissions; Not now leaves the app
     * usable without granting access.
     */
    private fun showPrivacyNotice() {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(R.string.privacy_title)
            .setMessage(R.string.privacy_body)
            .setCancelable(false)
            .setPositiveButton(R.string.privacy_continue) { _, _ ->
                privacyPrefs.edit().putBoolean(KEY_PRIVACY_ACK, true).apply()
                requestRuntimePermissions()
            }
            .setNegativeButton(R.string.privacy_not_now) { _, _ ->
                privacyPrefs.edit().putBoolean(KEY_PRIVACY_ACK, false).apply()
                pendingAction = PendingAction.NONE
                status.text = getString(R.string.status_permission_denied)
                resetLoggingSwitch()
            }
            .show()
    }

    /**
     * Short reminder shown when the notice was already acknowledged but the
     * permission is still missing when the user asks to scan, locate or log.
     */
    private fun showPermissionRationale() {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(R.string.privacy_rationale_title)
            .setMessage(R.string.privacy_rationale_body)
            .setCancelable(false)
            .setPositiveButton(R.string.privacy_continue) { _, _ ->
                requestRuntimePermissions()
            }
            .setNegativeButton(R.string.privacy_not_now) { _, _ ->
                pendingAction = PendingAction.NONE
                status.text = getString(R.string.status_permission_denied)
                resetLoggingSwitch()
            }
            .show()
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (!scanner.hasLocationPermission()) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
            if (!scanner.hasPhonePermission()) {
                needed += Manifest.permission.READ_PHONE_STATE
            }
        }
        if (needed.isEmpty()) {
            onPermissionResult(true)
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun onPermissionResult(granted: Boolean) {
        if (!granted) {
            pendingAction = PendingAction.NONE
            status.text = getString(R.string.status_permission_denied)
            resetLoggingSwitch()
            return
        }
        status.text = getString(R.string.status_ready)
        val action = pendingAction
        pendingAction = PendingAction.NONE
        executeAction(action)
    }

    private fun executeAction(action: PendingAction) {
        when (action) {
            PendingAction.NONE -> Unit
            PendingAction.SCAN_WIFI -> scanWifi()
            PendingAction.SCAN_CELL -> scanCell()
            PendingAction.OPEN_MAP -> openMap()
            PendingAction.START_LOGGING -> continueStartLogging()
            PendingAction.AUTO_SCAN -> autoScan()
        }
    }

    /**
     * Gate for actions that read location or phone state. Never reaches
     * Android's permission prompt without the in-app disclosure first.
     */
    private fun requestAccess(action: PendingAction) {
        pendingAction = action
        when {
            !hasPrivacyAck() -> showPrivacyNotice()
            !scanner.hasLocationPermission() -> showPermissionRationale()
            else -> {
                val next = pendingAction
                pendingAction = PendingAction.NONE
                executeAction(next)
            }
        }
    }

    private fun resetLoggingSwitch() {
        updatingSwitch = true
        bgSwitch.isChecked = false
        updatingSwitch = false
        updateLogStrip()
    }

    private fun scanWifi() {
        if (!hasPrivacyAck() || !scanner.hasLocationPermission()) {
            requestAccess(PendingAction.SCAN_WIFI)
            return
        }
        if (!scanner.isLocationEnabled()) {
            status.text = getString(R.string.status_location_off)
            return
        }
        if (!scanner.isWifiEnabled()) {
            status.text = getString(R.string.status_wifi_off)
            return
        }

        lifecycleScope.launch {
            beginScan(getString(R.string.status_scanning_wifi), scanWifiTile, scanWifiIcon)
            val wifi = try {
                scanner.scanWifi()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "wifi scan failed", e)
                null
            } finally {
                endScan()
            }
            if (wifi == null) {
                status.text = getString(R.string.status_scan_failed)
                return@launch
            }
            replaceKind(ObservationKind.WIFI, wifi)
            val located = wifi.any { it.latitude != null }
            status.text = if (wifi.isNotEmpty() && !located) {
                getString(R.string.status_wifi_done_nofix, wifi.size)
            } else {
                getString(R.string.status_wifi_done, wifi.size)
            }
            Log.i(TAG, "wifi=${wifi.size} located=${wifi.count { it.latitude != null }}")
        }
    }

    private fun scanCell() {
        if (!hasPrivacyAck() || !scanner.hasLocationPermission()) {
            requestAccess(PendingAction.SCAN_CELL)
            return
        }

        lifecycleScope.launch {
            beginScan(getString(R.string.status_scanning_cell), scanCellTile, scanCellIcon)
            val cell = try {
                scanner.scanCell()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "cell scan failed", e)
                null
            } finally {
                endScan()
            }
            if (cell == null) {
                status.text = getString(R.string.status_scan_failed)
                return@launch
            }
            replaceKind(ObservationKind.CELL, cell)
            val located = cell.any { it.latitude != null }
            status.text = if (cell.isNotEmpty() && !located) {
                getString(R.string.status_cell_done_nofix, cell.size)
            } else {
                getString(R.string.status_cell_done, cell.size)
            }
            Log.i(TAG, "cell=${cell.size} located=${cell.count { it.latitude != null }}")
        }
    }

    private fun openMap() {
        if (!hasPrivacyAck() || !scanner.hasLocationPermission()) {
            requestAccess(PendingAction.OPEN_MAP)
            return
        }
        startActivity(Intent(this, MapActivity::class.java))
    }

    private fun openSponsorPage() {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(SPONSOR_URL))
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(this, R.string.sponsor_unavailable, Toast.LENGTH_SHORT).show()
            }
    }

    private fun showExportDialog() {
        val options = arrayOf(
            getString(R.string.export_csv),
            getString(R.string.export_geojson),
            getString(R.string.export_kml),
            getString(R.string.export_log)
        )

        AlertDialog.Builder(this)
            .setTitle(R.string.export_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> export { CsvExporter.export(this, observations.toList()) }
                    1 -> export { GeoJsonExporter.export(this, observations.toList()) }
                    2 -> export { KmlExporter.export(this, observations.toList()) }
                    3 -> shareBackgroundLog()
                }
            }
            .show()
    }

    private fun export(writer: () -> File) {
        if (observations.isEmpty()) {
            Toast.makeText(this, R.string.nothing_to_export, Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { writer() }.getOrNull()
            }
            if (file == null) {
                Toast.makeText(this@MainActivity, R.string.export_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            Log.i(TAG, "export path=${file.absolutePath}")
            shareFile(file)
        }
    }

    private fun shareBackgroundLog() {
        val file = SurveyLogService.latestLog(this)
        if (file == null) {
            Toast.makeText(this, R.string.export_log_empty, Toast.LENGTH_SHORT).show()
            return
        }
        shareFile(file)
    }

    private fun shareFile(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val mime = when (file.extension.lowercase()) {
            "csv" -> "text/csv"
            "geojson" -> "application/geo+json"
            "kml" -> "application/vnd.google-earth.kml+xml"
            "jsonl" -> "application/x-ndjson"
            else -> "application/octet-stream"
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_export)))
    }

    private fun enableLogging() {
        // Always explain what background logging records and where it is
        // stored before starting the foreground service or reading location.
        AlertDialog.Builder(this)
            .setTitle(R.string.bg_consent_title)
            .setMessage(R.string.bg_consent_body)
            .setCancelable(false)
            .setPositiveButton(R.string.bg_consent_start) { _, _ ->
                Log.i(TAG, "bg_consent positive", Throwable())
                requestAccess(PendingAction.START_LOGGING)
            }
            .setNegativeButton(R.string.privacy_not_now) { _, _ ->
                Log.i(TAG, "bg_consent negative", Throwable())
                resetLoggingSwitch()
            }
            .show()
    }

    private fun continueStartLogging() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        startLogging()
    }

    private fun startLogging() {
        SurveyLogService.start(this)
        Log.i(TAG, "background_log start")
        updateLogStrip()
        // Refresh once the first background scan has appended its entries.
        lifecycleScope.launch {
            delay(4_000)
            updateLogStrip()
        }
    }

    private fun disableLogging() {
        SurveyLogService.stop(this)
        Log.i(TAG, "background_log stop")
        updateLogStrip()
    }

    private fun updateLogStrip() {
        val enabled = SurveyLogService.isEnabled(this)
        val entries = SurveyLogService.entryCount(this)
        val minutes = SurveyLogService.intervalMinutes(this)

        updatingSwitch = true
        bgSwitch.isChecked = enabled
        updatingSwitch = false

        bgState.text = if (enabled) {
            getString(R.string.bg_state_on, minutes, entries)
        } else {
            getString(R.string.bg_state_off, minutes)
        }
    }

    private fun autoScan() {
        lifecycleScope.launch {
            beginScan(getString(R.string.status_scanning), null, null)
            try {
                val wifiEnabled = scanner.isWifiEnabled()
                val locationReady = scanner.hasLocationPermission() && scanner.isLocationEnabled()

                val wifi = if (wifiEnabled && locationReady) scanner.scanWifi() else emptyList()
                replaceKind(ObservationKind.WIFI, wifi)

                val cell = scanner.scanCell()
                replaceKind(ObservationKind.CELL, cell)

                val total = wifi.size + cell.size
                val noFix = total > 0 && (wifi + cell).none { it.latitude != null }
                Log.i(
                    TAG,
                    "auto_scan wifi_enabled=$wifiEnabled location_ready=$locationReady " +
                        "wifi=${wifi.size} cell=${cell.size} " +
                        "located=${(wifi + cell).count { it.latitude != null }}"
                )

                if (intent.getBooleanExtra(EXTRA_AUTO_EXPORT, false)) {
                    val file = withContext(Dispatchers.IO) {
                        CsvExporter.export(this@MainActivity, observations.toList())
                    }
                    Log.i(TAG, "auto_export path=${file.absolutePath}")
                }

                status.text = when {
                    !wifiEnabled -> getString(R.string.status_done_wifi_off)
                    !locationReady -> getString(R.string.status_done_location_off)
                    noFix -> getString(R.string.status_done_nofix)
                    else -> getString(R.string.status_done)
                }
            } finally {
                endScan()
            }
        }
    }

    private fun beginScan(baseText: String, activeTile: View?, activeIcon: ImageView?) {
        scanPulse.setActive(true)
        scanProgress.visibility = View.VISIBLE

        listOf(scanWifiTile, scanCellTile, mapTile, exportTile).forEach { tile ->
            tile.isEnabled = false
            tile.alpha = if (tile === activeTile) 1f else 0.55f
        }

        if (activeIcon != null) {
            startIconPulse(activeIcon)
        }

        scanTickerJob?.cancel()
        val base = baseText.trimEnd('…', '.')
        scanTickerJob = lifecycleScope.launch {
            var dots = 0
            while (isActive) {
                status.text = base + ".".repeat(dots)
                dots = (dots + 1) % 4
                delay(350)
            }
        }
    }

    private fun endScan() {
        scanTickerJob?.cancel()
        scanTickerJob = null
        stopIconPulse()
        scanPulse.setActive(false)
        scanProgress.visibility = View.GONE

        listOf(scanWifiTile, scanCellTile, mapTile, exportTile).forEach { tile ->
            tile.isEnabled = true
            tile.alpha = 1f
        }
    }

    private fun startIconPulse(icon: ImageView) {
        stopIconPulse()
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            icon,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.18f, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.18f, 1f)
        ).apply {
            duration = 650
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun stopIconPulse() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        listOf(scanWifiIcon, scanCellIcon).forEach { icon ->
            icon.scaleX = 1f
            icon.scaleY = 1f
        }
    }

    override fun onDestroy() {
        scanTickerJob?.cancel()
        pulseAnimator?.cancel()
        super.onDestroy()
    }

    private fun loadDemoData() {
        val demo = listOf(
            Observation(
                kind = ObservationKind.WIFI,
                title = "HomeNet",
                details = "F4:F2:6D:1A:2B:3C · -48 dBm · ch 6 · WPA2",
                timestampUtc = "2026-12-19T09:00:00Z",
                ssid = "HomeNet",
                bssid = "F4:F2:6D:1A:2B:3C",
                frequencyMhz = 2437,
                channel = 6,
                rssi = -48,
                security = "WPA2",
                flags = "",
                latitude = 5.62240,
                longitude = -0.17300,
                accuracyM = 8f
            ),
            Observation(
                kind = ObservationKind.WIFI,
                title = "Cafe Guest",
                details = "00:1D:7E:44:55:66 · -67 dBm · ch 11 · WPA2 · WPS TKIP",
                timestampUtc = "2026-12-19T09:00:00Z",
                ssid = "Cafe Guest",
                bssid = "00:1D:7E:44:55:66",
                frequencyMhz = 2462,
                channel = 11,
                rssi = -67,
                security = "WPA2",
                flags = "WPS TKIP",
                latitude = 5.62210,
                longitude = -0.17340,
                accuracyM = 12f
            ),
            Observation(
                kind = ObservationKind.WIFI,
                title = "Open Plaza",
                details = "F8:01:13:AA:BB:CC · -78 dBm · ch 1 · Open · OPEN",
                timestampUtc = "2026-12-19T09:00:00Z",
                ssid = "Open Plaza",
                bssid = "F8:01:13:AA:BB:CC",
                frequencyMhz = 2412,
                channel = 1,
                rssi = -78,
                security = "Open",
                flags = "OPEN",
                latitude = 5.62180,
                longitude = -0.17280,
                accuracyM = 24f
            ),
            Observation(
                kind = ObservationKind.CELL,
                title = "LTE · 310260",
                details = "TAC 1234 · CI 5678901 · PCI 42 · -91 dBm · registered",
                timestampUtc = "2026-12-19T09:00:00Z",
                mcc = "310",
                mnc = "260",
                lacTac = "1234",
                cidPci = "5678901/42",
                network = "LTE",
                rssi = -91,
                registered = true,
                latitude = 5.62220,
                longitude = -0.17325,
                accuracyM = 8f
            ),
            Observation(
                kind = ObservationKind.CELL,
                title = "LTE · 310260",
                details = "TAC 1234 · CI 5678902 · PCI 17 · -104 dBm",
                timestampUtc = "2026-12-19T09:00:00Z",
                mcc = "310",
                mnc = "260",
                lacTac = "1234",
                cidPci = "5678902/17",
                network = "LTE",
                rssi = -104,
                registered = false,
                latitude = 5.62195,
                longitude = -0.17345,
                accuracyM = 8f
            )
        )

        observations.clear()
        observations.addAll(demo)
        adapter.submit(observations.toList())
        adapter.expand(1)
        updateSummary()
        status.text = getString(R.string.status_demo)
    }

    private fun replaceKind(kind: ObservationKind, newItems: List<Observation>) {
        observations.removeAll { it.kind == kind }
        observations.addAll(newItems)
        adapter.submit(observations.toList())
        updateSummary()
    }

    private fun updateSummary() {
        val wifi = observations.count { it.kind == ObservationKind.WIFI }
        val cell = observations.count { it.kind == ObservationKind.CELL }
        val weak = observations.count {
            it.kind == ObservationKind.WIFI && !it.flags.isNullOrBlank()
        }

        summaryWifi.text = wifi.toString()
        summaryCell.text = cell.toString()
        summaryWeak.text = weak.toString()

        val total = observations.size
        sectionCount.text = getString(R.string.section_count, total)
        emptyState.visibility = if (total == 0) View.VISIBLE else View.GONE
        results.visibility = if (total == 0) View.GONE else View.VISIBLE

        ObservationStore.update(observations)
    }

    companion object {
        private const val TAG = "Signally"
        private const val EXTRA_AUTO_SCAN = "auto_scan"
        private const val EXTRA_AUTO_EXPORT = "auto_export"
        private const val EXTRA_DEMO = "demo"
        private const val PREFS_PRIVACY = "privacy"
        private const val KEY_PRIVACY_ACK = "notice_ack_v1"
        private const val SPONSOR_URL = "https://github.com/sponsors/00xcyd"
    }
}
