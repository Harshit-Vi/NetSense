package com.netsense.rci.privacy

/**
 * On-device geohash encoder converting coordinates to a 7-character base-32 cell ID.
 * Raw coordinates must never be persisted, logged, or transmitted.
 */
data class GeohashBounds(
    val latMin: Double,
    val latMax: Double,
    val lonMin: Double,
    val lonMax: Double
) {
    val centerLat: Double get() = (latMin + latMax) / 2.0
    val centerLon: Double get() = (lonMin + lonMax) / 2.0
    val latSpan: Double get() = latMax - latMin
    val lonSpan: Double get() = lonMax - lonMin
}

object Geohash {
    private const val BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"
    private val BASE32_INDEX: IntArray = IntArray(128) { -1 }.apply {
        BASE32.forEachIndexed { idx, c -> this[c.code] = idx }
    }
    const val DEFAULT_PRECISION = 7

    fun decodeBounds(geohash: String): GeohashBounds {
        val normalized = geohash.trim().lowercase()
        require(normalized.isNotEmpty()) { "Geohash must not be empty" }
        var latMin = -90.0
        var latMax = 90.0
        var lonMin = -180.0
        var lonMax = 180.0
        var isEvenBit = true

        for (c in normalized) {
            val code = c.code
            val value = if (code in BASE32_INDEX.indices) BASE32_INDEX[code] else -1
            require(value >= 0) { "Invalid geohash character '$c' in '$geohash'" }
            for (maskBit in 4 downTo 0) {
                val bitOn = (value ushr maskBit) and 1 == 1
                if (isEvenBit) {
                    val mid = (lonMin + lonMax) / 2.0
                    if (bitOn) lonMin = mid else lonMax = mid
                } else {
                    val mid = (latMin + latMax) / 2.0
                    if (bitOn) latMin = mid else latMax = mid
                }
                isEvenBit = !isEvenBit
            }
        }
        return GeohashBounds(latMin = latMin, latMax = latMax, lonMin = lonMin, lonMax = lonMax)
    }

    fun encode(latitude: Double, longitude: Double, precision: Int = DEFAULT_PRECISION): String {
        require(latitude in -90.0..90.0) { "Latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "Longitude out of range: $longitude" }
        require(precision in 5..7) { "Geohash precision must be 5..7, got $precision" }

        var latMin = -90.0
        var latMax = 90.0
        var lonMin = -180.0
        var lonMax = 180.0
        var isEvenBit = true
        var bit = 0
        var ch = 0
        val out = StringBuilder(precision)

        while (out.length < precision) {
            if (isEvenBit) {
                val mid = (lonMin + lonMax) / 2.0
                if (longitude >= mid) {
                    ch = ch or (1 shl (4 - bit))
                    lonMin = mid
                } else {
                    lonMax = mid
                }
            } else {
                val mid = (latMin + latMax) / 2.0
                if (latitude >= mid) {
                    ch = ch or (1 shl (4 - bit))
                    latMin = mid
                } else {
                    latMax = mid
                }
            }
            isEvenBit = !isEvenBit
            if (bit < 4) {
                bit++
            } else {
                out.append(BASE32[ch])
                bit = 0
                ch = 0
            }
        }
        return out.toString()
    }
}
