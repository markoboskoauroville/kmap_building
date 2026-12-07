package com.mantra.kmap

import java.util.Locale

object Kml {

    private fun esc(s: String): String = Gpx.escape(s)

    private fun coords(points: List<LatLon>, close: Boolean): String = buildString {
        val all = if (close && points.isNotEmpty() && points.first() != points.last()) points + points.first() else points
        all.forEach { append(String.format(Locale.US, "%.7f,%.7f,0 ", it.lon, it.lat)) }
    }

    private fun kmlColour(argb: Long, alpha: Int): String {
        val r = (argb shr 16) and 0xFF; val g = (argb shr 8) and 0xFF; val b = argb and 0xFF
        return String.format(Locale.US, "%02x%02x%02x%02x", alpha, b, g, r)
    }

    fun build(land: Land, walks: List<Pair<String, List<Fix>>>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n<Document>\n")
        append("<name>${esc(land.title)}</name>\n")
        append("<description>Partner land (")
        append(esc(land.classes.entries.filter { it.key != "AB" }.joinToString(", ") { "${colourWord(it.value.colour)}: ${it.value.label}" }))
        append("), the village plan v2 (a vision: nothing is built), the camping week. Parcels: DGU INSPIRE.</description>\n")
        land.classes.forEach { (k, c) ->
            append("<Style id=\"c$k\"><LineStyle><color>${kmlColour(c.colour, 0xff)}</color><width>3</width></LineStyle>")
            append("<PolyStyle><color>${kmlColour(c.colour, 0x40)}</color></PolyStyle></Style>\n")
        }
        append("<Style id=\"plan\"><LineStyle><color>ffffffff</color><width>2</width></LineStyle><PolyStyle><fill>0</fill></PolyStyle></Style>\n")
        append("<Style id=\"camp\"><LineStyle><color>ff4dc9ff</color><width>4</width></LineStyle><PolyStyle><color>404dc9ff</color></PolyStyle></Style>\n")
        append("<Style id=\"walk\"><LineStyle><color>ff303bff</color><width>4</width></LineStyle></Style>\n")

        append("<Folder><name>Partner land</name>\n")
        land.parcels.filter { it.partner }.forEach { p ->
            append("<Placemark><name>${esc(p.number)}</name><description>${esc(land.label(p.cls))}")
            append(if (p.whole) "" else " (a share)")
            append("</description><styleUrl>#c${p.cls}</styleUrl><MultiGeometry>")
            p.rings.forEach { r -> append("<Polygon><outerBoundaryIs><LinearRing><coordinates>${coords(r, true)}</coordinates></LinearRing></outerBoundaryIs></Polygon>") }
            append("</MultiGeometry></Placemark>\n")
        }
        append("</Folder>\n")

        if (land.planOutline.isNotEmpty()) {
            append("<Folder><name>Village plan v2 (a vision)</name>\n")
            append("<Placemark><name>Plan land</name><styleUrl>#plan</styleUrl><LineString><coordinates>${coords(land.planOutline, true)}</coordinates></LineString></Placemark>\n")
            land.planRings.forEach { r -> append("<Placemark><name>${esc(r.name)}</name><styleUrl>#plan</styleUrl><LineString><coordinates>${coords(r.points, false)}</coordinates></LineString></Placemark>\n") }
            land.planThings.forEach { t -> append("<Placemark><name>${esc(t.name)}</name><Point><coordinates>${coords(listOf(t.at), false)}</coordinates></Point></Placemark>\n") }
            append("</Folder>\n")
        }
        land.camp?.let { c ->
            append("<Folder><name>${esc(c.title)}</name>\n")
            c.rings.forEach { r -> append("<Placemark><name>${esc(c.title)} (${esc(c.parcel)})</name><styleUrl>#camp</styleUrl><Polygon><outerBoundaryIs><LinearRing><coordinates>${coords(r, true)}</coordinates></LinearRing></outerBoundaryIs></Polygon></Placemark>\n") }
            append("</Folder>\n")
        }
        if (walks.isNotEmpty()) {
            append("<Folder><name>Walks</name>\n")
            walks.forEach { (name, pts) ->
                append("<Placemark><name>${esc(name)}</name><styleUrl>#walk</styleUrl><LineString><coordinates>${coords(pts.map { LatLon(it.lat, it.lon) }, false)}</coordinates></LineString></Placemark>\n")
            }
            append("</Folder>\n")
        }
        append("</Document>\n</kml>\n")
    }

    private fun colourWord(c: Long): String = when ((c and 0xFFFFFF)) {
        0x39ff14L -> "green"
        0xc04dffL -> "purple"
        else -> "colour"
    }
}
