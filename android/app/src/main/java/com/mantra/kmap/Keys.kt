package com.mantra.kmap

object Keys {

    enum class Provider {
        GOOGLE,

    }

    private val GOOGLE = Regex("AIza[A-Za-z0-9_\\-]{30,}")
    private val GOOGLE_AQ = Regex("AQ\\.[A-Za-z0-9_\\-.]{20,}")
    private val HEX32 = Regex("\\b[0-9a-f]{32}\\b")

    data class Found(val key: String, val provider: Provider, val label: String?)

    fun looksLikeGoogle(candidate: String): Boolean =
        candidate.length == 39 && candidate.startsWith("AIza") &&
            candidate.drop(4).all { it.isLetterOrDigit() || it == '-' || it == '_' }

    fun providerOf(candidate: String): Provider? = when {
        GOOGLE.matches(candidate) || GOOGLE_AQ.matches(candidate) -> Provider.GOOGLE
        else -> null
    }

    fun parse(text: String): List<Found> {
        val found = LinkedHashMap<String, Found>()
        for (block in text.split(Regex("\\n\\s*\\n"))) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val hits = ArrayList<Pair<String, Provider>>()
            for (line in lines) {
                val candidate = line.substringAfter(':', line).trim()
                val whole = sequenceOf(GOOGLE, GOOGLE_AQ, HEX32)
                    .mapNotNull { it.find(candidate)?.value }
                    .firstOrNull() ?: continue
                providerOf(whole)?.let { hits.add(whole to it) }
            }
            val label = lines.firstOrNull { line ->
                providerOf(line.substringAfter(':', line).trim()) == null &&
                    !line.startsWith("#") && !line.contains("://")
            }?.let { it.substringAfter(':', it).trim().ifEmpty { null } }
            hits.forEach { (k, p) -> found.putIfAbsent(k, Found(k, p, label)) }
        }
        return found.values.toList()
    }

    fun describe(index: Int, total: Int, found: Found): String =
        "key ${index + 1} of $total, ${found.provider.name.lowercase()}, ${found.key.length} characters"
}
