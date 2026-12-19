package org.signalscout.app

import android.content.Context
import java.util.zip.GZIPInputStream

/**
 * Offline OUI (Organizationally Unique Identifier) lookup.
 *
 * The table maps the first 24 bits of a MAC address to the organization that
 * registered it. Data is bundled as a gzip asset generated from the public IEEE
 * MA-L registry, so lookups never touch the network.
 */
object OuiDatabase {

    private const val ASSET = "oui.tsv.gz.bin"

    @Volatile
    private var table: HashMap<String, String>? = null

    @Volatile
    private var loading = false

    fun isLoaded(): Boolean = table != null

    /** Loads the table once. Safe to call from any thread; repeated calls are cheap. */
    fun load(context: Context) {
        if (table != null || loading) return
        loading = true
        val map = HashMap<String, String>(48_000)
        runCatching {
            context.applicationContext.assets.open(ASSET).use { raw ->
                GZIPInputStream(raw, 16 * 1024).bufferedReader().use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.length > 7 && line[6] == '\t') {
                            map[line.substring(0, 6)] = line.substring(7)
                        }
                        line = reader.readLine()
                    }
                }
            }
        }
        table = map
        loading = false
    }

    /** Returns the registered vendor for a BSSID, or null when unknown. */
    fun vendorFor(bssid: String?): String? {
        val prefix = prefix(bssid) ?: return null
        return table?.get(prefix)
    }

    /**
     * True when the address is locally administered (second-least-significant bit
     * of the first octet). Those addresses are randomized by the client or set by
     * the access point, so an OUI lookup is meaningless for them.
     */
    fun isLocallyAdministered(bssid: String?): Boolean {
        val prefix = prefix(bssid) ?: return false
        val firstOctet = prefix.substring(0, 2).toIntOrNull(16) ?: return false
        return firstOctet and 0x02 != 0
    }

    fun prefix(bssid: String?): String? {
        if (bssid.isNullOrBlank()) return null
        val hex = StringBuilder(6)
        for (char in bssid) {
            if (char == ':' || char == '-' || char == '.') continue
            if (hex.length == 6) break
            if (!char.isHexDigit()) return null
            hex.append(char.uppercaseChar())
        }
        return if (hex.length == 6) hex.toString() else null
    }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}
