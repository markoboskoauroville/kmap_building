package com.mantra.kmap

import android.content.Context
import org.json.JSONObject
import java.io.File

data class Holder(val name: String, val share: String, val pct: String, val place: String, val abroad: Boolean,
                  val kind: String, val surnameOnly: Boolean)

data class RegisterEntry(val name: String, val share: String, val pct: String, val entry: String, val surnameOnly: Boolean)

data class RegisterUnit(val unit: String, val book: String, val entries: List<RegisterEntry>)

data class OwnerSheet(val parcel: String, val ko: String, val area: String, val inPlan: String, val address: String,
                      val uses: List<Pair<String, String>>, val sheet: String, val read: String,
                      val holders: List<Holder>, val register: List<RegisterUnit>, val encumbrance: Int,
                      val sheets: List<String> = emptyList(), val zk: List<String> = emptyList(), val koId: Int = 0)

object Owners {
    private const val FILE = "owners.kmown"
    @Volatile private var sheets: Map<String, OwnerSheet> = emptyMap()
    @Volatile var read: String = ""
        private set
    @Volatile var source: String = ""
        private set

    val count: Int get() = sheets.size
    fun of(parcel: String): OwnerSheet? = sheets[parcel]

    private fun file(c: Context) = File(c.filesDir, FILE)

    fun load(c: Context) { runCatching { parse(file(c).readText()) }.onFailure { sheets = emptyMap() } }

    fun take(c: Context, text: String): Int? {
        val n = runCatching { parse(text) }.getOrNull() ?: return null
        file(c).writeText(text)
        return n
    }

    fun forget(c: Context) { file(c).delete(); sheets = emptyMap(); read = ""; source = "" }

    fun parse(text: String): Int {
        val j = JSONObject(text)
        require(j.optString("kind") == "kmap-owners")
        val ps = j.getJSONObject("parcels")
        val m = HashMap<String, OwnerSheet>()
        for (n in ps.keys()) {
            val p = ps.getJSONObject(n)
            val hs = p.optJSONArray("holders")
            val holders = (0 until (hs?.length() ?: 0)).map { i ->
                val h = hs!!.getJSONObject(i)
                Holder(h.optString("name"), h.optString("share"), h.optString("pct"), h.optString("place"), h.optBoolean("abroad"),
                    h.optString("kind"), h.optBoolean("surnameOnly"))
            }
            val rs = p.optJSONArray("register")
            val register = (0 until (rs?.length() ?: 0)).map { i ->
                val r = rs!!.getJSONObject(i)
                val es = r.optJSONArray("entries")
                RegisterUnit(r.optString("unit"), r.optString("book"), (0 until (es?.length() ?: 0)).map { k ->
                    val e = es!!.getJSONObject(k)
                    RegisterEntry(e.optString("name"), e.optString("share"), e.optString("pct"), e.optString("entry"), e.optBoolean("surnameOnly"))
                })
            }
            val us = p.optJSONArray("uses")
            val uses = (0 until (us?.length() ?: 0)).map { i -> us!!.getJSONObject(i).let { it.optString("use") to it.optString("area") } }
            m[n] = OwnerSheet(n, p.optString("ko"), p.optString("area"), p.optString("inPlan"), p.optString("address"), uses,
                p.optString("sheet"), p.optString("read"), holders, register, p.optInt("encumbrance"),
                p.optJSONArray("sheets")?.let { a -> (0 until a.length()).map { a.getString(it) } }
                    ?: listOf(p.optString("sheet")).filter { it.isNotEmpty() },
                p.optJSONArray("zk")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                p.optInt("koId", 1354))
        }
        sheets = m
        read = j.optString("read")
        source = j.optString("source")
        return m.size
    }
}
