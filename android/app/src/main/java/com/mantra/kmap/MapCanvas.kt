package com.mantra.kmap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import org.oscim.android.MapView
import org.oscim.android.canvas.AndroidGraphics
import org.oscim.core.GeoPoint
import org.oscim.core.MapPosition
import org.oscim.layers.Layer
import org.oscim.layers.PathLayer
import org.oscim.layers.marker.ItemizedLayer
import org.oscim.layers.marker.MarkerInterface
import org.oscim.layers.marker.MarkerItem
import org.oscim.layers.marker.MarkerSymbol
import org.oscim.layers.tile.bitmap.BitmapTileLayer
import org.oscim.layers.tile.buildings.BuildingLayer
import org.oscim.layers.tile.vector.VectorTileLayer
import org.oscim.layers.tile.vector.labeling.LabelLayer
import org.oscim.theme.internal.VtmThemes
import org.oscim.tiling.source.bitmap.BitmapTileSource
import org.oscim.tiling.source.mapfile.MapFileTileSource
import java.io.FileInputStream

class MapCanvas(private val context: Context, private val store: Store) {

    val view: MapView = MapView(context)
    private val map get() = view.map()

    private var base: Layer? = null
    private var baseExtras = ArrayList<Layer>()
    private var mapFileStream: FileInputStream? = null
    private val overlays = LinkedHashMap<String, BitmapTileLayer>()
    private val campLayers = ArrayList<Layer>()
    private val walkLayers = ArrayList<Layer>()
    private var recordingPath: PathLayer? = null
    private var positionLayer: ItemizedLayer? = null
    private var accuracyRing: PathLayer? = null
    private var lastFix: Fix? = null
    private var heading = Double.NaN

    var onTap: ((Double, Double) -> Unit)? = null

    private val taps = android.view.GestureDetector(
        context,
        object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                val at = map.viewport().fromScreenPoint(e.x, e.y)
                onTap?.invoke(at.latitude, at.longitude)
                return false
            }
        },
    )

    init {
        org.oscim.renderer.MapRenderer.setBackgroundColor(android.graphics.Color.BLACK)
        val start = MapPosition(store.lastLat, store.lastLon, (1 shl store.lastZoom).toDouble())
        map.setMapPosition(start)
        map.viewport().setMaxZoomLevel(21)
        @Suppress("ClickableViewAccessibility")
        view.setOnTouchListener { _, event ->
            taps.onTouchEvent(event)
            false
        }
        view.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l > 0 && b - t > 0 && (r - l != or - ol || b - t != ob - ot)) view.post { load() }
        }
    }

    fun load() {
        map.clearMap()
        map.updateMap(true)
    }

    private fun tileSource(s: Source): BitmapTileSource {
        val min = if (s.bundle != null && s.url == null) s.minZoom else s.minZoom
        val max = if (s.bundle != null && s.url == null) s.bundleZooms.last else s.maxZoom
        return BitmapTileSource.builder()
            .url(Sources.LOCAL)
            .tilePath("/${s.id}/{Z}/{X}/{Y}")
            .httpFactory(TileHttp.Factory())
            .zoomMin(min)
            .zoomMax(max)
            .build()
    }

    fun setBase(s: Source): String? {
        clearBase()
        val problem = when (s.kind) {
            Source.Kind.NONE -> null
            Source.Kind.VECTOR_FILE -> showVector()
            else -> try {
                val layer = BitmapTileLayer(map, tileSource(s))
                map.layers().add(1.coerceAtMost(map.layers().size), layer)
                base = layer
                null
            } catch (e: Exception) {
                "The map did not open: ${e.javaClass.simpleName}"
            }
        }
        restack()
        load()
        return problem
    }

    private fun showVector(): String? {
        val file = MapDownload.target(context)
        if (!MapDownload.isPresent(context)) return "The offline map of Croatia is not on the phone yet. Download it in Maps."
        return try {
            val stream = FileInputStream(file)
            val source = MapFileTileSource()
            source.setMapFileInputStream(stream)
            mapFileStream = stream
            val vector: VectorTileLayer = map.setBaseMap(source)
            base = vector
            val buildings = BuildingLayer(map, vector)
            val labels = LabelLayer(map, vector)
            map.layers().add(buildings)
            map.layers().add(labels)
            baseExtras.add(buildings)
            baseExtras.add(labels)
            map.setTheme(VtmThemes.DEFAULT)
            null
        } catch (e: Exception) {
            "The offline map did not open: ${e.javaClass.simpleName}"
        }
    }

    private fun clearBase() {
        baseExtras.forEach { map.layers().remove(it) }
        baseExtras.clear()
        base?.let { map.layers().remove(it) }
        base = null
        mapFileStream?.let { runCatching { it.close() } }
        mapFileStream = null
    }

    fun setOverlays(on: List<Source>) {
        val wanted = on.map { it.id }.toSet()
        overlays.keys.filter { it !in wanted }.forEach { id -> overlays.remove(id)?.let { map.layers().remove(it) } }
        on.forEach { s ->
            if (!overlays.containsKey(s.id)) {
                val layer = BitmapTileLayer(map, tileSource(s), s.alpha)
                overlays[s.id] = layer
            }
        }
        val ordered = LinkedHashMap<String, BitmapTileLayer>()
        on.forEach { s -> overlays[s.id]?.let { ordered[s.id] = it } }
        overlays.clear(); overlays.putAll(ordered)
        restack()
        load()
    }

    private val grid: BitmapTileLayer by lazy { BitmapTileLayer(map, tileSource(Sources.GRID)) }

    private fun restack() {
        val ours = listOf<org.oscim.layers.Layer>(grid) + listOfNotNull(base) + baseExtras + overlays.values + campLayers + walkLayers +
            listOfNotNull(recordingPath, accuracyRing, positionLayer)
        ours.forEach { map.layers().remove(it) }
        ours.forEach { map.layers().add(it) }
        map.updateMap(true)
    }

    fun setCamp(camp: Camp?, show: Boolean) {
        campLayers.forEach { map.layers().remove(it) }
        campLayers.clear()
        if (camp != null && show) {
            camp.rings.forEach { ring ->
                val glow = PathLayer(map, 0x66FFB020, 12f)
                glow.setPoints((ring + ring.first()).map { GeoPoint(it.lat, it.lon) })
                val line = PathLayer(map, 0xFFFFC94D.toInt(), 3f)
                line.setPoints((ring + ring.first()).map { GeoPoint(it.lat, it.lon) })
                campLayers.add(glow); campLayers.add(line)
            }
            val top = camp.rings.flatten().maxByOrNull { it.lat } ?: camp.at
            val symbol = MarkerSymbol(bitmapOf(Marks.label(context, "⛺  ${camp.title}", 0xFFFFC94D.toInt())), MarkerSymbol.HotspotPlace.BOTTOM_CENTER)
            val item = MarkerItem("camp", "", GeoPoint(top.lat, top.lon)).apply { marker = symbol }
            campLayers.add(ItemizedLayer(map, mutableListOf<MarkerInterface>(item), symbol, null))
        }
        restack()
    }

    fun setWalks(walks: List<Pair<List<Fix>, Int>>) {
        walkLayers.forEach { map.layers().remove(it) }
        walkLayers.clear()
        walks.forEach { (points, colour) ->
            if (points.size >= 2) {
                val halo = PathLayer(map, 0x99000000.toInt(), 8f)
                halo.setPoints(points.map { GeoPoint(it.lat, it.lon) })
                val path = PathLayer(map, colour, 4.5f)
                path.setPoints(points.map { GeoPoint(it.lat, it.lon) })
                walkLayers.add(halo); walkLayers.add(path)
            }
        }
        restack()
    }

    fun drawRecording(points: List<Fix>) {
        val existing = recordingPath
        if (points.size < 2) {
            if (existing != null) { map.layers().remove(existing); recordingPath = null; map.updateMap(true) }
            return
        }
        if (existing == null) {
            val path = PathLayer(map, 0xFFFF3B30.toInt(), 6f)
            path.setPoints(points.map { GeoPoint(it.lat, it.lon) })
            recordingPath = path
            restack()
        } else {
            existing.setPoints(points.map { GeoPoint(it.lat, it.lon) })
            map.updateMap(true)
        }
    }

    fun drawPosition(fix: Fix?) {
        lastFix = fix
        redrawPosition()
    }

    fun setHeading(degrees: Double) {
        val before = heading
        heading = degrees
        if (lastFix != null && (before.isNaN() || Math.abs(before - degrees) > 4.0)) redrawPosition()
    }

    private fun redrawPosition() {
        positionLayer?.let { map.layers().remove(it) }
        positionLayer = null
        accuracyRing?.let { map.layers().remove(it) }
        accuracyRing = null
        val fix = lastFix ?: run { map.updateMap(true); return }
        val metres = fix.accuracyM?.toDouble() ?: 0.0
        if (metres > 1.0) {
            val ring = PathLayer(map, 0x993B82F6.toInt(), 2f)
            val points = ArrayList<GeoPoint>(49)
            for (step in 0..48) {
                val angle = Math.toRadians(step * 360.0 / 48.0)
                val dLat = metres * Math.cos(angle) / 111_320.0
                val dLon = metres * Math.sin(angle) / (111_320.0 * Math.cos(Math.toRadians(fix.lat)).coerceAtLeast(0.01))
                points.add(GeoPoint(fix.lat + dLat, fix.lon + dLon))
            }
            ring.setPoints(points)
            map.layers().add(ring)
            accuracyRing = ring
        }
        val symbol = MarkerSymbol(
            bitmapOf(Marks.position(context, heading, map.mapPosition.bearing.toDouble())),
            MarkerSymbol.HotspotPlace.CENTER,
        )
        val item = MarkerItem("here", "", GeoPoint(fix.lat, fix.lon)).apply { marker = symbol }
        val layer = ItemizedLayer(map, mutableListOf<MarkerInterface>(item), symbol, null)
        map.layers().add(layer)
        positionLayer = layer
        map.updateMap(true)
    }

    private fun bitmapOf(b: Bitmap): org.oscim.backend.canvas.Bitmap =
        AndroidGraphics.drawableToBitmap(BitmapDrawable(context.resources, b))

    fun goTo(lat: Double, lon: Double, zoom: Int) {
        val p = MapPosition(lat, lon, (1 shl zoom).toDouble())
        p.bearing = map.mapPosition.bearing
        map.animator().animateTo(500, p)
    }

    fun centreOn(fix: Fix) {
        val z = maxOf(map.mapPosition.zoomLevel, 17)
        goTo(fix.lat, fix.lon, z)
    }

    fun zoomIn() = map.animator().animateZoom(200, 2.0, 0f, 0f)

    fun zoomOut() = map.animator().animateZoom(200, 0.5, 0f, 0f)

    fun zoom(): Int = map.mapPosition.zoomLevel

    fun northUp() {
        val p = map.mapPosition
        p.bearing = 0f
        p.tilt = 0f
        map.animator().animateTo(300, p)
    }

    fun visibleBox(): DoubleArray? = runCatching {
        val w = map.width.toFloat(); val h = map.height.toFloat()
        if (w <= 0f || h <= 0f) return@runCatching null
        val c = listOf(0f to 0f, w to 0f, 0f to h, w to h).map { (x, y) -> map.viewport().fromScreenPoint(x, y) }
        doubleArrayOf(c.minOf { it.latitude }, c.minOf { it.longitude }, c.maxOf { it.latitude }, c.maxOf { it.longitude })
    }.getOrNull()

    fun remember() {
        val p = map.mapPosition
        store.lastLat = p.latitude
        store.lastLon = p.longitude
        store.lastZoom = p.zoomLevel
    }

    fun resume() = view.onResume()

    fun pause() = view.onPause()

    fun destroy() {
        runCatching { view.onDestroy() }
        mapFileStream?.let { runCatching { it.close() } }
    }
}

fun Marks.label(context: Context, text: String, colour: Int): Bitmap {
    val d = context.resources.displayMetrics.density
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14 * d
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        color = colour
    }
    val stroke = Paint(paint).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4 * d
        color = 0xDD000000.toInt()
    }
    val w = (paint.measureText(text) + 12 * d).toInt()
    val h = (22 * d).toInt()
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val y = h / 2f - (paint.descent() + paint.ascent()) / 2
    c.drawText(text, 6 * d, y, stroke)
    c.drawText(text, 6 * d, y, paint)
    return b
}
