package com.moodium.room

import com.moodium.calibration.Point3
import com.moodium.calibration.ViewerPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RoomAtmosphereRulesTest {
    private val viewer = ViewerPose(Point3(0f, 1.6f, 0f), 0f, -1f)

    @Test
    fun leavesOnlyFallOnceTheBagIsFull() {
        assertFalse(LeafFallRules.shouldEmit(0.99f))
        assertTrue(LeafFallRules.shouldEmit(0.999f))
    }

    @Test
    fun threeEmittersShareEighteenLeavesASecondUnequally() {
        val rates = (0 until 3).map { LeafFallRules.rate(it) }
        assertEquals(18f, rates.sum(), 0.0001f)
        assertTrue(rates[0] < rates[1] && rates[1] < rates[2])
        assertEquals(0f, LeafFallRules.rate(3), 0f)
    }

    @Test
    fun leavesStartAroundAndAboveTheViewer() {
        val random = Random(7)
        repeat(200) {
            val variant = it % 3
            val leaf = LeafFallRules.create(viewer.position, variant, random)
            // Box centre is 0.9 m above the head; height 3 m (+0.23 per variant).
            assertTrue(leaf.position.y in (1.6f + 0.9f - 1.85f)..(1.6f + 0.9f + 1.85f))
            assertTrue(kotlin.math.abs(leaf.position.x) < 6f && kotlin.math.abs(leaf.position.z) < 6f)
            assertTrue(leaf.size in (0.014f * 0.7f)..(0.035f * 1.25f))
            assertTrue(leaf.fallSpeed in 0.08f..0.22f)
            assertTrue(leaf.lifetime in 35f..42f)
        }
    }

    @Test
    fun leavesSinkSlowlyAndSwayThenExpireAtTheFloor() {
        val leaf = LeafFallRules.create(viewer.position, 0, Random(3))
        val start = leaf.position
        repeat(60) { LeafFallRules.step(leaf, it / 60f, 1f / 60f) }
        assertEquals(start.y - leaf.fallSpeed, leaf.position.y, 0.001f)
        val v = LeafFallRules.velocity(leaf, 0f)
        assertTrue(kotlin.math.abs(v.x) <= 0.12f + 0.035f + 0.0001f)
        leaf.position = Point3(0f, -0.1f, 0f)
        assertTrue(LeafFallRules.expired(leaf, 0f))
    }

    @Test
    fun candiesAppearEverySixPercentFromEightyUpToFour() {
        assertEquals(0, AmbientCandyRules.due(0.79f, 0))
        assertEquals(1, AmbientCandyRules.due(0.80f, 0))
        assertEquals(0, AmbientCandyRules.due(0.85f, 1))
        assertEquals(1, AmbientCandyRules.due(0.86f, 1))
        assertEquals(4, AmbientCandyRules.due(1f, 0))
        assertEquals(0, AmbientCandyRules.due(1f, 4))
    }

    @Test
    fun candiesLaunchInFrontAboveEyeLevelAndDrop() {
        val random = Random(11)
        repeat(50) {
            val candy = AmbientCandyRules.launch(viewer, random)
            assertEquals(-0.85f, candy.position.z, 0.0001f)
            assertTrue(candy.position.x in -0.34f..0.34f)
            assertTrue(candy.position.y in 1.85f..2.08f)
            assertTrue(candy.velocity.y in 0.015f..0.045f)
            assertTrue(candy.model in AmbientCandyRules.MODELS)
        }
        val candy = AmbientCandyRules.launch(viewer, Random(1))
        repeat(120) { AmbientCandyRules.step(candy, 1f / 60f, 0.75f) }
        assertTrue(candy.resting)
        assertEquals(0.75f, candy.position.y, 0.0001f)
    }

    @Test
    fun candySizesFollowUnityScale() {
        assertEquals(0.0571f, AmbientCandyRules.SIZES.getValue("MiniChocolate"), 0.0001f)
        assertEquals(0.1045f, AmbientCandyRules.SIZES.getValue("MiniCookie"), 0.0001f)
        assertEquals(AmbientCandyRules.MODELS.toSet(), AmbientCandyRules.SIZES.keys)
    }
}
