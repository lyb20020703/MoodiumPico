package com.moodium.room

import android.util.Log
import com.moodium.calibration.Point3
import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Fingertips of one tracked hand in the room frame. */
data class HandTips(val index: V3, val thumb: V3)

/**
 * Nature World vines (NatureIvySpatialGrowthController on PICO). Once Moodi is rescued, touching a wall or
 * table with a fingertip, or looking at one and pinching, grows a thin ivy or maple vine along the room.
 */
class NatureVines(
    private val scope: CoroutineScope,
    private val root: Entity,
    /** The bag's centre on the table: never plant next to it (squeezing brings fingers there too). */
    private val bag: V3?,
    private val loadModel: suspend (String) -> Entity?,
    private val loadSurface: suspend () -> RoomSurface,
    private val sounds: RoomSounds,
    private val say: (String) -> Boolean,
    private val voiceBusy: () -> Boolean,
    private val random: Random = Random.Default,
) {
    private class Grown(
        val holder: Entity,
        val path: VinePath,
        val segments: List<Entity>,
        val leaves: List<Pair<VineLeaf, Entity>>,
        var elapsed: Float = 0f,
        var done: Boolean = false,
    )

    private var surface = RoomSurface(emptyList())
    private var surfaceAge = Float.MAX_VALUE
    private var loadingSurface = false
    private val templates = mutableMapOf<String, Entity>()
    private val vines = ArrayDeque<Grown>()
    private val guide = VineGuide()
    private val touching = BooleanArray(2)
    private val pinching = BooleanArray(2)
    private val lastPlant = floatArrayOf(-100f, -100f)
    private val lastPoint = arrayOfNulls<V3>(2)
    private var lastSound = -100f
    private var lastClip = -1
    private var now = 0f
    var plantable = false
        private set
    var userVines = 0
        private set

    /** Vines unlock after Moodi is rescued (the Explore stage). */
    fun unlock() {
        if (plantable) return
        plantable = true
        Log.i(TAG, "Vines unlocked")
        ensureTemplates()
        refreshSurface()
    }

    fun tick(delta: Float) {
        now += delta
        surfaceAge += delta
        if (plantable && surfaceAge > SURFACE_REFRESH_SECONDS) refreshSurface()
        guide.tick(delta, plantable && !surface.isEmpty, userVines, voiceBusy())?.let { line ->
            if (say(line)) guide.said(line)
        }
        vines.forEach { grow(it, delta) }
    }

    /** Fingertip touches and pinches; [eye] and [gaze] (head forward) aim look-and-pinch. */
    fun hands(left: HandTips?, right: HandTips?, eye: V3, gaze: V3) {
        if (!plantable || surface.isEmpty) return
        listOf(left, right).forEachIndexed { hand, tips ->
            if (tips == null) {
                touching[hand] = false
                pinching[hand] = false
                return@forEachIndexed
            }
            val hit = surface.nearest(tips.index, VineRules.RELEASE_DISTANCE)
            val began = hit != null && hit.distance <= VineRules.TOUCH_DISTANCE && !touching[hand]
            if (hit == null || hit.distance > VineRules.RELEASE_DISTANCE) touching[hand] = false
            if (hit != null && hit.distance <= VineRules.TOUCH_DISTANCE) touching[hand] = true
            if (began && hit != null) tryPlant(hand, hit, "touch")

            val gap = tips.index.distance(tips.thumb)
            val pinchBegan = gap < PINCH_CLOSE && !pinching[hand]
            if (gap < PINCH_CLOSE) pinching[hand] = true else if (gap > PINCH_OPEN) pinching[hand] = false
            val nearBag = bag != null && tips.index.distance(bag) < VineRules.SOFT_KEEP_OUT * 1.5f
            if (pinchBegan && !nearBag) {
                surface.raycast(eye, gaze, VineRules.GAZE_DISTANCE)?.let { tryPlant(hand, it, "look and pinch") }
            }
        }
    }

    /** Plants where the viewer is looking, as a look-and-pinch would (used by the accessibility action too). */
    fun plantAtGaze(eye: V3, gaze: V3): Boolean {
        if (!plantable) return false
        val hit = surface.raycast(eye, gaze, VineRules.GAZE_DISTANCE) ?: run {
            Log.i(TAG, "Look and pinch: the gaze ray hit no room surface")
            return false
        }
        return tryPlant(0, hit, "look and pinch")
    }

    fun clear() {
        vines.forEach { it.holder.destroy() }
        vines.clear()
        templates.values.forEach { it.destroy() }
        templates.clear()
    }

    private fun tryPlant(hand: Int, hit: SurfaceHit, source: String): Boolean {
        val growing = vines.count { !it.done }
        if (!VineRules.canPlant(true, now, lastPlant[hand], hit.point, lastPoint[hand], bag, growing)) return false
        if (templates.size < 4) return false
        lastPlant[hand] = now
        lastPoint[hand] = hit.point
        val path = VineRules.walk(surface, hit, VineRules.startDirection(hit.normal, random), random)
        if (path.points.size < 2) {
            Log.i(TAG, "$source: the surface walk found no room around ${hit.point}")
            return false
        }
        val maple = random.nextFloat() < VineRules.MAPLE_SHARE
        build(path, maple)
        userVines++
        Log.i(TAG, "$source: ${if (maple) "maple" else "ivy"} vine, ${path.points.size} points, ${"%.2f".format(path.length)} m")
        if (VineRules.SOUND_GAP <= now - lastSound) {
            lastClip = VineRules.pickSound(lastClip, random.nextFloat())
            lastSound = now
            sounds.playVine(lastClip, Point3(hit.point.x, hit.point.y, hit.point.z))
        }
        return true
    }

    private fun build(path: VinePath, maple: Boolean) {
        val stem = templates.getValue(if (maple) "VineStemMaple" else "VineStemIvy")
        val leafTemplate = templates.getValue(if (maple) "VineLeafMaple" else "VineLeafIvy")
        val holder = Entity()
        root.addChild(holder)
        val segments = path.points.zipWithNext().map { (a, b) ->
            val segment = stem.clone(Entity.CloneOptions(true, true)) ?: Entity()
            holder.addChild(segment)
            segment.enabled = true
            val q = VineRules.alongQuaternion(b - a)
            segment.transform()
                .setPosition(Vector3(a.x, a.y, a.z))
                .setQuaternion(Quat(q[0], q[1], q[2], q[3]))
                .setScaleVector(Vector3(0.0001f))
            segment
        }
        val leaves = VineRules.planLeaves(path, random).map { leaf ->
            val entity = leafTemplate.clone(Entity.CloneOptions(true, true)) ?: Entity()
            holder.addChild(entity)
            entity.enabled = true
            val right = (leaf.up cross leaf.normal).normalized()
            val q = VineRules.basisQuaternion(right, leaf.up, leaf.normal)
            entity.transform()
                .setQuaternion(Quat(q[0], q[1], q[2], q[3]))
                .setScaleVector(Vector3(0.0001f))
            leaf to entity
        }
        vines.addLast(Grown(holder, path, segments, leaves))
        while (vines.size > VineRules.MAX_RETAINED) vines.removeFirst().holder.destroy()
    }

    private fun grow(vine: Grown, delta: Float) {
        if (vine.done) return
        vine.elapsed += delta
        val shown = VineRules.revealed(vine.segments.size, vine.elapsed)
        val count = vine.segments.size
        vine.segments.forEachIndexed { i, segment ->
            val part = (shown - i).coerceIn(0f, 1f)
            val a = vine.path.points[i]
            val b = vine.path.points[i + 1]
            val radius = VineRules.radiusAt(i / count.toFloat().coerceAtLeast(1f))
            segment.transform().setScaleVector(
                if (part <= 0f) Vector3(0.0001f) else Vector3(radius, a.distance(b) * part, radius),
            )
        }
        var finished = vine.elapsed >= VineRules.GROW_SECONDS
        vine.leaves.forEach { (leaf, entity) ->
            val since = vine.elapsed - leaf.at * VineRules.GROW_SECONDS
            val scale = VineRules.unfold(since)
            if (since < VineRules.UNFOLD_SECONDS) finished = false
            val size = (leaf.size * scale).coerceAtLeast(0.0001f)
            val centre = VineRules.leafCentre(leaf, scale)
            entity.transform()
                .setPosition(Vector3(centre.x, centre.y, centre.z))
                .setScaleVector(Vector3(size))
        }
        vine.done = finished
    }

    private fun refreshSurface() {
        if (loadingSurface) return
        loadingSurface = true
        surfaceAge = 0f
        scope.launch {
            try {
                surface = loadSurface()
            } finally {
                loadingSurface = false
            }
        }
    }

    private fun ensureTemplates() {
        scope.launch {
            for (name in listOf("VineStemIvy", "VineStemMaple", "VineLeafIvy", "VineLeafMaple")) {
                if (name in templates) continue
                val model = loadModel(name) ?: continue
                model.enabled = false
                root.addChild(model)
                templates[name] = model
            }
        }
    }

    private companion object {
        const val TAG = "MoodiumVines"
        const val SURFACE_REFRESH_SECONDS = 10f
        const val PINCH_CLOSE = 0.015f
        const val PINCH_OPEN = 0.03f
    }
}
