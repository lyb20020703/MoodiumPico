package com.moodium.bubble

import com.moodium.domain.World
import com.moodium.calibration.Point3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleDoorRulesTest {
    @Test
    fun familiesNeverMix() {
        assertEquals(listOf(BubbleWorld.Candy, BubbleWorld.Mint), BubbleDoorRules.family(World.Candy))
        assertEquals(listOf(BubbleWorld.Forest, BubbleWorld.Snow), BubbleDoorRules.family(World.Nature))
    }

    @Test
    fun arrowsWrapRoundTheFamily() {
        val nature = BubbleDoorRules.family(World.Nature)
        assertEquals(BubbleWorld.Snow, BubbleDoorRules.next(nature, BubbleWorld.Forest, 1))
        assertEquals(BubbleWorld.Forest, BubbleDoorRules.next(nature, BubbleWorld.Snow, 1))
        assertEquals(BubbleWorld.Snow, BubbleDoorRules.next(nature, BubbleWorld.Forest, -1))
    }

    @Test
    fun doorStandsAheadAndTheWorldBeyondIt() {
        val door = BubbleDoorRules.place(0f, 0f, 0f, -1f, 0f)
        assertEquals(-1.25f, door.centreZ, 0.0001f)
        assertEquals(1.1f, door.centreY, 0.0001f)
        assertEquals(0f, door.yaw, 0.0001f)
        val (x, y, z) = BubbleDoorRules.worldOrigin(door, 0f, 1.339f)
        assertEquals(0f, x, 0.0001f)
        assertEquals(1.339f, y, 0.0001f)
        assertEquals(-1.85f, z, 0.0001f)
        val right = BubbleDoorRules.place(0f, 0f, 1f, 0f, 0f)
        assertEquals(-90f, right.yaw, 0.001f)
    }

    @Test
    fun crossingNeedsAClearStep() {
        val door = BubbleDoorRules.place(0f, 0f, 0f, -1f, 0f)
        assertEquals(-1.25f, BubbleDoorRules.depthPast(door, 0f, 0f), 0.0001f)
        assertFalse(BubbleDoorRules.inside(false, BubbleDoorRules.depthPast(door, 0f, -1.27f)))
        assertTrue(BubbleDoorRules.inside(false, BubbleDoorRules.depthPast(door, 0f, -1.35f)))
        assertTrue(BubbleDoorRules.inside(true, BubbleDoorRules.depthPast(door, 0f, -1.23f)))
        assertFalse(BubbleDoorRules.inside(true, BubbleDoorRules.depthPast(door, 0f, -1.1f)))
    }

    @Test
    fun onlyAPathThroughTheRoundedOpeningCounts() {
        val door = BubbleDoorRules.place(0f, 0f, 0f, -1f, 0f)
        fun crosses(x: Float, y: Float) = BubbleDoorRules.crossesOpening(
            door, Point3(x, y, -1.1f), Point3(x, y, -1.4f),
        )
        assertTrue(crosses(0f, 1.65f))
        assertFalse(crosses(0.65f, 1.65f))
        assertFalse(crosses(0.45f, 1.9f))
        assertFalse(crosses(0f, 2.1f))
    }

    @Test
    fun dropletParksAboveAndLeftOfTheBag() {
        val (x, y, z) = BubbleDoorRules.park(0f, 0.8f, -0.5f, 0f, -1f)
        assertEquals(-0.32f, x, 0.0001f)
        assertEquals(1.1f, y, 0.0001f)
        assertEquals(-0.5f, z, 0.0001f)
    }

    @Test
    fun controlsSitOutsideTheLip() {
        assertTrue(BubbleDoorRules.arrowX(1) > BubbleDoorRules.HALF_WIDTH + BubbleDoorRules.RIM_RADIUS)
        assertEquals(-BubbleDoorRules.arrowX(1), BubbleDoorRules.arrowX(-1), 0f)
        val (cx, cy) = BubbleDoorRules.closeOffset()
        assertTrue(cx > 0f && cy > BubbleDoorRules.HALF_HEIGHT * 0.6f)
        assertTrue(BubbleDoorRules.nameY() > BubbleDoorRules.HALF_HEIGHT)
        assertEquals(0.5f, BubbleDoorRules.ease(0.5f), 0.0001f)
    }
}
