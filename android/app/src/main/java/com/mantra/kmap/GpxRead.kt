package com.mantra.kmap

object GpxRead {

    private val POINT = Regex(
        """<trkpt\s[^>]*?lat\s*=\s*["']([-\d.]+)["'][^>]*?lon\s*=\s*["']([-\d.]+)["'][^>]*?(/>|>)""",
        RegexOption.IGNORE_CASE,
    )
    private val POINT_REVERSED = Regex(
        """<trkpt\s[^>]*?lon\s*=\s*["']([-\d.]+)["'][^>]*?lat\s*=\s*["']([-\d.]+)["'][^>]*?(/>|>)""",
        RegexOption.IGNORE_CASE,
    )
    private val ELEVATION = Regex("""<ele>\s*([-\d.]+)\s*</ele>""", RegexOption.IGNORE_CASE)
    private val TIME = Regex("""<time>([^<]+)</time>""", RegexOption.IGNORE_CASE)

    fun points(text: String): List<Fix> {
        val found = ArrayList<Fix>()
        var searchFrom = 0
        while (true) {
            val match = POINT.find(text, searchFrom) ?: POINT_REVERSED.find(text, searchFrom) ?: break
            val reversed = match.value.indexOf("lon", ignoreCase = true) <
                match.value.indexOf("lat", ignoreCase = true)
            val first = match.groupValues[1].toDoubleOrNull()
            val second = match.groupValues[2].toDoubleOrNull()
            val lat = (if (reversed) second else first)
            val lon = (if (reversed) first else second)
            searchFrom = match.range.last + 1
            if (lat == null || lon == null) continue
            if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) continue

            val bodyEnd = minOf(
                text.indexOf("</trkpt>", searchFrom).let { if (it < 0) text.length else it },
                text.indexOf("<trkpt", searchFrom).let { if (it < 0) text.length else it },
            )
            val body = text.substring(searchFrom.coerceAtMost(bodyEnd), bodyEnd)
            val ele = ELEVATION.find(body)?.groupValues?.get(1)?.toDoubleOrNull()
            val time = TIME.find(body)?.groupValues?.get(1)?.let { parseTime(it) } ?: 0L
            found.add(Fix(lat, lon, ele, time, null))
        }
        return found
    }

    fun parseTime(text: String): Long = try {
        java.time.Instant.parse(text.trim()).toEpochMilli()
    } catch (e: Exception) {
        0L
    }

    fun name(text: String): String? =
        Regex("<name>([^<]*)</name>", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.trim()
            ?.ifEmpty { null }
}
