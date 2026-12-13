package com.moodium.squeeze

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moodium.MoodiumPrefs
import com.moodium.calibration.TablePlaneSelector
import com.moodium.calibration.ViewerPose
import com.moodium.domain.CandyEnergy
import com.moodium.domain.JourneyStage
import com.moodium.domain.Mood
import com.moodium.domain.World
import com.moodium.domain.WorldJourney
import com.moodium.calibration.Point3
import com.moodium.rescue.CompanionHand
import com.moodium.rescue.PalmCompanion
import com.moodium.rescue.MoodiRescue
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.res.painterResource
import com.moodium.audio.AssetAudio
import com.moodium.audio.BreathAudio
import com.moodium.bubble.BubbleEntryRules
import com.moodium.bubble.BubbleNarrator
import com.moodium.wish.Wish
import com.moodium.wish.WishButton
import com.moodium.wish.WishEditor
import com.moodium.wish.WishJournal
import com.moodium.wish.WishPendant
import com.moodium.wish.WishStore
import com.moodium.wish.wishFolder
import com.moodium.guide.HelpGuideState
import com.moodium.guide.HelpGuideCard
import androidx.compose.ui.Alignment
import com.moodium.bubble.BubbleDoor
import com.moodium.bubble.HandWake
import com.moodium.bubble.CatchFall
import com.moodium.bubble.BubbleDoorRules
import com.moodium.bubble.BubbleWorld
import com.moodium.room.AmbientCandies
import com.moodium.room.HandTips
import com.moodium.room.NatureVines
import com.moodium.room.WalkGuide
import com.moodium.room.CandyShell
import com.moodium.room.RoomSurface
import com.moodium.room.Tri
import com.moodium.room.V3
import com.moodium.spatial.loadRoomSurface
import com.moodium.room.NatureLeaves
import com.moodium.room.RoomGrowth
import com.moodium.room.SqueezeRewards
import com.moodium.room.RoomSounds
import com.moodium.voice.MoodiVoice
import com.moodium.spatial.PERMISSION_HAND_TRACKING
import com.moodium.spatial.hasPermission
import com.moodium.spatial.loadFloorHeight
import com.moodium.spatial.loadTableCandidates
import com.moodium.spatial.readViewer
import com.moodium.world.trackSticker
import com.moodium.world.StickerPose
import com.moodium.world.bagRotation
import com.moodium.world.rotateStickerVector
import androidx.lifecycle.repeatOnLifecycle
import com.moodium.spatial.requestSpatialPermissions
import com.moodium.spatial.transform
import com.moodium.spatial.viewerPose
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.sample.welcomespace.ui.room.IblViewModel
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.sqrt

private const val MAX_WISH_PENDANTS = 40
private const val TAG = "MoodiumSqueeze"
private const val TABLE_WAIT_SECONDS = 3f
private const val RING_ABOVE_BAG = 0.16f
private const val PUCK_GAP = 0.13f
private const val TAP_SOURCE = 100
/** Unity puts the disc 5 mm into the soft's top and draws it over everything; PICO depth-tests, so it sits just above. */
private const val DISC_ABOVE_BAG = 0.003f

/** Unity's default calibration frame: 40 × 25 cm. */
const val BAG_WIDTH = 0.40f
const val BAG_DEPTH = 0.25f

class SqueezeSceneViewModel : ViewModel() {
    private var bundle: AssetBundle? = null
    private var bubbleBundle: AssetBundle? = null
    private val bundleLoad: Deferred<AssetBundle?> = viewModelScope.async {
        try {
            AssetBundle.load("asset://moodium-models.bundle").also { bundle = it }
        } catch (error: Exception) {
            Log.e(TAG, "Unable to load the bag bundle", error)
            null
        }
    }

    suspend fun loadMoodi(): Entity? = bundleLoad.await()?.loadModel("Moodi_Rigged")

    suspend fun loadModel(name: String): Entity? = try {
        if (name.startsWith("Bubble")) {
            val loaded = bubbleBundle ?: AssetBundle.load("asset://bubbles.bundle").also { bubbleBundle = it }
            loaded.loadModel(name)
        } else bundleLoad.await()?.loadModel(name)
    } catch (error: Exception) {
        Log.e(TAG, "Unable to load $name", error)
        null
    }

    suspend fun loadSoft(world: World): Entity? =
        bundleLoad.await()?.loadModel(if (world == World.Nature) "NatureSoft" else "CandySoft")

    override fun onCleared() {
        bundle?.takeIf { it.valid }?.close()
        bundle = null
        bubbleBundle?.close()
        bubbleBundle = null
    }
}

/** Scales the bag the way Unity's CalibratedSensoryBagPresentation does and returns its top height. */
private fun fitSoft(soft: Entity, holder: Entity, width: Float, depth: Float): Float {
    holder.addChild(soft)
    val size = soft.getVisualBounds(holder).size
    val widthScale = width / maxOf(0.0001f, size.x)
    val depthScale = depth / maxOf(0.0001f, size.z)
    val thicknessScale = sqrt(maxOf(0.0001f, widthScale * depthScale))
    soft.transform().setScaleVector(Vector3(widthScale, thicknessScale, depthScale))
    val bounds = soft.getVisualBounds(holder)
    soft.transform().setPosition(Vector3(-bounds.center.x, -bounds.min.y, -bounds.center.z))
    return soft.getVisualBounds(holder).max.y
}

/** Finds a table in front of the viewer for up to three seconds, then falls back like TableAnchorFinder. */
internal suspend fun findTable(space: Entity, viewer: ViewerPose): com.moodium.calibration.Point3 {
    val started = SystemClock.uptimeMillis()
    while ((SystemClock.uptimeMillis() - started) / 1000f < TABLE_WAIT_SECONDS) {
        TablePlaneSelector.select(loadTableCandidates(space), viewer)?.let {
            Log.i(TAG, "Table found at (${it.x}, ${it.y}, ${it.z})")
            return TablePlaneSelector.anchor(it)
        }
        delay(250)
    }
    Log.i(TAG, "No table found; using the fallback in front of the viewer")
    return TablePlaneSelector.anchor(TablePlaneSelector.fallback(viewer))
}

private fun seconds(): Double = SystemClock.uptimeMillis() / 1000.0

@Composable
fun SqueezeScene(
    calibration: com.moodium.calibration.BagCalibration? = null,
    world: World,
    english: Boolean,
    mood: Mood?,
    onStage: (Int) -> Unit,
    onSqueeze: () -> Unit,
    onExit: () -> Unit,
    model: SqueezeSceneViewModel = viewModel(),
    lighting: IblViewModel = viewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bagWidth = calibration?.width ?: BAG_WIDTH
    val bagDepth = calibration?.depth ?: BAG_DEPTH
    val music = remember { AssetAudio(context) }
    val wishAudio = remember { AssetAudio(context) }
    val writingAudio = remember { AssetAudio(context) }
    val catchAudio = remember { AssetAudio(context) }
    var walk by remember { mutableStateOf<WalkGuide?>(null) }
    var shell by remember { mutableStateOf<CandyShell?>(null) }
    var handWake by remember { mutableStateOf<HandWake?>(null) }
    var catchFall by remember { mutableStateOf<CatchFall?>(null) }
    val wishFlights = remember { mutableMapOf<String, Pair<Float, Vector3>>() }
    val wishStore = remember { WishStore(context) }
    var wishEditorOpen by remember { mutableStateOf(false) }
    var bubbleWishes by remember { mutableStateOf<List<Wish>>(emptyList()) }
    var nearbyWishes by remember { mutableStateOf<List<Wish>>(emptyList()) }
    val pendantModels = remember { mutableMapOf<Int,Entity>() }
    var chimeTemplate by remember { mutableStateOf<Entity?>(null) }
    val blankChime = remember { Entity() }
    val nextWishSort = remember { floatArrayOf(0f) }
    val wishControls = remember { Entity() }
    var wishYaw by remember { mutableFloatStateOf(0f) }
    val wishPendants = remember { List(MAX_WISH_PENDANTS) { Entity() } }
    fun ringWish() {
        val family = if (world == World.Candy) "candy" else "nature"
        wishAudio.play("wish/chime_ring_${family}_${kotlin.random.Random.nextInt(3)}.wav", 0.6f)
    }
    val breathAudio = remember { BreathAudio(context, scope) }
    val narrator = remember { BubbleNarrator(context, scope, english) }
    val help = remember { HelpGuideState() }
    var helpVersion by remember { mutableIntStateOf(0) }
    var exploreHintAt by remember { mutableFloatStateOf(-100f) }
    var helpPulseAt by remember { mutableFloatStateOf(-100f) }
    val prefs = remember { MoodiumPrefs(context) }
    val energy = remember { CandyEnergy() }
    val voice = remember { MoodiVoice(context) { english } }
    val roomSounds = remember(world) { RoomSounds(context, world) }
    var palmCompanion by remember { mutableStateOf<PalmCompanion?>(null) }
    var rescue by remember { mutableStateOf<MoodiRescue?>(null) }
    var rewards by remember { mutableStateOf<SqueezeRewards?>(null) }
    var showering by remember { mutableStateOf(false) }
    var room by remember { mutableStateOf<RoomGrowth?>(null) }
    var leaves by remember { mutableStateOf<NatureLeaves?>(null) }
    var candies by remember { mutableStateOf<AmbientCandies?>(null) }
    var viewerNow by remember { mutableStateOf<ViewerPose?>(null) }
    var vines by remember { mutableStateOf<NatureVines?>(null) }
    var door by remember { mutableStateOf<BubbleDoor?>(null) }
    var doorVersion by remember { mutableIntStateOf(0) }
    var eyeNow by remember { mutableStateOf(V3(0f, 1.6f, 0f)) }
    var gazeNow by remember { mutableStateOf(V3(0f, 0f, -1f)) }
    val debuggable = remember { context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    val roomRoot = remember { Entity() }
    // Effects have no attachment panels; the portal stays outside this hideable subtree.
    val environmentRoot = remember { Entity() }
    var jelly by remember { mutableStateOf<JellyDome?>(null) }
    var discSpread by remember { mutableFloatStateOf(1f) }
    var discAlpha by remember { mutableFloatStateOf(1f) }
    val session = remember {
        SqueezeSession(energy, mood, pace = { prefs.paceMultiplier }).apply {
            onStageReached = { stage ->
                onStage(stage)
                rescue?.notifyStage(stage)
            }
            onPinch = {
                onSqueeze()
                rescue?.notifyPinch()
                jelly?.press()
                rewards?.burst()
            }
            onReleased = { jelly?.release() }
            onBreathInhale = breathAudio::inhale
            onBreathExhale = breathAudio::exhale
        }
    }
    val light = remember(lighting) { lighting.entity() }
    val anchor = remember { Entity() }
    var trackedHead by remember { mutableStateOf<Pair<Vector3, Quat>?>(null) }
    var trackedBagCentre by remember { mutableStateOf<Vector3?>(null) }
    var trackedBagTop by remember { mutableStateOf<Point3?>(null) }
    val handContact = remember { HandContactDetector(SqueezeSensitivity.profile(prefs.squeezeSensitivity), bagWidth, bagDepth) }

    var progress by remember { mutableFloatStateOf(0f) }
    var mode by remember { mutableStateOf(session.mode) }
    var ringAlpha by remember { mutableFloatStateOf(1f) }
    var clock by remember { mutableFloatStateOf(0f) }
    var bagTop by remember { mutableFloatStateOf(0.09f) }
    var placed by remember { mutableStateOf(false) }
    val journey = remember { WorldJourney().apply { begin() } }
    val shownAt = remember { seconds() }
    var lastExit by remember { mutableStateOf(Double.NEGATIVE_INFINITY) }

    DisposableEffect(Unit) {
        context.requestSpatialPermissions()
        session.begin(seconds())
        music.play("music/${if (world == World.Candy) "candy" else "nature"}.mp3", 0.35f, loop = true)
        onDispose {
            session.stop(seconds())
            catchFall?.clear()
            chimeTemplate?.destroy()
            handWake?.clear()
            rescue?.stop()
            rewards?.clear()
            room?.clear()
            leaves?.clear()
            candies?.clear()
            vines?.clear()
            door?.clear()
            narrator.release()
            breathAudio.stop()
            music.stop()
            wishAudio.stop()
            catchAudio.stop()
            voice.release()
            roomSounds.release()
            lighting.destroyEntity()
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                handWake?.stop()
                music.pause()
                wishAudio.stop()
                writingAudio.stop()
                catchAudio.stop()
                narrator.leave(immediate = true)
                breathAudio.stop()
                voice.stop()
            } else if (event == Lifecycle.Event.ON_START) {
                music.resume()
                door?.takeIf { it.stage == BubbleDoor.Stage.Inside }?.let { narrator.enter(it.current) }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(session) {
        var lastPress = 0f
        var fullAt = -1f
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = (now - last) / 1_000_000_000f
            last = now
            clock += delta
            session.tick(seconds(), if (world == World.Candy && music.playing) music.musicSeconds else null)
            breathAudio.tick(delta, voice.isSpeaking || voice.hasPending || narrator.speaking)
            if (session.mode != SqueezeMode.Breath && mode == SqueezeMode.Breath) breathAudio.stop()
            val value = energy.normalized
            if (value > progress) lastPress = clock
            if (value >= 1f && fullAt < 0f) fullAt = clock
            progress = value
            val helpState = help.open to help.exploreUnlocked
            help.tick(value, clock)
            if (!helpState.second && help.exploreUnlocked && journey.stage != JourneyStage.Bubble) {
                exploreHintAt = clock
                helpPulseAt = clock
            }
            if (helpState != (help.open to help.exploreUnlocked)) helpVersion++
            rescue?.notifyProgress(value)
            shell?.progress(value)
            room?.setProgress(value)
            viewerNow?.takeIf { journey.stage != JourneyStage.Bubble }?.let { viewer ->
                leaves?.setProgress(value)
                leaves?.tick(delta, viewer)
                candies?.setProgress(value, viewer)
                candies?.tick(delta)
                rewards?.tick(delta, viewer.position, value)
            }
            val insideDoor = door?.takeIf { it.stage == BubbleDoor.Stage.Inside }
            catchFall?.tick(insideDoor?.current, delta.coerceAtMost(.1f), clock, eyeNow)
            if (insideDoor != null) {
                if (clock >= nextWishSort[0]) {
                    nextWishSort[0] = clock + 2f
                    val local = insideDoor.wishPosition(Point3(eyeNow.x,eyeNow.y,eyeNow.z))
                    if (local != null) nearbyWishes = bubbleWishes.sortedBy { wish ->
                        if (wish.id in wishFlights) -1f else {
                            val p = wish.position
                            V3(p.x-local.x,p.y-local.y,p.z-local.z).length
                        }
                    }.take(MAX_WISH_PENDANTS)
                }
                for ((index, wish) in nearbyWishes.withIndex()) {
                    val flight = wishFlights[wish.id] ?: continue
                    val target = insideDoor.wishRoomPosition(wish.position) ?: continue
                    val elapsed = clock - flight.first
                    val t = (elapsed / 2.6f).coerceIn(0f, 1f)
                    val ease = t * t * (3f - 2f * t)
                    val start = flight.second
                    wishPendants[index].transform().setPosition(Vector3(
                        start.x + (target.x - start.x) * ease, start.y + (target.y - start.y) * ease,
                        start.z + (target.z - start.z) * ease)).setEulerAngles(EulerAngles(0f,
                            insideDoor.facingYaw - wish.yaw, if (t < 1f) kotlin.math.sin(elapsed * 5f) * 4f else 0f))
                    if (t >= 1f) { wishFlights.remove(wish.id); ringWish(); voice.say("B6") }
                }
            } else wishFlights.clear()
            if (journey.stage == JourneyStage.Explore) palmCompanion?.let { companion ->
                val head = anchor.convertPositionFrom(Vector3(eyeNow.x,eyeNow.y,eyeNow.z),roomRoot)
                val look = anchor.convertPositionFrom(Vector3(eyeNow.x+gazeNow.x,eyeNow.y+gazeNow.y,eyeNow.z+gazeNow.z),roomRoot)
                val waypoint = walk?.tick(eyeNow,gazeNow,delta,clock)?.let { point ->
                    anchor.convertPositionFrom(Vector3(point.x,point.y,point.z),roomRoot).let { V3(it.x,it.y,it.z) }
                }
                companion.follow(V3(head.x,head.y,head.z), V3(look.x-head.x,look.y-head.y,look.z-head.z), delta, clock, waypoint)
            }
            rescue?.tick()
            if (journey.stage != JourneyStage.Bubble) vines?.tick(delta)
            door?.tick(delta, eyeNow.x, eyeNow.y, eyeNow.z)
            jelly?.let {
                it.tick(delta, clock)
                discSpread = it.lastSpread
                discAlpha = it.discAlpha
            }
            mode = session.mode
            val target = EnergyRingLayout.alphaTarget(if (fullAt >= 0f) clock - fullAt else -1f, clock - lastPress)
            val speed = if (target < 1f) 0.6f else 0.2f
            ringAlpha += (target - ringAlpha).coerceIn(-delta / speed, delta / speed)
        }
    }

    LaunchedEffect(placed) {
        if (!placed) return@LaunchedEffect
        val provider = HMDTrackingProvider()
        provider.start()
        try {
            provider.dataFlow.collect { data ->
                val head = roomRoot.convertPositionFrom(data.hmdPose.position, null)
                val rotation = roomRoot.convertRotationFrom(data.hmdPose.rotation, null)
                trackedHead = head to rotation
                val pose = viewerPose(head, rotation)
                viewerNow = pose
                roomSounds.viewer = pose
                eyeNow = V3(head.x, head.y, head.z)
                gazeNow = V3(
                    -2f * (rotation.x * rotation.z + rotation.w * rotation.y),
                    -2f * (rotation.y * rotation.z - rotation.w * rotation.x),
                    -(1f - 2f * (rotation.x * rotation.x + rotation.y * rotation.y)),
                ).normalized()
                if (journey.stage != JourneyStage.Bubble) room?.viewerMoved(pose)
            }
        } finally {
            provider.stop()
        }
    }

    LaunchedEffect(placed) {
        if (!placed) return@LaunchedEffect
        // The permission dialog can outlast table placement on the first visit.
        while (!context.hasPermission(PERMISSION_HAND_TRACKING)) delay(250)
        val provider = HandTrackingProvider()
        provider.start()
        try {
            val bubblePinch = BooleanArray(2)
            var previous = seconds()
            provider.dataFlow.collect { data ->
                val now = seconds()
                val dt = (now - previous).toFloat().coerceIn(.001f, .1f)
                previous = now
                door?.takeIf { it.stage == BubbleDoor.Stage.Open }?.hands(
                    data.left?.let { roomRoot.localJoints(it).tips() },
                    data.right?.let { roomRoot.localJoints(it).tips() }, eyeNow)
                if (journey.stage == JourneyStage.Explore) {
                    palmCompanion?.let { companion ->
                        val head = anchor.convertPositionFrom(Vector3(eyeNow.x, eyeNow.y, eyeNow.z), roomRoot)
                        companion.update(listOf(data.left?.let { anchor.localJoints(it).companionHand(false) },
                            data.right?.let { anchor.localJoints(it).companionHand(true) }), V3(head.x,head.y,head.z), dt)
                    }
                }
                if (journey.stage == JourneyStage.Bubble) {
                    listOf(data.left, data.right).forEachIndexed { index, hand ->
                        val joints = hand?.let { roomRoot.localJoints(it) }
                        val p = joints?.get(HandJoint.Index.PALM)
                        val tips = joints?.tips()
                        val pinch = tips != null && tips.thumb.distance(tips.index) < .035f
                        if (pinch && !bubblePinch[index] && !wishEditorOpen && tips != null) {
                            val nearChime = bubbleWishes.take(MAX_WISH_PENDANTS).any { wish ->
                                door?.wishRoomPosition(wish.position)?.let { w ->
                                    V3(w.x,w.y-.08f,w.z).distance(tips.index)<.18f
                                } == true
                            }
                            if (!nearChime && door?.ripple() == true) {
                                val family = if (world == World.Candy) "candy" else "nature"
                                catchAudio.play("bubble/ripple_$family.wav",.6f)
                            }
                        }
                        bubblePinch[index] = pinch
                        handWake?.update(index, p?.let { V3(it.x,it.y,it.z) }, eyeNow, gazeNow,
                            door.takeUnless { wishEditorOpen }, dt)
                    }
                    catchFall?.palms?.let { palms ->
                        palms[0] = data.left?.let { roomRoot.localJoints(it).companionHand(false)?.takeIf { it.up > .6f }?.palm }
                        palms[1] = data.right?.let { roomRoot.localJoints(it).companionHand(true)?.takeIf { it.up > .6f }?.palm }
                    }
                }
                if (journey.stage != JourneyStage.Bubble) bubblePinch.fill(false)
                if (journey.stage != JourneyStage.Bubble) vines?.hands(
                    left = data.left?.let { pose -> roomRoot.localJoints(pose).tips() },
                    right = data.right?.let { pose -> roomRoot.localJoints(pose).tips() },
                    eye = eyeNow,
                    gaze = gazeNow,
                )
                if (world == World.Candy && journey.stage != JourneyStage.Bubble) {
                    val fingers = listOfNotNull(data.left, data.right).flatMap { hand ->
                        val joints = roomRoot.localJoints(hand)
                        listOf(HandJoint.Index.INDEX_TIP, HandJoint.Index.THUMB_TIP, HandJoint.Index.MIDDLE_TIP)
                            .mapNotNull { joints[it]?.let { p -> V3(p.x,p.y,p.z) } }
                    }
                    room?.touchHouses(fingers)
                }
                if (journey.stage != JourneyStage.Bubble) rewards?.hands(
                    data.left?.let { roomRoot.localJoints(it).tips() },
                    data.right?.let { roomRoot.localJoints(it).tips() },
                )
                // As Unity's OnCapsulePinched: no squeezing while the viewer is in the bubble world.
                if (journey.stage != JourneyStage.Bubble) handContact.update(
                    left = data.left?.let { pose -> anchor.localJoints(pose) },
                    right = data.right?.let { pose -> anchor.localJoints(pose) },
                    top = bagTop,
                    now = SystemClock.uptimeMillis() / 1000f,
                    session = session,
                    time = seconds(),
                )
            }
        } finally {
            provider.stop()
        }
    }

    LaunchedEffect(placed, world, lifecycle) {
        if (!placed || !prefs.hasBag ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var consecutive = 0
            try {
                trackSticker(context, world) { pose ->
                    val head = trackedHead
                    if (pose == null || head == null) {
                        consecutive = 0
                    } else if (++consecutive >= 3) {
                        val (eye, rotation) = head
                        val relative = rotateStickerVector(rotation, pose.centre)
                        val right = rotateStickerVector(rotation, pose.right)
                        val down = rotateStickerVector(rotation, pose.down)
                        val orientation = StickerPose(relative, right, down).bagRotation()
                        val below = rotateStickerVector(orientation, Vector3(0f, -bagTop, 0f))
                        val centre = Vector3(eye.x + relative.x + below.x,
                            eye.y + relative.y + below.y, eye.z + relative.z + below.z)
                        trackedBagCentre = centre
                        trackedBagTop = Point3(eye.x + relative.x, eye.y + relative.y, eye.z + relative.z)
                        anchor.transform().setPosition(centre).setQuaternion(orientation)
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Physical bag sticker tracking unavailable", error)
            }
        }
    }

    // Read doorVersion so the door's panels recompose whenever its stage changes.
    val doorStage = door?.stage.also { doorVersion }
    val inBubble = doorStage == BubbleDoor.Stage.Inside
    SpatialView(
        initial = { content, attachments ->
            content.addEntity(light.await())
            content.addEntity(anchor)
            content.addEntity(roomRoot)
            roomRoot.addChild(environmentRoot)
            val viewer = readViewer(anchor.getParent())
            val table = calibration?.centre ?: findTable(anchor.getParent() ?: anchor, viewer)
            anchor.transform()
                .setPosition(Vector3(table.x, table.y, table.z))
                .setEulerAngles(
                    EulerAngles(0f, calibration?.yaw ?: Math.toDegrees(atan2(-viewer.forwardX, -viewer.forwardZ).toDouble()).toFloat(), 0f),
                )
            model.loadSoft(world)?.let { soft ->
                val holder = Entity()
                anchor.addChild(holder)
                bagTop = fitSoft(soft, holder, bagWidth, bagDepth)
            }
            attachments.entity("ring")?.let {
                it.transform().setPosition(Vector3(0f, bagTop + RING_ABOVE_BAG, 0f))
                anchor.addChild(it)
            }
            attachments.entity("pucks")?.let {
                it.transform()
                    .setPosition(Vector3(0f, 0.003f, -(bagDepth * 0.5f + PUCK_GAP)))
                    .setEulerAngles(EulerAngles(-90f, 0f, 0f))
                anchor.addChild(it)
            }
            attachments.entity("help")?.let {
                val half = 0.30f * 660f / 520f * 0.5f
                val tilt = Math.toRadians(12.0)
                it.transform()
                    .setPosition(Vector3(0.17f, 0.02f + half * kotlin.math.cos(tilt).toFloat(),
                        -(bagDepth * 0.5f + PUCK_GAP + 0.10f) - half * kotlin.math.sin(tilt).toFloat()))
                    .setEulerAngles(EulerAngles(-12f, 0f, 0f))
                anchor.addChild(it)
            }
            attachments.entity("exploreHint")?.let {
                it.transform().setPosition(Vector3(0.04f, 0.032f, -(bagDepth * 0.5f + PUCK_GAP)))
                    .setEulerAngles(EulerAngles(-15f, 0f, 0f))
                anchor.addChild(it)
            }
            val discY = bagTop + DISC_ABOVE_BAG
            val disc = attachments.entity("video")?.also {
                it.transform()
                    .setPosition(Vector3(0f, discY, 0f))
                    .setEulerAngles(EulerAngles(-90f, 0f, 0f))
                anchor.addChild(it)
            }
            val dome = model.loadModel(SqueezeVideoRules.dome(world))?.also {
                val holder = Entity()
                anchor.addChild(holder)
                holder.addChild(it)
                holder.transform().setPosition(Vector3(0f, discY, 0f))
            }
            jelly = JellyDome(dome?.getParent(), disc, discY, discY)
            attachments.entity("vinetest")?.let {
                it.transform().setPosition(Vector3(bagWidth * 0.5f + 0.05f, 0.01f, 0f))
                anchor.addChild(it)
            }
            attachments.entity("dock")?.let {
                val dock = WorldDockRules.position(
                    Point3(table.x, table.y + bagTop * 0.5f, table.z), bagWidth * 0.5f, viewer.forwardX, viewer.forwardZ,
                )
                val q = WorldDockRules.facing(dock, viewer.position)
                it.transform()
                    .setPosition(Vector3(dock.x, dock.y - WorldDockRules.PITCH * 0.5f, dock.z))
                    .setQuaternion(Quat(q[0], q[1], q[2], q[3]))
                roomRoot.addChild(it)
            }
            attachments.entity("shower")?.let {
                val dock = WorldDockRules.position(Point3(table.x, table.y + bagTop * 0.5f, table.z),
                    bagWidth * 0.5f, viewer.forwardX, viewer.forwardZ)
                val q = WorldDockRules.facing(dock, viewer.position)
                it.transform().setPosition(Vector3(dock.x, dock.y + WorldDockRules.PITCH * 0.5f, dock.z))
                    .setQuaternion(Quat(q[0],q[1],q[2],q[3]))
                roomRoot.addChild(it)
            }
            attachments.entity("pad")?.let {
                it.transform()
                    .setPosition(Vector3(0f, bagTop + 0.004f, 0f))
                    .setEulerAngles(EulerAngles(-90f, 0f, 0f))
                anchor.addChild(it)
            }
            val floorY = loadFloorHeight(roomRoot.getParent()) ?: 0f
            viewerNow = viewer
            if (world == World.Nature) {
                leaves = NatureLeaves(scope, environmentRoot, floorY, model::loadModel)
                val bagCentre = V3(table.x, table.y, table.z)
                vines = NatureVines(
                    scope = scope,
                    root = environmentRoot,
                    bag = bagCentre,
                    loadModel = model::loadModel,
                    loadSurface = {
                        val room = loadRoomSurface(roomRoot.getParent())
                        // Debug builds on the emulator have no scanned room: stand in a wall and the table.
                        if (room.isEmpty && debuggable) RoomSurface(standInRoom(viewer, bagCentre, floorY)) else room
                    },
                    sounds = roomSounds,
                    say = voice::say,
                    voiceBusy = { voice.isSpeaking || voice.hasPending },
                )
            } else {
                scope.launch {
                    val origin = V3(table.x, table.y, table.z)
                    while (shell == null) {
                        val surface = loadRoomSurface(roomRoot.getParent())
                        if (!surface.isEmpty) shell = CandyShell(environmentRoot, surface, origin)
                        else delay(5000)
                    }
                }
                candies = AmbientCandies(scope, environmentRoot, floorY, Point3(table.x, table.y, table.z), { bagTop }, model::loadModel)
            }
            rewards = SqueezeRewards(scope, environmentRoot, world, Point3(table.x,table.y,table.z),
                bagTop, floorY, viewer.forwardX, viewer.forwardZ, model::loadModel, bagWidth*.5f,
                onTouch = { at -> roomSounds.playTouch(at) },
                burstOrigin = { trackedBagTop ?: Point3(table.x, table.y + bagTop, table.z) })
            val bubbleDoor = BubbleDoor(scope, roomRoot, world, floorY, model::loadModel,
                firstWorld = BubbleEntryRules.first(world, mood)) {
                doorVersion++
                // Squeezing pauses inside the bubble world and goes on back in the room.
                val inside = door?.stage == BubbleDoor.Stage.Inside
                if (inside && journey.stage != JourneyStage.Bubble) {
                    rewards?.suspendFrost()
                    palmCompanion?.reset()
                    nearbyWishes = emptyList()
                    nextWishSort[0] = 0f
                    journey.enterBubble()
                    help.close()
                    helpVersion++
                    voice.stop()
                    breathAudio.stop()
                    door?.let { activeDoor ->
                        narrator.enter(activeDoor.current)
                        bubbleWishes = runCatching { wishStore.load() }.getOrDefault(emptyList())
                            .filter { it.folder == activeDoor.current.wishFolder }
                    }
                    val gaze = viewerNow ?: viewer
                    val forwardX = gaze.forwardX
                    val forwardZ = gaze.forwardZ
                    wishYaw = Math.toDegrees(atan2(-forwardX, -forwardZ).toDouble()).toFloat()
                    wishControls.transform()
                        .setPosition(Vector3(eyeNow.x + forwardX * 0.83f, eyeNow.y - 0.07f,
                            eyeNow.z + forwardZ * 0.83f))
                        .setEulerAngles(EulerAngles(0f, wishYaw, 0f))
                } else if (!inside && journey.stage == JourneyStage.Bubble) {
                    nearbyWishes = emptyList()
                    journey.returned()
                    handWake?.stop()
                    narrator.leave()
                    wishEditorOpen = false
                    wishAudio.stop()
                writingAudio.stop()
                catchAudio.stop()
                }
                environmentRoot.enabled = !inside
                // PICO cannot restore panels under a disabled parent: scale the bag subtree instead.
                anchor.transform().setScaleVector(Vector3(if (inside) 0.0001f else 1f))
            }
            door = bubbleDoor
            fun hang(id: String, parent: Entity, x: Float, y: Float, z: Float) {
                attachments.entity(id)?.let {
                    it.transform().setPosition(Vector3(x, y, z))
                    parent.addChild(it)
                }
            }
            roomRoot.addChild(wishControls)
            hang("wish", wishControls, 0f, 0f, 0f)
            handWake = HandWake(context, roomRoot)
            val catchModels = listOf("Snowflake", "ChocoChip", "MintShard").mapNotNull { name ->
                model.loadModel(name)?.let { name to it }
            }.toMap()
            catchFall = CatchFall(roomRoot, catchModels) { path -> catchAudio.play(path, .5f) }
            chimeTemplate = model.loadModel(if (world == World.Candy) "WishChime_Candy" else "WishChime_Nature")
            wishControls.addChild(blankChime)
            blankChime.transform().setPosition(Vector3(0f,.18f,0f))
            chimeTemplate?.clone(Entity.CloneOptions(true,true))?.let { blankChime.addChild(it) }
            wishPendants.forEachIndexed { index, parent ->
                parent.transform().setScaleVector(Vector3(.0001f))
                roomRoot.addChild(parent)
                hang("wishPendant$index", parent, 0f, -.14f, .006f)
            }
            hang("droplet", bubbleDoor.droplet, 0f, 0f, 0.075f)
            hang("door_name", bubbleDoor.doorRoot, 0f, BubbleDoorRules.nameY(), 0.03f)
            hang("door_prev", bubbleDoor.doorRoot, BubbleDoorRules.arrowX(-1), 0f, 0.07f)
            hang("door_next", bubbleDoor.doorRoot, BubbleDoorRules.arrowX(1), 0f, 0.07f)
            BubbleDoorRules.closeOffset().let { (x, y) -> hang("door_close", bubbleDoor.doorRoot, x, y, 0.07f) }
            val growthRoot = Entity().also { environmentRoot.addChild(it) }
            room = RoomGrowth(
                scope = scope,
                world = world,
                root = growthRoot,
                viewer = viewer,
                floorY = floorY,
                loadModel = model::loadModel,
                onGrow = roomSounds::playGrow,
            )
            placed = true
            model.loadMoodi()?.let { moodi ->
                anchor.addChild(moodi)
                rescue = MoodiRescue(
                    scope = scope,
                    moodi = moodi,
                    dome = Vector3(0f, bagTop, 0f),
                    voice = voice,
                    now = { SystemClock.uptimeMillis() / 1000f },
                    onIntroFinished = {
                        if (prefs.consumeHelpFirstVisit(world)) helpPulseAt = maxOf(clock, 1.4f)
                    },
                    onRescued = { hover ->
                        scope.launch {
                            val surface = loadRoomSurface(roomRoot.getParent())
                            if (!surface.isEmpty) walk = WalkGuide(environmentRoot,floorY,surface,world == World.Candy)
                        }
                        palmCompanion = PalmCompanion(moodi, V3(hover.x,hover.y,hover.z)) { voice.say(it) }
                        Log.i(TAG, "Moodi rescued")
                        vines?.unlock()
                        journey.rescued()
                        scope.launch {
                            // CandyWorldManager.SummonBubbleAtEnergyFull: wait for Moodi to finish speaking.
                            val until = SystemClock.uptimeMillis() + (BubbleDoorRules.SUMMON_TIMEOUT * 1000).toLong()
                            while ((voice.isSpeaking || voice.hasPending) && SystemClock.uptimeMillis() < until) delay(100)
                            val forward = viewerNow ?: viewer
                            val origin = trackedBagCentre ?: Vector3(table.x, table.y, table.z)
                            door?.summon(origin.x, origin.y + bagTop * 0.5f, origin.z, forward.forwardX, forward.forwardZ)
                        }
                    },
                ).also { it.begin() }
            }
        },
        update = { _, _ ->
            val activeDoor = door
            blankChime.enabled = inBubble && !wishEditorOpen
            wishPendants.forEachIndexed { index, parent ->
                parent.transform().setScaleVector(Vector3(if (inBubble && index < nearbyWishes.size) 1f else .0001f))
            }
            if (inBubble && activeDoor != null) {
                nearbyWishes.forEachIndexed { index, wish ->
                    if (index !in pendantModels) chimeTemplate?.clone(Entity.CloneOptions(true,true))?.let { clone ->
                        pendantModels[index] = clone
                        wishPendants[index].addChild(clone)
                    }
                    if (wish.id !in wishFlights) activeDoor.wishRoomPosition(wish.position)?.let { position ->
                        wishPendants[index].transform().setPosition(position)
                            .setEulerAngles(EulerAngles(0f, activeDoor.facingYaw - wish.yaw, 0f))
                    }
                }
            }
        },
        attachments = {
            repeat(MAX_WISH_PENDANTS) { index ->
                AttachmentPanel(id = "wishPendant$index") {
                    if (inBubble && !wishEditorOpen) nearbyWishes.getOrNull(index)?.let { wish ->
                        key(wish.id) { WishPendant(wish, english, ::ringWish) }
                    }
                }
            }
            AttachmentPanel(id = "ring") { EnergyRing(progress, world, ringAlpha, clock) }
            AttachmentPanel(id = "pucks") {
                if (!inBubble) ModePuckRow(
                    world = world,
                    english = english,
                    current = mode,
                    recommended = session.recommended,
                    onMode = {
                        session.requestMode(it)
                        help.mode(session.mode)
                        helpVersion++
                    },
                    onHelp = { help.toggle(); helpVersion++ },
                    helpSelected = help.open,
                    helpNew = help.newContent,
                    helpPulseSeconds = clock - helpPulseAt,
                )
            }
            AttachmentPanel(id = "exploreHint") {
                val elapsed = clock - exploreHintAt
                if (placed && !inBubble && !help.open && elapsed in 0f..6f) {
                    val art = when {
                        world == World.Nature && english -> R.drawable.help_hint_explore_nature_en
                        world == World.Nature -> R.drawable.help_hint_explore_nature_cn
                        english -> R.drawable.help_hint_explore_candy_en
                        else -> R.drawable.help_hint_explore_candy_cn
                    }
                    val width = LocalPhysicalLengthConverter.current.lengthToDp(0.17f, LengthUnit.Meters)
                    val opacity = minOf(elapsed / 0.3f, (6f - elapsed) / 0.6f, 1f)
                    Image(painterResource(art), null,
                        Modifier.size(width, width * (150f / 1040f)).alpha(opacity))
                }
            }
            AttachmentPanel(id = "help") {
                Box(Modifier.size(
                    LocalPhysicalLengthConverter.current.lengthToDp(0.30f, LengthUnit.Meters),
                    LocalPhysicalLengthConverter.current.lengthToDp(0.30f * 660f / 520f, LengthUnit.Meters),
                ), contentAlignment = Alignment.BottomCenter) {
                    if (help.open && !inBubble) HelpGuideCard(world, english, help, helpVersion) { helpVersion++ }
                }
            }
            AttachmentPanel(id = "dock") {
                ExitKey(english, visible = placed && !inBubble, yielding = help.open) {
                    val now = seconds()
                    if (WorldDockRules.canPress(now - shownAt, now - lastExit)) {
                        lastExit = now
                        if (journey.requestExit()) onExit()
                    }
                }
            }
            AttachmentPanel(id = "shower") {
                ShowerKey(world, english, placed && !inBubble, progress >= 0.999f, showering, help.open) {
                    val now = seconds()
                    if (progress >= 0.999f && WorldDockRules.canPress(now - shownAt, now - lastExit)) {
                        lastExit = now
                        rewards?.toggleRain()
                        showering = rewards?.raining == true
                    }
                }
            }
            AttachmentPanel(id = "video") {
                if (jelly?.popped != true) {
                    SqueezeVideoDisc(
                        world = world,
                        progress = progress,
                        diameter = LocalPhysicalLengthConverter.current.lengthToDp(SqueezeVideoRules.VIDEO_DIAMETER, LengthUnit.Meters),
                        spread = discSpread,
                        alpha = discAlpha,
                        onFinished = {
                            Log.i(TAG, "Squeeze video finished; the jelly dome pops")
                            jelly?.pop()
                        },
                    )
                }
            }
            if (debuggable && world == World.Nature) {
                AttachmentPanel(id = "vinetest") {
                    // Emulator stand-in for look and pinch; invisible and only in debug builds.
                    Box(
                        Modifier
                            .size(LocalPhysicalLengthConverter.current.lengthToDp(0.02f, LengthUnit.Meters))
                            .semantics {
                                contentDescription = "Grow a vine where I look"
                                role = Role.Button
                                onClick {
                                    vines?.plantAtGaze(eyeNow, gazeNow)
                                    true
                                }
                            },
                    )
                }
            }
            AttachmentPanel(id = "wish") {
                if (inBubble) {
                    if (wishEditorOpen) {
                        val presets = remember(english) { wishStore.presets(english) }
                        WishEditor(english, presets, world == World.Candy, onWriting = { writing ->
                            if (writing) writingAudio.play("wish/chime_write_loop.wav", .25f, loop = true)
                            else writingAudio.stop()
                        }, onClose = { wishEditorOpen = false }) { ink, preset ->
                            val activeDoor = door ?: return@WishEditor false
                            val local = activeDoor.wishDestination(eyeNow,gazeNow,bubbleWishes.map { it.position })
                                ?: return@WishEditor false
                            runCatching {
                                wishStore.save(activeDoor.current, activeDoor.activeLayer, local,
                                    activeDoor.facingYaw - wishYaw, ink, preset)
                            }.onSuccess {
                                bubbleWishes = runCatching { wishStore.load() }.getOrDefault(emptyList())
                                    .filter { it.folder == activeDoor.current.wishFolder }
                                bubbleWishes.firstOrNull()?.let { wish ->
                                    wishFlights[wish.id] = clock to roomRoot.convertPositionFrom(Vector3(0f), wishControls)
                                }
                                nextWishSort[0] = 0f
                                wishEditorOpen = false
                                wishAudio.play("wish/chime_release.wav", 0.6f)
                            }.onFailure { Log.w(TAG, "Could not save wish", it) }.isSuccess
                        }
                    } else {
                        var showingChimes by remember { mutableStateOf(false) }
                        if (showingChimes) {
                            WishJournal(english, bubbleWishes, onClose = { showingChimes = false }) {
                                ringWish()
                            }
                        } else {
                            androidx.compose.foundation.layout.Column {
                                WishButton(if (english) "Make a wish" else "写下愿望") { wishEditorOpen = true }
                                if (bubbleWishes.isNotEmpty()) WishButton(if (english) "Wish chimes" else "许愿风铃") {
                                    showingChimes = true
                                }
                            }
                        }
                    }
                }
            }
            AttachmentPanel(id = "droplet") {
                if (doorStage == BubbleDoor.Stage.Parked) DoorControl(if (english) "Open the door" else "打开传送门", 0.14f, doorVersion) {
                    val v = viewerNow ?: return@DoorControl
                    door?.open(eyeNow.x, eyeNow.z, v.forwardX, v.forwardZ)
                }
            }
            AttachmentPanel(id = "door_name") {
                if (doorStage != null && doorStage != BubbleDoor.Stage.Parked && doorStage != BubbleDoor.Stage.Hidden) door?.let { d -> DoorName(d.current, english, doorVersion) }
            }
            AttachmentPanel(id = "door_prev") {
                if (doorStage == BubbleDoor.Stage.Open) DoorControl(if (english) "Previous world" else "上一个世界", 0.12f, doorVersion) { door?.switchWorld(-1) }
            }
            AttachmentPanel(id = "door_next") {
                if (doorStage == BubbleDoor.Stage.Open) DoorControl(if (english) "Next world" else "下一个世界", 0.12f, doorVersion) { door?.switchWorld(1) }
            }
            AttachmentPanel(id = "door_close") {
                if (doorStage == BubbleDoor.Stage.Open) DoorControl(if (english) "Close the door" else "关上传送门", 0.09f, doorVersion) { door?.close() }
            }
            AttachmentPanel(id = "pad") {
                if (!inBubble) SqueezePad(bagWidth, bagDepth,
                    label = if (english) "Squeeze the bag" else "挤压感官袋",
                    onPress = {
                        if (journey.stage != JourneyStage.Bubble) {
                            session.pinch(TAP_SOURCE, seconds())
                            session.held(TAP_SOURCE, seconds())
                        }
                    },
                    onRelease = { session.released(TAP_SOURCE, seconds()) },
                    onAccessibilityTap = {
                        session.pinch(TAP_SOURCE, seconds())
                        session.held(TAP_SOURCE, seconds())
                        scope.launch {
                            delay(200)
                            session.released(TAP_SOURCE, seconds())
                        }
                    },
                )
            }
        },
    )
}

/** Invisible touch surface over the bag: a pinch on it counts as a squeeze, holding it as holding the bag. */
@Composable
private fun SqueezePad(width: Float, depth: Float, label: String, onPress: () -> Unit, onRelease: () -> Unit, onAccessibilityTap: () -> Unit) {
    val converter = LocalPhysicalLengthConverter.current
    Box(
        Modifier
            .size(converter.lengthToDp(width, LengthUnit.Meters), converter.lengthToDp(depth, LengthUnit.Meters))
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onAccessibilityTap()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onPress()
                    waitForUpOrCancellation()
                    onRelease()
                }
            },
    )
}

/** An invisible press target over a chrome door part (the chrome itself is a 3D model). */
@Composable
private fun DoorControl(label: String, sizeMetres: Float, version: Int, onPress: () -> Unit) {
    val size = LocalPhysicalLengthConverter.current.lengthToDp(sizeMetres, LengthUnit.Meters)
    key(version) {
        Box(
            Modifier
                .size(size)
                .clickable(onClickLabel = label, role = Role.Button) { onPress() }
                .semantics { contentDescription = label },
        )
    }
}

/** The world's name sprite on top of the lip (choice_world_*). */
@Composable
private fun DoorName(world: BubbleWorld, english: Boolean, version: Int) {
    val context = LocalContext.current
    val converter = LocalPhysicalLengthConverter.current
    val id = remember(world, english, version) {
        context.resources.getIdentifier("${world.sprite}_${if (english) "en" else "zh"}", "drawable", context.packageName)
    }
    if (id != 0) {
        Image(
            painter = painterResource(id),
            contentDescription = if (english) world.nameEn else world.nameZh,
            modifier = Modifier.size(
                converter.lengthToDp(BubbleDoorRules.LABEL_WIDTH, LengthUnit.Meters),
                converter.lengthToDp(BubbleDoorRules.LABEL_HEIGHT, LengthUnit.Meters),
            ),
        )
    }
}

private fun Map<HandJoint.Index, Vector3>.tips(): HandTips? {
    val index = this[HandJoint.Index.INDEX_TIP] ?: return null
    val thumb = this[HandJoint.Index.THUMB_TIP] ?: return null
    return HandTips(V3(index.x, index.y, index.z), V3(thumb.x, thumb.y, thumb.z))
}

/** A wall 1.6 m ahead and the table top around the bag, for debug runs without a scanned room. */
private fun standInRoom(viewer: ViewerPose, table: V3, floorY: Float): List<Tri> {
    val forward = V3(viewer.forwardX, 0f, viewer.forwardZ).normalized()
    val right = V3(-forward.z, 0f, forward.x)
    val base = V3(viewer.position.x, floorY, viewer.position.z) + forward * 1.6f
    val up = V3(0f, 2.6f, 0f)
    val w0 = base - right * 1.5f
    val w1 = base + right * 1.5f
    val t = table + V3(0f, 0.001f, 0f)
    val t0 = t - right * 0.5f - forward * 0.35f
    val t1 = t + right * 0.5f - forward * 0.35f
    val t2 = t + right * 0.5f + forward * 0.35f
    val t3 = t - right * 0.5f + forward * 0.35f
    return listOf(
        Tri(w0, w1, w1 + up), Tri(w0, w1 + up, w0 + up),
        Tri(t0, t1, t2), Tri(t0, t2, t3),
    )
}

private fun Entity.localJoints(pose: HandPose): Map<HandJoint.Index, Vector3> =
    pose.handJoints.associate { it.index to convertPositionFrom(it.position, null) }

private fun Map<HandJoint.Index, Vector3>.companionHand(right: Boolean): CompanionHand? {
    fun joint(index: HandJoint.Index) = this[index]?.let { V3(it.x, it.y, it.z) }
    val wrist = joint(HandJoint.Index.WRIST) ?: return null
    val middle = joint(HandJoint.Index.MIDDLE_METACARPAL) ?: return null
    val index = joint(HandJoint.Index.INDEX_METACARPAL) ?: return null
    val little = joint(HandJoint.Index.LITTLE_METACARPAL) ?: return null
    // The SDK's right-handed room mirrors Unity's Z axis, reversing the cross product.
    val facing = ((middle - wrist) cross (little - index)).normalized() * if (right) 1f else -1f
    val palm = joint(HandJoint.Index.PALM) ?: return null
    val fingers = listOf(HandJoint.Index.INDEX_PROXIMAL to HandJoint.Index.INDEX_TIP,
        HandJoint.Index.MIDDLE_PROXIMAL to HandJoint.Index.MIDDLE_TIP,
        HandJoint.Index.RING_PROXIMAL to HandJoint.Index.RING_TIP,
        HandJoint.Index.LITTLE_PROXIMAL to HandJoint.Index.LITTLE_TIP)
    val extended = fingers.count { (base, tip) ->
        val a = joint(base)
        val b = joint(tip)
        a != null && b != null && wrist.distance(b) > wrist.distance(a) + .02f
    }
    return CompanionHand(palm, facing.y, extended, joint(HandJoint.Index.INDEX_TIP))
}
