package com.mantra.kmap

import android.content.Context
import org.oscim.core.Tile
import org.oscim.tiling.source.HttpEngine
import org.oscim.tiling.source.UrlTileSource
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

class TileHttp(private val source: UrlTileSource) : HttpEngine {

    private var stream: InputStream? = null

    override fun sendRequest(tile: Tile?) {
        if (tile == null) throw java.io.IOException("no tile asked for")
        val path = source.getTileUrl(tile).substringAfter(Sources.LOCAL + "/")
        val parts = path.split('/')
        val s = Sources.byId(parts.getOrNull(0)) ?: throw java.io.IOException("unknown source $path")
        val z = tile.zoomLevel.toInt(); val x = tile.tileX; val y = tile.tileY
        val bytes = Tiles.get(s, z, x, y, online = true) ?: throw java.io.IOException("no tile $z/$x/$y for ${s.id}")
        stream = ByteArrayInputStream(bytes)
    }

    override fun read(): InputStream = stream ?: throw java.io.IOException("nothing was fetched")

    override fun close() {
        runCatching { stream?.close() }
        stream = null
    }

    override fun setCache(os: OutputStream?) = Unit

    override fun requestCompleted(success: Boolean): Boolean {
        close()
        return success
    }

    class Factory : HttpEngine.Factory {
        override fun create(tileSource: UrlTileSource): HttpEngine = TileHttp(tileSource)
    }
}

object Tiles {

    @Volatile
    var context: Context? = null

    @Volatile
    var googleSession: String? = null

    @Volatile
    var googleKey: String? = null

    private val packed = HashMap<String, Boolean>()

    fun isPacked(bundle: String): Boolean = synchronized(packed) {
        packed.getOrPut(bundle) {
            runCatching { context?.assets?.list("tiles/$bundle")?.isNotEmpty() == true }.getOrDefault(false)
        }
    }

    fun isPackedAt(s: Source, z: Int, x: Int, y: Int): Boolean {
        val c = context ?: return false
        if (s.bundle == null || z !in s.bundleZooms) return false
        return runCatching { c.assets.open("tiles/${s.bundle}/$z/$x/$y.${s.bundleExt}").close(); true }.getOrDefault(false)
    }

    fun keptDir(c: Context, id: String): File = File(File(c.filesDir, "tiles"), id)

    private fun keptFile(c: Context, s: Source, z: Int, x: Int, y: Int): File =
        File(keptDir(c, s.id), "$z/$x/$y")

    fun get(s: Source, z: Int, x: Int, y: Int, online: Boolean): ByteArray? {
        if (s.kind == Source.Kind.GRID) return Wmts.gridTile
        val c = context ?: return null
        if (s.bundle != null && z in s.bundleZooms) {
            runCatching {
                c.assets.open("tiles/${s.bundle}/$z/$x/$y.${s.bundleExt}").use { return it.readBytes() }
            }
        }
        val kept = keptFile(c, s, z, x, y)
        if (s.kind != Source.Kind.WMTS3765 && kept.exists() && kept.length() > 0) return runCatching { kept.readBytes() }.getOrNull()
        if (s.kind == Source.Kind.WMTS3765) {
            val bytes = Wmts.render(s.wmtsLayer ?: return null, z, x, y, File(File(c.filesDir, "tiles"), "wmts")) { u ->
                if (online) fetch(u) else null
            } ?: return null
            return bytes
        }
        if (!online) return null
        val url = Sources.url(s, z, x, y, googleSession, googleKey) ?: return null
        val bytes = fetch(url) ?: return null
        if (s.keep) runCatching { kept.parentFile?.mkdirs(); kept.writeBytes(bytes) }
        return bytes
    }

    @Volatile
    var lastProblem: String? = null

    fun fetch(url: String): ByteArray? = try {
        val open = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", Sources.USER_AGENT)
            if (url.contains("googleapis.com")) {
                context?.let { ctx -> AndroidCaller.headers(ctx).forEach { (k, v) -> setRequestProperty(k, v) } }
            }
            instanceFollowRedirects = true
        }
        val code = open.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            lastProblem = "a tile answered $code"
            open.disconnect()
            null
        } else {
            val b = open.inputStream.use { it.readBytes() }
            open.disconnect()
            val type = open.contentType.orEmpty()
            if (type.contains("xml") || b.size < 60) { lastProblem = "a tile came back as text"; null } else b
        }
    } catch (e: Exception) {
        lastProblem = "no signal (${e.javaClass.simpleName})"
        null
    }

    fun keptBytes(c: Context, id: String? = null): Long {
        val layer = id?.let { Sources.byId(it)?.wmtsLayer }
        val root = when {
            id == null -> File(c.filesDir, "tiles")
            layer != null -> File(File(File(c.filesDir, "tiles"), "wmts"), layer)
            else -> keptDir(c, id)
        }
        return root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun forget(c: Context, id: String) {
        keptDir(c, id).deleteRecursively()
        Sources.byId(id)?.wmtsLayer?.let { File(File(File(c.filesDir, "tiles"), "wmts"), it).deleteRecursively() }
    }
}
