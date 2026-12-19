package org.signalscout.app

import android.location.Location
import android.location.LocationListener
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MapActivity : AppCompatActivity() {

    private lateinit var mapView: SurveyMapView
    private lateinit var subtitle: TextView
    private lateinit var emptyState: View
    private lateinit var selectionCard: View
    private lateinit var selectionTitle: TextView
    private lateinit var selectionBody: TextView
    private lateinit var selectionChevron: ImageView
    private lateinit var selectionDetails: LinearLayout
    private lateinit var mapAttribution: TextView
    private lateinit var scanner: SignalScanner

    private val modeChips = mutableListOf<Pair<SurveyMapView.MapMode, TextView>>()
    private var currentMode = SurveyMapView.MapMode.TWO_D

    private var selected: Observation? = null
    private var selectionExpanded = false
    private var deviceFix: Location? = null
    private var locating = false
    private var locateListener: LocationListener? = null
    private var locateTimeout: Job? = null
    private var pendingUserToast = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_map)

        scanner = SignalScanner(this)
        mapView = findViewById(R.id.map_view)
        subtitle = findViewById(R.id.map_subtitle)
        emptyState = findViewById(R.id.map_empty)
        selectionCard = findViewById(R.id.map_selection)
        selectionTitle = findViewById(R.id.map_selection_title)
        selectionBody = findViewById(R.id.map_selection_body)
        selectionChevron = findViewById(R.id.map_selection_chevron)
        selectionDetails = findViewById(R.id.map_selection_details)
        mapAttribution = findViewById(R.id.map_attribution)

        modeChips += SurveyMapView.MapMode.TWO_D to findViewById(R.id.map_mode_2d)
        modeChips += SurveyMapView.MapMode.THREE_D to findViewById(R.id.map_mode_3d)
        modeChips += SurveyMapView.MapMode.SATELLITE to findViewById(R.id.map_mode_satellite)
        modeChips += SurveyMapView.MapMode.TERRAIN to findViewById(R.id.map_mode_terrain)
        modeChips.forEach { (mode, chip) ->
            chip.setOnClickListener { selectMapMode(mode) }
        }

        mapView.setObservations(ObservationStore.items)
        mapView.onSelectionChanged = { observation ->
            selected = observation
            selectionExpanded = false
            refreshUi()
        }

        findViewById<View>(R.id.map_back).setOnClickListener { finish() }
        findViewById<View>(R.id.map_fit).setOnClickListener {
            mapView.fitToObservations()
            refreshUi()
        }
        findViewById<View>(R.id.map_locate).setOnClickListener {
            if (scanner.hasLocationPermission()) {
                locate(userInitiated = true)
            } else {
                Toast.makeText(this@MapActivity, R.string.map_permission_body, Toast.LENGTH_LONG)
                    .show()
            }
        }
        selectionCard.setOnClickListener {
            if (selected != null) {
                selectionExpanded = !selectionExpanded
                refreshUi()
            }
        }

        selectMapMode(SurveyMapView.MapMode.TWO_D)
        refreshUi()
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                OuiDatabase.load(applicationContext)
                AreaLookup.load(applicationContext)
            }
            refreshUi()
        }
    }

    private fun selectMapMode(newMode: SurveyMapView.MapMode) {
        currentMode = newMode
        mapView.setMode(newMode)
        modeChips.forEach { (mode, chip) ->
            val active = mode == newMode
            chip.setBackgroundResource(
                if (active) R.drawable.bg_pill_primary else R.drawable.bg_pill_outline
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (active) R.color.primary_foreground else R.color.ink
                )
            )
        }
        mapAttribution.setText(
            when (newMode) {
                SurveyMapView.MapMode.SATELLITE -> R.string.map_attr_satellite
                SurveyMapView.MapMode.TERRAIN,
                SurveyMapView.MapMode.THREE_D -> R.string.map_attr_terrain
                else -> R.string.map_attribution
            }
        )
    }

    override fun onResume() {
        super.onResume()
        if (deviceFix == null) {
            // Never request location without permission; the main screen owns
            // the in-app disclosure and runtime permission prompt.
            if (scanner.hasLocationPermission()) {
                locate(userInitiated = false)
            } else {
                refreshUi()
            }
        }
    }

    override fun onPause() {
        locateTimeout?.cancel()
        locateTimeout = null
        stopListening()
        locating = false
        super.onPause()
    }

    /**
     * Asks the device for a location fix and draws it as the "You" marker.
     * A cached fix is used immediately; otherwise the request stays open until
     * a fix arrives or the timeout elapses. It never plots observations that
     * were recorded without a fix.
     */
    private fun locate(userInitiated: Boolean) {
        // Repeated taps on Locate must not restart the GNSS request; restarting
        // resets a cold fix. Just extend the window and keep listening.
        if (locateListener != null) {
            if (userInitiated) {
                pendingUserToast = true
                resetTimeout(USER_TIMEOUT_MS)
            }
            return
        }

        locateTimeout?.cancel()

        val cached = scanner.lastKnownLocation()
        if (cached != null && System.currentTimeMillis() - cached.time <= CACHE_MAX_AGE_MS) {
            pendingUserToast = false
            applyFix(cached)
            return
        }

        locating = true
        pendingUserToast = userInitiated
        refreshUi()

        locateListener = scanner.requestFreshLocation { fix ->
            if (isFinishing || isDestroyed) return@requestFreshLocation
            pendingUserToast = false
            applyFix(fix)
        }

        if (locateListener == null) {
            // No provider is enabled or permission was revoked.
            locating = false
            if (pendingUserToast) {
                pendingUserToast = false
                Toast.makeText(this, R.string.map_locate_failed, Toast.LENGTH_LONG).show()
            }
            refreshUi()
            return
        }

        resetTimeout(if (userInitiated) USER_TIMEOUT_MS else AUTO_TIMEOUT_MS)
    }

    private fun resetTimeout(timeoutMs: Long) {
        locateTimeout?.cancel()
        locateTimeout = lifecycleScope.launch {
            delay(timeoutMs)
            stopListening()
            locating = false
            if (pendingUserToast) {
                pendingUserToast = false
                Toast.makeText(this@MapActivity, R.string.map_locate_failed, Toast.LENGTH_LONG).show()
            }
            Log.i(TAG, "map_fix none")
            refreshUi()
        }
    }

    private fun applyFix(fix: Location) {
        locateTimeout?.cancel()
        locateTimeout = null
        stopListening()
        locating = false
        deviceFix = fix
        mapView.setDeviceLocation(fix.latitude, fix.longitude, fix.accuracy)
        Log.i(
            TAG,
            String.format(
                Locale.US,
                "map_fix lat=%.5f lon=%.5f acc=%.0fm",
                fix.latitude,
                fix.longitude,
                fix.accuracy
            )
        )
        refreshUi()
    }

    private fun stopListening() {
        scanner.stopLocationUpdates(locateListener)
        locateListener = null
    }

    override fun onDestroy() {
        locateTimeout?.cancel()
        stopListening()
        super.onDestroy()
    }

    private fun refreshUi() {
        val items = ObservationStore.items
        val located = items.count { it.latitude != null && it.longitude != null }
        val hasDevice = deviceFix != null

        subtitle.text = getString(R.string.map_count, located, items.size)
        emptyState.visibility =
            if (located == 0 && !hasDevice && !locating) View.VISIBLE else View.GONE

        val observation = selected
        if (observation != null && !selectionExpanded) {
            selectionTitle.text = titleFor(observation)
            selectionBody.text = bodyFor(observation)
        } else if (observation != null) {
            selectionTitle.text = titleFor(observation)
            selectionBody.text = bodyFor(observation)
        } else {
            selectionTitle.text = when {
                located == 0 && locating -> getString(R.string.map_locating_title)
                located == 0 && hasDevice -> getString(R.string.map_you_title)
                located == 0 && !scanner.hasLocationPermission() ->
                    getString(R.string.map_permission_title)
                located == 0 -> getString(R.string.map_nofix_title)
                else -> getString(R.string.map_hint_title)
            }
            selectionBody.text = when {
                located == 0 && locating -> getString(R.string.map_locating_body)
                located == 0 && hasDevice -> getString(R.string.map_you_body)
                located == 0 && !scanner.hasLocationPermission() ->
                    getString(R.string.map_permission_body)
                located == 0 -> getString(R.string.map_nofix_body)
                else -> getString(R.string.map_hint_body)
            }
        }

        val hasSelection = observation != null
        selectionChevron.visibility = if (hasSelection) View.VISIBLE else View.GONE
        selectionChevron.rotation = if (selectionExpanded) 180f else 0f
        selectionChevron.contentDescription = getString(
            if (selectionExpanded) R.string.collapse_details else R.string.expand_details
        )
        selectionDetails.visibility =
            if (hasSelection && selectionExpanded) View.VISIBLE else View.GONE
        if (hasSelection && selectionExpanded) {
            bindDetails(observation!!)
        } else {
            selectionDetails.removeAllViews()
        }
    }

    private fun titleFor(observation: Observation): String = when (observation.kind) {
        ObservationKind.WIFI ->
            observation.ssid?.takeIf { it.isNotBlank() }
                ?: getString(R.string.ssid_hidden)
        ObservationKind.CELL ->
            listOfNotNull(observation.network, observation.cidPci)
                .joinToString(" · ")
                .ifBlank { observation.title }
    }

    private fun bodyFor(observation: Observation): String {
        val parts = mutableListOf<String>()

        if (observation.kind == ObservationKind.WIFI) {
            ExportUtils.vendorFor(observation)?.let { parts += it }
            observation.bssid?.let { parts += it }
            observation.channel?.let { parts += getString(R.string.map_channel, it) }
            observation.security?.let { parts += it }
        } else {
            AreaLookup.labelFor(this, observation.latitude, observation.longitude)
                ?.takeIf { it.isNotBlank() }
                ?.let { parts += it }
            observation.mcc?.let { mcc ->
                observation.mnc?.let { mnc -> parts += getString(R.string.mcc_mnc, mcc, mnc) }
            }
            observation.lacTac?.let { parts += getString(R.string.map_lac, it) }
        }

        observation.rssi?.let { parts += getString(R.string.signal_dbm, it) }

        val lat = observation.latitude
        val lon = observation.longitude
        if (lat != null && lon != null) {
            parts += String.format(Locale.US, "%.5f, %.5f", lat, lon)
        }

        return parts.joinToString(" · ")
    }

    private fun bindDetails(observation: Observation) {
        val inflater = LayoutInflater.from(this)
        val unavailable = getString(R.string.info_unavailable)
        val rows = mutableListOf<Triple<Int, Int, String>>()

        fun orUnavailable(value: String?): String =
            value?.takeIf { it.isNotBlank() && it != "?" } ?: unavailable

        if (observation.kind == ObservationKind.WIFI) {
            rows += Triple(
                R.drawable.ic_wifi,
                R.string.label_ssid,
                observation.ssid?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.ssid_hidden)
            )
            rows += Triple(R.drawable.ic_tag, R.string.label_bssid, orUnavailable(observation.bssid))
            val vendor = when {
                ExportUtils.isRandomized(observation) -> getString(R.string.vendor_randomized)
                else -> ExportUtils.vendorFor(observation) ?: getString(R.string.vendor_unknown)
            }
            rows += Triple(R.drawable.ic_router, R.string.label_vendor, vendor)
            val channelText = when {
                observation.channel != null && observation.frequencyMhz != null ->
                    getString(
                        R.string.channel_frequency,
                        observation.channel,
                        observation.frequencyMhz
                    )
                observation.channel != null -> observation.channel.toString()
                observation.frequencyMhz != null -> "${observation.frequencyMhz} MHz"
                else -> unavailable
            }
            rows += Triple(R.drawable.ic_channel, R.string.label_channel, channelText)
            rows += signalRow(observation)
            rows += Triple(
                R.drawable.ic_security,
                R.string.label_security,
                orUnavailable(observation.security)
            )
            rows += Triple(
                R.drawable.ic_warning,
                R.string.label_flags,
                observation.flags?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.info_none)
            )
        } else {
            rows += Triple(
                R.drawable.ic_cell,
                R.string.label_network,
                orUnavailable(observation.network)
            )
            val area = AreaLookup.labelFor(this, observation.latitude, observation.longitude)
            rows += Triple(
                R.drawable.ic_pin,
                R.string.label_area,
                area ?: getString(R.string.area_unavailable)
            )
            val mcc = observation.mcc
            val mnc = observation.mnc
            val mccMnc = if (
                !mcc.isNullOrBlank() && !mnc.isNullOrBlank() && mcc != "?" && mnc != "?"
            ) {
                getString(R.string.mcc_mnc, mcc, mnc)
            } else {
                unavailable
            }
            rows += Triple(R.drawable.ic_tag, R.string.label_mcc_mnc, mccMnc)
            rows += Triple(
                R.drawable.ic_channel,
                R.string.label_lac_tac,
                orUnavailable(observation.lacTac)
            )
            rows += Triple(
                R.drawable.ic_pin,
                R.string.label_cid_pci,
                orUnavailable(observation.cidPci)
            )
            rows += signalRow(observation)
            rows += Triple(
                R.drawable.ic_check,
                R.string.label_state,
                getString(
                    if (observation.registered == true) {
                        R.string.state_registered
                    } else {
                        R.string.state_neighbor
                    }
                )
            )
        }

        rows += Triple(R.drawable.ic_pin, R.string.label_location, locationText(observation))
        rows += Triple(
            R.drawable.ic_clock,
            R.string.label_observed,
            observation.timestampUtc.replace("T", " ").replace("Z", " UTC")
                .ifBlank { unavailable }
        )

        selectionDetails.removeAllViews()
        rows.forEach { (iconRes, labelRes, value) ->
            val rowView = inflater.inflate(R.layout.item_detail_row, selectionDetails, false)
            rowView.findViewById<ImageView>(R.id.detail_icon).setImageResource(iconRes)
            rowView.findViewById<TextView>(R.id.detail_label).setText(labelRes)
            rowView.findViewById<TextView>(R.id.detail_value).text = value
            selectionDetails.addView(rowView)
        }
    }

    private fun signalRow(observation: Observation): Triple<Int, Int, String> {
        val rssi = observation.rssi
        val value = if (rssi == null) {
            getString(R.string.info_unavailable)
        } else {
            getString(R.string.signal_dbm, rssi)
        }
        return Triple(R.drawable.ic_signal, R.string.label_rssi, value)
    }

    private fun locationText(observation: Observation): String {
        val latitude = observation.latitude
        val longitude = observation.longitude
        if (latitude == null || longitude == null) {
            return getString(R.string.info_unavailable)
        }
        val accuracy = observation.accuracyM
        return if (accuracy != null && !accuracy.isNaN()) {
            getString(R.string.location_format, latitude, longitude, accuracy.toDouble())
        } else {
            getString(R.string.location_format_no_accuracy, latitude, longitude)
        }
    }

    companion object {
        private const val TAG = "Signally"
        private const val CACHE_MAX_AGE_MS = 5 * 60_000L
        private const val AUTO_TIMEOUT_MS = 20_000L
        private const val USER_TIMEOUT_MS = 60_000L
    }
}
