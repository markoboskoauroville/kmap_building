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

    private var positionItem: MarkerItem? = null
    private var symbolKey = ""
    private var shownLat = Double.NaN; private var shownLon = Double.NaN
    private var shownAt = 0L
    private var glide: android.animation.ValueAnimator? = null
    private var stale = false
    var locked = false
        private set
    var headingUp = false
    var onMovedByHand: (() -> Unit)? = null

    var onDragWhileLocked: (() -> Unit)? = null
    private var downX = 0f; private var downY = 0f; private var multi = false
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop * 1.5f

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
            if (locked) watchWhileLocked(event) else watchFree(event)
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
        val before = lastFix
        lastFix = fix
        if (fix == null) { glide?.cancel(); removePosition(); return }
        stale = false
        heading = fix.bearingDeg?.takeIf { (fix.speedMs ?: 1f) > 0.4f }?.toDouble() ?: Double.NaN
        ensureMarker()
        ring(fix)
        val fromLat = shownLat; val fromLon = shownLon
        val now = android.os.SystemClock.elapsedRealtime()
        val gap = if (before != null) now - shownAt else 0L
        shownAt = now
        glide?.cancel()
        val far = fromLat.isNaN() || Geo.distance(fromLat, fromLon, fix.lat, fix.lon) > 300.0
        if (far || gap <= 0L) { show(fix.lat, fix.lon); return }
        glide = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = gap.coerceIn(250L, 1200L)
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { v ->
                val k = v.animatedValue as Float
                show(fromLat + (fix.lat - fromLat) * k, fromLon + (fix.lon - fromLon) * k)
            }
            start()
        }
    }

    private fun show(lat: Double, lon: Double) {
        shownLat = lat; shownLon = lon
        positionItem?.geoPoint = GeoPoint(lat, lon)
        positionLayer?.populate()
        if (locked) {
            val p = map.mapPosition
            p.setPosition(lat, lon)
            if (headingUp && !heading.isNaN()) p.bearing = -heading.toFloat() else if (!headingUp) p.bearing = 0f
            map.setMapPosition(p)
        }
        map.updateMap(true)
    }

    fun setStale(old: Boolean) {
        if (old == stale) return
        stale = old
        if (lastFix != null) { ensureMarker(); map.updateMap(true) }
    }

    fun setHeading(degrees: Double) {
        heading = degrees
        if (lastFix != null) ensureMarker()
    }

    private fun ensureMarker() {
        val turn = map.mapPosition.bearing.toDouble()
        val key = "${if (heading.isNaN()) "-" else Math.round((heading + turn) / 4.0)}|$stale"
        if (positionItem != null && key == symbolKey) return
        symbolKey = key
        val symbol = MarkerSymbol(bitmapOf(Marks.position(context, heading, turn, stale)), MarkerSymbol.HotspotPlace.CENTER)
        val item = positionItem
        if (item == null) {
            val at = if (shownLat.isNaN()) lastFix?.let { GeoPoint(it.lat, it.lon) } ?: return else GeoPoint(shownLat, shownLon)
            val it2 = MarkerItem("here", "", at).apply { marker = symbol }
            positionItem = it2
            val layer = ItemizedLayer(map, mutableListOf<MarkerInterface>(it2), symbol, null)
            map.layers().add(layer)
            positionLayer = layer
        } else {
            item.marker = symbol
            positionLayer?.populate()
        }
    }

    private fun ring(fix: Fix) {
        val metres = fix.accuracyM?.toDouble() ?: 0.0
        if (metres <= 1.0) { accuracyRing?.let { map.layers().remove(it) }; accuracyRing = null; return }
        val points = ArrayList<GeoPoint>(49)
        for (step in 0..48) {
            val angle = Math.toRadians(step * 360.0 / 48.0)
            val dLat = metres * Math.cos(angle) / 111_320.0
            val dLon = metres * Math.sin(angle) / (111_320.0 * Math.cos(Math.toRadians(fix.lat)).coerceAtLeast(0.01))
            points.add(GeoPoint(fix.lat + dLat, fix.lon + dLon))
        }
        val r = accuracyRing ?: PathLayer(map, 0x993B82F6.toInt(), 2f).also { r ->
            accuracyRing = r
            val i = positionLayer?.let { map.layers().indexOf(it) } ?: -1
            if (i >= 0) map.layers().add(i, r) else map.layers().add(r)
        }
        r.setPoints(points)
    }

    private fun removePosition() {
        positionLayer?.let { map.layers().remove(it) }; positionLayer = null; positionItem = null
        accuracyRing?.let { map.layers().remove(it) }; accuracyRing = null
        shownLat = Double.NaN; shownLon = Double.NaN; symbolKey = ""
        map.updateMap(true)
    }

    fun setFocus(fx: Float, fy: Float) {
        val v = map.viewport()
        if (Math.abs(v.mapViewCenterY - fy) < 0.002f && Math.abs(v.mapViewCenterX - fx) < 0.002f) return
        v.setMapViewCenter(fx, fy)
        if (locked && !shownLat.isNaN()) show(shownLat, shownLon) else map.updateMap(true)
    }

    fun centreOnce(fix: Fix) {
        val z = if (map.mapPosition.zoomLevel < 14) 17 else map.mapPosition.zoomLevel
        val p = MapPosition(fix.lat, fix.lon, if (z == map.mapPosition.zoomLevel) map.mapPosition.scale else (1 shl z).toDouble())
        p.bearing = map.mapPosition.bearing
        map.animator().animateTo(450, p)
    }

    fun lock(on: Boolean, fix: Fix?) {
        locked = on
        multi = false
        if (on) {
            fix?.let { centreOnce(it) }
            view.postDelayed({ if (locked && !shownLat.isNaN()) show(shownLat, shownLon) }, 480)
        } else if (headingUp) northUp()
    }

    private fun watchWhileLocked(e: android.view.MotionEvent) {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; multi = false }
            android.view.MotionEvent.ACTION_POINTER_DOWN -> multi = true
            android.view.MotionEvent.ACTION_MOVE -> {
                if (multi || e.pointerCount > 1) {
                    multi = true
                    view.post { if (locked && !shownLat.isNaN()) show(shownLat, shownLon) }
                } else if (Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > slop) {
                    locked = false
                    onDragWhileLocked?.invoke()
                }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                if (multi) view.postDelayed({ if (locked && !shownLat.isNaN()) show(shownLat, shownLon) }, 120)
        }
    }

    private fun watchFree(e: android.view.MotionEvent) {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y }
            android.view.MotionEvent.ACTION_POINTER_DOWN -> onMovedByHand?.invoke()
            android.view.MotionEvent.ACTION_MOVE ->
                if (Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > slop) onMovedByHand?.invoke()
        }
    }

    fun crosshairOnScreen(): Pair<Float, Float>? {
        if (shownLat.isNaN()) return null
        val pt = org.oscim.core.Point()
        map.viewport().toScreenPoint(GeoPoint(shownLat, shownLon), false, pt)
        return pt.x.toFloat() to pt.y.toFloat()
    }

    private fun bitmapOf(b: Bitmap): org.oscim.backend.canvas.Bitmap =
        AndroidGraphics.drawableToBitmap(BitmapDrawable(context.resources, b))

    fun goTo(lat: Double, lon: Double, zoom: Int) {
        val p = MapPosition(lat, lon, (1 shl zoom).toDouble())
        p.bearing = map.mapPosition.bearing
        map.animator().animateTo(500, p)
    }

    fun centreOn(fix: Fix) = centreOnce(fix)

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
