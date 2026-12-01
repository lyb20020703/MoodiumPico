package com.moodium.bubble

import com.moodium.domain.World
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** One bubble world behind the mercury door. */
enum class BubbleWorld(val model: String, val nameZh: String, val nameEn: String, val sprite: String) {
    Candy("BubbleCandy", "棉花糖世界", "Marshmallow World", "choice_world_candy"),
    Mint("BubbleMint", "薄荷巧克力世界", "Mint Chocolate World", "choice_world_mint"),
    Forest("BubbleForest", "森林世界", "Forest World", "choice_world_forest"),
    Snow("BubbleSnow", "雪原世界", "Snowfield World", "choice_world_snow"),
}

/** Where the door, the world and the droplet go, in the room frame (Y up, viewer forward on the floor plane). */
data class DoorPose(
    /** Door centre: [BubbleDoorRules.DOOR_DISTANCE] ahead, [BubbleDoorRules.CENTER_HEIGHT] above the floor. */
    val centreX: Float,
    val centreY: Float,
    val centreZ: Float,
    /** Yaw (degrees) that turns +Z toward the viewer; the world's forward (-Z) then looks through the door. */
    val yaw: Float,
    val forwardX: Float,
    val forwardZ: Float,
)

/** Port of BubbleDoorLayout and DoorSwitchRules (门入口 2.1). */
object BubbleDoorRules {
    const val DOOR_DISTANCE = 1.25f
    const val CENTER_HEIGHT = 1.1f
    const val HALF_WIDTH = 0.5f
    const val HALF_HEIGHT = 0.9f
    const val RIM_RADIUS = 0.085f
    const val RIM_THICK = 1.42f
    const val RIM_OFFSET = 0.025f
    /** The scan's eye point sits this far behind the door, so walking through puts the viewer near it. */
    const val EYE_BEYOND_DOOR = 0.6f
    /** Crossing the door plane uses this margin so leaning at the door does not flicker. */
    const val MARGIN = 0.05f
    const val OPEN_SECONDS = 1.1f
    const val FOLD_SECONDS = 0.55f
    const val PARK_SECONDS = 0.8f
    const val LABEL_SCALE = 1.6f
    const val LABEL_WIDTH = 0.087f * LABEL_SCALE
    const val LABEL_HEIGHT = 0.042f * LABEL_SCALE
    const val ARROW_GAP = 0.09f
    const val CLOSE_GAP = 0.06f
    const val CLOSE_ANGLE = 42f
    const val CONTROL_FORWARD = 0.04f
    /** CandyWorldManager.BubbleHover: the droplet waits above and to the left of the bag. */
    const val BUBBLE_LIFT = 0.3f
    const val BUBBLE_SIDE = 0.32f
    /** The door session waits this long at most for Moodi to finish speaking. */
    const val SUMMON_TIMEOUT = 12f

    /** The family's worlds in order; Candy and Nature never mix (枫林 stays disabled as in Unity main). */
    fun family(world: World): List<BubbleWorld> =
        if (world == World.Candy) listOf(BubbleWorld.Candy, BubbleWorld.Mint) else listOf(BubbleWorld.Forest, BubbleWorld.Snow)

    fun next(worlds: List<BubbleWorld>, current: BubbleWorld, direction: Int): BubbleWorld {
        val index = worlds.indexOf(current).coerceAtLeast(0)
        val n = worlds.size
        return worlds[((index + if (direction < 0) -1 else 1) % n + n) % n]
    }

    /** Door in front of the viewer along their horizontal gaze. */
    fun place(headX: Float, headZ: Float, forwardX: Float, forwardZ: Float, floorY: Float): DoorPose {
        val yaw = atan2(-forwardX, -forwardZ) * 180f / PI.toFloat()
        return DoorPose(
            headX + forwardX * DOOR_DISTANCE,
            floorY + CENTER_HEIGHT,
            headZ + forwardZ * DOOR_DISTANCE,
            yaw,
            forwardX,
            forwardZ,
        )
    }

    /** The scan centre: beyond the door, at floor + the scan's eye height. */
    fun worldOrigin(door: DoorPose, floorY: Float, eyeHeight: Float): Triple<Float, Float, Float> = Triple(
        door.centreX + door.forwardX * EYE_BEYOND_DOOR,
        floorY + eyeHeight,
        door.centreZ + door.forwardZ * EYE_BEYOND_DOOR,
    )

    /** How far [x], [z] is past the door plane (positive = inside the world side). */
    fun depthPast(door: DoorPose, x: Float, z: Float): Float =
        (x - door.centreX) * door.forwardX + (z - door.centreZ) * door.forwardZ

    /** Inside / outside with hysteresis: only a clear step across the plane changes the answer. */
    fun inside(wasInside: Boolean, depth: Float): Boolean = when {
        depth > MARGIN -> true
        depth < -MARGIN -> false
        else -> wasInside
    }

    /** Droplet's parking spot beside the bag: up [BUBBLE_LIFT] and [BUBBLE_SIDE] to the viewer's left. */
    fun park(bagX: Float, bagY: Float, bagZ: Float, forwardX: Float, forwardZ: Float): Triple<Float, Float, Float> =
        Triple(bagX + forwardZ * BUBBLE_SIDE, bagY + BUBBLE_LIFT, bagZ - forwardX * BUBBLE_SIDE)

    /** Arrows at the door's middle height outside the fattest lip, in the door's frame (+X is the viewer's right). */
    fun arrowX(side: Int) = (if (side < 0) -1f else 1f) * (HALF_WIDTH + RIM_OFFSET + RIM_RADIUS * RIM_THICK + ARROW_GAP)

    fun closeOffset(): Pair<Float, Float> {
        val reach = RIM_OFFSET + RIM_RADIUS * RIM_THICK + CLOSE_GAP
        val angle = CLOSE_ANGLE * PI.toFloat() / 180f
        return (cos(angle) * (HALF_WIDTH + reach)) to (sin(angle) * (HALF_HEIGHT + reach))
    }

    /** Name sits on top of the lip, just in front of it (door frame, relative to the centre). */
    fun nameY() = HALF_HEIGHT + RIM_OFFSET + RIM_RADIUS * 0.9f + LABEL_HEIGHT * 0.5f - 0.01f

    /** Smoothstep used for every door phase. */
    fun ease(t: Float): Float {
        val k = t.coerceIn(0f, 1f)
        return k * k * (3f - 2f * k)
    }
}
