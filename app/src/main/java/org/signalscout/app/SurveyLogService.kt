package org.signalscout.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Foreground service that scans on an interval and appends every observation to
 * a newline-delimited JSON log. It only reads the same passive scan results the
 * UI shows; nothing is transmitted.
 */
class SurveyLogService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var scanner: SignalScanner
    private var loop: Job? = null

    override fun onCreate() {
        super.onCreate()
        scanner = SignalScanner(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs().edit().putBoolean(KEY_ENABLED, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }

        running = true
        prefs().edit().putBoolean(KEY_ENABLED, true).apply()
        startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.bg_notif_starting)))

        if (loop == null) {
            loop = scope.launch {
                OuiDatabase.load(applicationContext)
                AreaLookup.load(applicationContext)
                runLoop()
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        loop?.cancel()
        loop = null
        running = false
        scope.cancel()
        prefs().edit().putBoolean(KEY_ENABLED, false).apply()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun runLoop() {
        while (scope.isActive) {
            runOnce()
            val minutes = prefs().getInt(KEY_INTERVAL, DEFAULT_INTERVAL_MINUTES)
                .coerceIn(1, 120)
            delay(minutes * 60_000L)
        }
    }

    private suspend fun runOnce() {
        val locationReady = scanner.hasLocationPermission() && scanner.isLocationEnabled()
        if (!locationReady) {
            Log.i(TAG, "log_skip reason=location_unavailable")
            updateNotification(getString(R.string.bg_notif_location_off))
            return
        }

        val wifi = runCatching {
            if (scanner.isWifiEnabled()) scanner.scanWifi() else emptyList()
        }.getOrDefault(emptyList())

        val cell = runCatching { scanner.scanCell() }.getOrDefault(emptyList())

        val fresh = wifi + cell
        if (fresh.isEmpty()) {
            Log.i(TAG, "log_skip reason=no_results")
            updateNotification(getString(R.string.bg_notif_no_results))
            return
        }

        val written = runCatching { append(fresh) }.getOrDefault(0)
        val total = prefs().getInt(KEY_ENTRIES, 0) + written
        val stamp = nowUtc()

        prefs().edit()
            .putInt(KEY_ENTRIES, total)
            .putString(KEY_LAST_RUN, stamp)
            .apply()

        Log.i(TAG, "log_append wifi=${wifi.size} cell=${cell.size} written=$written total=$total")

        val minutes = prefs().getInt(KEY_INTERVAL, DEFAULT_INTERVAL_MINUTES)
        updateNotification(getString(R.string.bg_notif_text, minutes, total))
    }

    private fun append(observations: List<Observation>): Int {
        val dir = getExternalFilesDir("logs") ?: File(filesDir, "logs")
        if (!dir.exists()) dir.mkdirs()

        val day = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val file = File(dir, "survey-$day.jsonl")

        var written = 0
        java.io.FileOutputStream(file, true).bufferedWriter(Charsets.UTF_8).use { writer ->
            observations.forEach { observation ->
                val json = JSONObject()
                json.put("logged_at", nowUtc())
                json.put("source", "background")
                json.put("kind", observation.kind.name.lowercase(Locale.US))
                json.put("timestamp_utc", observation.timestampUtc)
                observation.ssid?.let { json.put("ssid", it) }
                observation.bssid?.let { json.put("bssid", it) }
                ExportUtils.vendorFor(observation)?.let { json.put("vendor", it) }
                if (ExportUtils.isRandomized(observation)) json.put("randomized_mac", true)
                observation.frequencyMhz?.let { json.put("frequency_mhz", it) }
                observation.channel?.let { json.put("channel", it) }
                observation.rssi?.let { json.put("rssi_dbm", it) }
                observation.security?.let { json.put("security", it) }
                observation.flags?.let { json.put("flags", it) }
                observation.mcc?.let { json.put("mcc", it) }
                observation.mnc?.let { json.put("mnc", it) }
                observation.lacTac?.let { json.put("lac_tac", it) }
                observation.cidPci?.let { json.put("cid_pci", it) }
                observation.network?.let { json.put("network", it) }
                observation.registered?.let { json.put("registered", it) }
                observation.latitude?.let { json.put("latitude", it) }
                observation.longitude?.let { json.put("longitude", it) }
                observation.accuracyM?.let { json.put("accuracy_m", it.toDouble()) }
                AreaLookup.labelFor(this@SurveyLogService, observation.latitude, observation.longitude)
                    ?.let { json.put("area", it) }

                writer.appendLine(json.toString())
                written++
            }
        }
        return written
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.bg_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.bg_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, SurveyLogService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle(getString(R.string.bg_notif_title))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.bg_notif_stop), stop)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    private fun nowUtc(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    companion object {
        private const val TAG = "Signally"
        private const val CHANNEL_ID = "survey_log"
        private const val NOTIFICATION_ID = 41
        private const val ACTION_STOP = "org.signalscout.app.action.STOP_LOG"

        const val PREFS = "survey_log"
        const val KEY_ENABLED = "enabled"
        const val KEY_INTERVAL = "interval_minutes"
        const val KEY_ENTRIES = "entries"
        const val KEY_LAST_RUN = "last_run"
        const val DEFAULT_INTERVAL_MINUTES = 15

        @Volatile
        private var running = false

        fun isRunning(): Boolean = running

        fun setEnabled(context: Context, value: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, value)
                .apply()
        }

        fun start(context: Context) {
            setEnabled(context, true)
            val intent = Intent(context, SurveyLogService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SurveyLogService::class.java))
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, false)
                .apply()
        }

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false)

        fun entryCount(context: Context): Int =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_ENTRIES, 0)

        fun intervalMinutes(context: Context): Int =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_INTERVAL, DEFAULT_INTERVAL_MINUTES)

        fun latestLog(context: Context): File? {
            val dir = context.getExternalFilesDir("logs") ?: File(context.filesDir, "logs")
            return dir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".jsonl") }
                ?.maxByOrNull { it.lastModified() }
        }
    }
}
