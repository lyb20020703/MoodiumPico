package com.moodium.room

import android.util.Log
import com.moodium.calibration.Point3
import com.moodium.calibration.ViewerPose
import com.moodium.domain.World
import com.moodium.spatial.fitModel
import com.moodium.spatial.transform
import com.moodium.world.MoodiAnimator
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt

/** One progress reward placed relative to where the viewer stands and faces when it appears. */
data class RoomReward(
    val progress: Float,
    val model: String,
    /** Metres to the viewer's right and forward. */
    val right: Float,
    val forward: Float,
    /** Largest side once placed, in metres; trees use their height. */
    val size: Float,
    /** Turns the model's front toward the viewer. */
    val frontYaw: Float,
    /** Distinguishes repeated models such as the three birches. */
    val id: String = model,
    val isTree: Boolean = false,
)

/** Port of CandyCompletionHouseController, NatureForestGrowthController and NatureFootstepGrassController. */
object RoomGrowthRules {
    val CANDY_REWARDS = listOf(
        RoomReward(0.55f, "CandyHouse", right = 2.8f, forward = 2.9f, size = 3f, frontYaw = -90f),
        RoomReward(0.75f, "HoneyJar", right = 0f, forward = 2.2f, size = 1.14f, frontYaw = 0f),
        RoomReward(0.90f, "CandyLittleHouse", right = -2.8f, forward = 2.9f, size = 3f, frontYaw = -90f),
    )

    /**
     * Nature World grove: birch and oak alternate, forward arc first, then the sides.
     * Unity shows them at one sixth of prefab scale: birch 10.9 m and oak 8.9 m x 1.2 become about 1.8 m.
     */
    const val BIRCH_HEIGHT = 10.914f / 6f
    const val OAK_HEIGHT = 8.92f * 1.2f / 6f
    const val MIN_TREE_SEPARATION = 3f
    private val TREE_THRESHOLDS = floatArrayOf(0.35f, 0.55f, 0.75f, 0.9f, 1f)
    private val TREE_OFFSETS = listOf(-2.4f to 2.8f, 2.4f to 2.8f, 0f to 4.1f, -4.1f to 0.9f, 4.1f to 0.9f)
    val NATURE_TREES = TREE_THRESHOLDS.indices.map { i ->
        val birch = i % 2 == 0
        RoomReward(
            progress = TREE_THRESHOLDS[i],
            model = if (birch) "Birch" else "Oak",
            right = TREE_OFFSETS[i].first,
            forward = TREE_OFFSETS[i].second,
            size = if (birch) BIRCH_HEIGHT else OAK_HEIGHT,
            frontYaw = (i * 47f) % 360f,
            id = "Tree${i + 1}",
            isTree = true,
        )
    }

    const val FOOTSTEP_SPACING = 0.3f
    const val FOOTSTEP_MIN_SEPARATION = 0.22f
    const val MAX_FOOTSTEPS = 45
    const val BEAN_SIZE = 0.35f * 0.911f
    const val GRASS_SIZE = 0.25f * 1.55f

    fun rewardsFor(world: World): List<RoomReward> = if (world == World.Candy) CANDY_REWARDS else NATURE_TREES

    fun due(world: World, progress: Float, spawned: Set<String>): List<RoomReward> =
        rewardsFor(world).filter { progress >= it.progress && it.id !in spawned }

    /** World position for an offset in the viewer's horizontal frame. */
    fun place(viewer: ViewerPose, right: Float, forward: Float, floorY: Float): Point3 {
        // Right of a forward (fx, fz) on a Y-up, right-handed floor is (-fz, fx).
        val rx = -viewer.forwardZ
        val rz = viewer.forwardX
        return Point3(
            viewer.position.x + rx * right + viewer.forwardX * forward,
            floorY,
            viewer.position.z + rz * right + viewer.forwardZ * forward,
        )
    }

    /**
     * Keeps a new tree at least [MIN_TREE_SEPARATION] from earlier trunks by pushing it farther out
     * along its own sector, as NatureForestGrowthController does; gives up after four tries.
     */
    fun separated(viewer: ViewerPose, right: Float, forward: Float, floorY: Float, existing: List<Point3>): Point3 {
        val desired = place(viewer, right, forward, floorY)
        if (existing.all { distanceXZ(it, desired) >= MIN_TREE_SEPARATION }) return desired
        val length = sqrt(right * right + forward * forward).coerceAtLeast(0.0001f)
        for (attempt in 1..4) {
            val push = attempt * MIN_TREE_SEPARATION / length
            val candidate = place(viewer, right * (1f + push), forward * (1f + push), floorY)
            if (existing.all { distanceXZ(it, candidate) >= MIN_TREE_SEPARATION }) return candidate
        }
        return desired
    }

    /** NatureTreeGrowIn: from 8% to full size over 0.75 s with a cubic ease-out. */
    fun treeGrowScale(t: Float): Float {
        val k = t.coerceIn(0f, 1f)
        val eased = 1f - (1f - k) * (1f - k) * (1f - k)
        return 0.08f + 0.92f * eased
    }

    /** Yaw (degrees) that turns an entity's +Z toward [viewer] from [at]. */
    fun yawToward(viewer: Point3, at: Point3): Float =
        (atan2(viewer.x - at.x, viewer.z - at.z) * 180f / PI.toFloat())

    /** Smooth pop-in with a small overshoot. */
    fun growScale(t: Float): Float {
        val k = t.coerceIn(0f, 1f)
        val c = 1.70158f
        val x = k - 1f
        return 1f + (c + 1f) * x * x * x + c * x * x
    }

    fun shouldDropFootstep(last: Point3?, current: Point3, placed: List<Point3>): Boolean {
        if (last != null && distanceXZ(last, current) < FOOTSTEP_SPACING) return false
        return placed.none { distanceXZ(it, current) < FOOTSTEP_MIN_SEPARATION }
    }

    fun distanceXZ(a: Point3, b: Point3): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }
}

/** Spawns the room rewards and footsteps under [root]; everything is in the stage frame. */
class RoomGrowth(
    private val scope: CoroutineScope,
    private val world: World,
    private val root: Entity,
    private var viewer: ViewerPose,
    private val floorY: Float,
    private val loadModel: suspend (String) -> Entity?,
    /** Plays the growth chime where something appeared, heard from the current viewer pose. */
    private val onGrow: (Point3, ViewerPose) -> Unit = { _, _ -> },
) {
    private val spawned = mutableSetOf<String>()
    private val houses = mutableListOf<SoftHouse>()
    private var touchAt = 0L
    fun touchHouses(fingers: List<V3>) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now < touchAt) return
        touchAt = now + 40
        houses.forEach { it.touch(fingers) }
    }
    private val trees = mutableListOf<Point3>()
    private val footsteps = ArrayDeque<Pair<Entity, Point3>>()
    private var lastStep: Point3? = null
    private var progress = 0f
    private var loadingStep = false

    fun setProgress(value: Float) {
        progress = value.coerceIn(0f, 1f)
        RoomGrowthRules.due(world, progress, spawned).forEach { reward ->
            spawned += reward.id
            if (reward.isTree) {
                // Reserve the spot now so trees crossing several thresholds in one frame stay apart.
                val at = RoomGrowthRules.separated(viewer, reward.right, reward.forward, floorY, trees)
                trees += at
                scope.launch { spawnTree(reward, at) }
            } else {
                scope.launch { spawnReward(reward) }
            }
        }
    }

    /** Tracks the viewer and leaves a bean (candy) or grass (nature) where they walk once squeezing has begun. */
    fun viewerMoved(pose: ViewerPose) {
        viewer = pose
        val head = pose.position
        if (progress <= 0f || loadingStep) return
        val feet = Point3(head.x, floorY, head.z)
        if (!RoomGrowthRules.shouldDropFootstep(lastStep, feet, footsteps.map { it.second })) return
        lastStep = feet
        loadingStep = true
        scope.launch {
            try {
                val model = loadModel(if (world == World.Candy) "Bean" else "Grass") ?: return@launch
                val size = if (world == World.Candy) RoomGrowthRules.BEAN_SIZE else RoomGrowthRules.GRASS_SIZE
                val yaw = (footsteps.size * 47f) % 360f
                place(model, feet, size, yaw)
                footsteps.addLast(model to feet)
                while (footsteps.size > RoomGrowthRules.MAX_FOOTSTEPS) footsteps.removeFirst().first.destroy()
                grow(model, size, 0.45f)
            } finally {
                loadingStep = false
            }
        }
    }

    fun clear() {
        footsteps.forEach { it.first.destroy() }
        footsteps.clear()
        root.getChildren().forEach { it.destroy() }
        spawned.clear()
        trees.clear()
        houses.clear()
    }

    private suspend fun spawnReward(reward: RoomReward) {
        val model = loadModel(reward.model) ?: return
        val at = RoomGrowthRules.place(viewer, reward.right, reward.forward, floorY)
        val yaw = RoomGrowthRules.yawToward(viewer.position, at) + reward.frontYaw
        place(model, at, reward.size, yaw)
        Log.i(TAG, "${reward.model} appeared at ${(reward.progress * 100).toInt()}%")
        onGrow(at, viewer)
        grow(model, reward.size, 0.9f)
        if (reward.model in setOf("CandyHouse", "CandyLittleHouse")) {
            runCatching { SoftHouse.create(model, root) }
                .onFailure { Log.w(TAG, "Could not prepare house for touch", it) }.getOrNull()?.let(houses::add)
        }
    }

    private suspend fun spawnTree(reward: RoomReward, at: Point3) {
        val model = loadModel(reward.model) ?: return
        val yaw = RoomGrowthRules.yawToward(viewer.position, at) + reward.frontYaw
        place(model, at, reward.size, yaw, byHeight = true)
        MoodiAnimator.play(model, "swaying", loop = true)
        Log.i(TAG, "${reward.id} (${reward.model}) appeared at ${(reward.progress * 100).toInt()}%")
        onGrow(at, viewer)
        val holder = model.getParent() ?: return
        val steps = 45
        for (i in 0..steps) {
            holder.transform().setScaleVector(Vector3(RoomGrowthRules.treeGrowScale(i / steps.toFloat())))
            delay(16)
        }
    }

    /** Wraps [model] in a holder standing on the floor at [at], scaled so its largest side (or height) is [size]. */
    private fun place(model: Entity, at: Point3, size: Float, yaw: Float, byHeight: Boolean = false) {
        val holder = Entity()
        root.addChild(holder)
        holder.addChild(model)
        model.transform().setEulerAngles(EulerAngles(0f, yaw, 0f))
        val scale = fitModel(model, holder, size, byHeight = byHeight, standOnBase = true)
        val fitted = model.getVisualBounds(holder)
        Log.d(TAG, "fit ${model.getName()} scale=$scale size=${fitted.size.x},${fitted.size.y},${fitted.size.z}")
        holder.transform().setPosition(Vector3(at.x, at.y, at.z)).setScaleVector(Vector3(0.001f))
    }

    private suspend fun grow(model: Entity, size: Float, seconds: Float) {
        val holder = model.getParent() ?: return
        val steps = (seconds * 60).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val s = RoomGrowthRules.growScale(i / steps.toFloat())
            holder.transform().setScaleVector(Vector3(s.coerceAtLeast(0.001f)))
            delay(16)
        }
        holder.transform().setScaleVector(Vector3(1f))
        // A gentle settle so the arrival reads as soft rather than mechanical.
        for (i in 1..20) {
            val wobble = 1f + 0.02f * sin(i / 20f * PI.toFloat()) * (1f - i / 20f)
            holder.transform().setScaleVector(Vector3(1f, wobble, 1f))
            delay(16)
        }
        holder.transform().setScaleVector(Vector3(1f))
        if (size <= 0f) holder.enabled = false
    }

    private companion object {
        const val TAG = "MoodiumRoom"
    }
}
