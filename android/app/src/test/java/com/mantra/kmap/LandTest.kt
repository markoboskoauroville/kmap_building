package com.mantra.kmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LandTest {

    private val json = """
        {"title":"Test","classes":{"A":{"label":"Class A","colour":"#39ff14"},"B":{"label":"Class B","colour":"#c04dff"}},
         "home":{"lat":44.0,"lon":15.0,"zoom":17},
         "totals":{"green_m2":100,"purple_m2":50},
         "parcels":[
          {"n":"1/1","c":"A","wg":1,"wv":0,"claim":0,"plan":1,"area":100,"rings":[[[44.0,15.0],[44.0,15.001],[44.001,15.001],[44.001,15.0]]],"holes":[]},
          {"n":"1/2","c":"B","wg":0,"wv":0,"claim":0,"plan":1,"area":100,"rings":[[[44.0,15.001],[44.0,15.002],[44.001,15.002],[44.001,15.001]]],"holes":[]},
          {"n":"9","c":"","plan":0,"area":100,"rings":[[[44.0,15.002],[44.0,15.003],[44.001,15.003],[44.001,15.002]]],
           "holes":[[[44.0004,15.0024],[44.0004,15.0026],[44.0006,15.0026],[44.0006,15.0024]]]}
         ],
         "plan":{"outline":[[44.0,15.0],[44.001,15.0]],"rings":[],"things":[{"name":"T","lat":44.0005,"lon":15.0005}],"lines":[]},
         "camp":{"parcel":"1/1","title":"Camp","note":"n","lat":44.0005,"lon":15.0005,"rings":[[[44.0,15.0],[44.0,15.001],[44.001,15.001]]]}
        }
    """.trimIndent()

    private val land = Land.parse(json)

    private fun fix(lat: Double, lon: Double, acc: Float? = 5f, t: Long = 0L) = Fix(lat, lon, null, t, acc)

    @Test fun parses() {
        assertEquals(3, land.parcels.size)
        assertEquals("Class A", land.label("A"))
        assertTrue(land.parcels[0].whole)
        assertFalse(land.parcels[1].whole)
        assertEquals("1/1", land.camp?.parcel)
        assertEquals(1, land.planThings.size)
    }

    @Test fun insideGreen() {
        val s = LandMath.standing(land, fix(44.0005, 15.0005))
        assertEquals(Standing.Kind.ON_PARTNER, s.kind)
        assertEquals("1/1", s.parcel?.number)
        assertTrue(LandMath.sentence(land, s).contains("Class A"))
    }

    @Test fun insidePurple() {
        val s = LandMath.standing(land, fix(44.0005, 15.0015))
        assertEquals(Standing.Kind.ON_PARTNER, s.kind)
        assertEquals("B", s.parcel?.cls)
    }

    @Test fun otherParcelAndHole() {
        assertEquals(Standing.Kind.ON_OTHER, LandMath.standing(land, fix(44.0002, 15.0028)).kind)
        assertNull(land.parcelAt(44.0005, 15.0025))
    }

    @Test fun outsideAndFar() {
        val near = LandMath.standing(land, fix(44.0015, 15.0005))
        assertEquals(Standing.Kind.OUTSIDE_PARCELS, near.kind)
        assertTrue((near.distanceM ?: 0.0) in 40.0..70.0)
        assertEquals(Standing.Kind.FAR, LandMath.standing(land, fix(44.1, 15.1)).kind)
        assertEquals(Standing.Kind.NO_FIX, LandMath.standing(land, null).kind)
    }

    @Test fun roughFixIsSaid() {
        assertEquals(Standing.Kind.POOR_FIX, LandMath.standing(land, fix(44.0005, 15.0005, acc = 60f)).kind)
        assertEquals(Standing.Kind.POOR_FIX, LandMath.standing(land, fix(44.0005, 15.0005, acc = null)).kind)
    }

    @Test fun walkCrossing() {
        val walk = listOf(fix(44.0005, 14.9995), fix(44.0005, 15.0005), fix(44.0005, 15.0006), fix(44.0005, 15.0015), fix(44.0002, 15.0028), fix(44.0005, 15.0005))
        val c = LandMath.crossed(land, walk)
        assertEquals(listOf("1/1", "1/2", "9"), c.map { it.number })
        assertEquals("3 parcels: 1 Class A, 1 Class B, 1 other", LandMath.crossedSummary(land, c))
        assertEquals("No parcel of the map crossed", LandMath.crossedSummary(land, emptyList()))
    }

    @Test fun kmlHasNoSurprises() {
        val k = Kml.build(land, listOf("walk & co" to listOf(fix(44.0, 15.0), fix(44.001, 15.001))))
        assertTrue(k.contains("<name>1/1</name>"))
        assertTrue(k.contains("walk &amp; co"))
        assertFalse(k.contains("<name>9</name>"))   // only partner parcels
        assertNotNull(Regex("<color>ff14ff39</color>").find(k))   // aabbggrr of #39ff14
    }

    @Test fun wmsBox() {
        val b = Sources.bbox3857(0, 0, 0).split(',').map { it.toDouble() }
        assertEquals(-20037508.34, b[0], 0.01)
        assertEquals(20037508.34, b[3], 0.01)
    }
}
