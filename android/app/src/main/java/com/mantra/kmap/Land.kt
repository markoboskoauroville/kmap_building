package com.mantra.kmap

import org.json.JSONArray
import org.json.JSONObject

data class LatLon(val lat: Double, val lon: Double)

data class Parcel(
    val number: String,
    val cls: String,
    val whole: Boolean,
    val claim: Boolean,
    val inPlan: Boolean,
    val areaM2: Int,
    val rings: List<List<LatLon>>,
    val holes: List<List<LatLon>>,
) {
    val partner: Boolean get() = cls.isNotEmpty()

    val box: DoubleArray = run {
        var s = 90.0; var w = 180.0; var n = -90.0; var e = -180.0
        rings.forEach { r -> r.forEach { p -> s = minOf(s, p.lat); n = maxOf(n, p.lat); w = minOf(w, p.lon); e = maxOf(e, p.lon) } }
        doubleArrayOf(s, w, n, e)
    }

    fun contains(lat: Double, lon: Double): Boolean {
        if (lat < box[0] || lat > box[2] || lon < box[1] || lon > box[3]) return false
        if (rings.none { LandMath.inRing(it, lat, lon) }) return false
        return holes.none { LandMath.inRing(it, lat, lon) }
    }
}

data class ClassInfo(val label: String, val colour: Long)

data class PlanThing(val name: String, val at: LatLon)

data class PlanLine(val name: String, val points: List<LatLon>)

data class Camp(val parcel: String, val title: String, val note: String, val at: LatLon, val rings: List<List<LatLon>>)

data class Land(
    val title: String,
    val classes: Map<String, ClassInfo>,
    val home: LatLon,
    val homeZoom: Int,
    val parcels: List<Parcel>,
    val planOutline: List<LatLon>,
    val planRings: List<PlanLine>,
    val planThings: List<PlanThing>,
    val planLines: List<PlanLine>,
    val camp: Camp?,
    val greenM2: Int,
    val purpleM2: Int,
    val photoTitle: String = "Aerial photo",
    val photoNote: String = "",
    val photoCredit: String = "",
    val photoFile: String = "",
    val credits: List<String> = emptyList(),
) {
    fun parcelAt(lat: Double, lon: Double): Parcel? = parcels.firstOrNull { it.contains(lat, lon) }

    fun label(cls: String): String = classes[cls]?.label ?: "partner"

    companion object {
        val EMPTY = Land("Map", emptyMap(), LatLon(44.037, 15.229), 16, emptyList(), emptyList(), emptyList(),
            emptyList(), emptyList(), null, 0, 0)

        private fun pts(a: JSONArray): List<LatLon> = (0 until a.length()).map {
            val p = a.getJSONArray(it); LatLon(p.getDouble(0), p.getDouble(1))
        }

        private fun ringsOf(a: JSONArray?): List<List<LatLon>> =
            if (a == null) emptyList() else (0 until a.length()).map { pts(a.getJSONArray(it)) }

        private fun colour(hex: String): Long = (0xFF000000L or hex.removePrefix("#").toLong(16))

        fun parse(text: String): Land {
            val j = JSONObject(text)
            val classes = HashMap<String, ClassInfo>()
            j.optJSONObject("classes")?.let { c ->
                c.keys().forEach { k ->
                    val o = c.getJSONObject(k)
                    classes[k] = ClassInfo(o.getString("label"), colour(o.getString("colour")))
                }
            }
            val home = j.getJSONObject("home")
            val parcels = j.getJSONArray("parcels").let { a ->
                (0 until a.length()).map { i ->
                    val p = a.getJSONObject(i)
                    val cls = p.optString("c", "")
                    Parcel(
                        number = p.getString("n"),
                        cls = cls,
                        whole = when (cls) {
                            "A" -> p.optInt("wg") == 1
                            "B" -> p.optInt("wv") == 1
                            else -> false
                        },
                        claim = p.optInt("claim") == 1,
                        inPlan = p.optInt("plan") == 1,
                        areaM2 = p.optInt("area"),
                        rings = ringsOf(p.optJSONArray("rings")),
                        holes = ringsOf(p.optJSONArray("holes")),
                    )
                }
            }
            val plan = j.optJSONObject("plan")
            fun lines(key: String): List<PlanLine> = plan?.optJSONArray(key)?.let { a ->
                (0 until a.length()).map { val o = a.getJSONObject(it); PlanLine(o.getString("name"), pts(o.getJSONArray("pts"))) }
            } ?: emptyList()
            val things = plan?.optJSONArray("things")?.let { a ->
                (0 until a.length()).map { val o = a.getJSONObject(it); PlanThing(o.getString("name"), LatLon(o.getDouble("lat"), o.getDouble("lon"))) }
            } ?: emptyList()
            val camp = j.optJSONObject("camp")?.let { c ->
                Camp(c.getString("parcel"), c.getString("title"), c.optString("note"),
                    LatLon(c.getDouble("lat"), c.getDouble("lon")), ringsOf(c.optJSONArray("rings")))
            }
            val totals = j.optJSONObject("totals")
            return Land(
                title = j.optString("title", "Map"),
                classes = classes,
                home = LatLon(home.getDouble("lat"), home.getDouble("lon")),
                homeZoom = home.optInt("zoom", 17),
                parcels = parcels,
                planOutline = plan?.optJSONArray("outline")?.let { pts(it) } ?: emptyList(),
                planRings = lines("rings"),
                planThings = things,
                planLines = lines("lines"),
                camp = camp,
                greenM2 = totals?.optInt("green_m2") ?: 0,
                purpleM2 = totals?.optInt("purple_m2") ?: 0,
                photoTitle = j.optJSONObject("photo")?.optString("title")?.takeIf { it.isNotEmpty() } ?: "Aerial photo",
                photoNote = j.optJSONObject("photo")?.optString("note").orEmpty(),
                photoCredit = j.optJSONObject("photo")?.optString("credit").orEmpty(),
                photoFile = j.optJSONObject("photo")?.optString("file").orEmpty(),
                credits = j.optJSONArray("credits")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
            )
        }
    }
}

data class Standing(val kind: Kind, val parcel: Parcel?, val distanceM: Double?) {
    enum class Kind { NO_FIX, POOR_FIX, ON_PARTNER, ON_OTHER, OUTSIDE_PARCELS, FAR }
}

object LandMath {

    fun inRing(ring: List<LatLon>, lat: Double, lon: Double): Boolean {
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val a = ring[i]; val b = ring[j]
            if ((a.lat > lat) != (b.lat > lat) &&
                lon < (b.lon - a.lon) * (lat - a.lat) / (b.lat - a.lat) + a.lon
            ) inside = !inside
            j = i
        }
        return inside
    }

    fun distanceToPartner(land: Land, lat: Double, lon: Double): Double? {
        var best: Double? = null
        land.parcels.filter { it.partner }.forEach { p ->
            if (p.contains(lat, lon)) return 0.0
            p.rings.forEach { r ->
                for (i in 1 until r.size) {
                    val d = segmentDistance(lat, lon, r[i - 1], r[i])
                    if (best == null || d < best!!) best = d
                }
            }
        }
        return best
    }

    fun segmentDistance(lat: Double, lon: Double, a: LatLon, b: LatLon): Double {
        val k = Math.cos(Math.toRadians(lat))
        val ax = (a.lon - lon) * k * 111_320.0; val ay = (a.lat - lat) * 110_574.0
        val bx = (b.lon - lon) * k * 111_320.0; val by = (b.lat - lat) * 110_574.0
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
        val px = ax + t * dx; val py = ay + t * dy
        return Math.sqrt(px * px + py * py)
    }

    const val POOR_ACCURACY_M = 25f

    const val FAR_M = 1_500.0

    fun standing(land: Land, fix: Fix?): Standing {
        if (fix == null) return Standing(Standing.Kind.NO_FIX, null, null)
        val p = land.parcelAt(fix.lat, fix.lon)
        val poor = fix.accuracyM == null || fix.accuracyM > POOR_ACCURACY_M
        return when {
            p != null && p.partner -> Standing(if (poor) Standing.Kind.POOR_FIX else Standing.Kind.ON_PARTNER, p, 0.0)
            p != null -> Standing(if (poor) Standing.Kind.POOR_FIX else Standing.Kind.ON_OTHER, p, distanceToPartner(land, fix.lat, fix.lon))
            else -> {
                val d = Geo.distance(fix.lat, fix.lon, land.home.lat, land.home.lon)
                if (d > FAR_M) Standing(Standing.Kind.FAR, null, d)
                else Standing(Standing.Kind.OUTSIDE_PARCELS, null, distanceToPartner(land, fix.lat, fix.lon))
            }
        }
    }

    fun sentence(land: Land, s: Standing): String = when (s.kind) {
        Standing.Kind.NO_FIX -> "Waiting for GPS"
        Standing.Kind.POOR_FIX -> "GPS too rough to tell parcels apart" + (s.parcel?.let { " (maybe ${it.number})" } ?: "")
        Standing.Kind.ON_PARTNER -> "You are on partner land · ${land.label(s.parcel!!.cls)} · ${s.parcel.number}"
        Standing.Kind.ON_OTHER -> "Outside partner land · parcel ${s.parcel!!.number}" +
            (s.distanceM?.let { " · partner land ${Geo.formatDistance(it)}" } ?: "")
        Standing.Kind.OUTSIDE_PARCELS -> "Outside partner land" + (s.distanceM?.let { " · ${Geo.formatDistance(it)} to it" } ?: "")
        Standing.Kind.FAR -> "The land is ${Geo.formatDistance(s.distanceM ?: 0.0)} away"
    }

    data class Crossed(val number: String, val cls: String)

    fun crossed(land: Land, points: List<Fix>): List<Crossed> {
        val seen = LinkedHashMap<String, Crossed>()
        var last: Parcel? = null
        for (p in points) {
            val here = if (last?.contains(p.lat, p.lon) == true) last else land.parcelAt(p.lat, p.lon)
            if (here != null && !seen.containsKey(here.number)) seen[here.number] = Crossed(here.number, here.cls)
            last = here
        }
        return seen.values.toList()
    }

    fun crossedSummary(land: Land, crossed: List<Crossed>): String {
        if (crossed.isEmpty()) return "No parcel of the map crossed"
        val green = crossed.count { it.cls.contains("A") }
        val purple = crossed.count { it.cls.contains("B") }
        val other = crossed.count { it.cls.isEmpty() }
        return "${crossed.size} parcels: $green ${land.label("A")}, $purple ${land.label("B")}, $other other"
    }
}
