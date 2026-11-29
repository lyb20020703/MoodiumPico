package com.moodium.world

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moodium.domain.World
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sample.welcomespace.ui.room.IblViewModel
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.atan2
import kotlin.math.sqrt

private const val FALLBACK_EYE_HEIGHT = 1.62f
private const val MODEL_FRONT_YAW = -90f
private const val MIN_VALID_EYE_HEIGHT = 0.3f
private const val MASCOT_SIZE = 0.055f
private val MASCOT_POSITION = Vector3(-0.004f, -0.018f, 0.045f)
private const val HEAD_POSE_TIMEOUT_MS = 1500L
private const val TAG = "MoodiumWorlds"

private fun Entity.transform(): TransformComponent =
    components[TransformComponent::class.java]
        ?: TransformComponent().also { components[TransformComponent::class.java] = it }

/** Reads the head pose once and world-locks [root] the way Unity's Placement does. */
private suspend fun placeInFrontOfViewer(root: Entity) {
    val provider = HMDTrackingProvider()
    provider.start()
    val pose = try {
        withTimeoutOrNull(HEAD_POSE_TIMEOUT_MS) {
            provider.dataFlow.first { it.hmdPose.position.y > MIN_VALID_EYE_HEIGHT }.hmdPose
        }
    } finally {
        provider.stop()
    }
    val parent = root.getParent()
    val head = when {
        pose == null -> Vector3(0f, FALLBACK_EYE_HEIGHT, 0f)
        parent == null -> pose.position
        else -> parent.convertPositionFrom(pose.position, null)
    }
    val q = pose?.let { parent?.convertRotationFrom(it.rotation, null) ?: it.rotation }
    var forwardX = if (q == null) 0f else -2f * (q.x * q.z + q.w * q.y)
    var forwardZ = if (q == null) -1f else -(1f - 2f * (q.x * q.x + q.y * q.y))
    val length = sqrt(forwardX * forwardX + forwardZ * forwardZ)
    if (length < 0.01f) {
        forwardX = 0f
        forwardZ = -1f
    } else {
        forwardX /= length
        forwardZ /= length
    }
    Log.i(TAG, "Viewer tracked=${pose != null} head=(${head.x}, ${head.y}, ${head.z}) forward=($forwardX, $forwardZ)")
    root.transform()
        .setPosition(
            Vector3(
                head.x + forwardX * WorldCarouselLayout.DISTANCE,
                head.y - WorldCarouselLayout.DROP_BELOW_EYES,
                head.z + forwardZ * WorldCarouselLayout.DISTANCE,
            ),
        )
        .setEulerAngles(EulerAngles(0f, Math.toDegrees(atan2(-forwardX, -forwardZ).toDouble()).toFloat(), 0f))
}

class WorldSelectionModel(val root: Entity, val items: List<Entity>, val mascots: List<Entity>)

class WorldSelectionViewModel : ViewModel() {
    private var bundle: AssetBundle? = null

    val scene: Deferred<WorldSelectionModel?> = viewModelScope.async {
        try {
            val loaded = AssetBundle.load("asset://moodium-models.bundle")
            bundle = loaded
            val root = Entity()
            val mascots = mutableListOf<Entity>()
            val items = listOf("CandyWorld", "NatureWorld").map { name ->
                val item = Entity()
                val model = loaded.loadModel(name)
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
    }

    override fun onCleared() {
        bundle?.takeIf { it.valid }?.close()
        bundle = null
    }
}

@Composable
fun WorldSelectionScene(
    english: Boolean,
    onEnter: (World) -> Unit,
    model: WorldSelectionViewModel = viewModel(),
    lighting: IblViewModel = viewModel(),
) {
    val light = remember(lighting) { lighting.entity() }
    DisposableEffect(lighting) { onDispose { lighting.destroyEntity() } }

    var selected by remember { mutableIntStateOf(0) }
    var display by remember { mutableFloatStateOf(0f) }
    var committed by remember { mutableIntStateOf(-1) }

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

    SpatialView(
        initial = { content, attachments ->
            content.addEntity(light.await())
            val scene = model.scene.await() ?: return@SpatialView
            content.addEntity(scene.root)
            placeInFrontOfViewer(scene.root)
            scene.items.forEachIndexed { index, item ->
                attachments.entity("slider$index")?.let {
                    it.transform().setPosition(Vector3(0f, 0.31f, 0.08f))
                    item.addChild(it)
                }
            }
            attachments.entity("previous")?.let {
                it.transform().setPosition(Vector3(-0.70f, 0f, 0.04f))
                scene.root.addChild(it)
            }
            attachments.entity("next")?.let {
                it.transform().setPosition(Vector3(0.70f, 0f, 0.04f))
                scene.root.addChild(it)
            }
        },
        update = { _, attachments ->
            val scene = if (model.scene.isCompleted) model.scene.getCompleted() else null
            val selection = display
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
                scene.mascots[index].enabled = index == selected
                attachments.entity("slider$index")?.enabled =
                    index == selected && kotlin.math.abs(selection - selected) < 0.001f
            }
        },
        attachments = {
            World.entries.forEachIndexed { index, world ->
                AttachmentPanel(id = "slider$index") {
                    GlassSlider(
                        label = enterLabel(world, english),
                        completedLabel = if (english) "Entering…" else "正在进入…",
                        world = world,
                        onCompleted = {
                            if (committed < 0 && selected == index) {
                                committed = index
                                onEnter(world)
                            }
                        },
                    )
                }
            }
            AttachmentPanel(id = "previous") { ArrowButton("‹", "Previous World") { selected = 0 } }
            AttachmentPanel(id = "next") { ArrowButton("›", "Next World") { selected = 1 } }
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
