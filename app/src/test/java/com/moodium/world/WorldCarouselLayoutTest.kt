package com.moodium.world

import org.junit.Assert.assertEquals
import org.junit.Test

class WorldCarouselLayoutTest {
    @Test
    fun smallSwipeKeepsSelection() {
        assertEquals(0, WorldCarouselLayout.resolveSwipe(0, -0.05f))
        assertEquals(1, WorldCarouselLayout.resolveSwipe(1, 0.05f))
    }

    @Test
    fun swipeLeftAdvancesAndClampsAtEnds() {
        assertEquals(1, WorldCarouselLayout.resolveSwipe(0, -0.06f))
        assertEquals(1, WorldCarouselLayout.resolveSwipe(1, -0.2f))
        assertEquals(0, WorldCarouselLayout.resolveSwipe(1, 0.06f))
        assertEquals(0, WorldCarouselLayout.resolveSwipe(0, 0.2f))
    }

    @Test
    fun sideItemMatchesUnityPose() {
        assertEquals(0.58f, WorldCarouselLayout.x(1, 0f), 0.0001f)
        assertEquals(0.06f, WorldCarouselLayout.depth(1, 0f), 0.0001f)
        assertEquals(-20f, WorldCarouselLayout.yaw(1, 0f), 0.0001f)
        assertEquals(0.7f, WorldCarouselLayout.scale(1, 0f), 0.0001f)
        assertEquals(0.55f, WorldCarouselLayout.alpha(1, 0f), 0.0001f)
    }

    @Test
    fun selectedItemIsFullSizeAndOpaque() {
        assertEquals(1f, WorldCarouselLayout.scale(1, 1f), 0.0001f)
        assertEquals(1f, WorldCarouselLayout.alpha(1, 1f), 0.0001f)
    }

    @Test
    fun easeIsClampedCubicOut() {
        assertEquals(0f, WorldCarouselLayout.ease(-1f), 0.0001f)
        assertEquals(0.875f, WorldCarouselLayout.ease(0.5f), 0.0001f)
        assertEquals(1f, WorldCarouselLayout.ease(2f), 0.0001f)
    }
}
