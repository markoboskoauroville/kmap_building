package com.mantra.kmap

import android.content.Context
import android.location.Location
import android.os.Build
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.floor

class Grid(
    private val north: Double, private val west: Double, private val step: Double,
    private val rows: Int, private val cols: Int, private val scale: Double, private val nodata: Int?,
    private val data: ShortArray,
) {
    fun at(lat: Double, lon: Double): Double? {
        val fr = (north - lat) / step
        val fc = (lon - west) / step
        if (fr < 0 || fc < 0 || fr > rows - 1 || fc > cols - 1) return null
        val r = floor(fr).toInt().coerceAtMost(rows - 2)
        val c = floor(fc).toInt().coerceAtMost(cols - 2)
        val dr = fr - r
        val dc = fc - c
        val v = IntArray(4) { i -> data[(r + i / 2) * cols + c + i % 2].toInt() }
        if (nodata != null && v.any { it == nodata }) return null
        val top = v[0] * (1 - dc) + v[1] * dc
        val bottom = v[2] * (1 - dc) + v[3] * dc
        return (top * (1 - dr) + bottom * dr) * scale
    }

    companion object {
        fun read(context: Context, j: JSONObject): Grid? = runCatching {
            val bytes = context.assets.open(j.getString("file")).use { it.readBytes() }
            val shorts = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            Grid(
                j.getDouble("north"), j.getDouble("west"), j.getDouble("step"), j.getInt("rows"), j.getInt("cols"),
                j.getDouble("scale"), if (j.has("nodata")) j.getInt("nodata") else null, shorts,
            )
        }.getOrNull()
    }
}

object Elevation {

    enum class Datum { SEA, ELLIPSOID }

    @Volatile private var dem: Grid? = null
    @Volatile private var geoid: Grid? = null
    @Volatile var demName: String = ""
        private set
    @Volatile var demCredit: String = ""
        private set
    @Volatile var geoidCredit: String = ""
        private set
    private var context: Context? = null
    private val worker = Executors.newSingleThreadExecutor()

    @Volatile private var platform: DoubleArray? = null   // lat, lon, N
    @Volatile private var asking = false

    fun init(c: Context) {
        if (context != null) return
        context = c.applicationContext
        worker.execute {
            val j = runCatching { JSONObject(c.assets.open("elevation/elevation.json").bufferedReader().use { it.readText() }) }.getOrNull()
                ?: return@execute
            j.optJSONObject("dem")?.let { d ->
                dem = Grid.read(c, d); demName = d.optString("name"); demCredit = d.optString("credit")
            }
            j.optJSONObject("geoid")?.let { g -> geoid = Grid.read(c, g); geoidCredit = g.optString("credit") }
        }
    }

    fun ground(lat: Double, lon: Double): Double? = dem?.at(lat, lon)

    fun of(l: Location): Pair<Double, Datum>? {
        if (!l.hasAltitude()) return null
        if (Build.VERSION.SDK_INT >= 34 && l.hasMslAltitude()) return l.mslAltitudeMeters to Datum.SEA
        val n = undulation(l.latitude, l.longitude) ?: return l.altitude to Datum.ELLIPSOID
        return (l.altitude - n) to Datum.SEA
    }

    fun verticalAccuracy(l: Location): Float? = when {
        Build.VERSION.SDK_INT >= 34 && l.hasMslAltitudeAccuracy() -> l.mslAltitudeAccuracyMeters
        l.hasVerticalAccuracy() -> l.verticalAccuracyMeters
        else -> null
    }?.takeIf { it >= 0.5f }

    fun undulation(lat: Double, lon: Double): Double? {
        platform?.let { p -> if (Geo.distance(p[0], p[1], lat, lon) < 2_000) return p[2] }
        if (Build.VERSION.SDK_INT >= 34) askPlatform(lat, lon)
        return geoid?.at(lat, lon)
    }

    private fun askPlatform(lat: Double, lon: Double) {
        val c = context ?: return
        if (asking || Build.VERSION.SDK_INT < 34) return
        asking = true
        worker.execute {
            try {
                val probe = Location("geoid").apply { latitude = lat; longitude = lon; altitude = 0.0 }
                android.location.altitude.AltitudeConverter().addMslAltitudeToLocation(c, probe)
                if (probe.hasMslAltitude()) platform = doubleArrayOf(lat, lon, -probe.mslAltitudeMeters)
            } catch (_: Exception) {
            } finally {
                asking = false
            }
        }
    }
}

object Coords {

    enum class Format { DECIMAL, DMS, HTRS }

    fun format(lat: Double, lon: Double, f: Format): String = when (f) {
        Format.DECIMAL -> "%.5f, %.5f".format(java.util.Locale.ROOT, lat, lon)
        Format.DMS -> dms(lat, if (lat >= 0) 'N' else 'S') + " " + dms(lon, if (lon >= 0) 'E' else 'W')
        Format.HTRS -> htrs(lat, lon).let { (e, n) -> "E %.0f  N %.0f".format(java.util.Locale.ROOT, e, n) }
    }

    fun next(f: Format): Format = Format.entries[(f.ordinal + 1) % Format.entries.size]

    private fun dms(v: Double, h: Char): String {
        var tenths = Math.round(Math.abs(v) * 36_000.0)          // tenths of a second, rounded once
        val d = tenths / 36_000; tenths -= d * 36_000
        val m = tenths / 600; tenths -= m * 600
        return "%d°%02d'%02d.%d\"%c".format(java.util.Locale.ROOT, d, m, tenths / 10, tenths % 10, h)
    }

    fun htrs(latDeg: Double, lonDeg: Double): Pair<Double, Double> {
        val a = 6_378_137.0
        val f = 1 / 298.257222101
        val e2 = f * (2 - f)
        val ep2 = e2 / (1 - e2)
        val k0 = 0.9999
        val lat = Math.toRadians(latDeg)
        val dl = Math.toRadians(lonDeg - 16.5)
        val s = Math.sin(lat); val c = Math.cos(lat); val t = Math.tan(lat)
        val n = a / Math.sqrt(1 - e2 * s * s)
        val tt = t * t
        val cc = ep2 * c * c
        val aa = dl * c
        val e4 = e2 * e2; val e6 = e4 * e2
        val m = a * ((1 - e2 / 4 - 3 * e4 / 64 - 5 * e6 / 256) * lat - (3 * e2 / 8 + 3 * e4 / 32 + 45 * e6 / 1024) * Math.sin(2 * lat) +
            (15 * e4 / 256 + 45 * e6 / 1024) * Math.sin(4 * lat) - (35 * e6 / 3072) * Math.sin(6 * lat))
        val x = k0 * n * (aa + (1 - tt + cc) * aa * aa * aa / 6 + (5 - 18 * tt + tt * tt + 72 * cc - 58 * ep2) * Math.pow(aa, 5.0) / 120)
        val y = k0 * (m + n * t * (aa * aa / 2 + (5 - tt + 9 * cc + 4 * cc * cc) * Math.pow(aa, 4.0) / 24 +
            (61 - 58 * tt + tt * tt + 600 * cc - 330 * ep2) * Math.pow(aa, 6.0) / 720))
        return (500_000.0 + x) to y
    }
}
