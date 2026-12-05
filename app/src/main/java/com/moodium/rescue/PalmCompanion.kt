package com.moodium.rescue

import com.moodium.room.V3
import com.moodium.spatial.transform
import com.moodium.world.MoodiAnimator
import com.moodium.world.MoodiClip
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.sin

internal data class CompanionHand(val palm: V3, val up: Float, val extended: Int, val tip: V3?)
internal class PalmCompanion(private val moodi: Entity, private var home: V3, private val say: (String) -> Unit) {
    private enum class Stage { Free, Coming, Perched, Leaving }
    private var stage = Stage.Free
    private var side = -1
    private var position = home
    private var start = home
    private var elapsed = 0f
    private var lost = 0f
    private var flip = 0f
    private var walk = 0f
    private var cooldown = 0f
    private var lifted = false
    private var touching = false
    private var pats = 0
    private var restAnchor: V3? = null
    private var still = 0f
    private var restSpoken = false
    private var previousSpeed = 0f
    private var shakeCooldown = 0f

    fun follow(eye: V3, gaze: V3, dt: Float, clock: Float, waypoint: V3?) {
        val flat = V3(gaze.x, 0f, gaze.z).normalized()
        if (flat.length < .5f) return
        if (restAnchor?.let { V3(it.x-eye.x,0f,it.z-eye.z).length < .3f } == true) still += dt
        else { restAnchor = eye; still = 0f; restSpoken = false }
        val resting = still >= 8f
        if (resting && !restSpoken && stage == Stage.Free) { say("E1"); restSpoken = true }
        val right = V3(-flat.z, 0f, flat.x)
        home = eye + flat * (if (resting) .5f else .65f) + right * .22f +
            V3.UP * ((if (resting) -.28f else -.45f) + sin(clock*2f)*.015f)
        if (!resting && waypoint != null) home = waypoint
        if (stage == Stage.Free) place(position + (home-position)*(1f-kotlin.math.exp(-6f*dt)))
    }

    private var lastEye: V3? = null
    private var lastPalm: V3? = null

    fun reset() {
        stage = Stage.Free
        side = -1
        elapsed = 0f
        lastPalm = null
        lastEye = null
        place(home)
    }

    fun update(hands: List<CompanionHand?>, eye: V3, dt: Float) {
        val headSpeed = lastEye?.distance(eye)?.div(dt) ?: 0f
        lastEye = eye
        cooldown = (cooldown - dt).coerceAtLeast(0f)
        if (stage == Stage.Free) {
            val candidate = hands.indexOfFirst { it != null && it.up >= .574f && it.extended >= 3 &&
                it.palm.distance(eye) in .2f.. .7f }
            if (candidate < 0 || cooldown > 0f) { elapsed = 0f; side = -1; lastPalm = null; return }
            val palm = hands[candidate]!!.palm
            if (side != candidate || (lastPalm?.distance(palm) ?: 0f) / dt > .3f) elapsed = 0f
            lastPalm = palm
            side = candidate
            elapsed += dt
            if (elapsed >= .5f) {
                start = position
                stage = Stage.Coming
                elapsed = 0f
                lost = 0f
                say("B1")
            }
            return
        }
        if (stage == Stage.Leaving) {
            elapsed += dt
            travel(home, elapsed / .7f)
            if (elapsed >= .7f) { reset(); cooldown = 1f }
            return
        }
        val hand = hands[side]
        if (hand == null) {
            lost += dt
            if (lost >= if (touching) 1.5f else .4f) release(null)
            return
        }
        lost = 0f
        val target = hand.palm + V3.UP * .075f
        if (stage == Stage.Coming) {
            elapsed += dt
            val t = elapsed / (start.distance(target) / .9f).coerceIn(.6f, .9f)
            travel(target, t)
            if (t >= 1f) {
                stage = Stage.Perched
                say("B2")
                lifted = false
                touching = false
                pats = 0
                walk = 0f
                flip = 0f
                lastPalm = hand.palm
            }
            return
        }
        place(target)
        val near = hands[1-side]?.tip?.distance(target)?.let { it < .075f } == true
        if (near && !touching) {
            pats++
            MoodiAnimator.play(moodi, if (pats % 3 == 0) MoodiClip.Happy else MoodiClip.Touched)
            say(if (pats % 3 == 0) "C3" else "C2")
        }
        touching = near
        if (!lifted && hand.palm.distance(eye) < .35f) {
            lifted = true
            MoodiAnimator.play(moodi, MoodiClip.Wave)
            say("C4")
        }
        val velocity = (hand.palm - (lastPalm ?: hand.palm)) * (1f / dt)
        lastPalm = hand.palm
        shakeCooldown = (shakeCooldown-dt).coerceAtLeast(0f)
        val speed = velocity.length
        if (!near && speed > .35f && (speed-previousSpeed)/dt > 2.5f && shakeCooldown == 0f) {
            say("C5")
            shakeCooldown = 5f
        }
        previousSpeed = speed
        flip = if (!near && hand.up < .2f) flip + dt else 0f
        walk = if (headSpeed > .4f) walk + dt else 0f
        if (walk >= 1.5f) release("D2")
        else if (flip >= .25f || (!near && (velocity dot (hand.palm - eye).normalized()) > .8f)) release("D1")
    }

    private fun release(line: String?) {
        line?.let(say)
        start = position
        stage = Stage.Leaving
        elapsed = 0f
        MoodiAnimator.play(moodi, MoodiClip.Idle, loop = true)
    }

    private fun travel(to: V3, fraction: Float) {
        val t = fraction.coerceIn(0f, 1f)
        val k = t * t * (3f - 2f * t)
        place(start + (to - start) * k + V3.UP * (.1f * sin(k * Math.PI.toFloat())))
    }

    private fun place(point: V3) {
        position = point
        moodi.transform().setPosition(Vector3(point.x, point.y, point.z))
    }
}
