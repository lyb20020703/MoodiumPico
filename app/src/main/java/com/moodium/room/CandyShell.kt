package com.moodium.room

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

/** An independent translucent skin over the scanned triangles, revealed outwards from the bag. */
internal class CandyShell(root: Entity, surface: RoomSurface, origin: V3) {
    private val layers = mutableListOf<Pair<Int,Entity>>()
    private var shown = -1
    init {
        val bands = surface.triangles.groupBy { triangle ->
            (triangle.closest(origin).distance(origin) / 2.5f * 8).toInt()
        }
        for ((band, triangles) in bands) {
            if (band !in 0..7) continue
            val positions = ArrayList<Vector3>(triangles.size*3)
            val normals = ArrayList<Vector3>(triangles.size*3)
            for (triangle in triangles) {
                val normal = if ((triangle.normal dot (origin-triangle.a)) >= 0f) triangle.normal else -triangle.normal
                for (point in if (normal == triangle.normal) listOf(triangle.a,triangle.b,triangle.c)
                    else listOf(triangle.a,triangle.c,triangle.b)) {
                    val p = point + normal*.006f
                    positions.add(Vector3(p.x,p.y,p.z))
                    normals.add(Vector3(normal.x,normal.y,normal.z))
                }
            }
            val mesh = MeshResource.createWithMeshModel(MeshModel(positions,positions.indices.toList(),normals),name="CandyShell$band")
            val material = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                val t = band/7f
                setBaseColor(Color4(1f-.32f*t,.58f-.03f*t,.78f+.22f*t,1f))
                setOpacity(.12f)
                setRoughness(.18f)
            }
            val entity = Entity()
            entity.components[ModelComponent::class.java] = ModelComponent(mesh,material)
            entity.enabled = false
            root.addChild(entity)
            layers.add(band to entity)
        }
    }

    fun progress(value: Float) {
        val level = if (value < .2f) -1 else (((value-.2f)/.8f)*8).toInt().coerceAtMost(7)
        if (level == shown) return
        shown = level
        layers.forEach { (band, entity) -> entity.enabled = band <= shown }
    }
}
