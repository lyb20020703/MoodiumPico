package com.moodium.room

import android.util.Log
import com.moodium.calibration.Point3
import com.moodium.calibration.ViewerPose
import com.moodium.spatial.fitModel
import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** One falling leaf, simulated in the room frame. */
class Leaf(
    val variant: Int,
    var position: Point3,
    val phase: Float,
    val fallSpeed: Float,
    val driftSign: Float,
    /** Degrees per second around x, y, z. */
    val roll: Point3,
    var rotation: Point3,
    val size: Float,
    val lifetime: Float,
    /** 0 green, 1 amber, 2 orange. */
    val tint: Int,
    var age: Float = 0f,
)

/** Port of NatureLeafParticleController: leaves fall around the viewer once the bag is full. */
object LeafFallRules {
    const val COMPLETION_RATE = 18f
    const val HEIGHT_ABOVE_VIEWER = 2.4f
    const val VARIANTS = 3
    const val MIN_FALL = 0.08f
    const val MAX_FALL = 0.22f
    const val SWAY_AMPLITUDE = 0.12f
    const val SWAY_FREQUENCY = 0.55f
    const val HORIZONTAL_DRIFT = 0.035f
    const val DEPTH_DRIFT = 0.018f
    const val MIN_START_SIZE = 0.014f
    const val MAX_START_SIZE = 0.035f
    const val MIN_SIZE_MULTIPLIER = 0.7f
    const val MAX_SIZE_MULTIPLIER = 1.25f
    const val MIN_LIFETIME = 35f
    const val MAX_LIFETIME = 42f
    const val VARIANT_DELAY = 0.317f

    /**
     * Unity allows 256 per texture (768 in all). Each leaf here is its own entity, so the headset
     * keeps at most this many; the oldest leaf makes room for a new one.
     */
    const val MAX_LEAVES = 300
    private const val BOX = 5.5f

    fun shouldEmit(progress: Float) = progress >= 0.999f

    /** Unequal rates per texture so the three emitters never fall in matched triplets. */
    fun rate(variant: Int, total: Float = COMPLETION_RATE, count: Int = VARIANTS): Float {
        if (count <= 0 || variant !in 0 until count) return 0f
        val weight = 1f + variant * 0.271f
        val sum = count + 0.271f * count * (count - 1) * 0.5f
        return total.coerceAtLeast(0f) * weight / sum
    }

    /** Emission volume of one texture variant around the viewer's head, as in BuildLeafVariants. */
    fun spawnPoint(head: Point3, variant: Int, random: Random): Point3 {
        val sx = BOX * (1f + variant * 0.137f)
        val sy = 3f + variant * 0.23f
        val sz = BOX * (1f + variant * 0.193f)
        val lx = (random.nextFloat() - 0.5f) * sx
        val ly = (random.nextFloat() - 0.5f) * sy
        val lz = (random.nextFloat() - 0.5f) * sz
        val yaw = (variant * 73f) * PI.toFloat() / 180f
        // Unity's Y rotation of a left-handed box; the mirrored sign keeps the same spread.
        val rx = lx * cos(yaw) + lz * sin(yaw)
        val rz = -lx * sin(yaw) + lz * cos(yaw)
        val offsetX = (variant - (VARIANTS - 1) * 0.5f) * 0.61f
        val offsetZ = -variant * 0.43f
        return Point3(
            head.x + offsetX + rx,
            head.y + HEIGHT_ABOVE_VIEWER - 1.5f + ly,
            head.z + offsetZ + rz,
        )
    }

    fun create(head: Point3, variant: Int, random: Random): Leaf {
        fun range(min: Float, max: Float) = min + (max - min) * random.nextFloat()
        val tintT = random.nextFloat()
        return Leaf(
            variant = variant,
            position = spawnPoint(head, variant, random),
            phase = range(0f, 2f * PI.toFloat()),
            fallSpeed = range(MIN_FALL, MAX_FALL),
            driftSign = if (random.nextBoolean()) -1f else 1f,
            roll = Point3(range(-0.55f, 0.55f), range(-0.7f, 0.7f), range(-0.5f, 0.5f)).degrees(),
            rotation = Point3(range(0f, 360f), range(0f, 360f), range(0f, 360f)),
            size = range(MIN_START_SIZE, MAX_START_SIZE) * range(MIN_SIZE_MULTIPLIER, MAX_SIZE_MULTIPLIER),
            lifetime = range(MIN_LIFETIME, MAX_LIFETIME),
            tint = (tintT * 3f).toInt().coerceIn(0, 2),
        )
    }

    /** The velocity UpdateVariantMotion assigns every frame; z mirrors Unity's forward axis. */
    fun velocity(leaf: Leaf, time: Float): Point3 {
        val sway = sin(time * SWAY_FREQUENCY + leaf.phase) * SWAY_AMPLITUDE
        return Point3(
            leaf.driftSign * HORIZONTAL_DRIFT + sway,
            -leaf.fallSpeed,
            -cos(time * SWAY_FREQUENCY * 0.73f + leaf.phase) * DEPTH_DRIFT,
        )
    }

    fun step(leaf: Leaf, time: Float, delta: Float) {
        val v = velocity(leaf, time)
        leaf.position = Point3(leaf.position.x + v.x * delta, leaf.position.y + v.y * delta, leaf.position.z + v.z * delta)
        leaf.rotation = Point3(
            leaf.rotation.x + leaf.roll.x * delta,
            leaf.rotation.y + leaf.roll.y * delta,
            leaf.rotation.z + leaf.roll.z * delta,
        )
        leaf.age += delta
    }

    fun expired(leaf: Leaf, floorY: Float) = leaf.age >= leaf.lifetime || leaf.position.y < floorY - 0.02f

    private fun Point3.degrees() = Point3(x * 180f / PI.toFloat(), y * 180f / PI.toFloat(), z * 180f / PI.toFloat())
}

/** Falling leaves for Nature World; entities are clones of nine tinted leaf quads. */
class NatureLeaves(
    private val scope: CoroutineScope,
    private val root: Entity,
    private val floorY: Float,
    private val loadModel: suspend (String) -> Entity?,
    private val random: Random = Random.Default,
) {
    private val templates = arrayOfNulls<Entity>(9)
    private val alive = ArrayDeque<Pair<Leaf, Entity>>()
    private val owed = FloatArray(LeafFallRules.VARIANTS)
    private var emitting = false
    private var emittingFor = 0f
    private var time = 0f
    private var loading = false

    fun setProgress(progress: Float) {
        val emit = LeafFallRules.shouldEmit(progress)
        if (emit && !emitting) {
            emittingFor = 0f
            Log.i(TAG, "Leaves begin falling")
            ensureTemplates()
        }
        emitting = emit
    }

    fun tick(delta: Float, viewer: ViewerPose) {
        time += delta
        if (emitting && templates.all { it != null }) {
            emittingFor += delta
            for (variant in 0 until LeafFallRules.VARIANTS) {
                if (emittingFor < variant * LeafFallRules.VARIANT_DELAY) continue
                owed[variant] += LeafFallRules.rate(variant) * delta
                while (owed[variant] >= 1f) {
                    owed[variant] -= 1f
                    spawn(variant, viewer.position)
                }
            }
        }
        val iterator = alive.iterator()
        while (iterator.hasNext()) {
            val (leaf, entity) = iterator.next()
            LeafFallRules.step(leaf, time, delta)
            if (LeafFallRules.expired(leaf, floorY)) {
                entity.destroy()
                iterator.remove()
                continue
            }
            entity.transform()
                .setPosition(Vector3(leaf.position.x, leaf.position.y, leaf.position.z))
                .setEulerAngles(EulerAngles(leaf.rotation.x, leaf.rotation.y, leaf.rotation.z))
        }
    }

    fun clear() {
        alive.forEach { it.second.destroy() }
        alive.clear()
        emitting = false
    }

    private fun spawn(variant: Int, head: Point3) {
        val leaf = LeafFallRules.create(head, variant, random)
        val template = templates[variant * 3 + leaf.tint] ?: return
        val entity = template.clone(Entity.CloneOptions(true, true)) ?: return
        root.addChild(entity)
        entity.enabled = true
        entity.transform()
            .setScaleVector(Vector3(leaf.size))
            .setPosition(Vector3(leaf.position.x, leaf.position.y, leaf.position.z))
            .setEulerAngles(EulerAngles(leaf.rotation.x, leaf.rotation.y, leaf.rotation.z))
        alive.addLast(leaf to entity)
        while (alive.size > LeafFallRules.MAX_LEAVES) alive.removeFirst().second.destroy()
    }

    private fun ensureTemplates() {
        if (loading || templates.all { it != null }) return
        loading = true
        scope.launch {
            val tints = listOf("Green", "Amber", "Orange")
            for (variant in 0 until LeafFallRules.VARIANTS) for (tint in 0..2) {
                val model = loadModel("Leaf${variant + 1}${tints[tint]}") ?: continue
                model.enabled = false
                root.addChild(model)
                templates[variant * 3 + tint] = model
            }
            loading = false
        }
    }

    private companion object {
        const val TAG = "MoodiumLeaves"
    }
}

/** One miniature candy launched near the viewer and falling under gravity. */
class AmbientCandy(
    val model: String,
    var position: Point3,
    var velocity: Point3,
    /** Degrees per second. */
    var spin: Point3,
    var rotation: Point3,
    var age: Float = 0f,
    var resting: Boolean = false,
)

/** Port of CandyWorldProgressController's gentle ambient candies from 80% upward. */
object AmbientCandyRules {
    const val START = 0.8f
    const val STEP = 0.06f
    const val MAX_CANDIES = 4
    const val DISTANCE = 0.85f
    const val LIFETIME = 20f
    const val GRAVITY = 9.81f
    const val LINEAR_DAMPING = 0.04f
    const val MAX_SPEED = 3f

    val MODELS = listOf("MiniChocolate", "MiniCookie", "MiniHeart", "MiniMacaron", "MiniStar")

    /**
     * Largest side once spawned: each FBX's size times its prefab scale times Unity's 0.04
     * (chocolate's prefab is half size).
     */
    val SIZES = mapOf(
        "MiniChocolate" to 2.8555f * 0.5f * 0.04f,
        "MiniCookie" to 2.6129f * 0.04f,
        "MiniHeart" to 2.4909f * 0.04f,
        "MiniMacaron" to 1.3891f * 0.04f,
        "MiniStar" to 2.2211f * 0.04f,
    )

    /** Progress marks still owed, stepping 6% from 80% up to four candies. */
    fun due(progress: Float, spawned: Int): Int {
        var count = spawned
        while (count < MAX_CANDIES && progress >= START + count * STEP - 0.0001f) count++
        return count - spawned
    }

    fun launch(viewer: ViewerPose, random: Random): AmbientCandy {
        fun range(min: Float, max: Float) = min + (max - min) * random.nextFloat()
        val rx = -viewer.forwardZ
        val rz = viewer.forwardX
        val side = range(-0.34f, 0.34f)
        val up = range(0.25f, 0.48f)
        val driftSide = range(-0.025f, 0.025f)
        // Unity's Random.insideUnitSphere * 5 rad/s.
        var sx: Float
        var sy: Float
        var sz: Float
        do {
            sx = range(-1f, 1f)
            sy = range(-1f, 1f)
            sz = range(-1f, 1f)
        } while (sx * sx + sy * sy + sz * sz > 1f)
        val toDegrees = 5f * 180f / PI.toFloat()
        return AmbientCandy(
            model = MODELS[random.nextInt(MODELS.size)],
            position = Point3(
                viewer.position.x + viewer.forwardX * DISTANCE + rx * side,
                viewer.position.y + up,
                viewer.position.z + viewer.forwardZ * DISTANCE + rz * side,
            ),
            velocity = Point3(rx * driftSide, range(0.015f, 0.045f), rz * driftSide),
            spin = Point3(sx * toDegrees, sy * toDegrees, sz * toDegrees),
            rotation = Point3(range(0f, 360f), range(0f, 360f), range(0f, 360f)),
        )
    }

    /** Gravity with Unity's light damping; the candy stops where it meets [groundY] (no bounce, Unity's default material). */
    fun step(candy: AmbientCandy, delta: Float, groundY: Float) {
        candy.age += delta
        if (candy.resting) return
        val damping = 1f / (1f + LINEAR_DAMPING * delta)
        var vx = candy.velocity.x * damping
        var vy = (candy.velocity.y - GRAVITY * delta) * damping
        var vz = candy.velocity.z * damping
        val speed = sqrt(vx * vx + vy * vy + vz * vz)
        if (speed > MAX_SPEED) {
            vx *= MAX_SPEED / speed
            vy *= MAX_SPEED / speed
            vz *= MAX_SPEED / speed
        }
        var y = candy.position.y + vy * delta
        if (y <= groundY) {
            y = groundY
            candy.resting = true
            vx = 0f
            vy = 0f
            vz = 0f
        }
        candy.position = Point3(candy.position.x + vx * delta, y, candy.position.z + vz * delta)
        candy.velocity = Point3(vx, vy, vz)
        candy.rotation = Point3(
            candy.rotation.x + candy.spin.x * delta,
            candy.rotation.y + candy.spin.y * delta,
            candy.rotation.z + candy.spin.z * delta,
        )
    }
}

/** Candy World miniatures; lands on the table near the bag or on the floor elsewhere. */
class AmbientCandies(
    private val scope: CoroutineScope,
    private val root: Entity,
    private val floorY: Float,
    /** Table top and its centre, so candies falling over the table rest on it. */
    private val table: Point3?,
    /** Height of the bag above the table; candies over the bag rest on its top. */
    private val bagTop: () -> Float,
    private val loadModel: suspend (String) -> Entity?,
    private val random: Random = Random.Default,
) {
    private var spawned = 0
    private val alive = mutableListOf<Pair<AmbientCandy, Entity>>()

    fun setProgress(progress: Float, viewer: ViewerPose) {
        repeat(AmbientCandyRules.due(progress, spawned)) {
            val mark = AmbientCandyRules.START + spawned * AmbientCandyRules.STEP
            spawned++
            val candy = AmbientCandyRules.launch(viewer, random)
            scope.launch {
                val entity = loadModel(candy.model) ?: return@launch
                val holder = Entity()
                root.addChild(holder)
                holder.addChild(entity)
                val scale = fitModel(entity, holder, AmbientCandyRules.SIZES[candy.model] ?: 0.08f)
                val fitted = entity.getVisualBounds(holder)
                Log.d(TAG, "fit ${candy.model} scale=$scale size=${fitted.size.x},${fitted.size.y},${fitted.size.z} centre=${fitted.center.x},${fitted.center.y},${fitted.center.z}")
                place(holder, candy)
                alive += candy to holder
                Log.i(TAG, "Ambient candy ${candy.model} appeared at ${Math.round(mark * 100)}%")
            }
        }
    }

    fun tick(delta: Float) {
        val iterator = alive.iterator()
        while (iterator.hasNext()) {
            val (candy, holder) = iterator.next()
            val wasResting = candy.resting
            AmbientCandyRules.step(candy, delta, groundFor(candy))
            if (candy.resting && !wasResting) {
                Log.d(TAG, "${candy.model} landed at (${candy.position.x}, ${candy.position.y}, ${candy.position.z})")
            }
            if (candy.age >= AmbientCandyRules.LIFETIME) {
                holder.destroy()
                iterator.remove()
                continue
            }
            place(holder, candy)
        }
    }

    fun clear() {
        alive.forEach { it.second.destroy() }
        alive.clear()
        spawned = 0
    }

    /** Height of the candy's centre when resting: the surface below plus about half its thickness. */
    private fun groundFor(candy: AmbientCandy): Float {
        val half = (AmbientCandyRules.SIZES[candy.model] ?: 0.08f) * 0.2f
        val top = table ?: return floorY + half
        if (candy.position.y <= top.y) return floorY + half
        val distance = RoomGrowthRules.distanceXZ(candy.position, top)
        return when {
            distance < BAG_RADIUS -> top.y + bagTop()
            distance < TABLE_RADIUS -> top.y
            else -> floorY
        } + half
    }

    private fun place(holder: Entity, candy: AmbientCandy) {
        holder.transform()
            .setPosition(Vector3(candy.position.x, candy.position.y, candy.position.z))
            .setEulerAngles(EulerAngles(candy.rotation.x, candy.rotation.y, candy.rotation.z))
    }

    private companion object {
        const val TAG = "MoodiumCandies"
        /** The calibrated table is at least the 0.40 x 0.25 m bag; treat 0.6 m around it as tabletop. */
        const val TABLE_RADIUS = 0.6f
        /** About the 0.40 x 0.25 m bag's inner footprint. */
        const val BAG_RADIUS = 0.16f
    }
}
