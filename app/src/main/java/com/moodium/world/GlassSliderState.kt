package com.moodium.world

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Motion rules of Unity's GlassSlideToEnter, in metres and seconds. */
class GlassSliderState(
    val width: Float = 0.28f,
    val height: Float = 0.068f,
    private val completeThreshold: Float = 0.9f,
) {
    var progress = 0f
        private set
    var dragging = false
        private set
    var completed = false
        private set
    var completedFired = false
        private set
    var hover = 0f
        private set
    var thresholdPulse = 0f
        private set
    var nudge = 0f
        private set

    private var velocity = 0f
    private var returning = false
    private var pastThreshold = false
    private var grabOffset = 0f
    private var idleSeconds = 0f
    private var completeSeconds = 0f

    val knobDiameter: Float get() = height * KNOB_SCALE
    val margin: Float get() = (height - knobDiameter) * 0.5f
    val travel: Float get() = width - 2f * margin - knobDiameter

    fun knobCenterX(value: Float = progress): Float =
        -width * 0.5f + margin + knobDiameter * 0.5f + travel * value

    fun pointerDown(x: Float) {
        if (completed || dragging) return
        dragging = true
        returning = false
        velocity = 0f
        val knobX = knobCenterX()
        grabOffset = if (abs(x - knobX) < knobDiameter * 0.8f) knobX - x else 0f
        progress = progressAt(x + grabOffset)
    }

    fun pointerMove(x: Float) {
        if (!dragging) return
        progress = progressAt(x + grabOffset)
        val past = progress >= completeThreshold
        if (past && !pastThreshold) thresholdPulse = 1f
        pastThreshold = past
    }

    fun pointerUp() {
        if (!dragging) return
        dragging = false
        if (progress >= completeThreshold) {
            complete()
        } else {
            returning = true
            velocity = 0f
        }
        pastThreshold = false
    }

    fun complete() {
        if (completed) return
        dragging = false
        returning = false
        completed = true
        completeSeconds = 0f
        thresholdPulse = 1f
    }

    fun reset() {
        progress = 0f
        velocity = 0f
        dragging = false
        returning = false
        completed = false
        completedFired = false
        pastThreshold = false
        thresholdPulse = 0f
        idleSeconds = 0f
        nudge = 0f
    }

    /** Advances motion and returns true on the frame the completion should fire. */
    fun step(deltaSeconds: Float, hovered: Boolean = false): Boolean {
        hover = moveTowards(hover, if (hovered || dragging) 1f else 0f, deltaSeconds / 0.2f)
        thresholdPulse = moveTowards(thresholdPulse, 0f, deltaSeconds / 0.25f)
        if (returning) {
            stepSpring(deltaSeconds)
            progress = max(progress, -0.03f)
            if (abs(progress) < 0.001f && abs(velocity) < 0.01f) {
                progress = 0f
                returning = false
            }
        }
        var fire = false
        if (completed) {
            progress = moveTowards(progress, 1f, deltaSeconds / 0.15f)
            completeSeconds += deltaSeconds
            if (!completedFired && completeSeconds >= COMPLETE_DELAY) {
                completedFired = true
                fire = true
            }
        }
        nudge = 0f
        if (!dragging && !returning && !completed && progress <= 0.001f) {
            idleSeconds += deltaSeconds
            val cycle = idleSeconds % NUDGE_INTERVAL
            if (idleSeconds > NUDGE_INTERVAL && cycle < 0.6f) {
                nudge = sin(cycle / 0.6f * PI.toFloat()) * NUDGE_DISTANCE
            }
        } else {
            idleSeconds = 0f
        }
        return fire
    }

    private fun progressAt(knobX: Float): Float {
        val start = knobCenterX(0f)
        return if (travel <= 0f) 0f else ((knobX - start) / travel).coerceIn(0f, 1f)
    }

    private fun stepSpring(deltaSeconds: Float) {
        if (deltaSeconds <= 0f) return
        val omega = 2f * PI.toFloat() * RETURN_FREQUENCY
        val steps = max(1, ceil(deltaSeconds / 0.008f).toInt())
        val h = deltaSeconds / steps
        repeat(steps) {
            velocity += (-2f * RETURN_DAMPING * omega * velocity - omega * omega * progress) * h
            progress += velocity * h
        }
    }

    private fun moveTowards(value: Float, target: Float, maxDelta: Float): Float =
        if (value < target) min(value + maxDelta, target) else max(value - maxDelta, target)

    private companion object {
        const val KNOB_SCALE = 0.84f
        const val RETURN_FREQUENCY = 3.2f
        const val RETURN_DAMPING = 0.55f
        const val NUDGE_INTERVAL = 3.2f
        const val NUDGE_DISTANCE = 0.006f
        const val COMPLETE_DELAY = 0.35f
    }
}
