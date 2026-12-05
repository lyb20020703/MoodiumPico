package com.moodium.squeeze

import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Port of Unity's TrackedCapsuleHandCollision for PICO hand joints already expressed in the table frame
 * (x right, y up from the table, z toward the viewer). The bag volume is BAG_WIDTH × top × BAG_DEPTH.
 */
class HandContactDetector(private var profile: SqueezeSensitivity.Profile, private val width: Float = BAG_WIDTH,
    private val depth: Float = BAG_DEPTH) {
    private val gate = HandContactStabilityGate()
    private val leftPulse = HandSqueezePulse(profile)
    private val rightPulse = HandSqueezePulse(profile)
    private var touching = false
    private var lastSample = Float.NEGATIVE_INFINITY

    fun configure(next: SqueezeSensitivity.Profile) {
        profile = next
        leftPulse.configure(next)
        rightPulse.configure(next)
    }

    fun update(
        left: Map<HandJoint.Index, Vector3>?,
        right: Map<HandJoint.Index, Vector3>?,
        top: Float,
        now: Float,
        session: SqueezeSession,
        time: Double,
    ) {
        val radius = if (touching) HandContactStabilityGate.releaseRadius(profile) else HandContactStabilityGate.CONTACT_RADIUS
        val leftTouch = left != null && touches(left, radius, top)
        val rightTouch = right != null && touches(right, radius, top)
        val wasTouching = touching
        val feedback = gate.update(leftTouch || rightTouch, now)
        touching = gate.isContactActive
        when {
            !wasTouching && touching -> if (feedback) session.pinch(SOURCE, time)
            wasTouching && !touching -> session.released(SOURCE, time)
            touching -> session.held(SOURCE, time)
        }
        val dt = (now - lastSample).coerceIn(0f, 0.1f)
        lastSample = now
        if (!wasTouching || !touching) {
            leftPulse.reset()
            rightPulse.reset()
            return
        }
        val pulsed = step(left, leftTouch, leftPulse, dt) or step(right, rightTouch, rightPulse, dt)
        if (pulsed && gate.tryPulse(now)) session.pinch(SOURCE, time)
    }

    private fun step(joints: Map<HandJoint.Index, Vector3>?, touching: Boolean, pulse: HandSqueezePulse, dt: Float): Boolean {
        val sample = joints?.let(::sample)
        if (!touching || sample == null) {
            pulse.reset()
            return false
        }
        return pulse.update(sample, dt) != null
    }

    private fun touches(joints: Map<HandJoint.Index, Vector3>, radius: Float, top: Float): Boolean =
        CONTACT_JOINTS.any { index -> joints[index]?.let { distanceToBag(it, top) <= radius } == true }

    private fun distanceToBag(p: Vector3, top: Float): Float {
        val dx = max(0f, kotlin.math.abs(p.x) - width * 0.5f)
        val dz = max(0f, kotlin.math.abs(p.z) - depth * 0.5f)
        val dy = when {
            p.y > top -> p.y - top
            p.y < 0f -> -p.y
            else -> 0f
        }
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    companion object {
        private const val SOURCE = 1

        private val CONTACT_JOINTS = listOf(
            HandJoint.Index.PALM,
            HandJoint.Index.THUMB_DISTAL, HandJoint.Index.THUMB_TIP,
            HandJoint.Index.INDEX_DISTAL, HandJoint.Index.INDEX_TIP,
            HandJoint.Index.MIDDLE_DISTAL, HandJoint.Index.MIDDLE_TIP,
            HandJoint.Index.RING_DISTAL, HandJoint.Index.RING_TIP,
            HandJoint.Index.LITTLE_DISTAL, HandJoint.Index.LITTLE_TIP,
        )
        private val TIPS = listOf(
            HandJoint.Index.THUMB_TIP, HandJoint.Index.INDEX_TIP, HandJoint.Index.MIDDLE_TIP,
            HandJoint.Index.RING_TIP, HandJoint.Index.LITTLE_TIP,
        )
        private val HEIGHT_TIPS = setOf(HandJoint.Index.INDEX_TIP, HandJoint.Index.MIDDLE_TIP, HandJoint.Index.RING_TIP)

        /** Average height of palm and three fingertips, and the mean fingertip distance to the palm. */
        fun sample(joints: Map<HandJoint.Index, Vector3>): HandSqueezeSample? {
            val palm = joints[HandJoint.Index.PALM] ?: return null
            var height = palm.y
            var spread = 0f
            for (index in TIPS) {
                val tip = joints[index] ?: return null
                val dx = tip.x - palm.x
                val dy = tip.y - palm.y
                val dz = tip.z - palm.z
                spread += sqrt(dx * dx + dy * dy + dz * dz) / TIPS.size
                if (index in HEIGHT_TIPS) height += tip.y
            }
            return HandSqueezeSample(height / 4f, spread)
        }
    }
}
