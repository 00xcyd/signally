package org.signalscout.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object ExportUtils {

    fun exportDir(context: Context): File {
        val dir = context.getExternalFilesDir("exports") ?: File(context.filesDir, "exports")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

    /** Vendor name for a Wi-Fi observation, or null for cells/unknown/randomized MACs. */
    fun vendorFor(observation: Observation): String? {
        if (observation.kind != ObservationKind.WIFI) return null
        if (OuiDatabase.isLocallyAdministered(observation.bssid)) return null
        return OuiDatabase.vendorFor(observation.bssid)
    }

    fun isRandomized(observation: Observation): Boolean =
        observation.kind == ObservationKind.WIFI &&
            OuiDatabase.isLocallyAdministered(observation.bssid)
}
