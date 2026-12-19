package org.signalscout.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * RFC 7946 GeoJSON export. Observations without a location fix are kept as
 * features with a null geometry so no data is silently dropped.
 */
object GeoJsonExporter {

    fun export(context: Context, observations: List<Observation>): File {
        val dir = ExportUtils.exportDir(context)
        val file = File(dir, "signally-${ExportUtils.stamp()}.geojson")

        val features = JSONArray()
        observations.forEach { observation ->
            val feature = JSONObject()
            feature.put("type", "Feature")

            val lat = observation.latitude
            val lon = observation.longitude
            if (lat != null && lon != null) {
                val coordinates = JSONArray().apply {
                    put(lon)
                    put(lat)
                }
                feature.put(
                    "geometry",
                    JSONObject().apply {
                        put("type", "Point")
                        put("coordinates", coordinates)
                    }
                )
            } else {
                feature.put("geometry", JSONObject.NULL)
            }

            feature.put("properties", propertiesFor(observation))
            features.put(feature)
        }

        val root = JSONObject().apply {
            put("type", "FeatureCollection")
            put("generator", "Signally ${appVersion(context)}")
            put("features", features)
        }

        file.writeText(root.toString(2))
        return file
    }

    @Suppress("DEPRECATION")
    private fun appVersion(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"

    private fun propertiesFor(observation: Observation): JSONObject {
        val props = JSONObject()
        props.put("kind", observation.kind.name.lowercase(Locale.US))
        props.put("title", observation.title)
        props.put("timestamp_utc", observation.timestampUtc)

        observation.ssid?.let { props.put("ssid", it) }
        observation.bssid?.let { props.put("bssid", it) }
        ExportUtils.vendorFor(observation)?.let { props.put("vendor", it) }
        if (ExportUtils.isRandomized(observation)) {
            props.put("randomized_mac", true)
        }
        observation.frequencyMhz?.let { props.put("frequency_mhz", it) }
        observation.channel?.let { props.put("channel", it) }
        observation.rssi?.let { props.put("rssi_dbm", it) }
        observation.security?.let { props.put("security", it) }
        observation.flags?.let { props.put("flags", it) }
        observation.mcc?.let { props.put("mcc", it) }
        observation.mnc?.let { props.put("mnc", it) }
        observation.lacTac?.let { props.put("lac_tac", it) }
        observation.cidPci?.let { props.put("cid_pci", it) }
        observation.network?.let { props.put("network", it) }
        observation.registered?.let { props.put("registered", it) }
        observation.accuracyM?.let { props.put("accuracy_m", it.toDouble()) }
        return props
    }
}
