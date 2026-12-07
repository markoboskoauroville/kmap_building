package com.mantra.kmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusTest {

    private val now = 1_000_000L
    private fun fix(ele: Double?, datum: Elevation.Datum? = Elevation.Datum.SEA, ageMs: Long = 0) =
        Fix(45.32710, 14.44220, ele, 0L, 4f, datum = datum, vAccM = 3f, elapsedMs = now - ageMs)

    @Test fun noFixSaysWaiting() = assertEquals("Waiting for GPS", statusText(null, null, Coords.Format.DECIMAL, false, now))

    @Test fun decimalWithSeaHeight() {
        val t = statusText(fix(301.4), null, Coords.Format.DECIMAL, false, now)
        assertEquals("45.32710, 14.44220 ±4 m · 301 ±3 m a.s.l.", t)
    }

    @Test fun smoothedHeightWins() =
        assertTrue(statusText(fix(310.0), 300.2, Coords.Format.DECIMAL, false, now).contains("300 ±3 m a.s.l."))

    @Test fun feet() = assertTrue(statusText(fix(300.0), null, Coords.Format.DECIMAL, true, now).contains("984 ±10 ft a.s.l."))

    @Test fun ellipsoidIsSaid() =
        assertTrue(statusText(fix(346.0, Elevation.Datum.ELLIPSOID), null, Coords.Format.DECIMAL, false, now).contains("above the ellipsoid, not the sea"))

    @Test fun staleShowsAge() = assertTrue(statusText(fix(300.0, ageMs = 23_500), null, Coords.Format.DECIMAL, false, now).endsWith("23 s ago"))

    @Test fun freshHasNoAge() = assertTrue(!statusText(fix(300.0, ageMs = 9_000), null, Coords.Format.DECIMAL, false, now).contains("ago"))

    @Test fun dms() = assertEquals("45°19'37.6\"N 14°26'31.9\"E", Coords.format(45.32710, 14.44220, Coords.Format.DMS))

    @Test fun htrs() {
        val (e, n) = Coords.htrs(44.036445, 15.228834)
        assertEquals(398116.94, e, 0.05)
        assertEquals(4878169.76, n, 0.05)
        assertEquals("E 338691  N 5022855", Coords.format(45.3271, 14.4422, Coords.Format.HTRS))
    }

    @Test fun cycleComesBack() {
        var f = Coords.Format.DECIMAL
        repeat(3) { f = Coords.next(f) }
        assertEquals(Coords.Format.DECIMAL, f)
    }

    @Test fun whiteTileIsNoMap() {
        val white = IntArray(256 * 256) { 0xFFFAFAFA.toInt() }
        assertTrue(Wmts.isWhite(white))
        val map = IntArray(256 * 256) { i -> if (i < 256 * 200) 0xFF406030.toInt() else 0xFFFFFFFF.toInt() }
        assertTrue(!Wmts.isWhite(map))
    }

    @Test fun accuracyGateFollowsTheSetting() {
        val ok = Fix(44.0, 15.0, null, 0L, 40f)
        assertEquals(null, TrackRules.reject(null, ok))
        TrackRules.maxAccuracyM = 20.0
        assertEquals(Reject.ACCURACY, TrackRules.reject(null, ok))
        TrackRules.maxAccuracyM = TrackRules.MAX_ACCURACY_M
    }

    @Test fun ownerFileParses() {
        val doc = """{"kind":"kmap-owners","version":1,"read":"2026-12-07","source":"test","parcels":{"1/1":{"ko":"X 1","area":"100",
            "inPlan":"90","address":"","uses":[{"use":"PASTURE","area":"100"}],"sheet":"7","read":"2026-12-07",
            "holders":[{"name":"ALPHA ANNA, IVAN","share":"1/2","pct":"50 %","place":"Town","abroad":false,"kind":"possessor","surnameOnly":false},
                       {"name":"BETA","share":"1/2","pct":"50 %","place":"","abroad":true,"kind":"possessor","surnameOnly":true}],
            "register":[{"unit":"3","book":"B","entries":[{"name":"ALPHA ANNA","share":"1/1","pct":"100 %","entry":"entry 1","surnameOnly":false}]}],
            "encumbrance":1}}}"""
        assertEquals(1, Owners.parse(doc))
        val s = Owners.of("1/1")!!
        assertEquals("ALPHA ANNA, IVAN", s.holders[0].name)
        assertTrue(s.holders[1].surnameOnly)
        assertEquals(1, s.register[0].entries.size)
        assertEquals(1, s.encumbrance)
        assertTrue(runCatching { Owners.parse("""{"kind":"other"}""") }.isFailure)
    }
}
