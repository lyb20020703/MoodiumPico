package com.moodium.rescue

import com.moodium.spatial.transform
import com.moodium.voice.MoodiVoice
import com.moodium.world.MoodiAnimator
import com.moodium.world.MoodiClip
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.sin

/** Pure rules of Unity's MoodiRescueDirector. */
object RescueRules {
    const val MOODI_SIZE = 0.04f
    const val DROP_HEIGHT = 0.30f
    const val HOVER_HEIGHT = 0.22f
    const val HOVER_TOWARD_VIEWER = 0.10f
    const val HAND_OVER_DELAY = 0.9f
    const val CHEER_GAP = 10f
    const val CHEER_PRESSES = 5
    const val CHEER_WINDOW = 6f
    const val IDLE_NUDGE_AFTER = 12f
    const val IDLE_NUDGE_GAP = 30f

    fun muffleForProgress(progress: Float): Float {
        var x = (progress / 0.85f).coerceIn(0f, 1f)
        x = x * x * (3f - 2f * x)
        return 1f - x
    }

    fun shouldCheer(pressesInWindow: Int, sinceLastCheer: Float, progress: Float): Boolean =
        pressesInWindow >= CHEER_PRESSES && sinceLastCheer >= CHEER_GAP && progress > 0f && progress < 0.8f

    fun shouldNudge(introDone: Boolean, progress: Float, sincePinch: Float, sinceNudge: Float): Boolean =
        introDone && progress > 0f && progress < 1f && sincePinch >= IDLE_NUDGE_AFTER && sinceNudge >= IDLE_NUDGE_GAP

    fun stageLine(stage: Int): String? = when (stage) {
        20 -> "K5"
        50 -> "K6"
        80 -> "K7"
        else -> null
    }

    /** Lerp from [from] to [to] with a sine bump of [height] on y. */
    fun arc(from: Vector3, to: Vector3, t: Float, height: Float): Vector3 {
        val k = t.coerceIn(0f, 1f)
        return Vector3(
            from.x + (to.x - from.x) * k,
            from.y + (to.y - from.y) * k + sin(k * PI.toFloat()) * height,
            from.z + (to.z - from.z) * k,
        )
    }
}

/**
 * Moodi drops into the bag, calls for help while muffled, cheers the squeezes on and jumps out at 100 %.
 * Works in the table frame: [dome] is the top centre of the bag, +Z points toward the viewer.
 */
class MoodiRescue(
    private val scope: CoroutineScope,
    private val moodi: Entity,
    private val dome: Vector3,
    private val voice: MoodiVoice,
    private val now: () -> Float,
    private val onIntroFinished: () -> Unit = {},
    private val onRescued: (Vector3) -> Unit = {},
) {
    private var job: Job? = null
    private var baseScale = 1f
    private var inside = false
    private var progress = 0f
    private var firstPressSaid = false
    private var lastPinch = -100f
    private var lastCheer = -100f
    private var lastNudge = -100f
    private val recentPinches = ArrayDeque<Float>()

    var introDone = false
        private set
    var rescued = false
        private set

    fun begin() {
        val size = moodi.getVisualBounds(moodi.getParent()).size
        baseScale = RescueRules.MOODI_SIZE / maxOf(size.x, size.y, size.z, 0.0001f)
        moodi.enabled = false
        job = scope.launch { intro() }
    }

    fun notifyPinch() {
        if (rescued) return
        val t = now()
        lastPinch = t
        recentPinches.addLast(t)
        while (recentPinches.isNotEmpty() && t - recentPinches.first() > RescueRules.CHEER_WINDOW) recentPinches.removeFirst()
        if (!introDone) return
        if (!firstPressSaid) {
            firstPressSaid = true
            voice.say("K4")
            lastCheer = t
            return
        }
        if (RescueRules.shouldCheer(recentPinches.size, t - lastCheer, progress) && voice.say("K8")) {
            lastCheer = t
            recentPinches.clear()
        }
    }

    fun notifyStage(stage: Int) {
        if (rescued) return
        RescueRules.stageLine(stage)?.let { line ->
            if (voice.isSpeaking) voice.sayAfter(line, 0.4f) else voice.say(line)
            lastCheer = now()
        }
        if (stage >= 100) {
            scope.launch {
                delay(1200)
                if (!rescued) jumpOut()
            }
        }
    }

    fun notifyProgress(value: Float) {
        progress = value.coerceIn(0f, 1f)
        if (!rescued && inside) voice.muffle(RescueRules.muffleForProgress(progress))
    }

    /** Call every frame for the idle encouragement. */
    fun tick() {
        val t = now()
        if (!rescued && RescueRules.shouldNudge(introDone, progress, t - lastPinch, t - lastNudge) &&
            !voice.isSpeaking && voice.say("K9")
        ) {
            lastNudge = t
        }
    }

    fun stop() {
        job?.cancel()
        voice.muffle(0f)
    }

    private suspend fun intro() {
        val above = Vector3(dome.x, dome.y + RescueRules.DROP_HEIGHT, dome.z)
        val from = Vector3(above.x + 0.12f, above.y, above.z)
        place(from, 0f)
        moodi.enabled = true
        MoodiAnimator.play(moodi, MoodiClip.Wave)
        animate(0.6f) { t ->
            val k = 1f - (1f - t) * (1f - t)
            place(lerp(from, above, k), (t * 0.6f / 0.25f).coerceAtMost(1f))
        }
        delay(900)
        voice.say("K1")
        MoodiAnimator.play(moodi, MoodiClip.Touched)
        animate(0.4f) { t -> place(lerp(above, dome, t * t), 1f) }
        animate(0.25f) { t -> place(Vector3(dome.x, dome.y - 0.01f * t, dome.z), 1f - t) }
        moodi.enabled = false
        inside = true
        voice.muffle(RescueRules.muffleForProgress(progress))
        delay(700)
        voice.say("K2")
        waitUntilQuiet(0.3f)
        voice.say("K3")
        waitUntilQuiet(0.6f)
        introDone = true
        onIntroFinished()
    }

    private suspend fun jumpOut() {
        job?.cancel()
        rescued = true
        if (!introDone) {
            introDone = true
            onIntroFinished()
        }
        inside = false
        voice.stop()
        voice.muffle(0f)
        val hover = Vector3(dome.x, dome.y + RescueRules.HOVER_HEIGHT, dome.z + RescueRules.HOVER_TOWARD_VIEWER)
        place(dome, 0f)
        moodi.enabled = true
        MoodiAnimator.play(moodi, MoodiClip.Happy)
        animate(0.6f) { t ->
            val k = 1f - (1f - t) * (1f - t)
            place(RescueRules.arc(dome, hover, k, 0.08f), (t * 0.6f / 0.15f).coerceAtMost(1f))
        }
        place(hover, 1f)
        voice.say("K10")
        delay((RescueRules.HAND_OVER_DELAY * 1000).toLong())
        onRescued(hover)
        waitUntilQuiet(0f)
        MoodiAnimator.play(moodi, MoodiClip.Idle, loop = true)
    }

    private suspend fun waitUntilQuiet(extraSeconds: Float) {
        delay(50)
        withTimeoutOrNull(15_000) { while (voice.isSpeaking || voice.hasPending) delay(50) }
        if (extraSeconds > 0f) delay((extraSeconds * 1000).toLong())
    }

    private suspend fun animate(seconds: Float, step: (Float) -> Unit) {
        val start = now()
        while (true) {
            val t = ((now() - start) / seconds).coerceIn(0f, 1f)
            step(t)
            if (t >= 1f) return
            delay(16)
        }
    }

    private fun place(position: Vector3, scale: Float) {
        moodi.transform().setPosition(position).setScaleVector(Vector3(baseScale * scale.coerceAtLeast(0.001f)))
    }

    private fun lerp(a: Vector3, b: Vector3, t: Float) =
        Vector3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
}
