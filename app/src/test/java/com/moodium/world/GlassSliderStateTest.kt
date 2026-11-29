package com.moodium.world

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassSliderStateTest {
    @Test
    fun releaseBeforeThresholdSpringsBack() {
        val slider = GlassSliderState()
        slider.pointerDown(slider.knobCenterX(0f))
        slider.pointerMove(slider.knobCenterX(0.5f))
        assertEquals(0.5f, slider.progress, 0.001f)
        slider.pointerUp()
        repeat(240) { slider.step(1f / 60f) }
        assertEquals(0f, slider.progress, 0.002f)
        assertFalse(slider.completed)
    }

    @Test
    fun releasePastThresholdCompletesAfterDelayOnce() {
        val slider = GlassSliderState()
        slider.pointerDown(slider.knobCenterX(0f))
        slider.pointerMove(slider.knobCenterX(0.95f))
        slider.pointerUp()
        assertTrue(slider.completed)
        assertFalse(slider.step(0.2f))
        assertTrue(slider.step(0.2f))
        assertFalse(slider.step(0.2f))
        assertEquals(1f, slider.progress, 0.001f)
    }

    @Test
    fun grabKeepsKnobUnderFinger() {
        val slider = GlassSliderState()
        val grabbed = slider.knobCenterX(0f) + 0.01f
        slider.pointerDown(grabbed)
        assertEquals(0f, slider.progress, 0.001f)
    }

    @Test
    fun resetRestoresRestingState() {
        val slider = GlassSliderState()
        slider.complete()
        slider.step(0.5f)
        slider.reset()
        assertEquals(0f, slider.progress, 0f)
        assertFalse(slider.completed)
        assertFalse(slider.completedFired)
    }
}
