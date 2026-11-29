package com.moodium.room

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Small vector type for the vine geometry (room frame, metres, Y up). */
data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V3(x * s, y * s, z * s)
    operator fun unaryMinus() = V3(-x, -y, -z)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)
    fun normalized(): V3 = length.let { if (it < 1e-9f) ZERO else this * (1f / it) }
    fun distance(o: V3) = (this - o).length
    /** Removes the component along unit [n]. */
    fun onPlane(n: V3) = this - n * (this dot n)

    companion object {
        val ZERO = V3(0f, 0f, 0f)
        val UP = V3(0f, 1f, 0f)
    }
}

/** One room triangle with its unit normal. */
class Tri(val a: V3, val b: V3, val c: V3) {
    val normal: V3 = ((b - a) cross (c - a)).normalized()
    val valid = normal.length > 0.5f

    /** Closest point on the triangle to [p] (Ericson, Real-Time Collision Detection 5.1.5). */
    fun closest(p: V3): V3 {
        val ab = b - a
        val ac = c - a
        val ap = p - a
        val d1 = ab dot ap
        val d2 = ac dot ap
        if (d1 <= 0f && d2 <= 0f) return a
        val bp = p - b
        val d3 = ab dot bp
        val d4 = ac dot bp
        if (d3 >= 0f && d4 <= d3) return b
        val vc = d1 * d4 - d3 * d2
        if (vc <= 0f && d1 >= 0f && d3 <= 0f) return a + ab * (d1 / (d1 - d3))
        val cp = p - c
        val d5 = ab dot cp
        val d6 = ac dot cp
        if (d6 >= 0f && d5 <= d6) return c
        val vb = d5 * d2 - d1 * d6
        if (vb <= 0f && d2 >= 0f && d6 <= 0f) return a + ac * (d2 / (d2 - d6))
        val va = d3 * d6 - d5 * d4
        if (va <= 0f && d4 - d3 >= 0f && d5 - d6 >= 0f) return b + (c - b) * ((d4 - d3) / ((d4 - d3) + (d5 - d6)))
        val denom = 1f / (va + vb + vc)
        return a + ab * (vb * denom) + ac * (vc * denom)
    }

    /** Distance along the ray to this triangle, or null (Möller–Trumbore, both faces). */
    fun ray(origin: V3, dir: V3): Float? {
        val e1 = b - a
        val e2 = c - a
        val p = dir cross e2
        val det = e1 dot p
        if (abs(det) < 1e-9f) return null
        val inv = 1f / det
        val t0 = origin - a
        val u = (t0 dot p) * inv
        if (u < 0f || u > 1f) return null
        val q = t0 cross e1
        val v = (dir dot q) * inv
        if (v < 0f || u + v > 1f) return null
        val t = (e2 dot q) * inv
        return if (t > 0f) t else null
    }
}

/** A point on the room surface; the normal faces the side the query came from. */
data class SurfaceHit(val point: V3, val normal: V3, val distance: Float)

/** The scanned room (scene mesh, or detected planes) as triangles in the room frame. */
class RoomSurface(triangles: List<Tri>) {
    val triangles = triangles.filter { it.valid }
    val isEmpty get() = triangles.isEmpty()

    fun nearest(p: V3, maxDistance: Float): SurfaceHit? {
        var best: SurfaceHit? = null
        for (tri in triangles) {
            val q = tri.closest(p)
            val d = q.distance(p)
            if (d > maxDistance || (best != null && d >= best.distance)) continue
            best = SurfaceHit(q, facing(tri.normal, p - q), d)
        }
        return best
    }

    fun raycast(origin: V3, dir: V3, maxDistance: Float): SurfaceHit? {
        val unit = dir.normalized()
        var best: SurfaceHit? = null
        for (tri in triangles) {
            val t = tri.ray(origin, unit) ?: continue
            if (t > maxDistance || (best != null && t >= best.distance)) continue
            best = SurfaceHit(origin + unit * t, facing(tri.normal, -unit), t)
        }
        return best
    }

    private fun facing(normal: V3, toward: V3) = if ((normal dot toward) < 0f) -normal else normal
}

/** A vine's path: points on the surface root first, with the surface normal at each. */
data class VinePath(val points: List<V3>, val normals: List<V3>) {
    val length: Float get() = points.zipWithNext { a, b -> a.distance(b) }.sum()
}

/** One leaf: where its drawn stalk meets the stem, its rotation basis and size; it unfolds when the reveal reaches [at]. */
data class VineLeaf(val at: Float, val stalk: V3, val up: V3, val normal: V3, val size: Float)

/**
 * Port of NatureVineGrowth.cs and the Ivy Studio settings NatureIvySpatialGrowthController uses.
 * Ivy Studio itself (a paid plugin) is not ported: its surface walk is re-implemented with the same
 * step, length, thickness, zig-zag and attachment limits.
 */
object VineRules {
    // NatureVineTouch
    const val TOUCH_DISTANCE = 0.03f
    const val RELEASE_DISTANCE = 0.06f
    const val HAND_COOLDOWN = 1.2f
    const val MIN_SPACING = 0.18f
    const val SOFT_KEEP_OUT = 0.22f
    const val MAX_GROWING = 3

    // Ivy Studio generator settings
    const val POINTS = 30
    const val STEP = 0.045f
    const val RADIUS = 0.0045f
    const val TIP_NARROW = 0.0032f
    const val ZIG_ZAG = 0.8f
    const val UNATTACHED_STEPS = 2
    const val SURFACE_OFFSET = 0.004f
    const val GROW_SECONDS = 2.6f
    const val MAPLE_SHARE = 0.45f
    const val MAX_RETAINED = 12
    const val GAZE_DISTANCE = 8f

    // NatureVineLeaves and NatureVineLeafPose
    const val LEAF_SPACING = 0.042f
    const val LEAF_MIN = 0.03f
    const val LEAF_MAX = 0.058f
    const val UNFOLD_SECONDS = 0.45f
    /** The texture's drawn stalk ends on the bottom edge at u = 0.532 of the 1 x 1 quad. */
    const val STALK_X = 0.032f
    const val STALK_Y = -0.5f

    // NatureVineSound
    const val SOUND_VOLUME = 0.5f
    const val SOUND_GAP = 0.8f
    const val SOUND_VARIANTS = 3

    fun canPlant(touchBegan: Boolean, now: Float, lastPlant: Float, point: V3, lastPoint: V3?, bag: V3?, growing: Int): Boolean {
        if (!touchBegan || now - lastPlant < HAND_COOLDOWN || growing >= MAX_GROWING) return false
        if (lastPoint != null && point.distance(lastPoint) < MIN_SPACING) return false
        return bag == null || point.distance(bag) >= SOFT_KEEP_OUT
    }

    /** Stem radius along the vine: [RADIUS] at the root narrowing by [TIP_NARROW] at the tip. */
    fun radiusAt(t: Float) = RADIUS - TIP_NARROW * t.coerceIn(0f, 1f)

    /** A first growth direction in the surface plane: up a wall, any way across a table. */
    fun startDirection(normal: V3, random: Random): V3 {
        val climb = V3.UP.onPlane(normal)
        val angle = random.nextFloat() * 2f * PI.toFloat()
        val any = tangentBasis(normal).let { (t, b) -> (t * cos(angle) + b * sin(angle)) }
        return if (climb.length > 0.3f) (climb.normalized() + any * 0.6f).onPlane(normal).normalized() else any.normalized()
    }

    /**
     * Walks the surface from [start]: each step turns by up to [ZIG_ZAG] radians, is projected back onto the
     * nearest triangle, and wraps round edges. It stops after [UNATTACHED_STEPS] steps off the surface.
     */
    fun walk(surface: RoomSurface, start: SurfaceHit, direction: V3, random: Random, maxPoints: Int = POINTS): VinePath {
        val points = mutableListOf(start.point + start.normal * SURFACE_OFFSET)
        val normals = mutableListOf(start.normal)
        var normal = start.normal
        var surfacePoint = start.point
        var dir = direction.onPlane(normal).normalized().takeIf { it.length > 0.5f } ?: startDirection(normal, random)
        var unattached = 0
        while (points.size < maxPoints) {
            val turn = (random.nextFloat() - 0.5f) * ZIG_ZAG
            dir = rotateAbout(dir, normal, turn).onPlane(normal).normalized()
            val ahead = surfacePoint + dir * STEP
            // Look a little into the surface for the next foothold; past an edge, fold round it.
            val hit = surface.nearest(ahead - normal * (STEP * 0.25f), STEP * 0.9f)
                ?: surface.nearest(ahead - normal * STEP, STEP * 1.2f)
            if (hit == null || hit.point.distance(surfacePoint) < STEP * 0.2f) {
                unattached++
                if (unattached > UNATTACHED_STEPS) break
                continue
            }
            unattached = 0
            val moved = (hit.point - surfacePoint).normalized()
            normal = if ((hit.normal dot normal) < -0.2f) -hit.normal else hit.normal
            dir = moved.onPlane(normal).normalized().takeIf { it.length > 0.5f } ?: dir
            surfacePoint = hit.point
            points += hit.point + normal * SURFACE_OFFSET
            normals += normal
        }
        return VinePath(points, normals)
    }

    /** NatureVineLeaves.Plan with NatureVineLeafPose: alternating sides, leaning forward and lifted off the wall. */
    fun planLeaves(path: VinePath, random: Random): List<VineLeaf> {
        val pts = path.points
        if (pts.size < 2) return emptyList()
        val length = path.length
        if (length < 0.01f) return emptyList()
        fun range(a: Float, b: Float) = a + (b - a) * random.nextFloat()
        val leaves = mutableListOf<VineLeaf>()
        var travelled = 0f
        var next = LEAF_SPACING * 0.4f
        var side = if (random.nextBoolean()) 1f else -1f
        for (i in 1 until pts.size) {
            val segment = pts[i - 1].distance(pts[i])
            while (segment > 1e-5f && travelled + segment >= next) {
                val t = (next - travelled) / segment
                val along = (pts[i] - pts[i - 1]) * (1f / segment)
                val normal = (path.normals[i - 1] * (1f - t) + path.normals[i] * t).normalized()
                val at = (next / length).coerceIn(0f, 1f)
                val forward = range(20f, 50f) * PI.toFloat() / 180f
                val lift = range(8f, 22f) * PI.toFloat() / 180f
                val tangent = along.onPlane(normal).normalized()
                val across = (normal cross tangent).normalized() * side
                val outward = (across * cos(forward) + tangent * sin(forward)).normalized()
                // Tip lifted toward the room side: rotate texture-up from the surface toward the normal.
                val up = (outward * cos(lift) + normal * sin(lift)).normalized()
                val leafNormal = (normal * cos(lift) - outward * sin(lift)).normalized()
                val stem = pts[i - 1] + (pts[i] - pts[i - 1]) * t
                leaves += VineLeaf(at, stem, up, leafNormal, range(LEAF_MIN, LEAF_MAX) * (1f - 0.35f * at))
                side = -side
                next += LEAF_SPACING * range(0.75f, 1.25f)
            }
            travelled += segment
        }
        return leaves
    }

    /** Leaf scale [since] seconds after the reveal passed it: ease-out-back, 0 to 1 with a small overshoot. */
    fun unfold(since: Float): Float {
        if (since <= 0f) return 0f
        val t = (since / UNFOLD_SECONDS).coerceIn(0f, 1f)
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
    }

    /** How many stem segments (and how much of the next) the reveal shows [elapsed] seconds in. */
    fun revealed(segments: Int, elapsed: Float): Float =
        (segments * (elapsed / GROW_SECONDS).coerceIn(0f, 1f)).coerceAtLeast(min(1f, segments.toFloat()))

    /** The leaf quad centre so its drawn stalk end lands on the stem. */
    fun leafCentre(leaf: VineLeaf, scale: Float): V3 {
        val size = leaf.size * scale
        val right = (leaf.up cross leaf.normal).normalized()
        return leaf.stalk - (right * (STALK_X * size) + leaf.up * (STALK_Y * size))
    }

    /** A sound variant from [random] (0..1), never [last] again. */
    fun pickSound(last: Int, random: Float): Int {
        val index = (random * SOUND_VARIANTS).toInt().coerceIn(0, SOUND_VARIANTS - 1)
        return if (index == last) (index + 1) % SOUND_VARIANTS else index
    }

    fun tangentBasis(n: V3): Pair<V3, V3> {
        val helper = if (abs(n.y) < 0.9f) V3.UP else V3(1f, 0f, 0f)
        val t = (helper cross n).normalized()
        return t to (n cross t).normalized()
    }

    /** Rodrigues rotation of [v] about unit [axis] by [radians]. */
    fun rotateAbout(v: V3, axis: V3, radians: Float): V3 {
        val c = cos(radians)
        val s = sin(radians)
        return v * c + (axis cross v) * s + axis * ((axis dot v) * (1f - c))
    }

    /** Quaternion (x, y, z, w) whose rotation takes local +X/+Y/+Z to [right], [up], [forward] (an orthonormal basis). */
    fun basisQuaternion(right: V3, up: V3, forward: V3): FloatArray {
        val m00 = right.x; val m10 = right.y; val m20 = right.z
        val m01 = up.x; val m11 = up.y; val m21 = up.z
        val m02 = forward.x; val m12 = forward.y; val m22 = forward.z
        val trace = m00 + m11 + m22
        return if (trace > 0f) {
            val s = sqrt(trace + 1f) * 2f
            floatArrayOf((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s)
        } else if (m00 > m11 && m00 > m22) {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            floatArrayOf(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s)
        } else if (m11 > m22) {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            floatArrayOf((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s)
        } else {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            floatArrayOf((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s)
        }
    }

    /** Rotation taking local +Y to [dir]. */
    fun alongQuaternion(dir: V3): FloatArray {
        val y = dir.normalized()
        val (x, _) = tangentBasis(y)
        val z = (x cross y).normalized()
        return basisQuaternion(x, y, z)
    }
}

/**
 * NatureVineGuide: Moodi says V1 (touch) after 20 s of plantable time without a vine, V2 (look and pinch)
 * 45 s after that, and V3 once for the first vine, each only after 3 quiet seconds.
 */
class VineGuide {
    private var plantable = 0f
    private var quiet = 0f
    private var sincePlanted = 0f
    private var touchSaidAt = 0f
    private var planted = false
    private var praiseDone = false
    var step = 0
        private set

    fun tick(dt: Float, canPlant: Boolean, userVines: Int, busy: Boolean): String? {
        quiet = if (busy) 0f else quiet + dt
        if (userVines > 0) {
            if (!planted) {
                planted = true
                sincePlanted = 0f
            } else {
                sincePlanted += dt
            }
            if (praiseDone) return null
            if (sincePlanted > PRAISE_WINDOW) {
                praiseDone = true
                return null
            }
            return if (busy) null else FIRST_VINE
        }
        if (!canPlant || step >= 2) return null
        plantable += dt
        if (quiet < QUIET_SECONDS) return null
        if (step == 0 && plantable >= TOUCH_DELAY) return TOUCH
        if (step == 1 && plantable >= touchSaidAt + PINCH_DELAY) return PINCH
        return null
    }

    fun said(id: String) {
        when (id) {
            TOUCH -> {
                step = 1
                touchSaidAt = plantable
            }
            PINCH -> step = 2
            FIRST_VINE -> praiseDone = true
        }
    }

    companion object {
        const val TOUCH = "V1"
        const val PINCH = "V2"
        const val FIRST_VINE = "V3"
        const val TOUCH_DELAY = 20f
        const val PINCH_DELAY = 45f
        const val QUIET_SECONDS = 3f
        const val PRAISE_WINDOW = 4f
    }
}
