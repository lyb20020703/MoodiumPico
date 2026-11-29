package com.moodium.squeeze

import com.moodium.domain.World
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SqueezeVideoRulesTest {
    @Test
    fun videoTimeFollowsProgress() {
        assertEquals(0L, SqueezeVideoRules.progressToMillis(0f, 30_000))
        assertEquals(15_000L, SqueezeVideoRules.progressToMillis(0.5f, 30_000))
        assertEquals(30_000L, SqueezeVideoRules.progressToMillis(1.4f, 30_000))
        assertEquals(0L, SqueezeVideoRules.progressToMillis(0.5f, -1))
    }

    @Test
    fun eachWorldHasItsClipAndDome() {
        assertEquals("video/CandySqueezeAlpha.mp4", SqueezeVideoRules.clip(World.Candy))
        assertEquals("video/newnaturesqueeze.mp4", SqueezeVideoRules.clip(World.Nature))
        assertEquals("DomeNature", SqueezeVideoRules.dome(World.Nature))
    }

    @Test
    fun pressedDomeIsShorterAndWider() {
        val (w, h) = SqueezeVideoRules.domeScale(1f)
        assertEquals(1.14f, w, 0.0001f)
        assertEquals(0.70f, h, 0.0001f)
        val (rw, rh) = SqueezeVideoRules.domeScale(-1f)
        assertTrue(rw < 1f && rh > 1f)
        assertEquals(1.08f, SqueezeVideoRules.discSpread(1f), 0.0001f)
    }

    @Test
    fun pressSettlesFastAndReleaseOvershootsBack() {
        var x = 0f
        var v = 0f
        repeat(30) {
            val r = SqueezeVideoRules.stepSpring(x, v, 1f, SqueezeVideoRules.PRESS_STIFFNESS, SqueezeVideoRules.PRESS_DAMPING, 1f / 60f)
            x = r.first
            v = r.second
        }
        assertEquals(1f, x, 0.02f)
        var lowest = x
        repeat(120) {
            val r = SqueezeVideoRules.stepSpring(x, v, 0f, SqueezeVideoRules.RELEASE_STIFFNESS, SqueezeVideoRules.RELEASE_DAMPING, 1f / 60f)
            x = r.first
            v = r.second
            lowest = minOf(lowest, x)
        }
        // Released jelly springs past rest (taller) before settling.
        assertTrue(lowest < -0.05f)
        assertEquals(0f, x, 0.05f)
    }

    @Test
    fun popSwellsAndFadesInATenthOfASecond() {
        assertEquals(1f to 1f, SqueezeVideoRules.pop(0f))
        val (scale, alpha) = SqueezeVideoRules.pop(0.12f)
        assertEquals(1.25f, scale, 0.0001f)
        assertEquals(0f, alpha, 0.0001f)
    }
}
