package com.moodium.spatial

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.moodium.calibration.PlaneKind
import com.moodium.calibration.Point3
import com.moodium.calibration.PointXZ
import com.moodium.calibration.TableCandidate
import com.moodium.calibration.ViewerPose
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "MoodiumSpatial"
private const val FALLBACK_EYE_HEIGHT = 1.62f
private const val MIN_VALID_EYE_HEIGHT = 0.3f
private const val HEAD_POSE_TIMEOUT_MS = 1500L

const val PERMISSION_SPATIAL_DATA = "com.picovr.permission.SPATIAL_DATA"
const val PERMISSION_HAND_TRACKING = "com.picovr.permission.HAND_TRACKING"

fun Entity.transform(): TransformComponent =
    components[TransformComponent::class.java]
        ?: TransformComponent().also { components[TransformComponent::class.java] = it }

fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Asks for the PICO runtime permissions the room experience uses; denial keeps the fallbacks working. */
fun Context.requestSpatialPermissions() {
    val activity = findActivity() ?: return
    val missing = listOf(PERMISSION_SPATIAL_DATA, PERMISSION_HAND_TRACKING).filterNot(::hasPermission)
    if (missing.isNotEmpty()) ActivityCompat.requestPermissions(activity, missing.toTypedArray(), 4107)
}

/** One head pose expressed in [space]'s coordinates, with a horizontal forward. */
suspend fun readViewer(space: Entity?): ViewerPose {
    val provider = HMDTrackingProvider()
    provider.start()
    val pose = try {
        withTimeoutOrNull(HEAD_POSE_TIMEOUT_MS) {
            provider.dataFlow.first { it.hmdPose.position.y > MIN_VALID_EYE_HEIGHT }.hmdPose
        }
    } finally {
        provider.stop()
    }
    val head = when {
        pose == null -> Vector3(0f, FALLBACK_EYE_HEIGHT, 0f)
        space == null -> pose.position
        else -> space.convertPositionFrom(pose.position, null)
    }
    val q = pose?.let { space?.convertRotationFrom(it.rotation, null) ?: it.rotation }
    val viewer = if (q == null) ViewerPose(Point3(head.x, head.y, head.z), 0f, -1f) else viewerPose(head, q)
    Log.i(TAG, "Viewer tracked=${pose != null} head=(${head.x}, ${head.y}, ${head.z}) forward=(${viewer.forwardX}, ${viewer.forwardZ})")
    return viewer
}

/** A head position and rotation as a pose with a unit horizontal forward (-Z of the head). */
fun viewerPose(head: Vector3, q: Quat): ViewerPose {
    var forwardX = -2f * (q.x * q.z + q.w * q.y)
    var forwardZ = -(1f - 2f * (q.x * q.x + q.y * q.y))
    val length = sqrt(forwardX * forwardX + forwardZ * forwardZ)
    if (length < 0.01f) {
        forwardX = 0f
        forwardZ = -1f
    } else {
        forwardX /= length
        forwardZ /= length
    }
    return ViewerPose(Point3(head.x, head.y, head.z), forwardX, forwardZ)
}

/** Horizontal planes seen so far, as table candidates in [space]'s coordinates. */
suspend fun loadTableCandidates(space: Entity?): List<TableCandidate> = try {
    PlaneTrackingManager.loadAllAnchors().mapNotNull { anchor ->
        if (anchor.planeOrientation != PlaneOrientation.HORIZONTAL_UPWARD) return@mapNotNull null
        val world = anchor.transform.position
        val center = space?.convertPositionFrom(world, null) ?: world
        // The plane's own axes are not needed: a square inside its bounding box is a safe clamp area.
        val half = min(anchor.boundingBoxSize.x, anchor.boundingBoxSize.y) * 0.5f
        val kind = when (anchor.semantics) {
            SemanticLabelType.TABLE -> PlaneKind.Table
            SemanticLabelType.FLOOR -> PlaneKind.Floor
            SemanticLabelType.UNKNOWN -> PlaneKind.Unknown
            else -> PlaneKind.Other
        }
        TableCandidate(
            height = center.y,
            upAlignment = 1f,
            kind = kind,
            boundary = listOf(
                PointXZ(center.x - half, center.z - half),
                PointXZ(center.x + half, center.z - half),
                PointXZ(center.x + half, center.z + half),
                PointXZ(center.x - half, center.z + half),
            ),
        )
    }
} catch (error: Exception) {
    Log.w(TAG, "Plane data unavailable: ${error.message}")
    emptyList()
}

/** Height of the lowest detected floor plane in [space]'s coordinates, or null when none is known. */
suspend fun loadFloorHeight(space: Entity?): Float? = try {
    PlaneTrackingManager.loadAllAnchors()
        .filter { it.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD && it.semantics == SemanticLabelType.FLOOR }
        .minOfOrNull { (space?.convertPositionFrom(it.transform.position, null) ?: it.transform.position).y }
} catch (error: Exception) {
    null
}

/**
 * Scales [model] under [holder] so its largest side (or height) is [size], then moves it so its
 * visual centre (or the centre of its base when [standOnBase]) sits at the holder's origin.
 * Bounds of some converted models do not scale linearly the first time, so both steps re-measure.
 * Returns the final scale.
 */
fun fitModel(model: Entity, holder: Entity, size: Float, byHeight: Boolean = false, standOnBase: Boolean = false): Float {
    var scale = 1f
    repeat(3) {
        val bounds = model.getVisualBounds(holder)
        val measured = if (byHeight) bounds.size.y else maxOf(bounds.size.x, bounds.size.y, bounds.size.z)
        scale *= size / measured.coerceAtLeast(0.0001f)
        model.transform().setScaleVector(Vector3(scale))
    }
    var offset = Vector3(0f, 0f, 0f)
    repeat(2) {
        val bounds = model.getVisualBounds(holder)
        val anchorY = if (standOnBase) bounds.min.y else bounds.center.y
        offset = Vector3(offset.x - bounds.center.x, offset.y - anchorY, offset.z - bounds.center.z)
        model.transform().setPosition(offset)
    }
    return scale
}

/** Rotates [v] by quaternion [q]. */
private fun rotate(q: Quat, v: Vector3): Vector3 {
    val ux = q.y * v.z - q.z * v.y
    val uy = q.z * v.x - q.x * v.z
    val uz = q.x * v.y - q.y * v.x
    val tx = 2f * ux
    val ty = 2f * uy
    val tz = 2f * uz
    return Vector3(
        v.x + q.w * tx + (q.y * tz - q.z * ty),
        v.y + q.w * ty + (q.z * tx - q.x * tz),
        v.z + q.w * tz + (q.x * ty - q.y * tx),
    )
}

/**
 * The scanned room as triangles in [space]'s frame: the scene mesh when the headset has one, plus every
 * detected plane polygon (walls, tables). Floor triangles are kept; callers decide what they may use.
 */
suspend fun loadRoomSurface(space: Entity?): com.moodium.room.RoomSurface {
    val triangles = mutableListOf<com.moodium.room.Tri>()
    fun add(transform: com.pico.spatial.core.math.Transform, vertices: List<Vector3>, indices: List<Int>) {
        val q = transform.quaternion
        val origin = transform.position
        val points = vertices.map { local ->
            val r = rotate(q, local)
            val world = Vector3(origin.x + r.x, origin.y + r.y, origin.z + r.z)
            val p = space?.convertPositionFrom(world, null) ?: world
            com.moodium.room.V3(p.x, p.y, p.z)
        }
        var i = 0
        while (i + 2 < indices.size) {
            val a = points.getOrNull(indices[i])
            val b = points.getOrNull(indices[i + 1])
            val c = points.getOrNull(indices[i + 2])
            if (a != null && b != null && c != null) triangles += com.moodium.room.Tri(a, b, c)
            i += 3
        }
    }
    var meshes = 0
    var planes = 0
    try {
        com.pico.spatial.sense.mesh.MeshTrackingManager.loadAllAnchors().forEach {
            add(it.transform, it.vertices, it.indices)
            meshes++
        }
    } catch (error: Exception) {
        Log.w(TAG, "Scene mesh unavailable: ${error.message}")
    }
    try {
        PlaneTrackingManager.loadAllAnchors().forEach {
            add(it.transform, it.vertices, it.indices)
            planes++
        }
    } catch (error: Exception) {
        Log.w(TAG, "Planes unavailable: ${error.message}")
    }
    Log.i(TAG, "Room surface: $meshes meshes, $planes planes, ${triangles.size} triangles")
    return com.moodium.room.RoomSurface(triangles)
}
