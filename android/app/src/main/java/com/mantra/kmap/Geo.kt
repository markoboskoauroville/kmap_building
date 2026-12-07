package com.mantra.kmap

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

object Geo {

    const val EARTH_R = 6371008.8

    const val MERC_LAT_LIMIT = 85.05112878

    fun rad(deg: Double): Double = deg * Math.PI / 180.0
    fun deg(rad: Double): Double = rad * 180.0 / Math.PI

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = rad(lat2 - lat1)
        val dLon = rad(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(rad(lat1)) * cos(rad(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_R * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLon = rad(lon2 - lon1)
        val y = sin(dLon) * cos(rad(lat2))
        val x = cos(rad(lat1)) * sin(rad(lat2)) - sin(rad(lat1)) * cos(rad(lat2)) * cos(dLon)
        return normaliseDeg(deg(atan2(y, x)))
    }

    fun normaliseDeg(d: Double): Double {
        var x = d % 360.0
        if (x < 0) x += 360.0
        return x
    }

    fun deltaDeg(from: Double, to: Double): Double {
        var d = (to - from) % 360.0
        if (d > 180.0) d -= 360.0
        if (d < -180.0) d += 360.0
        return d
    }

    private val POINTS = listOf(
        "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
        "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
    )

    fun cardinal(deg: Double): String =
        POINTS[(((normaliseDeg(deg) + 11.25) % 360.0) / 22.5).toInt()]

    fun clampLat(lat: Double): Double = lat.coerceIn(-MERC_LAT_LIMIT, MERC_LAT_LIMIT)

    fun tileX(lon: Double, zoom: Int): Int {
        val n = 1 shl zoom
        val x = floor((lon.coerceIn(-180.0, 180.0) + 180.0) / 360.0 * n).toInt()
        return x.coerceIn(0, n - 1)
    }

    fun tileY(lat: Double, zoom: Int): Int {
        val n = 1 shl zoom
        val l = rad(clampLat(lat))
        val y = floor((1.0 - ln(tan(l) + 1.0 / cos(l)) / Math.PI) / 2.0 * n).toInt()
        return y.coerceIn(0, n - 1)
    }

    fun tileLon(x: Int, zoom: Int): Double = x.toDouble() / (1 shl zoom) * 360.0 - 180.0

    fun tileLat(y: Int, zoom: Int): Double {
        val n = Math.PI - 2.0 * Math.PI * y / (1 shl zoom)
        return Math.toDegrees(Math.atan(Math.sinh(n)))
    }

    fun formatLat(lat: Double): String = dm(lat, if (lat >= 0) 'N' else 'S')

    fun formatLon(lon: Double): String = dm(lon, if (lon >= 0) 'E' else 'W')

    private fun dm(value: Double, hemisphere: Char): String {
        val a = abs(value)
        var d = floor(a).toInt()
        var m = (a - d) * 60.0
        if (roundTo3(m) >= 60.0) {
            m = 0.0
            d += 1
        }
        return "$hemisphere $d ${padMinutes(roundTo3(m))}"
    }

    private fun roundTo3(v: Double): Double = (v * 1000.0).roundToInt() / 1000.0

    private fun padMinutes(m: Double): String {
        val whole = floor(m).toInt()
        val thousandths = ((m - whole) * 1000.0).roundToInt()
        return "${if (whole < 10) "0" else ""}$whole.${thousandths.toString().padStart(3, '0')}"
    }

    fun formatDistance(metres: Double): String = when {
        metres.isNaN() -> "-"
        metres < 1000.0 -> "${metres.roundToInt()} m"
        else -> "${((metres / 10.0).roundToInt() / 100.0)} km"
    }

    fun formatRate(bytesPerSecond: Long): String = when {
        bytesPerSecond >= 1_000_000 -> "${bytesPerSecond / 100_000 / 10.0} MB/s"
        bytesPerSecond >= 1_000 -> "${bytesPerSecond / 1_000} kB/s"
        else -> "$bytesPerSecond B/s"
    }

    fun formatSpeed(metresPerSecond: Float?): String {
        if (metresPerSecond == null || metresPerSecond.isNaN() || metresPerSecond < 0f) return "- km/h"
        val kmh = metresPerSecond * 3.6
        if (kmh < 0.5) return "0 km/h"
        return if (kmh < 10.0) {
            "${(kmh * 10).roundToInt() / 10.0} km/h"
        } else {
            "${kmh.roundToInt()} km/h"
        }
    }

    fun formatDuration(millis: Long): String {
        if (millis < 0) return "-"
        val s = millis / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        val mm = m.toString().padStart(2, '0')
        val ss = sec.toString().padStart(2, '0')
        return if (h > 0) "$h:$mm:$ss" else "$mm:$ss"
    }
}
