package com.moodium.squeeze

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Port of Unity's SqueezeSensitivity: level 1 is the firmest, 5 the lightest. Default 3. */
object SqueezeSensitivity {
    const val MIN_LEVEL = 1
    const val MAX_LEVEL = 5
    const val DEFAULT_LEVEL = 3

    data class Profile(
        val level: Int,
        val pressDepth: Float,
        val pressRebound: Float,
        val closeAmount: Float,
        val closeRebound: Float,
        val releaseRadius: Float,
    )

    private val profiles = listOf(
        Profile(1, 0.010f, 0.006f, 0.013f, 0.008f, 0.025f),
        Profile(2, 0.008f, 0.005f, 0.010f, 0.006f, 0.022f),
        Profile(3, 0.006f, 0.004f, 0.008f, 0.005f, 0.020f),
        Profile(4, 0.0045f, 0.003f, 0.006f, 0.004f, 0.017f),
        Profile(5, 0.0035f, 0.0025f, 0.005f, 0.0035f, 0.015f),
    )

    fun clamp(level: Int): Int = level.coerceIn(MIN_LEVEL, MAX_LEVEL)

    fun profile(level: Int): Profile = profiles[clamp(level) - MIN_LEVEL]
}

/** Detects a dip of [press] below the recent high, re-arming after a rise of [release]. */
class SqueezePulseSignal(
    press: Float,
    release: Float,
    smoothingSeconds: Float = 0.04f,
    highHoldSeconds: Float = 0.5f,
    highDecayPerSecond: Float = 0.01f,
) {
    private val press = max(0.0001f, press)
    private val release = max(0.0001f, release)
    private val smoothing = max(0f, smoothingSeconds)
    private val highHold = max(0f, highHoldSeconds)
    private val highDecay = max(0f, highDecayPerSecond)

    var started = false
        private set
    var pressed = false
        private set
    var value = 0f
        private set
    private var high = 0f
    private var low = 0f
    private var highAge = 0f

    fun reset() {
        started = false
    }

    fun forcePressed() {
        pressed = true
        low = value
    }

    /** Returns the dip depth when a press is detected, or null. */
    fun update(raw: Float, deltaSeconds: Float): Float? {
        if (!raw.isFinite()) return null
        if (!started) {
            started = true
            value = raw
            high = raw
            low = raw
            pressed = true
            return null
        }
        val dt = max(0f, deltaSeconds)
        val k = if (smoothing <= 0f) 1f else 1f - exp(-dt / smoothing)
        value += (raw - value) * k
        if (pressed) {
            low = min(low, value)
            if (value >= low + release) {
                pressed = false
                high = value
                highAge = 0f
            }
            return null
        }
        if (value >= high) {
            high = value
            highAge = 0f
        } else {
            highAge += dt
            if (highAge > highHold) high = max(value, high - highDecay * dt)
        }
        if (value > high - press) return null
        pressed = true
        low = value
        return high - value
    }
}

/** Palm-and-fingertip height plus fingertip spread, both in metres. */
data class HandSqueezeSample(val height: Float, val spread: Float)

class HandSqueezePulse(profile: SqueezeSensitivity.Profile = SqueezeSensitivity.profile(SqueezeSensitivity.DEFAULT_LEVEL)) {
    var level = profile.level
        private set
    private var height = SqueezePulseSignal(profile.pressDepth, profile.pressRebound)
    private var spread = SqueezePulseSignal(profile.closeAmount, profile.closeRebound)

    fun configure(profile: SqueezeSensitivity.Profile) {
        if (profile.level == level) return
        level = profile.level
        height = SqueezePulseSignal(profile.pressDepth, profile.pressRebound)
        spread = SqueezePulseSignal(profile.closeAmount, profile.closeRebound)
    }

    fun reset() {
        height.reset()
        spread.reset()
    }

    /** Returns "press" or "close" when the hand squeezes in place. */
    fun update(sample: HandSqueezeSample, deltaSeconds: Float): String? {
        val pressed = height.update(sample.height, deltaSeconds) != null
        val closed = spread.update(sample.spread, deltaSeconds) != null
        if (!pressed && !closed) return null
        height.forcePressed()
        spread.forcePressed()
        return if (pressed) "press" else "close"
    }
}

/** Keeps a contact alive through brief tracking gaps and rate-limits squeezes. */
class HandContactStabilityGate(releaseGraceSeconds: Float = 0.18f, cooldownSeconds: Float = 0.35f) {
    private val releaseGrace = max(0f, releaseGraceSeconds)
    private val cooldown = max(0f, cooldownSeconds)
    private var lastTouch = Float.NEGATIVE_INFINITY
    private var nextAllowedStart = Float.NEGATIVE_INFINITY

    var isContactActive = false
        private set

    /** Returns true when a new contact should trigger feedback. */
    fun update(touching: Boolean, now: Float): Boolean {
        if (touching) {
            lastTouch = now
            if (isContactActive) return false
            isContactActive = true
            if (now < nextAllowedStart) return false
            nextAllowedStart = now + cooldown
            return true
        }
        if (isContactActive && now - lastTouch >= releaseGrace) isContactActive = false
        return false
    }

    fun tryPulse(now: Float): Boolean {
        if (!isContactActive || now < nextAllowedStart) return false
        nextAllowedStart = now + cooldown
        return true
    }

    fun reset() {
        isContactActive = false
        lastTouch = Float.NEGATIVE_INFINITY
    }

    companion object {
        const val CONTACT_RADIUS = 0.012f
        const val MIN_RELEASE_MARGIN = 0.003f

        fun releaseRadius(profile: SqueezeSensitivity.Profile): Float =
            max(profile.releaseRadius, CONTACT_RADIUS + MIN_RELEASE_MARGIN)
    }
}
