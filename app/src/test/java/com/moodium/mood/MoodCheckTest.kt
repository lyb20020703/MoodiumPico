package com.moodium.mood

import com.moodium.domain.Mood
import com.moodium.domain.World
import com.moodium.world.SettingsLayout
import com.moodium.squeeze.WorldDockRules
import com.moodium.calibration.Point3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class MoodCheckTest {
    private val now = "2026-12-01T00:00:00Z"

    @Test fun draggingAsksToConfirmOnlyWhenReleased() {
        val check = MoodCheck(english = false)
        check.beginDrag(0f, 0f)
        check.drag(0.6f, 0.6f)
        assertEquals(Mood.Happy, check.mood)
        assertNull(check.confirm(now))
        check.endDrag()
        val sample = check.confirm(now)
        assertNotNull(sample)
        assertEquals(MoodInput.Plate, sample!!.input)
        assertEquals(World.Candy, sample.recommended)
        assertNull("confirm works once", check.confirm(now))
    }

    @Test fun theTokenStaysOnThePlate() {
        val check = MoodCheck(english = false)
        check.beginDrag(3f, -4f)
        assertEquals(0.6f, check.point.valence, 1e-4f)
        assertEquals(-0.8f, check.point.arousal, 1e-4f)
    }

    @Test fun aCancelledDragDoesNotAskToConfirm() {
        val check = MoodCheck(english = false)
        check.beginDrag(0.5f, 0.5f)
        check.cancelDrag()
        assertEquals(MoodCheck.State.Dragging, check.state)
    }

    @Test fun quickChoiceCanBeChangedBeforeConfirming() {
        val check = MoodCheck(english = true)
        check.quick(Mood.Low)
        check.quick(Mood.Tense)
        val sample = check.confirm(now)!!
        assertEquals(Mood.Tense, sample.mood)
        assertEquals(MoodInput.Quick, sample.input)
        assertEquals(World.Nature, sample.recommended)
    }

    @Test fun visitIsLoggedWithItsMoodAndSqueezes() {
        val dir = Files.createTempDirectory("moodium").toFile()
        try {
            var id = 0
            val context = MoodContext(MoodLog(dir)) { "id${id++}" }
            val check = MoodCheck(english = false)
            check.quick(Mood.Calm)
            context.checked(check.confirm(now)!!)
            context.pinched()
            assertEquals("no visit yet", 0, context.pinches)
            context.beginVisit(World.Nature, 10.0, now)
            repeat(3) { context.pinched() }
            assertEquals("id1", context.sample!!.visitId)
            context.endVisit(70.5, now)
            context.endVisit(80.0, now)
            val mood = java.io.File(dir, MoodLog.MOOD_FILE).readLines()
            assertEquals(1, mood.size)
            assertTrue(mood[0].contains("\"sessionId\":\"id0\"") && mood[0].contains("\"mood\":\"calm\""))
            assertTrue(mood[0].contains("\"recommendedWorldId\":\"nature\"") && mood[0].contains("\"language\":\"zh-CN\""))
            assertEquals(
                listOf(
                    """{"visitId":"id1","world":"nature","event":"enter","timestampUtc":"$now","seconds":0.0,"pinches":0}""",
                    """{"visitId":"id1","world":"nature","event":"leave","timestampUtc":"$now","seconds":60.5,"pinches":3}""",
                ),
                java.io.File(dir, MoodLog.VISIT_FILE).readLines(),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun logTextIsEscaped() {
        assertTrue(MoodLog.visitLine("a\"b\\c", World.Candy, "enter", now, 0.0, 0).contains("a\\\"b\\\\c"))
    }

    @Test fun panelNumbers() {
        assertEquals(-0.164f, MoodPanelLayout.chipX(0), 1e-5f)
        assertEquals(0f, MoodPanelLayout.confirmAlpha(0f), 0f)
        assertEquals(1f, MoodPanelLayout.confirmAlpha(1f), 0f)
        assertEquals(0.2203f, SettingsLayout.ABOVE_KEY, 1e-3f)
        assertEquals(1, SettingsLayout.step(1, -1))
        assertEquals(5, SettingsLayout.step(5, 1))
        assertEquals(4, SettingsLayout.step(3, 1))
    }

    @Test fun exitKeyStandsRightOfTheBagAndFacesTheEyes() {
        val bag = Point3(0f, 0.8f, -0.5f)
        val dock = WorldDockRules.position(bag, 0.2f, 0f, -1f)
        assertEquals(0.38f, dock.x, 1e-4f)
        assertEquals(0.87f, dock.y, 1e-4f)
        assertEquals(-0.5f, dock.z, 1e-4f)
        val (yaw, pitch) = WorldDockRules.face(dock, Point3(0f, 1.6f, 0f))
        assertTrue("turns left, toward the viewer", yaw < 0f && yaw > -90f)
        assertTrue("tilts up", pitch < 0f)
        // Rotating +Z by the quaternion points at the eye; rotating +X keeps it level (no roll).
        val (qx, qy, qz, qw) = WorldDockRules.facing(dock, Point3(0f, 1.6f, 0f)).toList()
        val z = floatArrayOf(2 * (qx * qz + qw * qy), 2 * (qy * qz - qw * qx), 1 - 2 * (qx * qx + qy * qy))
        val d = floatArrayOf(-0.38f, 0.73f, 0.5f)
        val n = kotlin.math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        for (i in 0..2) assertEquals(d[i] / n, z[i], 1e-3f)
        assertEquals("level", 0f, 2 * (qx * qy + qw * qz), 1e-4f)
        assertFalse(WorldDockRules.canPress(0.2, 10.0))
        assertFalse(WorldDockRules.canPress(5.0, 0.1))
        assertTrue(WorldDockRules.canPress(5.0, Double.POSITIVE_INFINITY))
    }
}
