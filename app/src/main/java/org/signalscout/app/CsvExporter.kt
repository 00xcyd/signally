package org.signalscout.app

import android.content.Context
import java.io.File
import java.util.Locale

object CsvExporter {

    private val header = listOf(
        "kind",
        "timestamp_utc",
        "ssid",
        "bssid",
        "frequency_mhz",
        "channel",
        "rssi_dbm",
        "security",
        "flags",
        "mcc",
        "mnc",
        "lac_tac",
        "cid_pci",
        "network",
        "registered",
        "latitude",
        "longitude",
        "accuracy_m",
        "vendor"
    )

    fun export(context: Context, observations: List<Observation>): File {
        val dir = ExportUtils.exportDir(context)
        val file = File(dir, "signally-${ExportUtils.stamp()}.csv")
        file.bufferedWriter().use { writer ->
            writer.appendLine(header.joinToString(","))
            observations.forEach { observation ->
                val row = listOf(
                    observation.kind.name.lowercase(Locale.US),
                    observation.timestampUtc,
                    observation.ssid.orEmpty(),
                    observation.bssid.orEmpty(),
                    observation.frequencyMhz?.toString().orEmpty(),
                    observation.channel?.toString().orEmpty(),
                    observation.rssi?.toString().orEmpty(),
                    observation.security.orEmpty(),
                    observation.flags.orEmpty(),
                    observation.mcc.orEmpty(),
                    observation.mnc.orEmpty(),
                    observation.lacTac.orEmpty(),
                    observation.cidPci.orEmpty(),
                    observation.network.orEmpty(),
                    observation.registered?.toString().orEmpty(),
                    observation.latitude?.toString().orEmpty(),
                    observation.longitude?.toString().orEmpty(),
                    observation.accuracyM?.toString().orEmpty(),
                    ExportUtils.vendorFor(observation).orEmpty()
                )
                writer.appendLine(row.joinToString(",") { csvEscape(it) })
            }
        }

        return file
    }

    private fun csvEscape(value: String): String {
        val needsQuotes = value.contains(',') ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        return if (needsQuotes) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }
}
