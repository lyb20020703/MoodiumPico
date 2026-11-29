package com.moodium.room

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class VineRulesTest {
    /** A 3 m x 2.6 m wall in the plane z = -1.6 facing +z, and a 1 x 0.7 m table at y = 0.75. */
    private val wall = listOf(
        Tri(V3(-1.5f, 0f, -1.6f), V3(1.5f, 0f, -1.6f), V3(1.5f, 2.6f, -1.6f)),
        Tri(V3(-1.5f, 0f, -1.6f), V3(1.5f, 2.6f, -1.6f), V3(-1.5f, 2.6f, -1.6f)),
    )
    private val room = RoomSurface(wall)

    @Test
    fun nearestAndRayFindTheWallFacingTheViewer() {
        val hit = room.nearest(V3(0.2f, 1.2f, -1.58f), 0.05f)
        assertNotNull(hit)
        assertEquals(0.02f, hit!!.distance, 0.0001f)
        assertEquals(1f, hit.normal.z, 0.0001f)
        assertNull(room.nearest(V3(0f, 1.2f, -1.4f), 0.05f))
        val ray = room.raycast(V3(0f, 1.6f, 0f), V3(0f, 0f, -1f), 8f)
        assertEquals(1.6f, ray!!.distance, 0.0001f)
        assertEquals(1f, ray.normal.z, 0.0001f)
    }

    @Test
    fun plantingFollowsTouchRules() {
        val p = V3(0f, 1f, -1.6f)
        assertTrue(VineRules.canPlant(true, 5f, 0f, p, null, null, 0))
        assertFalse(VineRules.canPlant(false, 5f, 0f, p, null, null, 0))
        assertFalse(VineRules.canPlant(true, 1f, 0f, p, null, null, 0))
        assertFalse(VineRules.canPlant(true, 5f, 0f, p, V3(0.1f, 1f, -1.6f), null, 0))
        assertFalse(VineRules.canPlant(true, 5f, 0f, p, null, V3(0.1f, 1f, -1.6f), 0))
        assertFalse(VineRules.canPlant(true, 5f, 0f, p, null, null, 3))
    }

    @Test
    fun walkStaysOnTheWallAndGrowsUpToThirtyPoints() {
        val start = room.nearest(V3(0f, 0.9f, -1.59f), 0.05f)!!
        val path = VineRules.walk(room, start, VineRules.startDirection(start.normal, Random(4)), Random(4))
        assertTrue(path.points.size > 10)
        assertTrue(path.points.size <= VineRules.POINTS)
        path.points.forEach { assertEquals(-1.6f + VineRules.SURFACE_OFFSET, it.z, 0.002f) }
        path.points.zipWithNext().forEach { (a, b) -> assertTrue(a.distance(b) < VineRules.STEP * 1.5f) }
        assertTrue(path.length < VineRules.POINTS * VineRules.STEP * 1.2f)
    }

    @Test
    fun walkStopsAtTheEdgeOfAnIsolatedPatch() {
        val patch = RoomSurface(listOf(Tri(V3(0f, 0f, 0f), V3(0.1f, 0f, 0f), V3(0f, 0f, -0.1f))))
        val start = patch.nearest(V3(0.02f, 0.01f, -0.02f), 0.05f)!!
        val path = VineRules.walk(patch, start, V3(1f, 0f, 0f), Random(1))
        assertTrue(path.points.size < 6)
    }

    @Test
    fun leavesAlternateAndSitOnTheStemSideOfTheWall() {
        val start = room.nearest(V3(0f, 0.9f, -1.59f), 0.05f)!!
        val path = VineRules.walk(room, start, V3(0f, 1f, 0f), Random(9))
        val leaves = VineRules.planLeaves(path, Random(9))
        assertTrue(leaves.size >= path.length / VineRules.LEAF_SPACING * 0.6f)
        leaves.forEach { leaf ->
            assertTrue(leaf.at in 0f..1f)
            assertTrue(leaf.size in VineRules.LEAF_MIN * 0.65f..VineRules.LEAF_MAX)
            // Lifted toward the room, never into the wall.
            assertTrue(leaf.up.z > 0f)
            assertEquals(0f, leaf.up dot leaf.normal, 0.001f)
        }
        assertTrue(leaves.zipWithNext().all { (a, b) -> a.at < b.at })
    }

    @Test
    fun leafUnfoldsWithAnOvershootAndStemTapers() {
        assertEquals(0f, VineRules.unfold(0f), 0f)
        assertTrue((1..20).any { VineRules.unfold(it * 0.0225f) > 1f })
        assertEquals(1f, VineRules.unfold(1f), 0.0001f)
        assertEquals(0.0045f, VineRules.radiusAt(0f), 0f)
        assertEquals(0.0013f, VineRules.radiusAt(1f), 0.00001f)
        assertEquals(1f, VineRules.revealed(29, 0f), 0f)
        assertEquals(29f, VineRules.revealed(29, 2.6f), 0f)
    }

    @Test
    fun stalkEndLandsOnTheStem() {
        val leaf = VineLeaf(0.5f, V3(0f, 1f, -1.6f), V3(1f, 0f, 0f), V3(0f, 0f, 1f), 0.04f)
        val centre = VineRules.leafCentre(leaf, 1f)
        // The stalk end is half a leaf below the centre along "up".
        assertEquals(0.02f, centre.x, 0.0001f)
    }

    @Test
    fun soundsNeverRepeatBackToBack() {
        var last = -1
        repeat(50) {
            val next = VineRules.pickSound(last, (it * 0.37f) % 1f)
            assertTrue(next != last)
            last = next
        }
    }

    @Test
    fun quaternionTakesBasisAxes() {
        val q = VineRules.alongQuaternion(V3(1f, 0f, 0f))
        // Rotating +Y by q gives +X.
        val (x, y, z, w) = q.toList()
        val vy = V3(2f * (x * y - w * z), 1f - 2f * (x * x + z * z), 2f * (y * z + w * x))
        assertEquals(1f, vy.x, 0.0001f)
        assertEquals(0f, abs(vy.y) + abs(vy.z), 0.0001f)
    }

    @Test
    fun guideSpeaksTouchThenPinchThenPraise() {
        val guide = VineGuide()
        assertNull(guide.tick(19f, true, 0, false))
        assertEquals("V1", guide.tick(2f, true, 0, false))
        guide.said("V1")
        assertNull(guide.tick(30f, true, 0, false))
        assertEquals("V2", guide.tick(16f, true, 0, false))
        guide.said("V2")
        assertEquals("V3", guide.tick(0.1f, true, 1, false))
        guide.said("V3")
        assertNull(guide.tick(0.1f, true, 1, false))
        val busy = VineGuide()
        assertNull(busy.tick(30f, true, 0, true))
    }
}
