package com.moodium.bubble

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.moodium.room.V3
import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ParticleComponent
import com.pico.spatial.core.ecs.particle.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.asin
import kotlin.math.atan2

internal class HandWake(context: Context, root: Entity) {
    private val colors = BubbleWorld.entries.associateWith { world ->
        context.assets.open("bubble/${world.model}.png").use { BitmapFactory.decodeStream(it) }
    }
    private class Emitter(root: Entity) {
        val entity = Entity()
        val particles = ParticleComponent().apply {
            isLoop = true
            isEmitting = false
            lifetime = 1.55f
            startSize = .0105f
            startSpeed = .035f
            maxParticleCount = 350
            isColorGradientEnabled = true
            colorGradient = ParticleColorGradient()
            mainSimulation.simulationSpace = ParticleSpace.WORLD
        }
        var previous: V3? = null
        init { entity.components[ParticleComponent::class.java] = particles; root.addChild(entity) }
    }
    private val hands = List(2) { Emitter(root) }

    fun update(index: Int, point: V3?, eye: V3, gaze: V3, door: BubbleDoor?, dt: Float) {
        val emitter = hands[index]
        if (point == null || door == null || ((point-eye) dot gaze) < .15f) {
            emitter.particles.isEmitting = false
            emitter.previous = null
            return
        }
        val speed = emitter.previous?.distance(point)?.div(dt) ?: 0f
        emitter.previous = point
        emitter.entity.transform().setPosition(Vector3(point.x,point.y,point.z))
        val local = door.wishPosition(com.moodium.calibration.Point3(point.x,point.y,point.z))
        val bitmap = colors[door.current]
        if (local != null && bitmap != null) {
            val direction = V3(local.x,local.y,local.z).normalized()
            val rgb = sample(bitmap, direction)
            emitter.particles.startColor = ParticleColorVaryingProperty(value = Color4(
                Color.red(rgb)/255f, Color.green(rgb)/255f, Color.blue(rgb)/255f, 1f))
        }
        emitter.particles.birthRate = maxOf(14f, 180f * ((speed-.06f)/.64f).coerceIn(0f,1f))
        emitter.particles.isEmitting = true
    }

    private fun sample(bitmap: Bitmap, direction: V3): Int {
        val u = .5 + atan2(direction.x, direction.z) / (2 * Math.PI)
        val v = .5 - asin(direction.y.coerceIn(-1f,1f)) / Math.PI
        return bitmap.getPixel((u*bitmap.width).toInt().mod(bitmap.width),
            (v*bitmap.height).toInt().coerceIn(0,bitmap.height-1))
    }

    fun stop() { hands.forEach { it.particles.isEmitting = false; it.previous = null } }
    fun clear() { hands.forEach { it.entity.destroy() }; colors.values.forEach { it?.recycle() } }
}
