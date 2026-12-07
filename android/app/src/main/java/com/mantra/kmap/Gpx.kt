package com.mantra.kmap

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object Gpx {

    private val STAMP: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

    fun isoUtc(millis: Long): String = STAMP.format(Instant.ofEpochMilli(millis))

    fun escape(text: String): String {
        val out = StringBuilder(text.length + 16)
        for (c in text) {
            when (c) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> if (c.code in 0x20..0xD7FF || c == '\n' || c == '\t' || c.code >= 0xE000) {
                    out.append(c)
                } // control characters are dropped: they make a file no parser will open
            }
        }
        return out.toString()
    }

    private fun coord(v: Double): String = String.format(Locale.US, "%.6f", v)

    private fun metres(v: Double): String = String.format(Locale.US, "%.1f", v)

    fun header(trackName: String, createdMs: Long): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"Mantra Map\"\n")
        append("     xmlns=\"http://www.topografix.com/GPX/1/1\"\n")
        append("     xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n")
        append("     xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 ")
        append("http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")
        append("  <metadata>\n")
        append("    <name>").append(escape(trackName)).append("</name>\n")
        append("    <time>").append(isoUtc(createdMs)).append("</time>\n")
        append("  </metadata>\n")
        append("  <trk>\n")
        append("    <name>").append(escape(trackName)).append("</name>\n")
        append("    <trkseg>\n")
    }

    fun point(fix: Fix): String = buildString {
        append("      <trkpt lat=\"").append(coord(fix.lat))
        append("\" lon=\"").append(coord(fix.lon)).append("\">\n")
        fix.ele?.let { append("        <ele>").append(metres(it)).append("</ele>\n") }
        append("        <time>").append(isoUtc(fix.timeMs)).append("</time>\n")
        fix.satellites?.let { append("        <sat>").append(it).append("</sat>\n") }
        fix.accuracyM?.let { append("        <hdop>").append(metres(it.toDouble())).append("</hdop>\n") }
        append("      </trkpt>\n")
    }

    fun segmentBreak(): String = "    </trkseg>\n    <trkseg>\n"

    fun footer(): String = "    </trkseg>\n  </trk>\n</gpx>\n"

    fun whole(trackName: String, points: List<Fix>, createdMs: Long): String = buildString {
        append(header(trackName, createdMs))
        points.forEach { append(point(it)) }
        append(footer())
    }
}
