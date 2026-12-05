package com.moodium.bubble

import com.moodium.room.V3
import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.EulerAngles
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Reuses the 36 catch objects throughout one bubble visit. Positions are relative to the room. */
internal class CatchFall(private val root: Entity, private val models: Map<String, Entity>,
    private val sound: (String) -> Unit) {
    private data class Bit(val mesh: Entity, val speed: Float, val phase: Float,
        var base: V3 = V3.ZERO, var position: V3 = V3.ZERO, var hand: Int = -1, var age: Float = 0f)
    private val pool = mutableListOf<Bit>()
    private var current: BubbleWorld? = null
    private var next = 0f
    val palms = arrayOfNulls<V3>(2)

    fun clear() {
        pool.forEach { it.mesh.destroy() }
        pool.clear()
        models.values.forEach { it.destroy() }
        palms.fill(null)
        current = null
    }

    fun tick(world: BubbleWorld?, dt: Float, time: Float, eye: V3) {
        val active = world?.takeIf { it == BubbleWorld.Snow || it == BubbleWorld.Mint }
        if (current != active) {
            pool.forEach { it.mesh.destroy() }
            pool.clear()
            current = active
            next = 0f
        }
        if (active == null) return
        val snow = active == BubbleWorld.Snow
        if (time >= next) {
            next = time + 0.3f
            val bit = pool.firstOrNull { !it.mesh.enabled } ?: if (pool.size >= 36) null else {
                val name = if (snow) "Snowflake" else if (pool.size % 2 == 0) "ChocoChip" else "MintShard"
                models[name]?.clone(Entity.CloneOptions(true, true))?.let { mesh ->
                    root.addChild(mesh)
                    Bit(mesh, 0.12f + Random.nextFloat() * 0.1f, Random.nextFloat() * 6.2832f).also(pool::add)
                }
            }
            bit?.let {
                val angle = Random.nextFloat() * 6.2832f
                val radius = sqrt(Random.nextFloat()) * 1.2f
                it.base = eye + V3(radius * cos(angle), 1f, radius * sin(angle))
                it.mesh.enabled = true
                it.mesh.transform().setScaleVector(Vector3(1f))
                it.hand = -1
                it.age = 0f
            }
        }
        val held = IntArray(2)
        pool.filter { it.mesh.enabled && it.hand >= 0 }.forEach { held[it.hand]++ }
        for (bit in pool) {
            if (!bit.mesh.enabled) continue
            if (bit.hand >= 0 && palms[bit.hand] == null) {
                held[bit.hand]--
                bit.base = bit.position
                bit.hand = -1
                bit.mesh.transform().setScaleVector(Vector3(1f))
            }
            if (bit.hand >= 0) {
                bit.position = palms[bit.hand]!! + V3.UP * 0.015f
                bit.age += dt
                if (snow) bit.mesh.transform().setScaleVector(Vector3((1f - bit.age / 2.5f).coerceAtLeast(0f)))
                if (bit.age >= (if (snow) 2.5f else 3f)) { bit.mesh.enabled = false; held[bit.hand]-- }
            } else {
                bit.base -= V3.UP * (dt * bit.speed)
                bit.position = bit.base + V3(sin(time * 2.5f + bit.phase) * 0.03f, 0f, 0f)
                bit.mesh.transform().setEulerAngles(EulerAngles(0f, time * 18f, 0f))
                if (bit.position.y < eye.y - 1.2f) { bit.mesh.enabled = false; continue }
                for (i in palms.indices) {
                    val palm = palms[i] ?: continue
                    if (held[i] < 5 && bit.position.y >= palm.y && palm.distance(bit.position) < 0.07f) {
                        bit.hand = i
                        held[i]++
                        bit.age = 0f
                        val family = if (snow) "snow" else "choco"
                        sound("wish/catch_${family}_${Random.nextInt(3)}.wav")
                        break
                    }
                }
            }
            bit.mesh.transform().setPosition(Vector3(bit.position.x, bit.position.y, bit.position.z))
        }
    }
}
