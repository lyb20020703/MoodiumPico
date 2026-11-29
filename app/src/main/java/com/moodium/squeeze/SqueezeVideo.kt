package com.moodium.squeeze

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import com.moodium.domain.World
import com.moodium.spatial.transform
import com.moodium.video.StackedAlphaVideoView
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Port of SqueezeProgressVideoController: the video disc and jelly dome on the sensory bag. */
object SqueezeVideoRules {
    const val VIDEO_DIAMETER = 0.075f
    const val DOME_RADIUS = 0.042f
    const val DOME_OPACITY = 0.10f
    const val SQUASH_HEIGHT = 0.30f
    const val SQUASH_WIDTH = 0.14f
    const val DISC_SPREAD = 0.08f
    const val DISC_SINK = 0.003f
    const val PRESS_STIFFNESS = 2500f
    const val PRESS_DAMPING = 0.85f
    const val RELEASE_STIFFNESS = 220f
    const val RELEASE_DAMPING = 0.32f
    const val PRESS_IMPULSE = 2.5f
    const val BREATH_AMOUNT = 0.015f
    const val POP_SECONDS = 0.12f
    const val POP_SCALE = 1.25f
    const val TARGET_TOLERANCE_MS = 15L

    fun clip(world: World) = if (world == World.Nature) "video/newnaturesqueeze.mp4" else "video/CandySqueezeAlpha.mp4"

    fun dome(world: World) = if (world == World.Nature) "DomeNature" else "DomeCandy"

    fun progressToMillis(progress: Float, durationMillis: Long): Long =
        (max(0L, durationMillis) * progress.coerceIn(0f, 1f)).toLong()

    /** One damped-spring step, sub-stepped at 240 Hz. Returns the new value and velocity. */
    fun stepSpring(value: Float, velocity: Float, target: Float, stiffness: Float, dampingRatio: Float, delta: Float): Pair<Float, Float> {
        if (delta <= 0f) return value to velocity
        val steps = max(1, ceil(delta * 240f).toInt())
        val h = delta / steps
        val damping = 2f * dampingRatio * sqrt(max(0f, stiffness))
        var x = value
        var v = velocity
        repeat(steps) {
            v += (stiffness * (target - x) - damping * v) * h
            x += v * h
        }
        return x to v
    }

    /** Dome width and height for a squash: shorter and wider when pressed, taller when springing back. */
    fun domeScale(squash: Float): Pair<Float, Float> {
        val width = max(0.5f, 1f + SQUASH_WIDTH * squash)
        val height = max(0.2f, 1f - SQUASH_HEIGHT * squash)
        return width to height
    }

    fun discSpread(squash: Float) = 1f + DISC_SPREAD * squash

    /** Gentle idle breathing while untouched and nearly at rest. */
    fun breath(pressed: Boolean, squash: Float, seconds: Float) =
        if (!pressed && kotlin.math.abs(squash) < 0.05f) sin(seconds * PI.toFloat()) * BREATH_AMOUNT else 0f

    /** Pop at completion: the dome swells and fades with an ease-out over 0.12 s. */
    fun pop(t: Float): Pair<Float, Float> {
        val k = (t / POP_SECONDS).coerceIn(0f, 1f)
        val eased = 1f - (1f - k) * (1f - k)
        return (1f + (POP_SCALE - 1f) * eased) to (1f - k)
    }
}

/** Squash spring state shared by the disc panel and the dome entity. */
class JellyDome(private val dome: Entity?, private val disc: Entity?, private val discY: Float, private val domeY: Float) {
    var squash = 0f
        private set
    var pressed = false
    var popping = false
        private set
    var popped = false
        private set
    var discAlpha = 1f
        private set
    private var velocity = 0f
    private var popTime = 0f
    private val domeOpacity = dome?.let { OpacityControllerComponent(1f).also { c -> it.components[OpacityControllerComponent::class.java] = c } }

    fun press() {
        pressed = true
        velocity += SqueezeVideoRules.PRESS_IMPULSE
    }

    fun release() {
        pressed = false
    }

    fun pop() {
        if (popping || popped) return
        popping = true
        popTime = 0f
    }

    fun tick(delta: Float, seconds: Float) {
        if (popped) return
        if (popping) {
            popTime += delta
            val (scale, alpha) = SqueezeVideoRules.pop(popTime)
            val (w, h) = SqueezeVideoRules.domeScale(squash)
            dome?.transform()?.setScaleVector(Vector3(w * scale, h * scale, w * scale))
            domeOpacity?.opacity = alpha
            discAlpha = alpha
            if (popTime >= SqueezeVideoRules.POP_SECONDS) {
                popped = true
                popping = false
                dome?.enabled = false
                discAlpha = 0f
            }
            return
        }
        val (x, v) = SqueezeVideoRules.stepSpring(
            squash, velocity, if (pressed) 1f else 0f,
            if (pressed) SqueezeVideoRules.PRESS_STIFFNESS else SqueezeVideoRules.RELEASE_STIFFNESS,
            if (pressed) SqueezeVideoRules.PRESS_DAMPING else SqueezeVideoRules.RELEASE_DAMPING,
            delta,
        )
        squash = x
        velocity = v
        val sink = SqueezeVideoRules.DISC_SINK * max(0f, squash)
        // Both sit on the bag's centre line in the anchor frame.
        disc?.transform()?.setPosition(Vector3(0f, discY - sink, 0f))
        val spread = SqueezeVideoRules.discSpread(squash)
        val (w, h) = SqueezeVideoRules.domeScale(squash)
        val breath = SqueezeVideoRules.breath(pressed, squash, seconds)
        // The dome follows the disc's spread in Unity; here it is a sibling, so apply both.
        dome?.transform()?.setScaleVector(Vector3(w, h + breath, w))?.setPosition(Vector3(0f, domeY - sink, 0f))
        lastSpread = spread
    }

    var lastSpread = 1f
        private set
}

/**
 * The circular squeeze video: a centred square crop of the clip, scrubbed forward to follow
 * [progress] and kept paused in between, exactly like the Unity VideoPlayer flow.
 */
@Composable
fun SqueezeVideoDisc(world: World, progress: Float, diameter: Dp, spread: Float, alpha: Float, onFinished: () -> Unit) {
    val context = LocalContext.current
    val currentProgress by rememberUpdatedState(progress)
    val finished by rememberUpdatedState(onFinished)
    var view by remember { mutableStateOf<StackedAlphaVideoView?>(null) }
    var ready by remember { mutableStateOf(false) }

    DisposableEffect(world) {
        onDispose {
            view?.release()
            view = null
        }
    }

    LaunchedEffect(view) {
        val player = view ?: return@LaunchedEffect
        var done = false
        while (!done) {
            withFrameNanos { }
            if (!player.isPrepared || player.isSeeking) continue
            val duration = player.durationMillis
            if (duration <= 0L) continue
            val target = SqueezeVideoRules.progressToMillis(currentProgress, duration)
            val position = player.positionMillis
            when {
                target >= duration - SqueezeVideoRules.TARGET_TOLERANCE_MS &&
                    position + SqueezeVideoRules.TARGET_TOLERANCE_MS * 4 >= duration -> {
                    player.pause()
                    done = true
                    finished()
                }
                target <= position + SqueezeVideoRules.TARGET_TOLERANCE_MS -> player.pause()
                else -> player.play()
            }
        }
    }

    // The clip is 16:9; the disc shows its centred square, cropping the sides.
    Box(
        modifier = Modifier
            .size(diameter)
            .scale(spread)
            .alpha(if (ready) alpha else 0f)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.requiredSize(diameter * (16f / 9f), diameter),
            factory = {
                StackedAlphaVideoView(context, SqueezeVideoRules.clip(world), autoPlay = false).also { player ->
                    player.onPrepared = {
                        // Show the first frame only once the player has drawn it.
                        player.seekToMillis(0L)
                        ready = true
                    }
                    player.onCompleted = { finished() }
                    view = player
                }
            },
        )
    }
}
