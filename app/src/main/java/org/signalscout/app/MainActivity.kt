package org.signalscout.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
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
    private lateinit var exportTile: View
    private lateinit var scanWifiIcon: ImageView
    private lateinit var scanCellIcon: ImageView

    private var scanTickerJob: Job? = null
    private var pulseAnimator: ObjectAnimator? = null

    private val observations = mutableListOf<Observation>()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (scanner.hasLocationPermission()) {
                status.text = getString(R.string.status_ready)
            } else {
                status.text = getString(R.string.status_permission_denied)
            }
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
        exportTile = findViewById(R.id.export_csv)
        scanWifiIcon = findViewById(R.id.scan_wifi_icon)
        scanCellIcon = findViewById(R.id.scan_cell_icon)

        results.layoutManager = LinearLayoutManager(this)
        results.adapter = adapter
        results.itemAnimator = null

        scanWifiTile.setOnClickListener { scanWifi() }
        scanCellTile.setOnClickListener { scanCell() }
        exportTile.setOnClickListener { exportCsv() }
        findViewById<View>(R.id.learn_banner).setOnClickListener {
            startActivity(Intent(this, LearnActivity::class.java))
        }

        requestPermissionsIfNeeded()
        updateSummary()

        when {
            intent.getBooleanExtra(EXTRA_DEMO, false) -> loadDemoData()
            intent.getBooleanExtra(EXTRA_AUTO_SCAN, false) -> autoScan()
        }
    }

    private fun requestPermissionsIfNeeded() {
        val needed = mutableListOf<String>()

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
        }

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_PHONE_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.READ_PHONE_STATE
        }

        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun scanWifi() {
        if (!scanner.hasLocationPermission()) {
            requestPermissionsIfNeeded()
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
            status.text = getString(R.string.status_wifi_done, wifi.size)
            Log.i(TAG, "wifi=${wifi.size}")
        }
    }

    private fun scanCell() {
        if (!scanner.hasLocationPermission()) {
            requestPermissionsIfNeeded()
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
            status.text = getString(R.string.status_cell_done, cell.size)
            Log.i(TAG, "cell=${cell.size}")
        }
    }

    private fun exportCsv() {
        if (observations.isEmpty()) {
            Toast.makeText(this, R.string.nothing_to_export, Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                CsvExporter.export(this@MainActivity, observations.toList())
            }
            Log.i(TAG, "export path=${file.absolutePath}")
            shareCsv(file)
        }
    }

    private fun shareCsv(file: java.io.File) {
        val uri = FileProvider.getUriForFile(
            this,
            "$packageName.fileprovider",
            file
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_csv)))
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

                status.text = when {
                    !wifiEnabled -> getString(R.string.status_done_wifi_off)
                    !locationReady -> getString(R.string.status_done_location_off)
                    else -> getString(R.string.status_done)
                }
                Log.i(
                    TAG,
                    "auto_scan wifi_enabled=$wifiEnabled location_ready=$locationReady " +
                        "wifi=${wifi.size} cell=${cell.size}"
                )

                if (intent.getBooleanExtra(EXTRA_AUTO_EXPORT, false)) {
                    val file = withContext(Dispatchers.IO) {
                        CsvExporter.export(this@MainActivity, observations.toList())
                    }
                    Log.i(TAG, "auto_export path=${file.absolutePath}")
                }
            } finally {
                endScan()
            }
        }
    }

    private fun beginScan(baseText: String, activeTile: View?, activeIcon: ImageView?) {
        scanPulse.setActive(true)
        scanProgress.visibility = View.VISIBLE

        scanWifiTile.isEnabled = false
        scanCellTile.isEnabled = false
        exportTile.isEnabled = false

        scanWifiTile.alpha = if (activeTile === scanWifiTile) 1f else 0.55f
        scanCellTile.alpha = if (activeTile === scanCellTile) 1f else 0.55f
        exportTile.alpha = 0.55f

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

        scanWifiTile.isEnabled = true
        scanCellTile.isEnabled = true
        exportTile.isEnabled = true

        scanWifiTile.alpha = 1f
        scanCellTile.alpha = 1f
        exportTile.alpha = 1f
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
                details = "02:00:00:00:00:01 · -48 dBm · ch 6 · WPA2",
                timestampUtc = "2026-12-19T09:00:00Z",
                ssid = "HomeNet",
                bssid = "02:00:00:00:00:01",
                frequencyMhz = 2437,
                channel = 6,
                rssi = -48,
                security = "WPA2",
                flags = "",
                latitude = 6.52410,
                longitude = 3.37950,
                accuracyM = 8f
            ),
            Observation(
                kind = ObservationKind.WIFI,
                title = "Cafe Guest",
                details = "02:00:00:00:00:02 · -67 dBm · ch 11 · WPA2 · WPS TKIP",
                timestampUtc = "2026-12-19T09:00:00Z",
                ssid = "Cafe Guest",
                bssid = "02:00:00:00:00:02",
                frequencyMhz = 2462,
                channel = 11,
                rssi = -67,
                security = "WPA2",
                flags = "WPS TKIP",
                latitude = 6.52440,
                longitude = 3.37920,
                accuracyM = 12f
            ),
            Observation(
                kind = ObservationKind.WIFI,
                title = "Open Plaza",
                details = "02:00:00:00:00:03 · -78 dBm · ch 1 · Open · OPEN",
                timestampUtc = "2026-12-19T09:00:00Z",
                ssid = "Open Plaza",
                bssid = "02:00:00:00:00:03",
                frequencyMhz = 2412,
                channel = 1,
                rssi = -78,
                security = "Open",
                flags = "OPEN",
                latitude = 6.52380,
                longitude = 3.37990,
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
                latitude = 6.52410,
                longitude = 3.37950,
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
                latitude = 6.52410,
                longitude = 3.37950,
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
    }

    companion object {
        private const val TAG = "Signally"
        private const val EXTRA_AUTO_SCAN = "auto_scan"
        private const val EXTRA_AUTO_EXPORT = "auto_export"
        private const val EXTRA_DEMO = "demo"
    }
}
