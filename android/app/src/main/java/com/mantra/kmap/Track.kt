package com.mantra.kmap

import kotlin.math.abs

data class Fix(
    val lat: Double,
    val lon: Double,
    val ele: Double?,
    val timeMs: Long,
    val accuracyM: Float?,
    val speedMs: Float? = null,
    val satellites: Int? = null,
    val datum: Elevation.Datum? = null,
    val vAccM: Float? = null,
    val bearingDeg: Float? = null,
    val elapsedMs: Long? = null,
)

enum class Reject { ACCURACY, JUMP, BACKWARDS, DUPLICATE }

object TrackRules {

    const val MAX_ACCURACY_M = 50.0

    @Volatile var maxAccuracyM = MAX_ACCURACY_M

    const val MAX_SPEED_MS = 12.0

    const val MIN_MOVE_M = 2.0

    const val ASCENT_THRESHOLD_M = 3.0

    const val MOVING_SPEED_MS = 0.4

    fun reject(previous: Fix?, next: Fix): Reject? {
        val acc = next.accuracyM
        if (acc == null || acc <= 0f || acc > maxAccuracyM) return Reject.ACCURACY
        if (previous == null) return null
        if (next.timeMs < previous.timeMs) return Reject.BACKWARDS
        val dt = (next.timeMs - previous.timeMs) / 1000.0
        val d = Geo.distance(previous.lat, previous.lon, next.lat, next.lon)
        if (dt <= 0.0) return if (d < MIN_MOVE_M) Reject.DUPLICATE else Reject.JUMP
        if (d < MIN_MOVE_M) return Reject.DUPLICATE
        if (d / dt > MAX_SPEED_MS) return Reject.JUMP
        return null
    }
}

data class TrackStats(
    val points: Int,
    val distanceM: Double,
    val ascentM: Double,
    val descentM: Double,
    val durationMs: Long,
    val movingMs: Long,
    val minEle: Double?,
    val maxEle: Double?,
) {
    companion object {
        val EMPTY = TrackStats(0, 0.0, 0.0, 0.0, 0L, 0L, null, null)
    }
}

object TrackMath {

    fun stats(points: List<Fix>): TrackStats {
        if (points.isEmpty()) return TrackStats.EMPTY
        var distance = 0.0
        var ascent = 0.0
        var descent = 0.0
        var moving = 0L
        var minEle: Double? = null
        var maxEle: Double? = null
        var anchor: Double? = points.first().ele

        for (p in points) {
            p.ele?.let { e ->
                minEle = if (minEle == null || e < minEle!!) e else minEle
                maxEle = if (maxEle == null || e > maxEle!!) e else maxEle
                val a = anchor
                if (a == null) {
                    anchor = e
                } else if (abs(e - a) >= TrackRules.ASCENT_THRESHOLD_M) {
                    if (e > a) ascent += e - a else descent += a - e
                    anchor = e
                }
            }
        }
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val d = Geo.distance(a.lat, a.lon, b.lat, b.lon)
            distance += d
            val dt = b.timeMs - a.timeMs
            if (dt > 0 && d / (dt / 1000.0) >= TrackRules.MOVING_SPEED_MS) moving += dt
        }
        val duration = points.last().timeMs - points.first().timeMs
        return TrackStats(
            points = points.size,
            distanceM = distance,
            ascentM = ascent,
            descentM = descent,
            durationMs = if (duration > 0) duration else 0L,
            movingMs = moving,
            minEle = minEle,
            maxEle = maxEle,
        )
    }
}

class Recording(val startedMs: Long) {

    private val points = ArrayList<Fix>()
    private var anchorEle: Double? = null
    private var distance = 0.0
    private var ascent = 0.0
    private var descent = 0.0
    private var moving = 0L
    private val rejects = HashMap<Reject, Int>()

    var paused: Boolean = false
        private set

    fun pause() { paused = true }

    fun resume() { paused = false }

    val size: Int get() = points.size

    fun last(): Fix? = points.lastOrNull()

    fun snapshot(): List<Fix> = points.toList()

    fun rejectedCount(): Int = rejects.values.sum()

    fun rejected(kind: Reject): Int = rejects[kind] ?: 0

    fun offer(fix: Fix): Fix? {
        if (paused) return null
        val why = TrackRules.reject(points.lastOrNull(), fix)
        if (why != null) {
            rejects[why] = (rejects[why] ?: 0) + 1
            return null
        }
        val previous = points.lastOrNull()
        if (previous != null) {
            val d = Geo.distance(previous.lat, previous.lon, fix.lat, fix.lon)
            distance += d
            val dt = fix.timeMs - previous.timeMs
            if (dt > 0 && d / (dt / 1000.0) >= TrackRules.MOVING_SPEED_MS) moving += dt
        }
        fix.ele?.let { e ->
            val a = anchorEle
            if (a == null) {
                anchorEle = e
            } else if (abs(e - a) >= TrackRules.ASCENT_THRESHOLD_M) {
                if (e > a) ascent += e - a else descent += a - e
                anchorEle = e
            }
        }
        points.add(fix)
        return fix
    }

    fun stats(): TrackStats {
        if (points.isEmpty()) return TrackStats.EMPTY
        var minEle: Double? = null
        var maxEle: Double? = null
        for (p in points) {
            p.ele?.let { e ->
                minEle = if (minEle == null || e < minEle!!) e else minEle
                maxEle = if (maxEle == null || e > maxEle!!) e else maxEle
            }
        }
        return TrackStats(
            points = points.size,
            distanceM = distance,
            ascentM = ascent,
            descentM = descent,
            durationMs = (points.last().timeMs - points.first().timeMs).coerceAtLeast(0L),
            movingMs = moving,
            minEle = minEle,
            maxEle = maxEle,
        )
    }
}
