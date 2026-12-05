package com.moodium.bubble

import android.util.Log
import com.moodium.room.HandTips
import com.moodium.room.V3
import com.moodium.domain.World
import com.moodium.calibration.Point3
import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The mercury door (BubbleWorldController door session) on PICO's native portal: at full energy a chrome droplet
 * waits beside the bag; pressing it opens the door where the viewer looks, with the world at full size behind it.
 * Walking through puts the viewer inside the world; walking back out returns to the room. The arrows switch to the
 * family's other world (the door folds, the world is swapped, it opens again); the cross parks the droplet again.
 */
class BubbleDoor(
    private val scope: CoroutineScope,
    private val holder: Entity,
    world: World,
    private val floorY: Float,
    private val loadModel: suspend (String) -> Entity?,
    firstWorld: BubbleWorld? = null,
    private val onChanged: () -> Unit = {},
) {
    enum class Stage { Hidden, Parked, Arriving, Opening, Open, Folding, Closing, Parking, Inside }

    val worlds = BubbleDoorRules.family(world)
    var current = firstWorld?.takeIf { it in worlds } ?: worlds.first()
        private set
    val activeLayer: Int get() = if (current == initialWorld) 0 else 1
    private val initialWorld = current
    var stage = Stage.Hidden
        private set
    /** Door frame: rim, arrows, cross and the attachment panels hang under it. */
    val doorRoot = Entity()
    val droplet = Entity()

    private val portalWorld = Entity()
    private val portal = Entity()
    private var motion: CloudMotion? = null
    fun ripple() = stage == Stage.Inside && motion?.ripple() == true
    private var preview: Entity? = null
    private var previewMotion: CloudMotion? = null
    private var worldModel: Entity? = null
    private var worldLoadVersion = 0
    private var disposed = false
    private var dropletModel: Entity? = null
    private var pose: DoorPose? = null
    private var park = Triple(0f, 0f, 0f)
    private var phase = 0f
    private var parkedTime = 0f
    private var arrivalStart = park

    private fun parkedPosition() = park.copy(second = park.second + kotlin.math.sin(parkedTime * 1.6f) * 0.012f)

    private fun placeDrop(position: Triple<Float, Float, Float>) {
        droplet.transform().setPosition(Vector3(position.first, position.second, position.third))
    }
    private var pendingSwitch: BubbleWorld? = null
    private var inside = false
    private var lastHead: Point3? = null
    private var passedOpening = false
    private val eyeHeights = mapOf(
        BubbleWorld.Forest to 1.339f, BubbleWorld.Snow to 0.369f, BubbleWorld.Candy to 1.4f, BubbleWorld.Mint to 0.56f,
    )

    init {
        holder.addChild(portalWorld)
        holder.addChild(portal)
        holder.addChild(doorRoot)
        holder.addChild(droplet)
        portalWorld.components[PortalWorldComponent::class.java] = PortalWorldComponent()
        // A 1 x 1.8 m stadium (corner radius = half the width) facing +Z: the door's oval hole.
        portal.components[ModelComponent::class.java] = ModelComponent(
            MeshResource.createPlane(BubbleDoorRules.HALF_WIDTH * 2f, BubbleDoorRules.HALF_HEIGHT * 2f, BubbleDoorRules.HALF_WIDTH),
            PortalMaterial(),
        )
        portal.components[PortalComponent::class.java] = PortalComponent(portalWorld, true, false, false, false)
        // Attachment panels hang under doorRoot and droplet, and PICO does not bring back a panel whose parent was
        // disabled, so these stay enabled: the door is scaled to nothing and the droplet model is hidden instead.
        doorRoot.transform().setScaleVector(Vector3(HIDDEN))
        portal.enabled = false
        scope.launch {
            loadModel("DoorRim")?.let { rim -> doorRoot.addChild(rim) }
            loadModel("DoorArrow")?.let { right ->
                doorRoot.addChild(right)
                right.transform().setPosition(Vector3(BubbleDoorRules.arrowX(1), 0f, BubbleDoorRules.CONTROL_FORWARD))
            }
            loadModel("DoorArrow")?.let { left ->
                doorRoot.addChild(left)
                left.transform()
                    .setPosition(Vector3(BubbleDoorRules.arrowX(-1), 0f, BubbleDoorRules.CONTROL_FORWARD))
                    .setEulerAngles(EulerAngles(0f, 180f, 0f))
            }
            loadModel("DoorClose")?.let { close ->
                doorRoot.addChild(close)
                val (x, y) = BubbleDoorRules.closeOffset()
                close.transform().setPosition(Vector3(x, y, BubbleDoorRules.CONTROL_FORWARD))
            }
            loadModel("DoorDroplet")?.let { drop ->
                droplet.addChild(drop)
                drop.enabled = stage in setOf(Stage.Parked, Stage.Arriving, Stage.Parking)
                dropletModel = drop
            }
        }
    }

    /** Energy full and Moodi rescued: the droplet appears beside the bag, closed (only pressing it opens the door). */
    fun summon(bagX: Float, bagY: Float, bagZ: Float, forwardX: Float, forwardZ: Float) {
        if (stage != Stage.Hidden) return
        park = BubbleDoorRules.park(bagX, bagY, bagZ, forwardX, forwardZ)
        placeDrop(park)
        dropletModel?.enabled = true
        stage = Stage.Parked
        Log.i(TAG, "${current.nameEn}: a closed droplet waits by the bag; press to open")
        onChanged()
    }

    /** Press on the droplet: open the door ahead of the viewer. */
    fun open(headX: Float, headZ: Float, forwardX: Float, forwardZ: Float) {
        if (stage != Stage.Parked) return
        val p = BubbleDoorRules.place(headX, headZ, forwardX, forwardZ, floorY)
        pose = p
        doorRoot.transform()
            .setPosition(Vector3(p.centreX, p.centreY, p.centreZ))
            .setEulerAngles(EulerAngles(0f, p.yaw, 0f))
            .setScaleVector(Vector3(HIDDEN))
        portal.transform()
            .setPosition(Vector3(p.centreX, p.centreY, p.centreZ))
            .setEulerAngles(EulerAngles(0f, p.yaw, 0f))
            .setScaleVector(Vector3(0.001f))
        loadWorld(current)
        arrivalStart = parkedPosition()
        stage = Stage.Arriving
        phase = 0f
        Log.i(TAG, "Door opens on ${current.nameEn}")
        onChanged()
    }

    private var dragHand = -1
    private var grabStart = V3.ZERO
    private var grabCentre = V3.ZERO
    private val pinching = BooleanArray(2)

    fun hands(left: HandTips?, right: HandTips?, eye: V3) {
        val p = pose
        for ((index, hand) in listOf(left, right).withIndex()) {
            val was = pinching[index]
            val down = hand != null && hand.thumb.distance(hand.index) < (if (was) .035f else .022f)
            pinching[index] = down
            if (stage != Stage.Open || !down || hand == null || p == null) {
                if (dragHand == index) dragHand = -1
                continue
            }
            val finger = (hand.thumb + hand.index) * .5f
            val centre = V3(p.centreX, p.centreY, p.centreZ)
            if (!was && dragHand < 0) {
                val local = finger - centre
                val side = (local.x * -p.forwardZ + local.z * p.forwardX) / BubbleDoorRules.HALF_WIDTH
                val height = local.y / BubbleDoorRules.HALF_HEIGHT
                val depth = BubbleDoorRules.depthPast(p, finger.x, finger.z)
                if (kotlin.math.abs(depth) < .13f && side * side + height * height in .6084f..1.5f) {
                    dragHand = index
                    grabStart = finger
                    grabCentre = centre
                }
            }
            if (dragHand != index || grabStart.distance(finger) < .03f) continue
            val wanted = grabCentre + (finger - grabStart) - eye
            val flat = V3(wanted.x, 0f, wanted.z)
            val direction = if (flat.length < .001f) V3(p.forwardX, 0f, p.forwardZ) else flat.normalized()
            val next = eye + direction * flat.length.coerceIn(.8f, 2.5f)
            val updated = BubbleDoorRules.place(eye.x, eye.z, direction.x, direction.z, floorY)
                .copy(centreX = next.x, centreZ = next.z)
            pose = updated
            for (entity in listOf(doorRoot, portal)) {
                entity.transform().setPosition(Vector3(next.x, updated.centreY, next.z))
                    .setEulerAngles(EulerAngles(0f, updated.yaw, 0f))
            }
            val (x,y,z) = BubbleDoorRules.worldOrigin(updated, floorY, eyeHeights.getValue(current))
            listOfNotNull(worldModel,preview).forEach {
                it.transform().setPosition(Vector3(x,y,z)).setEulerAngles(EulerAngles(0f, updated.yaw, 0f))
            }
            lastHead = null
            passedOpening = false
        }
    }

    /** An arrow: fold, swap to the family's next world that way, open again. */
    fun switchWorld(direction: Int) {
        if (stage != Stage.Open || worlds.size < 2) return
        pendingSwitch = BubbleDoorRules.next(worlds, current, direction)
        stage = Stage.Folding
        phase = 0f
        onChanged()
    }

    /** The cross: fold the door and fly the droplet back beside the bag. */
    fun close() {
        if (stage != Stage.Open) return
        stage = Stage.Closing
        phase = 0f
        onChanged()
    }

    fun tick(delta: Float, headX: Float, headY: Float, headZ: Float) {
        if (stage == Stage.Inside) motion?.tick(delta,true) else previewMotion?.tick(delta,false)
        val p = pose
        when (stage) {
            Stage.Parked -> {
                parkedTime += delta
                placeDrop(parkedPosition())
            }
            Stage.Arriving, Stage.Parking -> {
                val doorPose = p ?: return
                val centre = Triple(doorPose.centreX, doorPose.centreY, doorPose.centreZ)
                val arriving = stage == Stage.Arriving
                phase += delta / if (arriving) BubbleDoorRules.ARRIVE_SECONDS else BubbleDoorRules.PARK_SECONDS
                placeDrop(if (arriving) BubbleDoorRules.flight(arrivalStart, centre, phase, 0.08f)
                    else BubbleDoorRules.flight(centre, park, phase, 0.12f))
                if (phase >= 1f) {
                    if (arriving) {
                        dropletModel?.enabled = false
                        portal.enabled = true
                        stage = Stage.Opening
                    } else {
                        parkedTime = 0f
                        stage = Stage.Parked
                    }
                    phase = 0f
                    onChanged()
                }
            }
            Stage.Opening -> {
                phase += delta / BubbleDoorRules.OPEN_SECONDS
                setOpen(BubbleDoorRules.ease(phase))
                if (phase >= 1f) {
                    stage = Stage.Open
                    lastHead = Point3(headX, headY, headZ)
                    passedOpening = false
                    onChanged()
                }
            }
            Stage.Folding -> {
                phase += delta / BubbleDoorRules.FOLD_SECONDS
                setOpen(1f - BubbleDoorRules.ease(phase))
                if (phase >= 1f) {
                    pendingSwitch?.let { current = it }
                    pendingSwitch = null
                    loadWorld(current)
                    Log.i(TAG, "Door switched to ${current.nameEn}")
                    stage = Stage.Opening
                    phase = 0f
                    onChanged()
                }
            }
            Stage.Closing -> {
                phase += delta / BubbleDoorRules.FOLD_SECONDS
                setOpen(1f - BubbleDoorRules.ease(phase))
                if (phase >= 1f) {
                    doorRoot.transform().setScaleVector(Vector3(HIDDEN))
                    portal.enabled = false
                    worldLoadVersion++
                    discardWorld()
                    p?.let { placeDrop(Triple(it.centreX, it.centreY, it.centreZ)) }
                    dropletModel?.enabled = true
                    stage = Stage.Parking
                    phase = 0f
                    onChanged()
                }
            }
            Stage.Open, Stage.Inside -> if (p != null) {
                if (worldModel == null) return
                val head = Point3(headX, headY, headZ)
                val depth = BubbleDoorRules.depthPast(p, headX, headZ)
                lastHead?.let { previous ->
                    val before = BubbleDoorRules.depthPast(p, previous.x, previous.z)
                    if ((!inside && before <= 0f && depth > 0f) ||
                        (inside && before >= 0f && depth < 0f)) {
                        passedOpening = BubbleDoorRules.crossesOpening(p, previous, head)
                    }
                }
                lastHead = head
                if ((!inside && depth < 0f) || (inside && depth > 0f)) passedOpening = false
                val now = BubbleDoorRules.inside(inside, depth)
                if (passedOpening && now != inside) {
                    passedOpening = false
                    inside = now
                    setInside(now)
                    stage = if (now) Stage.Inside else Stage.Open
                    Log.i(TAG, if (now) "Walked into ${current.nameEn}" else "Walked back into the room")
                    onChanged()
                }
            }
            else -> Unit
        }
    }

    fun wishDestination(eye: V3, gaze: V3, occupied: List<Point3>): Point3? {
        val origin = wishRoomPosition(Point3(0f,0f,0f)) ?: return null
        val forward = V3(gaze.x,0f,gaze.z).normalized()
        val rng = kotlin.random.Random.Default
        repeat(128) {
            val angle = rng.nextFloat()*6.283185f
            val direction = V3(kotlin.math.sin(angle),0f,kotlin.math.cos(angle))
            if ((direction dot forward) > .8660254f) return@repeat
            val radius = .8f+rng.nextFloat()*.8f
            val candidate = wishPosition(Point3(origin.x+direction.x*radius,eye.y+.3f+rng.nextFloat()*.5f,
                origin.z+direction.z*radius)) ?: return null
            if (occupied.none {
                V3(it.x,it.y,it.z).distance(V3(candidate.x,candidate.y,candidate.z)) < .35f
            }) return candidate
        }
        return null
    }

    fun wishPosition(point: Point3): Point3? {
        val world = worldModel ?: return null
        val local = world.convertPositionFrom(Vector3(point.x, point.y, point.z), holder)
        // Store in Unity's handedness so the journal file keeps its existing schema.
        return Point3(local.x, local.y, -local.z)
    }

    fun wishRoomPosition(point: Point3): Vector3? {
        val world = worldModel ?: return null
        return holder.convertPositionFrom(Vector3(point.x, point.y, -point.z), world)
    }

    val facingYaw: Float get() = pose?.yaw ?: 0f

    fun clear() {
        disposed = true
        worldLoadVersion++
        discardWorld()
        listOf(portal, portalWorld, doorRoot, droplet).forEach { it.destroy() }
    }

    private fun discardWorld() {
        previewMotion = null
        motion = null
        preview?.destroy()
        preview = null
        worldModel?.destroy()
        worldModel = null
    }

    private fun setOpen(k: Float) {
        val s = k.coerceAtLeast(HIDDEN)
        doorRoot.transform().setScaleVector(Vector3(s))
        portal.transform().setScaleVector(Vector3(s, s, 1f))
    }

    /** Inside, the world leaves the portal and surrounds the viewer; outside, it is seen only through the door. */
    private fun setInside(on: Boolean) {
        val model = worldModel ?: return
        model.enabled = on
        preview?.enabled = !on
        portal.enabled = !on
    }

    private fun loadWorld(world: BubbleWorld) {
        val version = ++worldLoadVersion
        discardWorld()
        scope.launch {
            val model = loadModel(world.model) ?: return@launch
            if (disposed || version != worldLoadVersion || world != current) {
                model.destroy()
                return@launch
            }
            val p = pose ?: return@launch
            val (x, y, z) = BubbleDoorRules.worldOrigin(p, floorY, eyeHeights[world] ?: 1.3f)
            model.transform()
                .setPosition(Vector3(x, y, z))
                .setEulerAngles(EulerAngles(0f, p.yaw, 0f))
            // A portal child keeps its portal render mask on this runtime. Keep the surrounding
            // world in the main scene from birth and give the portal its own mesh-sharing clone.
            val outside = model.clone(Entity.CloneOptions(true,true))
            holder.addChild(model)
            model.enabled = inside
            outside?.let {
                portalWorld.addChild(it)
                it.enabled = !inside
                previewMotion = CloudMotion(it,current in listOf(BubbleWorld.Candy,BubbleWorld.Mint))
            }
            preview = outside
            worldModel = model
            motion = CloudMotion(model, current in listOf(BubbleWorld.Candy,BubbleWorld.Mint))
            val bounds = model.getVisualBounds(holder)
            Log.i(TAG, "${world.nameEn} loaded at ($x, $y, $z), bounds centre ${bounds.center.x},${bounds.center.y},${bounds.center.z} size ${bounds.size.x},${bounds.size.y},${bounds.size.z}, children ${model.getChildren().size}")
        }
    }

    private companion object {
        const val TAG = "MoodiumDoor"
        const val HIDDEN = 0.0001f
    }
}
