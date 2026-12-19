package org.signalscout.app

enum class ObservationKind {
    WIFI,
    CELL
}

data class Observation(
    val kind: ObservationKind,
    val title: String,
    val details: String,
    val timestampUtc: String,
    val ssid: String? = null,
    val bssid: String? = null,
    val frequencyMhz: Int? = null,
    val channel: Int? = null,
    val rssi: Int? = null,
    val security: String? = null,
    val flags: String? = null,
    val mcc: String? = null,
    val mnc: String? = null,
    val lacTac: String? = null,
    val cidPci: String? = null,
    val network: String? = null,
    val registered: Boolean? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyM: Float? = null
)
