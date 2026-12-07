package com.mantra.kmap

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Tracks {

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun defaultName(startedMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "${STAMP.withZone(zone).format(Instant.ofEpochMilli(startedMs))} Walk"

    fun safeFileName(name: String): String {
        val cleaned = name.trim().map { c ->
            when {
                c.isLetterOrDigit() || c == ' ' || c == '-' || c == '_' || c == '.' ||
                    c == '(' || c == ')' -> c
                else -> '-'
            }
        }.joinToString("").trim('-', ' ', '.')
        val tidied = cleaned.replace(Regex(" *-[ -]*"), "-")
            .replace(Regex(" *\\(\\s*\\)"), "")
            .trim('-', ' ', '.')
        val base = if (tidied.isEmpty()) "Walk" else tidied.take(60)
        return if (base.endsWith(".gpx", ignoreCase = true)) base else "$base.gpx"
    }

    fun displayName(fileName: String): String = fileName.removeSuffix(".gpx").removeSuffix(".GPX")

    fun isDefaultName(name: String): Boolean {
        val trimmed = name.trim()
        return Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(trimmed)
    }

    data class TrackFile(val file: File, val name: String, val bytes: Long, val modifiedMs: Long)

    fun list(dir: File): List<TrackFile> {
        val files = dir.listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && it.name.endsWith(".gpx", ignoreCase = true) }
            .map { TrackFile(it, displayName(it.name), it.length(), it.lastModified()) }
            .sortedByDescending { it.modifiedMs }
    }

    fun rename(file: File, newName: String): Pair<File?, String?> {
        if (!file.exists()) return null to "That walk no longer exists"
        val target = File(file.parentFile, safeFileName(newName))
        if (target.absolutePath == file.absolutePath) return file to null
        if (target.exists()) return null to "A walk named ${displayName(target.name)} already exists"
        return if (file.renameTo(target)) target to null else null to "The file could not be renamed"
    }

    fun delete(file: File): String? = when {
        !file.exists() -> null
        file.delete() -> null
        else -> "The file could not be deleted"
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
        bytes >= 1_000 -> "${bytes / 1_000} kB"
        else -> "$bytes B"
    }
}
