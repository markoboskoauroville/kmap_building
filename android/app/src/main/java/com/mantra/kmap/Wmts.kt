package com.mantra.kmap

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

object Wmts {

    private const val E0 = -203224.0
    private val SCALE = doubleArrayOf(5e6, 2.5e6, 1e6, 5e5, 2.5e5, 1e5, 5e4, 2.5e4, 1e4, 5e3, 2.5e3, 1e3, 500.0)
    private val TOP_N = doubleArrayOf(
        5429184.0, 5429184.0, 5429184.0, 5429184.0, 5429184.0, 5422016.0, 5422016.0, 5422016.0,
        5421299.0, 5420941.0, 5420762.0, 5420654.0, 5420654.0,
    )
    private val COLS = intArrayOf(4, 8, 20, 39, 78, 194, 387, 774, 1934, 3868, 7735, 19338, 38675)
    private val ROWS = intArrayOf(3, 6, 15, 30, 60, 149, 298, 596, 1489, 2977, 5953, 14881, 29762)

    private fun res(level: Int) = SCALE[level] * 0.00028

    fun url(layer: String, level: Int, col: Int, row: Int) =
        "https://geoportal.dgu.hr/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=$layer&STYLE=default" +
            "&FORMAT=image/jpeg&TILEMATRIXSET=EPSG3765:256x256&TILEMATRIX=$level&TILEROW=$row&TILECOL=$col"

    fun render(layer: String, z: Int, x: Int, y: Int, cacheDir: File?, fetch: (String) -> ByteArray?): ByteArray? {
        val n = 256
        val lat = DoubleArray(n); val lon = DoubleArray(n)
        val world = 1 shl z
        for (i in 0 until n) {
            lon[i] = (x + (i + 0.5) / n) / world * 360.0 - 180.0
            val yy = Math.PI * (1 - 2 * (y + (i + 0.5) / n) / world)
            lat[i] = Math.toDegrees(atan(Math.sinh(yy)))
        }
        val e = DoubleArray(n * n); val no = DoubleArray(n * n)
        for (r in 0 until n) for (c in 0 until n) {
            val (ee, nn) = Coords.htrs(lat[r], lon[c]); e[r * n + c] = ee; no[r * n + c] = nn
        }
        val mPerPx = 156543.03392 * Math.cos(Math.toRadians(lat[n / 2])) / world
        var level = SCALE.indices.last
        for (l in SCALE.indices) if (res(l) <= mPerPx) { level = l; break }
        val rs = res(level)
        val span = 256 * rs
        val c0 = floor((e.min() - E0) / span).toInt(); val c1 = floor((e.max() - E0) / span).toInt()
        val r0 = floor((TOP_N[level] - no.max()) / span).toInt(); val r1 = floor((TOP_N[level] - no.min()) / span).toInt()
        if (c1 < 0 || r1 < 0 || c0 >= COLS[level] || r0 >= ROWS[level]) return null
        if ((c1 - c0 + 1) * (r1 - r0 + 1) > 16) return null
        val tiles = HashMap<Long, IntArray?>()
        for (cc in max(c0, 0)..min(c1, COLS[level] - 1)) for (rr in max(r0, 0)..min(r1, ROWS[level] - 1)) {
            tiles[cc.toLong() shl 32 or rr.toLong()] = pixels(layer, level, cc, rr, cacheDir, fetch)
        }
        if (tiles.values.all { it == null }) return null
        val out = IntArray(n * n)
        var drawn = 0
        for (i in 0 until n * n) {
            val fx = (e[i] - E0) / rs; val fy = (TOP_N[level] - no[i]) / rs
            val cc = floor(fx / 256).toInt(); val rr = floor(fy / 256).toInt()
            val t = tiles[cc.toLong() shl 32 or rr.toLong()] ?: continue
            val px = (fx - cc * 256).toInt().coerceIn(0, 255); val py = (fy - rr * 256).toInt().coerceIn(0, 255)
            out[i] = t[py * 256 + px]; drawn++
        }
        if (drawn == 0) return null
        val bmp = Bitmap.createBitmap(out, n, n, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream()
        if (drawn == n * n) bmp.compress(Bitmap.CompressFormat.JPEG, 85, bytes) else bmp.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        bmp.recycle()
        return bytes.toByteArray()
    }

    private fun pixels(layer: String, level: Int, col: Int, row: Int, cacheDir: File?, fetch: (String) -> ByteArray?): IntArray? {
        val f = cacheDir?.let { File(it, "$layer/$level/${col}_$row.jpg") }
        val data = f?.takeIf { it.exists() && it.length() > 0 }?.readBytes()
            ?: fetch(url(layer, level, col, row))?.also { b -> f?.let { runCatching { it.parentFile?.mkdirs(); it.writeBytes(b) } } }
            ?: return null
        val bmp = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return null
        if (bmp.width != 256 || bmp.height != 256) { bmp.recycle(); return null }
        val px = IntArray(256 * 256)
        bmp.getPixels(px, 0, 256, 0, 0, 256, 256)
        bmp.recycle()
        if (isWhite(px)) return null
        return px
    }

    fun isWhite(px: IntArray): Boolean {
        var white = 0
        for (p in px) if ((p shr 16 and 0xFF) > 245 && (p shr 8 and 0xFF) > 245 && (p and 0xFF) > 245) white++
        return white > px.size * 98 / 100
    }

    private val keptVerdict = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun keptIsMap(f: File): Boolean {
        if (!f.exists() || f.length() <= 0) return false
        val key = f.path + ":" + f.length()
        return keptVerdict.getOrPut(key) {
            val bmp = runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() ?: return@getOrPut false
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            bmp.recycle()
            !isWhite(px)
        }
    }

    fun keptAt(layer: String, lat: Double, lon: Double, z: Int, cacheDir: File): Boolean {
        val mPerPx = 156543.03392 * Math.cos(Math.toRadians(lat)) / (1 shl z)
        var level = SCALE.indices.last
        for (l in SCALE.indices) if (res(l) <= mPerPx) { level = l; break }
        val (e, n) = Coords.htrs(lat, lon)
        val span = 256 * res(level)
        val col = floor((e - E0) / span).toInt(); val row = floor((TOP_N[level] - n) / span).toInt()
        return keptIsMap(File(cacheDir, "$layer/$level/${col}_$row.jpg"))
    }

    val gridTile: ByteArray by lazy {
        val bg = 0xFF1B1E23.toInt(); val line = 0xFF2E333B.toInt()
        val px = IntArray(256 * 256) { i -> if (i % 256 % 64 == 0 || i / 256 % 64 == 0) line else bg }
        val bmp = Bitmap.createBitmap(px, 256, 256, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.PNG, 100, out); bmp.recycle()
        out.toByteArray()
    }
}
