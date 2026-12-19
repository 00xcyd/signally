package org.signalscout.app

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale

class LogActivity : AppCompatActivity() {

    private lateinit var adapter: LogAdapter
    private lateinit var subtitle: TextView
    private lateinit var emptyState: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_log)

        adapter = LogAdapter()
        subtitle = findViewById(R.id.log_subtitle)
        emptyState = findViewById(R.id.log_empty)
        val list = findViewById<RecyclerView>(R.id.log_list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<View>(R.id.log_back).setOnClickListener { finish() }
        findViewById<View>(R.id.log_share).setOnClickListener { shareLatestLog() }

        loadLog()
    }

    override fun onResume() {
        super.onResume()
        loadLog()
    }

    private fun loadLog() {
        lifecycleScope.launch {
            val latest = SurveyLogService.latestLog(this@LogActivity)
            val entries = withContext(Dispatchers.IO) {
                AreaLookup.load(applicationContext)
                latest?.let { parseFile(it) } ?: emptyList()
            }
            adapter.submit(entries)
            emptyState.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
            subtitle.text = if (latest != null && entries.isNotEmpty()) {
                getString(R.string.log_count, entries.size, latest.name)
            } else {
                getString(R.string.log_header_subtitle)
            }
        }
    }

    private fun parseFile(file: File): List<LogEntry> {
        val entries = mutableListOf<LogEntry>()
        runCatching {
            file.useLines { lines ->
                lines.forEach { line ->
                    if (line.isBlank()) return@forEach
                    runCatching { entries += parseEntry(JSONObject(line)) }
                }
            }
        }.onFailure { Log.w(TAG, "log_read_failed", it) }
        return entries.takeLast(MAX_ENTRIES).reversed()
    }

    private fun parseEntry(json: JSONObject): LogEntry {
        val kind = if (json.optString("kind") == "cell") {
            ObservationKind.CELL
        } else {
            ObservationKind.WIFI
        }
        val rssi = if (json.has("rssi_dbm")) json.optInt("rssi_dbm") else null

        val lat = if (json.has("latitude")) json.optDouble("latitude", Double.NaN) else Double.NaN
        val lon = if (json.has("longitude")) json.optDouble("longitude", Double.NaN) else Double.NaN
        val latitude = if (lat.isNaN()) null else lat
        val longitude = if (lon.isNaN()) null else lon
        val area = json.optString("area").takeIf { it.isNotBlank() }
            ?: AreaLookup.labelFor(this, latitude, longitude)

        val title: String
        val subtitleParts = mutableListOf<String>()
        if (kind == ObservationKind.WIFI) {
            title = json.optString("ssid").takeIf { it.isNotBlank() }
                ?: getString(R.string.ssid_hidden)
            val vendor = json.optString("vendor").takeIf { it.isNotBlank() }
                ?: getString(R.string.vendor_unknown)
            subtitleParts += vendor
            json.optString("bssid").takeIf { it.isNotBlank() }?.let { subtitleParts += it }
            if (json.has("channel")) subtitleParts += "ch ${json.optInt("channel")}"
            json.optString("security").takeIf { it.isNotBlank() }?.let { subtitleParts += it }
        } else {
            title = json.optString("network").takeIf { it.isNotBlank() }
                ?: getString(R.string.log_cell_title)
            area?.takeIf { it.isNotBlank() }?.let { subtitleParts += it }
            val mcc = json.optString("mcc").takeIf { it.isNotBlank() && it != "?" }
            val mnc = json.optString("mnc").takeIf { it.isNotBlank() && it != "?" }
            if (mcc != null && mnc != null) subtitleParts += "$mcc/$mnc"
            json.optString("lac_tac").takeIf { it.isNotBlank() && it != "?" }
                ?.let { subtitleParts += "LAC $it" }
            json.optString("cid_pci").takeIf { it.isNotBlank() && it != "?" }
                ?.let { subtitleParts += "Cell $it" }
        }

        val time = json.optString("logged_at").ifBlank { json.optString("timestamp_utc") }
            .replace("T", " ").replace("Z", " UTC")

        val location = if (!lat.isNaN() && !lon.isNaN()) {
            if (json.has("accuracy_m")) {
                String.format(
                    Locale.US,
                    "%.5f, %.5f · ±%.0f m",
                    lat,
                    lon,
                    json.optDouble("accuracy_m", 0.0)
                )
            } else {
                String.format(Locale.US, "%.5f, %.5f", lat, lon)
            }
        } else {
            getString(R.string.log_no_location)
        }

        return LogEntry(
            kind = kind,
            title = title,
            subtitle = subtitleParts.joinToString(" · "),
            rssi = rssi,
            timeText = time,
            locationText = location
        )
    }

    private fun shareLatestLog() {
        val file = SurveyLogService.latestLog(this)
        if (file == null) {
            Toast.makeText(this, R.string.export_log_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/x-ndjson"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, getString(R.string.log_share_chooser)))
    }

    companion object {
        private const val TAG = "Signally"
        private const val MAX_ENTRIES = 400
    }
}
