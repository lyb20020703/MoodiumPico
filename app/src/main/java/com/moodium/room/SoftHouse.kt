package com.moodium.room

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** The house GLBs have one material and position/normal/UV streams. Only positions change on touch. */
internal class SoftHouse private constructor(private val node: Entity, private val root: Entity,
    private val mesh: MeshResource, private val rest: FloatArray, private val normals: FloatArray,
    private val units: Float) {
    private val posed = rest.copyOf()
    private val bounds = mesh.getBoundingBox()
    private var moving = false

    fun touch(fingers: List<V3>) {
        val radius = .11f * units
        val local = fingers.map { node.convertPositionFrom(Vector3(it.x,it.y,it.z),root) }.filter {
            it.x in bounds.min.x-radius..bounds.max.x+radius && it.y in bounds.min.y-radius..bounds.max.y+radius &&
                it.z in bounds.min.z-radius..bounds.max.z+radius
        }
        if (local.isEmpty() && !moving) return
        var changed = false
        val rr = radius*radius
        for (i in rest.indices step 3) {
            var strength = 0f
            for (finger in local) {
                val dx = rest[i]-finger.x
                val dy = rest[i+1]-finger.y
                val dz = rest[i+2]-finger.z
                val d = dx*dx+dy*dy+dz*dz
                if (d < rr) strength = maxOf(strength, 1f-sqrt(d)/radius)
            }
            val depth = strength*strength*.045f*units
            for (j in i..i+2) {
                val target = rest[j]-normals[j]*depth
                val delta = target-posed[j]
                if (abs(delta) > .00005f*units) {
                    posed[j] += delta * (if (depth > 0f) .65f else .38f)
                    changed = true
                } else posed[j] = target
            }
        }
        if (changed || moving) mesh.updateRawMeshVertexBuffer(0) {
            it.order(ByteOrder.nativeOrder()).asFloatBuffer().put(posed)
            true
        }
        moving = changed
    }

    companion object {
        fun create(entity: Entity, room: Entity): SoftHouse? {
            val component = entity.components[ModelComponent::class.java]
                ?: return entity.getChildren().firstNotNullOfOrNull { create(it, room) }
            val original = component.mesh
            val rest = original.getPositions()
            val normals = original.getNormals() ?: return null
            val uv = original.getUv0() ?: return null
            val indices = original.getTriangleIndices()
            if (rest.isEmpty() || normals.size != rest.size || uv.size != rest.size/3*2 || indices.isEmpty()) return null
            val descriptor = RawMeshDescriptorBuilder().use { builder ->
                builder.vertexCount(rest.size/3).indexCount(indices.size).indexType(MeshIndexSizeType.UNSIGNED_INT)
                    .isDynamic(true).boundingBox(original.getBoundingBox()).addSubMesh(0,indices.size,0,"House")
                listOf(MeshVertexAttribute.POSITION, MeshVertexAttribute.NORMAL, MeshVertexAttribute.UV0).forEachIndexed { slot, attribute ->
                    builder.streamLayout(RawMeshStreamLayout(bufferSlot=slot,stride=if(slot==2) 8 else 12))
                    builder.streamAttribute(RawMeshStreamAttribute(attribute,
                        if(slot==2) MeshVertexAttributeType.FLOAT2 else MeshVertexAttributeType.FLOAT3, streamLayoutIndex=slot))
                }
                builder.build()
            }
            val raw = RawMesh.create(descriptor)
            if (!raw.isValid()) return null
            for ((slot, data) in listOf(rest,normals,uv).withIndex()) {
                if (!raw.populateVertexBuffer(slot) { it.order(ByteOrder.nativeOrder()).asFloatBuffer().put(data); true }) return null
            }
            if (!raw.populateIndicesBuffer { it.order(ByteOrder.nativeOrder()).asIntBuffer().put(indices); true }) return null
            val dynamic = MeshResource.createWithRawMesh(raw,"SoftHouse")
            val a = entity.convertPositionFrom(Vector3(0f),room)
            val b = entity.convertPositionFrom(Vector3(1f,0f,0f),room)
            val units = V3(a.x,a.y,a.z).distance(V3(b.x,b.y,b.z))
            component.mesh = dynamic
            return SoftHouse(entity,room,dynamic,rest,normals,units)
        }
    }
}
