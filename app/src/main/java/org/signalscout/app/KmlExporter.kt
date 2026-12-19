package org.signalscout.app

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * Keyhole Markup Language export for Google Earth and other KML readers.
 * Located observations are written as Point placemarks; observations without a
 * fix are kept in a separate folder so nothing is lost.
 */
object KmlExporter {

    fun export(context: Context, observations: List<Observation>): File {
        val dir = ExportUtils.exportDir(context)
        val file = File(dir, "signally-${ExportUtils.stamp()}.kml")

        val located = observations.filter { it.latitude != null && it.longitude != null }
        val unlocated = observations.filter { it.latitude == null || it.longitude == null }

        file.bufferedWriter().use { writer ->
            writer.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            writer.appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2">""")
            writer.appendLine("<Document>")
            writer.appendLine("<name>Signally observations</name>")
            writer.appendLine(style("wifi", "0F766E"))
            writer.appendLine(style("cell", "1D4ED8"))
            writer.appendLine("<Folder>")
            writer.appendLine("<name>Located</name>")
            located.forEach { writer.appendLine(placemark(it, withGeometry = true)) }
            writer.appendLine("</Folder>")

            if (unlocated.isNotEmpty()) {
                writer.appendLine("<Folder>")
                writer.appendLine("<name>No location</name>")
                unlocated.forEach { writer.appendLine(placemark(it, withGeometry = false)) }
                writer.appendLine("</Folder>")
            }

            writer.appendLine("</Document>")
            writer.appendLine("</kml>")
        }

        return file
    }

    private fun style(id: String, color: String): String = """
        <Style id="$id">
          <IconStyle>
            <color>FF$color</color>
            <scale>1.0</scale>
          </IconStyle>
          <LabelStyle><scale>0.8</scale></LabelStyle>
        </Style>
    """.trimIndent()

    private fun placemark(observation: Observation, withGeometry: Boolean): String {
        val styleId = if (observation.kind == ObservationKind.WIFI) "wifi" else "cell"
        val name = if (observation.kind == ObservationKind.WIFI) {
            observation.ssid?.takeIf { it.isNotBlank() } ?: "(hidden SSID)"
        } else {
            listOfNotNull(observation.network, observation.cidPci)
                .joinToString(" ")
                .ifBlank { observation.title }
        }

        val builder = StringBuilder()
        builder.appendLine("<Placemark>")
        builder.appendLine("<name>${escape(name)}</name>")
        builder.appendLine("<description>${escape(description(observation))}</description>")
        builder.appendLine("<styleUrl>#$styleId</styleUrl>")
        builder.appendLine("<TimeStamp><when>${escape(observation.timestampUtc)}</when></TimeStamp>")
        builder.appendLine("<ExtendedData>")
        extendedData(observation).forEach { (key, value) ->
            builder.appendLine("<Data name=\"${escape(key)}\"><value>${escape(value)}</value></Data>")
        }
        builder.appendLine("</ExtendedData>")

        if (withGeometry) {
            val lat = observation.latitude!!
            val lon = observation.longitude!!
            builder.appendLine(
                "<Point><coordinates>${format(lon)},${format(lat)},0</coordinates></Point>"
            )
        }

        builder.appendLine("</Placemark>")
        return builder.toString().trimEnd()
    }

    private fun description(observation: Observation): String {
        val parts = mutableListOf<String>()
        if (observation.kind == ObservationKind.WIFI) {
            observation.bssid?.let { parts += "BSSID: $it" }
            ExportUtils.vendorFor(observation)?.let { parts += "Vendor: $it" }
            observation.channel?.let { parts += "Channel: $it" }
            observation.frequencyMhz?.let { parts += "Frequency: $it MHz" }
            observation.security?.let { parts += "Security: $it" }
            observation.flags?.takeIf { it.isNotBlank() }?.let { parts += "Flags: $it" }
        } else {
            observation.network?.let { parts += "Network: $it" }
            observation.mcc?.let { mcc ->
                observation.mnc?.let { mnc -> parts += "MCC/MNC: $mcc/$mnc" }
            }
            observation.lacTac?.let { parts += "LAC/TAC: $it" }
            observation.cidPci?.let { parts += "Cell/PCI: $it" }
            observation.registered?.let { parts += "Registered: $it" }
        }
        observation.rssi?.let { parts += "Signal: $it dBm" }
        observation.accuracyM?.let { parts += "Accuracy: ${it.toInt()} m" }
        return parts.joinToString("\n")
    }

    private fun extendedData(observation: Observation): List<Pair<String, String>> {
        val data = mutableListOf<Pair<String, String>>()
        data += "kind" to observation.kind.name.lowercase(Locale.US)
        observation.ssid?.let { data += "ssid" to it }
        observation.bssid?.let { data += "bssid" to it }
        ExportUtils.vendorFor(observation)?.let { data += "vendor" to it }
        if (ExportUtils.isRandomized(observation)) data += "randomized_mac" to "true"
        observation.frequencyMhz?.let { data += "frequency_mhz" to it.toString() }
        observation.channel?.let { data += "channel" to it.toString() }
        observation.rssi?.let { data += "rssi_dbm" to it.toString() }
        observation.security?.let { data += "security" to it }
        observation.flags?.let { data += "flags" to it }
        observation.mcc?.let { data += "mcc" to it }
        observation.mnc?.let { data += "mnc" to it }
        observation.lacTac?.let { data += "lac_tac" to it }
        observation.cidPci?.let { data += "cid_pci" to it }
        observation.network?.let { data += "network" to it }
        observation.registered?.let { data += "registered" to it.toString() }
        observation.accuracyM?.let { data += "accuracy_m" to it.toString() }
        data += "timestamp_utc" to observation.timestampUtc
        return data
    }

    private fun format(value: Double): String = String.format(Locale.US, "%.7f", value)

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
