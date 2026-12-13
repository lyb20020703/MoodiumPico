package com.moodium.world

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import com.moodium.wish.WishButton
import com.moodium.wish.WishJournal
import com.moodium.wish.WishStore
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moodium.MoodiumPrefs
import com.moodium.calibration.ViewerPose
import com.moodium.domain.World
import com.moodium.mood.MoodEntryChip
import com.moodium.mood.MoodPanel
import com.moodium.mood.MoodPanelLayout
import com.moodium.mood.MoodSample
import com.moodium.mood.RecommendationTag
import com.moodium.opening.OpeningLanguage
import com.moodium.spatial.readViewer
import com.moodium.spatial.transform
import com.moodium.spatial.viewerPose
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.moodium.utcNow
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sample.welcomespace.ui.room.IblViewModel
import com.pico.spatial.ui.foundation.content.SpatialView
import kotlinx.coroutines.launch
import kotlin.math.atan2

private const val MODEL_FRONT_YAW = -90f
private const val MASCOT_SIZE = 0.055f
private val MASCOT_POSITION = Vector3(-0.004f, -0.018f, 0.045f)
private const val BELOW = -0.27f
private const val GEAR_X = 0.215f
private const val COLUMN_PITCH = 0.075f
private const val CHIP_SECONDS = 2.2f
private const val HIDDEN = 0.0001f
private const val TAG = "MoodiumWorlds"

/** World-locks [root] in front of the viewer the way Unity's Placement does. */
private suspend fun placeInFrontOfViewer(root: Entity): Float {
    val viewer = readViewer(root.getParent())
    root.transform()
        .setPosition(
            Vector3(
                viewer.position.x + viewer.forwardX * WorldCarouselLayout.DISTANCE,
                viewer.position.y - WorldCarouselLayout.DROP_BELOW_EYES,
                viewer.position.z + viewer.forwardZ * WorldCarouselLayout.DISTANCE,
            ),
        )
        .setEulerAngles(EulerAngles(0f, yawOf(viewer), 0f))
    return yawOf(viewer)
}

/** MoodCheckController.PlacePanel: 0.75 m ahead of the eyes, 12 cm below them, upright. */
private suspend fun placeMoodPanel(panel: Entity, space: Entity?) {
    val viewer = readViewer(space)
    panel.transform()
        .setPosition(
            Vector3(
                viewer.position.x + viewer.forwardX * MoodPanelLayout.DISTANCE,
                viewer.position.y - MoodPanelLayout.DROP_BELOW_EYES,
                viewer.position.z + viewer.forwardZ * MoodPanelLayout.DISTANCE,
            ),
        )
        .setEulerAngles(EulerAngles(0f, yawOf(viewer), 0f))
        .setScaleVector(Vector3(1f))
}

private fun yawOf(viewer: ViewerPose) =
    Math.toDegrees(atan2(-viewer.forwardX, -viewer.forwardZ).toDouble()).toFloat()

class WorldSelectionModel(val root: Entity, val items: List<Entity>, val mascots: List<Entity>)

class WorldSelectionViewModel : ViewModel() {
    private var bundle: AssetBundle? = null
    private val worldBundles = mutableMapOf<String, AssetBundle>()

    /** Builds the carousel anew for each visit; its entities go with the screen's SpatialView. */
    suspend fun build(): WorldSelectionModel? = try {
        val loaded = bundle?.takeIf { it.valid } ?: AssetBundle.load("asset://moodium-models.bundle").also { bundle = it }
        val root = Entity()
        val mascots = mutableListOf<Entity>()
        val items = listOf("CandyWorld", "NatureWorld").map { name ->
            val item = Entity()
            val worldBundle = worldBundles.getOrPut(name) { AssetBundle.load("asset://$name.bundle") }
            val model = worldBundle.loadModel("Scenes/$name")
            // The exported mesh faces +X; Unity's prefab turns its front toward the viewer.
            model.transform().setEulerAngles(EulerAngles(0f, MODEL_FRONT_YAW, 0f))
            item.addChild(model)
            val size = model.getVisualBounds(item).size
            val largest = maxOf(size.x, size.y, size.z)
            if (largest > 0.0001f) model.transform().scaleBy(WorldCarouselLayout.MODEL_SIZE / largest)
            val center = model.getVisualBounds(item).center
            model.transform().setPosition(Vector3(-center.x, -center.y, -center.z))
            item.components[OpacityControllerComponent::class.java] = OpacityControllerComponent(1f)
            root.addChild(item)
            val moodi = loaded.loadModel("Moodi_Rigged")
            item.addChild(moodi)
            val moodiSize = moodi.getVisualBounds(item).size
            moodi.transform()
                .scaleBy(MASCOT_SIZE / maxOf(moodiSize.x, moodiSize.y, moodiSize.z))
                .setPosition(MASCOT_POSITION)
            MoodiAnimator.play(moodi, MoodiClip.Idle, loop = true)
            mascots += moodi
            item
        }
        WorldSelectionModel(root, items, mascots)
    } catch (error: Exception) {
        Log.e(TAG, "Unable to load world models", error)
        null
    }

    override fun onCleared() {
        bundle?.takeIf { it.valid }?.close()
        worldBundles.values.forEach { it.close() }
        worldBundles.clear()
        bundle = null
    }
}

/** What stands in front of the viewer; Unity keeps the panels mutually exclusive and hides the carousel under them. */
private enum class SelectionPanel { None, Mood, Settings, Journal, Sticker }

@Composable
fun WorldSelectionScene(
    english: Boolean,
    sample: MoodSample?,
    prefs: MoodiumPrefs,
    onLanguage: (Boolean) -> Unit,
    onMood: (MoodSample) -> Unit,
    onReplay: () -> Unit,
    onEnter: (World) -> Unit,
    model: WorldSelectionViewModel = viewModel(),
    lighting: IblViewModel = viewModel(),
) {
    val light = remember(lighting) { lighting.entity() }
    DisposableEffect(lighting) { onDispose { lighting.destroyEntity() } }

    var scene by remember { mutableStateOf<WorldSelectionModel?>(null) }
    var selected by remember { mutableIntStateOf(if (sample?.recommended == World.Nature) 1 else 0) }
    var display by remember { mutableFloatStateOf(selected.toFloat()) }
    var committed by remember { mutableIntStateOf(-1) }
    var panel by remember { mutableStateOf(SelectionPanel.None) }
    var moodSession by remember { mutableIntStateOf(0) }
    var settings by remember {
        mutableStateOf(
            SettingsValues(english, prefs.hasBag, prefs.askLanguage, prefs.askBag, prefs.squeezeSensitivity, prefs.progressPace),
        )
    }
    var clock by remember { mutableFloatStateOf(0f) }
    var replaying by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val wishStore = remember(context) { WishStore(context) }
    val journalHolder = remember { Entity() }
    val moodHolder = remember { Entity() }
    val settingsHolder = remember { Entity() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        // Only the mood chip's fade-in needs the clock.
        var last = withFrameNanos { it }
        while (clock < CHIP_SECONDS) {
            val now = withFrameNanos { it }
            clock += (now - last) / 1_000_000_000f
            last = now
        }
    }

    LaunchedEffect(selected) {
        val from = display
        var seconds = 0f
        var last = withFrameNanos { it }
        while (seconds < WorldCarouselLayout.SWITCH_SECONDS) {
            val now = withFrameNanos { it }
            seconds += (now - last) / 1_000_000_000f
            last = now
            val t = WorldCarouselLayout.ease(seconds / WorldCarouselLayout.SWITCH_SECONDS)
            display = from + (selected - from) * t
        }
        display = selected.toFloat()
    }

    fun apply(values: SettingsValues) {
        prefs.language = if (values.english) OpeningLanguage.English else OpeningLanguage.Chinese
        prefs.hasBag = values.hasBag
        prefs.askLanguage = values.askLanguage
        prefs.askBag = values.askBag
        prefs.squeezeSensitivity = values.sensitivity
        prefs.progressPace = values.pace
        if (values.english != english) onLanguage(values.english)
        settings = values
        Log.i(TAG, "Settings: $values")
    }

    val idle = panel == SelectionPanel.None && committed < 0 && !replaying
    var swiping by remember { mutableStateOf(false) }
    val carouselRoot = scene?.root
    LaunchedEffect(carouselRoot, idle, swiping) {
        val root = carouselRoot ?: return@LaunchedEffect
        if (!idle || swiping) return@LaunchedEffect
        val space = root.getParent() ?: return@LaunchedEffect
        val provider = HMDTrackingProvider()
        provider.start()
        try {
            provider.dataFlow.collect { sample ->
                val head = space.convertPositionFrom(sample.hmdPose.position, null)
                val gaze = viewerPose(head, space.convertRotationFrom(sample.hmdPose.rotation, null))
                val centre = space.convertPositionFrom(Vector3(0f, 0f, 0f), root)
                val dx = centre.x - head.x
                val dz = centre.z - head.z
                val distance = kotlin.math.hypot(dx, dz)
                val threshold = kotlin.math.cos(Math.toRadians(WorldCarouselLayout.RECENTER_ANGLE.toDouble()))
                if (distance > 0.01f && (dx * gaze.forwardX + dz * gaze.forwardZ) / distance < threshold) {
                    root.transform()
                        .setPosition(Vector3(head.x + gaze.forwardX * WorldCarouselLayout.DISTANCE,
                            head.y - WorldCarouselLayout.DROP_BELOW_EYES,
                            head.z + gaze.forwardZ * WorldCarouselLayout.DISTANCE))
                        .setEulerAngles(EulerAngles(0f, yawOf(gaze), 0f))
                    settingsHolder.transform()
                        .setPosition(settingsHolder.convertPositionFrom(Vector3(GEAR_X, BELOW + SettingsLayout.ABOVE_KEY, 0.08f), root))
                        .setEulerAngles(EulerAngles(0f, yawOf(gaze), 0f))
                }
            }
        } finally {
            provider.stop()
        }
    }
    SpatialView(
        initial = { content, attachments ->
            content.addEntity(light.await())
            val built = model.build() ?: return@SpatialView
            content.addEntity(built.root)
            content.addEntity(moodHolder)
            content.addEntity(journalHolder)
            attachments.entity("journal")?.let { journalHolder.addChild(it) }
            val yaw = placeInFrontOfViewer(built.root)
            built.items.forEachIndexed { index, item ->
                attachments.entity("slider$index")?.let {
                    it.transform().setPosition(Vector3(0f, 0.31f, 0.08f))
                    item.addChild(it)
                }
                attachments.entity("tag$index")?.let {
                    it.transform().setPosition(Vector3(0f, 0.40f, 0.08f))
                    item.addChild(it)
                }
            }
            fun hang(id: String, x: Float, y: Float, z: Float) {
                attachments.entity(id)?.let {
                    it.transform().setPosition(Vector3(x, y, z))
                    built.root.addChild(it)
                }
            }
            hang("swipe", 0f, 0f, 0.25f)
            hang("previous", -0.70f, 0f, 0.04f)
            hang("next", 0.70f, 0f, 0.04f)
            hang("mood", 0f, BELOW, 0.08f)
            hang("gear", GEAR_X, BELOW, 0.08f)
            hang("stickerKey", -.47f, BELOW, .08f)
            hang("journalKey", -0.24f, BELOW, 0.08f)
            hang("replay", GEAR_X + COLUMN_PITCH, BELOW, 0.08f)
            // The settings panel opens above the gear, outside the root so the carousel can step back under it.
            content.addEntity(settingsHolder)
            settingsHolder.transform()
                .setPosition(settingsHolder.convertPositionFrom(Vector3(GEAR_X, BELOW + SettingsLayout.ABOVE_KEY, 0.08f), built.root))
                .setEulerAngles(EulerAngles(0f, yaw, 0f))
            attachments.entity("settings")?.let { settingsHolder.addChild(it) }
            attachments.entity("moodpanel")?.let { moodHolder.addChild(it) }
            scene = built
        },
        update = { _, attachments ->
            val selection = display
            // Panels under a disabled entity never come back on PICO, so the carousel shrinks away instead.
            scene?.root?.transform()?.setScaleVector(Vector3(if (panel == SelectionPanel.None) 1f else HIDDEN))
            scene?.items?.forEachIndexed { index, item ->
                item.transform()
                    .setPosition(
                        Vector3(
                            WorldCarouselLayout.x(index, selection),
                            0f,
                            -WorldCarouselLayout.depth(index, selection),
                        ),
                    )
                    .setEulerAngles(EulerAngles(0f, -WorldCarouselLayout.yaw(index, selection), 0f))
                    .setScaleVector(Vector3(WorldCarouselLayout.scale(index, selection)))
                item.components[OpacityControllerComponent::class.java]?.opacity =
                    WorldCarouselLayout.alpha(index, selection)
                scene?.mascots?.get(index)?.enabled = index == selected
                attachments.entity("slider$index")?.enabled =
                    index == selected && kotlin.math.abs(selection - selected) < 0.001f
            }
        },
        attachments = {
            World.entries.forEachIndexed { index, world ->
                AttachmentPanel(id = "slider$index") {
                    // Gone under a panel, and fresh (reset) when the carousel is back.
                    if (panel == SelectionPanel.None) GlassSlider(
                        label = enterLabel(world, english),
                        completedLabel = if (english) "Entering…" else "正在进入…",
                        world = world,
                        onCompleted = {
                            if (idle && selected == index) {
                                committed = index
                                onEnter(world)
                            }
                        },
                    )
                }
                AttachmentPanel(id = "tag$index") { if (sample?.recommended == world) RecommendationTag(english) }
            }
            AttachmentPanel(id = "swipe") {
                if (idle) {
                    val converter = LocalPhysicalLengthConverter.current
                    val density = LocalDensity.current
                    val thresholdPx = with(density) {
                        converter.lengthToDp(WorldCarouselLayout.SWIPE_THRESHOLD, LengthUnit.Meters).toPx()
                    }
                    Box(Modifier
                        .size(converter.lengthToDp(0.52f, LengthUnit.Meters),
                            converter.lengthToDp(0.30f, LengthUnit.Meters))
                        .pointerInput(selected, thresholdPx) {
                            var drag = 0f
                            try {
                                detectHorizontalDragGestures(
                                    onDragStart = { drag = 0f; swiping = true },
                                    onDragCancel = { swiping = false },
                                    onDragEnd = {
                                        swiping = false
                                        selected = WorldCarouselLayout.resolveSwipe(
                                            selected, drag, threshold = thresholdPx,
                                        )
                                    },
                                    onHorizontalDrag = { change, amount -> change.consume(); drag += amount },
                                )
                            } finally {
                                swiping = false
                            }
                        })
                }
            }
            AttachmentPanel(id = "previous") { if (idle) ArrowButton("‹", "Previous World") { selected = 0 } }
            AttachmentPanel(id = "next") { if (idle) ArrowButton("›", "Next World") { selected = 1 } }
            AttachmentPanel(id = "mood") {
                if (idle) MoodEntryChip(sample, english, clock) {
                    panel = SelectionPanel.Mood
                    moodSession++
                    scope.launch { placeMoodPanel(moodHolder, moodHolder.getParent()) }
                }
            }
            AttachmentPanel(id = "gear") {
                if (idle) GlassKey(R.drawable.settings_btn_idle, R.drawable.settings_btn_pressed, if (english) "Settings" else "设置") {
                    panel = SelectionPanel.Settings
                }
            }
            AttachmentPanel(id = "stickerKey") {
                if (idle && prefs.hasBag) WishButton(if (english) "Scan sticker" else "扫描贴纸") {
                    panel = SelectionPanel.Sticker
                    scope.launch { placeMoodPanel(journalHolder,journalHolder.getParent()) }
                }
            }
            AttachmentPanel(id = "journalKey") {
                if (idle) GlassKey(R.drawable.journal_btn_idle, R.drawable.journal_btn_pressed, if (english) "Wish journal" else "许愿日记") {
                    panel = SelectionPanel.Journal
                    scope.launch { placeMoodPanel(journalHolder, journalHolder.getParent()) }
                }
            }
            AttachmentPanel(id = "journal") {
                if (panel == SelectionPanel.Sticker) StickerScanner(english,{ panel=SelectionPanel.None }) { world ->
                    selected = if (world == World.Candy) 0 else 1
                    panel = SelectionPanel.None
                }
                if (panel == SelectionPanel.Journal) {
                    val wishes = remember { runCatching { wishStore.load() }.getOrDefault(emptyList()) }
                    WishJournal(english, wishes, onClose = { panel = SelectionPanel.None })
                }
            }
            AttachmentPanel(id = "replay") {
                if (idle) GlassKey(R.drawable.replay_btn_idle, R.drawable.replay_btn_pressed, if (english) "Replay the opening" else "重播开场") {
                    replaying = true
                    onReplay()
                }
            }
            AttachmentPanel(id = "moodpanel") {
                if (panel == SelectionPanel.Mood) key(moodSession) {
                    MoodPanel(english) { check ->
                        check.confirm(utcNow())?.let {
                            onMood(it)
                            // SetRecommendedWorld: the carousel turns to the recommended world.
                            selected = if (it.recommended == World.Nature) 1 else 0
                            panel = SelectionPanel.None
                        }
                    }
                }
            }
            AttachmentPanel(id = "settings") {
                if (panel == SelectionPanel.Settings) {
                    SettingsPanel(settings, onChange = ::apply, onClose = { panel = SelectionPanel.None })
                }
            }
        },
    )
}

private fun enterLabel(world: World, english: Boolean): String = when {
    english && world == World.Nature -> "Enter Nature World"
    english -> "Enter Candy World"
    world == World.Nature -> "进入自然世界"
    else -> "进入糖果世界"
}

@Composable
private fun ArrowButton(glyph: String, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(84.dp)
            .background(Color(0x66201C2A), CircleShape)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(glyph, style = TextStyle(color = Color.White, fontSize = 44.sp))
    }
}
