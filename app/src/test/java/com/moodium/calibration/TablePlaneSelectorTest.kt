package com.moodium.calibration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TablePlaneSelectorTest {
    private val viewer = ViewerPose(Point3(0f, 1.6f, 0f), 0f, -1f)

    private fun square(cx: Float, cz: Float, half: Float) = listOf(
        PointXZ(cx - half, cz - half),
        PointXZ(cx + half, cz - half),
        PointXZ(cx + half, cz + half),
        PointXZ(cx - half, cz + half),
    )

    private fun plane(height: Float, kind: PlaneKind, cz: Float = -0.5f, half: Float = 0.4f, up: Float = 1f) =
        TableCandidate(height, up, kind, square(0f, cz, half))

    @Test
    fun fallbackMatchesUnityOffsets() {
        val point = TablePlaneSelector.fallback(viewer)
        assertEquals(0f, point.x, 0.0001f)
        assertEquals(1.15f, point.y, 0.0001f)
        assertEquals(-0.5f, point.z, 0.0001f)
        assertEquals(1.2f, TablePlaneSelector.anchor(point).y, 0.0001f)
    }

    @Test
    fun tableBeatsCloserUnknownPlane() {
        val unknown = plane(0.9f, PlaneKind.Unknown)
        val table = plane(0.75f, PlaneKind.Table, cz = -0.9f, half = 0.3f)
        val selected = TablePlaneSelector.select(listOf(unknown, table), viewer)
        assertNotNull(selected)
        assertEquals(0.75f, selected!!.y, 0.0001f)
        assertEquals(-0.6f, selected.z, 0.0001f)
    }

    @Test
    fun floorOtherAndTiltedPlanesAreRejected() {
        assertNull(TablePlaneSelector.select(listOf(plane(0.8f, PlaneKind.Floor)), viewer))
        assertNull(TablePlaneSelector.select(listOf(plane(0.8f, PlaneKind.Other)), viewer))
        assertNull(TablePlaneSelector.select(listOf(plane(0.8f, PlaneKind.Table, up = 0.9f)), viewer))
    }

    @Test
    fun dropLimitsAreEnforced() {
        assertNull(TablePlaneSelector.select(listOf(plane(1.5f, PlaneKind.Table)), viewer))
        assertNull(TablePlaneSelector.select(listOf(plane(0.5f, PlaneKind.Table)), viewer))
    }

    @Test
    fun planeBehindViewerIsRejected() {
        assertNull(TablePlaneSelector.select(listOf(plane(0.8f, PlaneKind.Table, cz = 1f, half = 0.2f)), viewer))
    }

    @Test
    fun outsidePointClampsToNearestEdge() {
        val clamped = TablePlaneSelector.clampToBoundary(PointXZ(2f, 0f), square(0f, 0f, 1f))
        assertEquals(1f, clamped.x, 0.0001f)
        assertEquals(0f, clamped.z, 0.0001f)
        val inside = PointXZ(0.2f, 0.3f)
        assertEquals(inside, TablePlaneSelector.clampToBoundary(inside, square(0f, 0f, 1f)))
    }
}
