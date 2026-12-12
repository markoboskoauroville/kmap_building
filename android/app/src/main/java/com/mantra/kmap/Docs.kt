package com.mantra.kmap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

object Docs {
    const val PORTAL = "https://oss.uredjenazemlja.hr"
    private const val PACK = "pack"
    private const val IMPORTED = "docs_imported"

    @Volatile private var pl: JSONObject = JSONObject()
    @Volatile private var zk: JSONObject = JSONObject()
    @Volatile private var docs: JSONObject = JSONObject()
    @Volatile var read: String = ""
        private set

    data class Ref(val kind: Kind, val key: String, val label: String)
    enum class Kind { PL, ZK }

    private fun packDir(c: Context) = File(c.filesDir, PACK)
    private fun importDir(c: Context) = File(c.filesDir, IMPORTED).apply { mkdirs() }

    fun load(c: Context) {
        val d = packDir(c)
        runCatching {
            pl = JSONObject(File(d, "pl.json").readText())
            zk = JSONObject(File(d, "zk.json").readText())
            val j = JSONObject(File(d, "docs.json").readText())
            docs = j.optJSONObject("docs") ?: JSONObject()
            read = j.optString("read")
        }.onFailure { pl = JSONObject(); zk = JSONObject(); docs = JSONObject(); read = "" }
    }

    fun isZip(bytes: ByteArray) = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    fun takePack(c: Context, bytes: ByteArray): String? {
        val fresh = File(c.filesDir, "$PACK.new").apply { deleteRecursively(); mkdirs() }
        runCatching {
            ZipInputStream(bytes.inputStream()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val out = File(fresh, e.name).canonicalFile
                    if (!out.path.startsWith(fresh.canonicalPath + File.separator)) continue   // no path tricks
                    if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
                }
            }
        }.onFailure { fresh.deleteRecursively(); return null }
        val owners = File(fresh, "owners.json").takeIf { it.exists() }?.readText()
        if (owners == null || !File(fresh, "docs.json").exists()) { fresh.deleteRecursively(); return null }
        packDir(c).deleteRecursively()
        fresh.renameTo(packDir(c))
        load(c)
        return owners
    }

    fun forget(c: Context) { packDir(c).deleteRecursively(); load(c) }

    fun of(s: OwnerSheet, kind: Kind): List<Ref> = when (kind) {
        Kind.PL -> s.sheets.map { Ref(Kind.PL, it, "PL $it · posjedovni list") }
        Kind.ZK -> s.zk.map { k -> Ref(Kind.ZK, k, "ZK ${k.substringAfter('/')} · zk uložak" +
            (zk.optJSONObject(k)?.optString("book")?.takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: "")) }
    }

    private fun docKey(r: Ref) = if (r.kind == Kind.PL) "PL_${r.key}" else "ZK_" + r.key.replace('/', '_')

    sealed class Held {
        data class Original(val file: File, val title: String, val date: String, val imported: Boolean) : Held()
        data class Prepared(val data: JSONObject?) : Held()
    }

    fun held(c: Context, r: Ref, ko: String): Held {
        val k = docKey(r)
        val imp = File(importDir(c), "$k.pdf")
        if (imp.exists()) {
            val date = File(importDir(c), "$k.date").takeIf { it.exists() }?.readText()?.trim().orEmpty()
            return Held.Original(imp, "${r.label}, k.o. $ko", date, true)
        }
        docs.optJSONObject(k)?.let { d ->
            val f = File(packDir(c), d.optString("file"))
            if (f.exists()) return Held.Original(f, d.optString("title"), d.optString("date"), false)
        }
        return Held.Prepared(if (r.kind == Kind.PL) pl.optJSONObject(r.key) else zk.optJSONObject(r.key))
    }

    fun importPdf(c: Context, r: Ref, bytes: ByteArray): Boolean {
        if (bytes.size < 5 || String(bytes, 0, 5) != "%PDF-") return false
        val k = docKey(r)
        File(importDir(c), "$k.pdf").writeBytes(bytes)
        File(importDir(c), "$k.date").writeText(java.time.LocalDate.now().let { "${it.dayOfMonth}.${it.monthValue}.${it.year}" })
        return true
    }

    fun removeImported(c: Context, r: Ref) { val k = docKey(r); File(importDir(c), "$k.pdf").delete(); File(importDir(c), "$k.date").delete() }

    fun portalLink(r: Ref, koId: Int): String = when (r.kind) {
        Kind.PL -> "$PORTAL/public-services/search-cad-parcel?cadMunicipalityId=$koId&possessionSheetNumber=${r.key}"
        Kind.ZK -> "$PORTAL/public-services/review-lr-bdc?mainBookId=${r.key.substringBefore('/')}&lrUnitNumber=${r.key.substringAfter('/')}"
    }

    fun pages(f: File, widthPx: Int): List<Bitmap> = runCatching {
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                (0 until r.pageCount).map { i ->
                    r.openPage(i).use { p ->
                        val h = (widthPx.toDouble() * p.height / p.width).toInt()
                        val b = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
                        b.eraseColor(android.graphics.Color.WHITE)
                        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        b
                    }
                }
            }
        }
    }.getOrDefault(emptyList())
}
