package org.signalscout.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityNr
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicReference

class SignalScanner(private val context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val telephonyManager =
        appContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun hasPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            locationManager.isLocationEnabled
        } else {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }

    fun isWifiEnabled(): Boolean = wifiManager.isWifiEnabled

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun scanWifi(): List<Observation> = withContext(Dispatchers.IO) {
        if (!hasLocationPermission() || !isLocationEnabled()) {
            return@withContext emptyList()
        }

        coroutineScope {
            // Request the location fix while the Wi-Fi scan is running so the
            // two slow radio operations do not add up.
            val locationDeferred = async { currentLocation() }

            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            val resultsReady = CompletableDeferred<Unit>()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(receiverContext: Context?, intent: Intent?) {
                    if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                        resultsReady.complete(Unit)
                    }
                }
            }

            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

            try {
                @Suppress("DEPRECATION")
                val started = runCatching { wifiManager.startScan() }.getOrDefault(false)
                if (started) {
                    withTimeoutOrNull(8_000) { resultsReady.await() }
                }

                @Suppress("DEPRECATION")
                var results = wifiManager.scanResults ?: emptyList()
                val deadline = System.currentTimeMillis() + 7_000
                while (results.isEmpty() && System.currentTimeMillis() < deadline) {
                    delay(500)
                    @Suppress("DEPRECATION")
                    results = wifiManager.scanResults ?: emptyList()
                }

                val location = locationDeferred.await()
                Log.i(
                    TAG,
                    "wifi startScan=$started results=${results.size} fix=${location?.describe() ?: "none"}"
                )

                results
                    .filter { !it.SSID.isNullOrBlank() || !it.BSSID.isNullOrBlank() }
                    .sortedByDescending { it.level }
                    .map { result ->
                        val security = securityLabel(result.capabilities)
                        val flags = flagList(result.capabilities)
                        val channel = channelForFrequency(result.frequency)
                        val detailParts = mutableListOf<String>()
                        detailParts += result.BSSID ?: "BSSID ?"
                        detailParts += "${result.level} dBm"
                        detailParts += channel?.let { "ch $it" } ?: "${result.frequency} MHz"
                        detailParts += security
                        if (flags.isNotEmpty()) detailParts += flags.joinToString(" ")

                        Observation(
                            kind = ObservationKind.WIFI,
                            title = result.SSID?.takeIf { it.isNotBlank() } ?: "(hidden SSID)",
                            details = detailParts.joinToString(" · "),
                            timestampUtc = nowUtc(),
                            ssid = result.SSID,
                            bssid = result.BSSID,
                            frequencyMhz = result.frequency,
                            channel = channel,
                            rssi = result.level,
                            security = security,
                            flags = flags.joinToString(" "),
                            latitude = location?.latitude,
                            longitude = location?.longitude,
                            accuracyM = location?.accuracy
                        )
                    }
            } finally {
                runCatching { appContext.unregisterReceiver(receiver) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun scanCell(): List<Observation> = withContext(Dispatchers.IO) {
        if (!hasLocationPermission()) {
            return@withContext emptyList()
        }

        coroutineScope {
            val locationDeferred = async { currentLocation() }
            val cells = runCatching { telephonyManager.allCellInfo }.getOrNull() ?: emptyList()
            val location = locationDeferred.await()
            Log.i(
                TAG,
                "cell results=${cells.size} fix=${location?.describe() ?: "none"}"
            )
            cells.mapNotNull { cell -> cellToObservation(cell, location) }
        }
    }

    /**
     * Returns the best location available right now: a location fix that is
     * either already cached or requested from every enabled provider for up to
     * [timeoutMs]. The GNSS engine only starts producing fixes while a request
     * is active, so asking for lastKnownLocation alone is usually empty.
     */
    @SuppressLint("MissingPermission")
    suspend fun currentLocation(timeoutMs: Long = 7_000L): Location? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission()) {
            return@withContext null
        }

        val lastKnown = lastKnownLocation()
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).filter { provider ->
            runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
        }

        if (providers.isEmpty()) {
            Log.i(TAG, "location providers=none last=${lastKnown?.describe() ?: "none"}")
            return@withContext lastKnown
        }

        val fresh = AtomicReference<Location?>(null)
        val firstUsable = CompletableDeferred<Location>()
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val previous = fresh.get()
                if (previous == null || isBetter(location, previous)) {
                    fresh.set(location)
                }
                if (location.accuracy in 0f..60f && !firstUsable.isCompleted) {
                    firstUsable.complete(location)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

            override fun onProviderEnabled(provider: String) {}

            override fun onProviderDisabled(provider: String) {}
        }

        providers.forEach { provider ->
            runCatching {
                locationManager.requestLocationUpdates(
                    provider,
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
            }.onFailure { Log.w(TAG, "location request failed provider=$provider", it) }
        }

        val usable = withTimeoutOrNull(timeoutMs) { firstUsable.await() }
        providers.forEach { provider ->
            runCatching { locationManager.removeUpdates(listener) }
        }

        val freshFix = usable ?: fresh.get()
        val chosen = pickLocation(freshFix, lastKnown)
        Log.i(
            TAG,
            "location providers=${providers.joinToString(",")} " +
                "fresh=${freshFix?.describe() ?: "none"} " +
                "last=${lastKnown?.describe() ?: "none"}"
        )
        chosen
    }

    private fun isBetter(candidate: Location, current: Location): Boolean {
        if (candidate.accuracy != current.accuracy) return candidate.accuracy < current.accuracy
        return candidate.time > current.time
    }

    private fun pickLocation(fresh: Location?, lastKnown: Location?): Location? {
        if (fresh == null) return lastKnown
        if (lastKnown == null) return fresh
        val lastAge = System.currentTimeMillis() - lastKnown.time
        return if (lastAge in 0..120_000 && lastKnown.accuracy + 25f < fresh.accuracy) {
            lastKnown
        } else {
            fresh
        }
    }

    private fun Location.describe(): String = String.format(
        Locale.US,
        "%.5f,%.5f acc=%.0fm age=%ds",
        latitude,
        longitude,
        accuracy,
        (System.currentTimeMillis() - time) / 1000
    )

    @Suppress("DEPRECATION")
    private fun cellToObservation(cell: CellInfo, location: Location?): Observation? {
        val registered = cell.isRegistered
        val timestamp = nowUtc()

        return when (cell) {
            is CellInfoGsm -> {
                val id = cell.cellIdentity
                val strength = cell.cellSignalStrength.dbm
                Observation(
                    kind = ObservationKind.CELL,
                    title = "GSM · ${id.mcc.ifUnknown()}${id.mnc.ifUnknown()}",
                    details = "LAC ${id.lac.ifUnknown()} · CID ${id.cid.ifUnknown()} · $strength dBm${registeredSuffix(registered)}",
                    timestampUtc = timestamp,
                    mcc = id.mcc.ifUnknown(),
                    mnc = id.mnc.ifUnknown(),
                    lacTac = id.lac.ifUnknown(),
                    cidPci = id.cid.ifUnknown(),
                    network = "GSM",
                    rssi = strength,
                    registered = registered,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    accuracyM = location?.accuracy
                )
            }

            is CellInfoWcdma -> {
                val id = cell.cellIdentity
                val strength = cell.cellSignalStrength.dbm
                Observation(
                    kind = ObservationKind.CELL,
                    title = "WCDMA · ${id.mcc.ifUnknown()}${id.mnc.ifUnknown()}",
                    details = "LAC ${id.lac.ifUnknown()} · CID ${id.cid.ifUnknown()} · $strength dBm${registeredSuffix(registered)}",
                    timestampUtc = timestamp,
                    mcc = id.mcc.ifUnknown(),
                    mnc = id.mnc.ifUnknown(),
                    lacTac = id.lac.ifUnknown(),
                    cidPci = id.cid.ifUnknown(),
                    network = "WCDMA",
                    rssi = strength,
                    registered = registered,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    accuracyM = location?.accuracy
                )
            }

            is CellInfoLte -> {
                val id = cell.cellIdentity
                val strength = cell.cellSignalStrength.dbm
                Observation(
                    kind = ObservationKind.CELL,
                    title = "LTE · ${id.mcc.ifUnknown()}${id.mnc.ifUnknown()}",
                    details = "TAC ${id.tac.ifUnknown()} · CI ${id.ci.ifUnknown()} · PCI ${id.pci.ifUnknown()} · $strength dBm${registeredSuffix(registered)}",
                    timestampUtc = timestamp,
                    mcc = id.mcc.ifUnknown(),
                    mnc = id.mnc.ifUnknown(),
                    lacTac = id.tac.ifUnknown(),
                    cidPci = "${id.ci.ifUnknown()}/${id.pci.ifUnknown()}",
                    network = "LTE",
                    rssi = strength,
                    registered = registered,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    accuracyM = location?.accuracy
                )
            }

            is CellInfoCdma -> {
                val id = cell.cellIdentity
                val strength = cell.cellSignalStrength.dbm
                Observation(
                    kind = ObservationKind.CELL,
                    title = "CDMA · NID ${id.networkId.ifUnknown()}",
                    details = "SID ${id.systemId.ifUnknown()} · BSID ${id.basestationId.ifUnknown()} · $strength dBm${registeredSuffix(registered)}",
                    timestampUtc = timestamp,
                    lacTac = id.networkId.ifUnknown(),
                    cidPci = id.basestationId.ifUnknown(),
                    network = "CDMA",
                    rssi = strength,
                    registered = registered,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    accuracyM = location?.accuracy
                )
            }

            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cellToNr(cell, location, registered, timestamp)
                } else {
                    null
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun cellToNr(
        cell: CellInfo,
        location: Location?,
        registered: Boolean,
        timestamp: String
    ): Observation {
        val nr = cell as CellInfoNr
        val id = nr.cellIdentity as CellIdentityNr
        val strength = nr.cellSignalStrength.dbm
        val mcc = id.mccString ?: "?"
        val mnc = id.mncString ?: "?"

        return Observation(
            kind = ObservationKind.CELL,
            title = "NR · $mcc$mnc",
            details = "TAC ${id.tac.ifUnknown()} · NCI ${id.nci.ifUnknown()} · PCI ${id.pci.ifUnknown()} · $strength dBm${registeredSuffix(registered)}",
            timestampUtc = timestamp,
            mcc = mcc,
            mnc = mnc,
            lacTac = id.tac.ifUnknown(),
            cidPci = "${id.nci.ifUnknown()}/${id.pci.ifUnknown()}",
            network = "NR",
            rssi = strength,
            registered = registered,
            latitude = location?.latitude,
            longitude = location?.longitude,
            accuracyM = location?.accuracy
        )
    }

    /**
     * Starts a continuous location request on every enabled provider and
     * delivers updates on the main thread. The caller owns the returned
     * listener and must pass it to [stopLocationUpdates].
     */
    @SuppressLint("MissingPermission")
    fun requestFreshLocation(onFix: (Location) -> Unit): LocationListener? {
        if (!hasLocationPermission()) return null

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).filter { provider ->
            runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        if (providers.isEmpty()) {
            Log.i(TAG, "watch providers=none")
            return null
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onFix(location)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

            override fun onProviderEnabled(provider: String) {}

            override fun onProviderDisabled(provider: String) {}
        }

        providers.forEach { provider ->
            runCatching {
                locationManager.requestLocationUpdates(
                    provider,
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
            }.onFailure { Log.w(TAG, "watch request failed provider=$provider", it) }
        }
        Log.i(TAG, "watch started providers=${providers.joinToString(",")}")
        return listener
    }

    @SuppressLint("MissingPermission")
    fun stopLocationUpdates(listener: LocationListener?) {
        if (listener == null) return
        runCatching { locationManager.removeUpdates(listener) }
        Log.i(TAG, "watch stopped")
    }

    @SuppressLint("MissingPermission")
    fun lastKnownLocation(): Location? {
        if (!hasLocationPermission()) {
            return null
        }

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )

        return providers
            .mapNotNull { provider ->
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            }
            .maxByOrNull { it.time }
    }

    private fun securityLabel(capabilities: String): String {
        val caps = capabilities.uppercase(Locale.US)
        return when {
            caps.contains("WPA3") -> "WPA3"
            caps.contains("WPA2") -> "WPA2"
            caps.contains("WPA") -> "WPA"
            caps.contains("WEP") -> "WEP"
            else -> "Open"
        }
    }

    private fun flagList(capabilities: String): List<String> {
        val caps = capabilities.uppercase(Locale.US)
        val flags = mutableListOf<String>()
        if (caps.contains("WPS")) flags += "WPS"
        if (caps.contains("WEP")) flags += "WEP"
        if (caps.contains("TKIP")) flags += "TKIP"
        if (!caps.contains("WPA") && !caps.contains("WEP")) flags += "OPEN"
        return flags
    }

    private fun channelForFrequency(frequencyMhz: Int): Int? = when {
        frequencyMhz == 2484 -> 14
        frequencyMhz in 2412..2472 -> (frequencyMhz - 2407) / 5
        frequencyMhz in 5170..5895 -> (frequencyMhz - 5000) / 5
        frequencyMhz in 5955..7115 -> (frequencyMhz - 5950) / 5
        else -> null
    }

    private fun registeredSuffix(registered: Boolean): String =
        if (registered) " · registered" else ""

    private fun Int.ifUnknown(): String =
        if (this == Int.MAX_VALUE || this < 0) "?" else this.toString()

    private fun Long.ifUnknown(): String =
        if (this == Long.MAX_VALUE || this < 0) "?" else this.toString()

    private fun nowUtc(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    companion object {
        private const val TAG = "SignalScanner"
    }
}
