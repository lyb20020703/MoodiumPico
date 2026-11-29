package com.moodium.calibration

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.sqrt

data class Point3(val x: Float, val y: Float, val z: Float)

data class PointXZ(val x: Float, val z: Float)

/** Viewer position with a normalized horizontal forward (x, z). */
data class ViewerPose(val position: Point3, val forwardX: Float, val forwardZ: Float)

enum class PlaneKind { Table, Unknown, Floor, Other }

/** A horizontal plane; [boundary] is its outline in world XZ. */
data class TableCandidate(
    val height: Float,
    val upAlignment: Float,
    val kind: PlaneKind,
    val boundary: List<PointXZ>,
)

data class TableSettings(
    val halfFov: Float = 40f,
    val maxDistance: Float = 1.5f,
    val minDrop: Float = 0.2f,
    val maxDrop: Float = 1f,
    val forwardDistance: Float = 0.5f,
    val fallbackDrop: Float = 0.45f,
    val anchorLift: Float = 0.05f,
)

/** Port of Unity's TablePlaneSelector. Tables win over unclassified planes, then the nearest point wins. */
object TablePlaneSelector {
    fun fallback(viewer: ViewerPose, settings: TableSettings = TableSettings()): Point3 = Point3(
        viewer.position.x + viewer.forwardX * settings.forwardDistance,
        viewer.position.y - settings.fallbackDrop,
        viewer.position.z + viewer.forwardZ * settings.forwardDistance,
    )

    fun anchor(table: Point3, settings: TableSettings = TableSettings()): Point3 =
        table.copy(y = table.y + settings.anchorLift)

    fun select(
        candidates: List<TableCandidate>,
        viewer: ViewerPose,
        settings: TableSettings = TableSettings(),
    ): Point3? {
        val target = PointXZ(
            viewer.position.x + viewer.forwardX * settings.forwardDistance,
            viewer.position.z + viewer.forwardZ * settings.forwardDistance,
        )
        var best: Point3? = null
        var bestIsTable = false
        var bestDistance = Float.POSITIVE_INFINITY
        for (candidate in candidates) {
            if (candidate.upAlignment < 0.95f) continue
            if (candidate.kind == PlaneKind.Floor || candidate.kind == PlaneKind.Other) continue
            val isTable = candidate.kind == PlaneKind.Table
            val point = clampToBoundary(target, candidate.boundary)
            val drop = viewer.position.y - candidate.height
            val offsetX = point.x - viewer.position.x
            val offsetZ = point.z - viewer.position.z
            val horizontal = sqrt(offsetX * offsetX + offsetZ * offsetZ)
            if (drop < settings.minDrop || drop > settings.maxDrop || horizontal > settings.maxDistance) continue
            if (angleToForward(viewer, offsetX, offsetZ, horizontal) > settings.halfFov) continue
            val dx = point.x - target.x
            val dz = point.z - target.z
            val distance = dx * dx + dz * dz
            if (best != null && (bestIsTable && !isTable || bestIsTable == isTable && distance >= bestDistance)) continue
            bestIsTable = isTable
            bestDistance = distance
            best = Point3(point.x, candidate.height, point.z)
        }
        return best
    }

    fun clampToBoundary(point: PointXZ, boundary: List<PointXZ>): PointXZ {
        if (boundary.size < 3) return point
        var inside = false
        var nearest = point
        var nearestDistance = Float.POSITIVE_INFINITY
        var j = boundary.lastIndex
        for (i in boundary.indices) {
            val a = boundary[j]
            val b = boundary[i]
            if ((a.z > point.z) != (b.z > point.z) &&
                point.x < (b.x - a.x) * (point.z - a.z) / (b.z - a.z) + a.x
            ) {
                inside = !inside
            }
            val edgeX = b.x - a.x
            val edgeZ = b.z - a.z
            val lengthSquared = edgeX * edgeX + edgeZ * edgeZ
            val t = if (lengthSquared > 1e-10f) {
                (((point.x - a.x) * edgeX + (point.z - a.z) * edgeZ) / lengthSquared).coerceIn(0f, 1f)
            } else {
                0f
            }
            val candidate = PointXZ(a.x + edgeX * t, a.z + edgeZ * t)
            val dx = candidate.x - point.x
            val dz = candidate.z - point.z
            val distance = dx * dx + dz * dz
            if (distance < nearestDistance) {
                nearestDistance = distance
                nearest = candidate
            }
            j = i
        }
        return if (inside) point else nearest
    }

    private fun angleToForward(viewer: ViewerPose, x: Float, z: Float, length: Float): Float {
        if (length < 1e-5f) return 0f
        val cosine = ((x * viewer.forwardX + z * viewer.forwardZ) / length).coerceIn(-1f, 1f)
        return (acos(cosine) * 180f / PI.toFloat())
    }
}
