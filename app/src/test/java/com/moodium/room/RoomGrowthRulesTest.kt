package com.moodium.room

import com.moodium.calibration.Point3
import com.moodium.calibration.ViewerPose
import com.moodium.domain.World
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomGrowthRulesTest {
    private val viewer = ViewerPose(Point3(0f, 1.6f, 0f), 0f, -1f)

    @Test
    fun candyRewardsAppearAtUnityThresholds() {
        assertTrue(RoomGrowthRules.due(World.Candy, 0.54f, emptySet()).isEmpty())
        assertEquals(listOf("CandyHouse"), RoomGrowthRules.due(World.Candy, 0.55f, emptySet()).map { it.model })
        assertEquals(
            listOf("HoneyJar", "CandyLittleHouse"),
            RoomGrowthRules.due(World.Candy, 1f, setOf("CandyHouse")).map { it.model },
        )
    }

    @Test
    fun natureTreesFollowUnityThresholdsAndAlternateBirchAndOak() {
        assertTrue(RoomGrowthRules.due(World.Nature, 0.34f, emptySet()).isEmpty())
        assertEquals(listOf("Tree1"), RoomGrowthRules.due(World.Nature, 0.35f, emptySet()).map { it.id })
        val all = RoomGrowthRules.due(World.Nature, 1f, emptySet())
        assertEquals(listOf(0.35f, 0.55f, 0.75f, 0.9f, 1f), all.map { it.progress })
        assertEquals(listOf("Birch", "Oak", "Birch", "Oak", "Birch"), all.map { it.model })
        assertEquals(4, RoomGrowthRules.due(World.Nature, 1f, setOf("Tree1")).size)
        assertEquals(1.819f, RoomGrowthRules.BIRCH_HEIGHT, 0.001f)
        assertEquals(1.784f, RoomGrowthRules.OAK_HEIGHT, 0.001f)
        assertEquals(listOf(0f, 47f, 94f, 141f, 188f), all.map { it.frontYaw })
    }

    @Test
    fun treesKeepThreeMetresApartByMovingOutward() {
        val first = RoomGrowthRules.separated(viewer, -2.4f, 2.8f, 0f, emptyList())
        assertEquals(-2.4f, first.x, 0.0001f)
        assertEquals(-2.8f, first.z, 0.0001f)
        // A trunk already at the desired spot pushes the new one 3 m farther along its sector.
        val pushed = RoomGrowthRules.separated(viewer, -2.4f, 2.8f, 0f, listOf(first))
        assertEquals(3f, RoomGrowthRules.distanceXZ(first, pushed), 0.001f)
        assertTrue(RoomGrowthRules.distanceXZ(viewer.position, pushed) > RoomGrowthRules.distanceXZ(viewer.position, first))
    }

    @Test
    fun treeGrowEasesFromEightPercentWithoutOvershoot() {
        assertEquals(0.08f, RoomGrowthRules.treeGrowScale(0f), 0.0001f)
        assertEquals(1f, RoomGrowthRules.treeGrowScale(1f), 0.0001f)
        assertTrue((0..20).all { RoomGrowthRules.treeGrowScale(it / 20f) <= 1f })
    }

    @Test
    fun growSoundFadesWithDistanceAndPansTowardTheSource() {
        val (aheadL, aheadR) = RoomSoundRules.gains(viewer, Point3(0f, 0f, -1f))
        assertEquals(0.7f, aheadL, 0.001f)
        assertEquals(0.7f, aheadR, 0.001f)
        val (rightL, rightR) = RoomSoundRules.gains(viewer, Point3(3f, 0f, 0f))
        assertTrue(rightR > rightL)
        assertEquals(0.7f / 3f, rightR / kotlin.math.sqrt(2f), 0.001f)
    }

    @Test
    fun rightOffsetGoesToTheViewersRight() {
        val house = RoomGrowthRules.place(viewer, right = 2.8f, forward = 2.9f, floorY = 0f)
        assertEquals(2.8f, house.x, 0.0001f)
        assertEquals(-2.9f, house.z, 0.0001f)
        assertEquals(0f, house.y, 0f)
        val turned = ViewerPose(Point3(0f, 1.6f, 0f), 1f, 0f)
        val ahead = RoomGrowthRules.place(turned, right = 1f, forward = 2f, floorY = 0f)
        assertEquals(2f, ahead.x, 0.0001f)
        assertEquals(1f, ahead.z, 0.0001f)
    }

    @Test
    fun yawTurnsPlusZTowardTheViewer() {
        assertEquals(0f, RoomGrowthRules.yawToward(Point3(0f, 0f, 0f), Point3(0f, 0f, -3f)), 0.001f)
        assertEquals(-90f, RoomGrowthRules.yawToward(Point3(0f, 0f, 0f), Point3(3f, 0f, 0f)), 0.001f)
    }

    @Test
    fun growStartsAtZeroOvershootsAndSettlesAtOne() {
        assertEquals(0f, RoomGrowthRules.growScale(0f), 0.0001f)
        assertTrue(RoomGrowthRules.growScale(0.8f) > 1f)
        assertEquals(1f, RoomGrowthRules.growScale(1f), 0.0001f)
    }

    @Test
    fun footstepsNeedSpacingAndSeparation() {
        val a = Point3(0f, 0f, 0f)
        assertTrue(RoomGrowthRules.shouldDropFootstep(null, a, emptyList()))
        assertFalse(RoomGrowthRules.shouldDropFootstep(a, Point3(0.2f, 0f, 0f), listOf(a)))
        assertTrue(RoomGrowthRules.shouldDropFootstep(a, Point3(0.31f, 0f, 0f), listOf(a)))
        assertFalse(RoomGrowthRules.shouldDropFootstep(a, Point3(0.31f, 0f, 0f), listOf(Point3(0.4f, 0f, 0f))))
    }
}
