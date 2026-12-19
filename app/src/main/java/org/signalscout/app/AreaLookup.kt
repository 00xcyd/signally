package org.signalscout.app

import android.content.Context
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.FileNotFoundException
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong

/**
 * Offline reverse geocoder for human-readable area labels such as
 * "Near Ikeja City Mall, Lagos". Uses a bundled compact table of landmarks,
 * neighbourhoods, and cities; no network access and no location data leaves
 * the device.
 */
object AreaLookup {

    private const val ASSET = "areas.bin"

    private data class AreaPoint(
        val lat: Double,
        val lon: Double,
        val radiusKm: Double,
        val kind: Int,
        val name: String
    )

    private const val KIND_CITY = 0
    private const val KIND_LANDMARK = 2
    private const val LANDMARK_WEIGHT = 1.25

    @Volatile
    private var loaded = false
    private val points = ArrayList<AreaPoint>(14_000)
    private val cache = HashMap<Long, String>(512)
    private val lock = Any()

    fun isLoaded(): Boolean = loaded

    /**
     * Loads the compact binary table. Call from a background thread; safe to
     * call repeatedly (subsequent calls return immediately once loaded).
     */
    fun load(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val started = System.currentTimeMillis()
            val parsed = ArrayList<AreaPoint>(14_000)
            try {
                val raw = context.applicationContext.assets.open(ASSET)
                DataInputStream(BufferedInputStream(raw, 32_768)).use { input ->
                    val count = input.readInt()
                    if (count <= 0 || count > 200_000) return
                    parsed.ensureCapacity(count)
                    val nameBytes = ByteArray(128)
                    repeat(count) {
                        val lat = input.readFloat().toDouble()
                        val lon = input.readFloat().toDouble()
                        val radius = input.readFloat().toDouble()
                        val kind = input.readUnsignedByte()
                        val nameLen = input.readUnsignedShort()
                        if (nameLen <= 0 || nameLen > 128) return
                        input.readFully(nameBytes, 0, nameLen)
                        parsed.add(
                            AreaPoint(
                                lat,
                                lon,
                                radius,
                                kind,
                                String(nameBytes, 0, nameLen, Charsets.UTF_8)
                            )
                        )
                    }
                }
            } catch (e: FileNotFoundException) {
                return
            } catch (e: java.io.IOException) {
                return
            }
            points.clear()
            points.addAll(parsed)
            cache.clear()
            loaded = true
            android.util.Log.i(
                "Signally",
                "areas_loaded n=${parsed.size} ms=${System.currentTimeMillis() - started}"
            )
        }
    }

    /**
     * Returns a short area label for the coordinates, or null when the lookup
     * table is not loaded yet or no place is close enough. Never loads the
     * table on the calling thread.
     */
    fun labelFor(context: Context, latitude: Double?, longitude: Double?): String? {
        if (!loaded) return null
        if (latitude == null || longitude == null) return null
        if (latitude.isNaN() || longitude.isNaN()) return null

        val key = (latitude * 2_000.0).roundToLong() * 10_000_000L +
            (longitude * 2_000.0).roundToLong()
        synchronized(cache) {
            cache[key]?.let { return it.ifEmpty { null } }
        }
        val label = computeLabel(latitude, longitude)
        synchronized(cache) {
            if (cache.size >= 512) cache.clear()
            cache[key] = label ?: ""
        }
        return label
    }

    private fun computeLabel(latitude: Double, longitude: Double): String? {
        var best: AreaPoint? = null
        var bestRatio = Double.MAX_VALUE
        var nearestCity: AreaPoint? = null
        var nearestCityDistance = Double.MAX_VALUE
        var majorCity: AreaPoint? = null
        var majorCityDistance = Double.MAX_VALUE

        for (point in points) {
            val distance = distanceKm(latitude, longitude, point.lat, point.lon)
            if (point.kind == KIND_CITY) {
                if (distance < nearestCityDistance) {
                    nearestCityDistance = distance
                    nearestCity = point
                }
                if (distance <= 80.0) {
                    val current = majorCity
                    if (current == null || point.radiusKm > current.radiusKm ||
                        (point.radiusKm == current.radiusKm && distance < majorCityDistance)
                    ) {
                        majorCity = point
                        majorCityDistance = distance
                    }
                }
            }
            val effectiveRadius =
                point.radiusKm * if (point.kind == KIND_LANDMARK) LANDMARK_WEIGHT else 1.0
            if (distance <= effectiveRadius) {
                val ratio = distance / effectiveRadius
                if (ratio < bestRatio) {
                    bestRatio = ratio
                    best = point
                }
            }
        }

        val chosen = best ?: nearestCity?.takeIf { nearestCityDistance <= 150.0 } ?: return null
        val city = listOfNotNull(majorCity, nearestCity?.takeIf { nearestCityDistance <= 80.0 })
            .firstOrNull { !it.name.equals(chosen.name, ignoreCase = true) }
        val suffix = if (city != null) ", ${city.name}" else ""
        return "Near ${chosen.name}$suffix"
    }

    private fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val x = (lon2 - lon1) * 111.32 * cos(Math.toRadians((lat1 + lat2) / 2.0))
        val y = (lat2 - lat1) * 110.57
        return hypot(x, y)
    }
}
