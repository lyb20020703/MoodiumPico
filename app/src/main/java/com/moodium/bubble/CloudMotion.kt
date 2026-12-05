package com.moodium.bubble

import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.pow
import kotlin.math.sin

/** Drives the point layers only. The panoramic sky and the coordinate frame of saved wishes stay fixed. */
internal class CloudMotion(model: Entity, private val candy: Boolean) {
    private data class Layer(val node: Entity, val id: Int, val radius: Float, var tint: Int = 0)
    private val layers = mutableListOf<Layer>()
    private var time = 0f
    private var rippleAt = -100f
    private var wind = 0f
    private var nextUpdate = 0f
    init {
        fun collect(entity: Entity) {
            val index = entity.getName().substringAfter("CloudLayer_", "").takeWhile(Char::isDigit).toIntOrNull()
            if (index != null && entity.components[ModelComponent::class.java] != null) {
                layers += Layer(entity,index,1.22f.pow(index+.5f)-1f)
            } else entity.getChildren().forEach(::collect)
        }
        collect(model)
    }

    fun ripple(): Boolean {
        if (time-rippleAt < 2.5f) return false
        rippleAt=time
        return true
    }

    fun tick(dt: Float, inside: Boolean) {
        time += dt
        val goal = if (inside) 1f else .3f
        wind += (goal-wind).coerceIn(-dt*2,dt/1.5f)
        if (time < nextUpdate) return
        nextUpdate=time+.05f
        for (layer in layers) {
            val phase=layer.id*.83f
            layer.node.transform().setPosition(Vector3(sin(time*.83f+phase)*.012f*wind,
                sin(time*1.13f+phase)*.018f*wind,sin(time*.61f-phase)*.009f*wind))
            val age=time-rippleAt-layer.radius/6f
            val tint=when { !inside || age<0f || age>.43f -> 0; age<.18f -> 2; else -> 1 }
            if (layer.tint==tint) continue
            layer.tint=tint
            val k=tint*.5f
            val color=if(candy) Color4(1f,1f-.14f*k,1f-.07f*k,1f)
                else Color4(1f,1f-.05f*k,1f-.18f*k,1f)
            val model=layer.node.components[ModelComponent::class.java] ?: continue
            if(model.materials.size==0) continue
            when(val material=model.materials[0]) {
                is UnlitMaterial -> material.setBaseColor(color)
                is PhysicallyBasedMaterial -> material.setBaseColor(color)
            }
        }
    }
}
