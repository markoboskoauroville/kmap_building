package com.mantra.kmap

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object OfflineMap {
    const val NAME = "croatia.map"
    const val URL = "https://download.mapsforge.org/maps/v5/europe/croatia.map"
    const val LABEL = "Croatia, 176 MB"
}

object MapDownload {

    data class Progress(val done: Long, val total: Long, val bytesPerSecond: Long = 0L) {
        val percent: Int get() = if (total > 0) ((done * 100) / total).toInt() else 0
    }

    data class Live(val progress: Progress?, val running: Boolean, val problem: String? = null)

    private val _live = MutableStateFlow<Live?>(null)
    val live: StateFlow<Live?> = _live

    fun partBytes(context: Context): Long = File(target(context).parentFile, "${OfflineMap.NAME}.part")
        .let { if (it.exists()) it.length() else 0L }

    fun line(p: Progress): String =
        "${p.percent}% · ${p.done / 1_000_000} of ${p.total / 1_000_000} MB · ${Geo.formatRate(p.bytesPerSecond)}"

    fun target(context: Context): File = File(File(context.filesDir, "maps").apply { mkdirs() }, OfflineMap.NAME)

    fun isPresent(context: Context): Boolean = target(context).let { it.exists() && it.length() > 1_000_000 }

    fun sizeOnDisk(context: Context): Long = target(context).let { if (it.exists()) it.length() else 0L }

    suspend fun fetch(
        context: Context,
        onProgress: (Progress) -> Unit,
    ): String? = withContext(Dispatchers.IO) {
        if (_live.value?.running == true) return@withContext "The download is already running"
        _live.value = Live(null, running = true)
        val problem = fetchInner(context) { p ->
            _live.value = Live(p, running = true)
            onProgress(p)
        }
        _live.value = Live(_live.value?.progress, running = false, problem = problem)
        problem
    }

    private fun fetchInner(context: Context, onProgress: (Progress) -> Unit): String? {
        val finished = target(context)
        val part = File(finished.parentFile, "${finished.name}.part")
        return try {
            val already = if (part.exists()) part.length() else 0L
            val connection = URL(OfflineMap.URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", Sources.USER_AGENT)
            if (already > 0) connection.setRequestProperty("Range", "bytes=$already-")
            connection.connect()

            val code = connection.responseCode
            val resuming = code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && !resuming) {
                return "The map server answered $code"
            }
            val total = (if (resuming) already else 0L) + connection.contentLengthLong.coerceAtLeast(0L)

            val out = java.io.FileOutputStream(part, resuming)
            var done = if (resuming) already else 0L
            if (!resuming && part.exists()) done = 0L
            connection.inputStream.use { input ->
                out.use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    var windowStart = System.currentTimeMillis()
                    var windowBytes = 0L
                    var rate = 0L
                    var lastReportMs = 0L
                    onProgress(Progress(done, total, 0L))
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        sink.write(buffer, 0, read)
                        done += read
                        windowBytes += read
                        val now = System.currentTimeMillis()
                        if (now - windowStart >= 1_000L) {
                            rate = windowBytes * 1000L / (now - windowStart)
                            windowStart = now
                            windowBytes = 0L
                        }
                        if (now - lastReportMs >= 400L) {
                            lastReportMs = now
                            onProgress(Progress(done, total, rate))
                        }
                    }
                }
            }
            connection.disconnect()

            if (total > 0 && part.length() < total) {
                return "The download stopped at ${part.length() * 100 / total}%. Press again to go on."
            }
            if (finished.exists()) finished.delete()
            if (!part.renameTo(finished)) return "The file could not be saved"
            onProgress(Progress(finished.length(), finished.length()))
            null
        } catch (e: Exception) {
            "The download was cut (${e.javaClass.simpleName}). Press again to go on."
        }
    }
}
