package com.moodium.room

import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Keeps the companion on scanned ground. A missing floor or an obstacle cancels the route. */
internal class WalkGuide(root: Entity, private val floor: Float, surface: RoomSurface, candy: Boolean) {
    // Route checks cast vertical rays only. Bucket the scan once so a floor query visits
    // triangles under that tile rather than crossing the entire room for every footprint.
    private val tiles = HashMap<Pair<Int,Int>,MutableList<Tri>>()
    private val large = mutableListOf<Tri>()
    private fun tile(value: Float) = kotlin.math.floor(value*2f).toInt()
    init {
        for (t in surface.triangles) {
            val xs=tile(minOf(t.a.x,t.b.x,t.c.x))..tile(maxOf(t.a.x,t.b.x,t.c.x))
            val zs=tile(minOf(t.a.z,t.b.z,t.c.z))..tile(maxOf(t.a.z,t.b.z,t.c.z))
            if ((xs.last-xs.first+1).toLong()*(zs.last-zs.first+1) > 256) large += t
            else for(x in xs) for(z in zs) tiles.getOrPut(x to z) { mutableListOf() }.add(t)
        }
    }
    private fun vertical(origin: V3, direction: V3, limit: Float): SurfaceHit? {
        var hit: SurfaceHit? = null
        fun check(tri: Tri) {
            val distance=tri.ray(origin,direction) ?: return
            if(distance > limit || distance >= (hit?.distance ?: Float.MAX_VALUE)) return
            val normal=if ((tri.normal dot direction)>0f) -tri.normal else tri.normal
            hit=SurfaceHit(origin+direction*distance,normal,distance)
        }
        tiles[tile(origin.x) to tile(origin.z)]?.forEach(::check)
        large.forEach(::check)
        return hit
    }
    private val material = UnlitMaterial.create().apply {
        setBaseColor(if(candy) Color4(1f,.62f,.81f,1f) else Color4(.55f,.90f,.67f,1f))
    }
    private val dots = List(12) {
        Entity().also { dot ->
            dot.components[ModelComponent::class.java] = ModelComponent(MeshResource.createSphere(.009f),material)
            root.addChild(dot)
            dot.enabled = false
        }
    }
    private var target: V3? = null
    private var leader: V3? = null
    private var nextCheck = 0f

    private fun ground(p: V3): V3? {
        val hit = vertical(V3(p.x,floor+.32f,p.z),-V3.UP,.48f) ?: return null
        return hit.point.takeIf { hit.normal.y > .86f && abs(it.y-floor) < .14f }
    }

    private fun safe(from: V3, to: V3): Boolean {
        val direction = (to-from).normalized()
        val side = V3(-direction.z,0f,direction.x)
        val distance = from.distance(to)
        val count = kotlin.math.ceil(distance/.20f).toInt().coerceAtLeast(1)
        for (i in 0..count) {
            val centre = from + direction*(distance*i/count)
            for (offset in listOf(-.2f,0f,.2f)) {
                val at = ground(centre+side*offset) ?: return false
                if (vertical(at+V3.UP*.12f,V3.UP,1.6f) != null) return false
            }
        }
        return true
    }

    fun tick(eye: V3, gaze: V3, dt: Float, time: Float): V3? {
        val feet = V3(eye.x,floor,eye.z)
        val forward = V3(gaze.x,0f,gaze.z).normalized()
        if (time >= nextCheck) {
            nextCheck = time+1f
            val old = target
            if (old == null || feet.distance(old)<.4f || !safe(feet,old) || ((old-feet).normalized() dot forward)<.5f) {
                target = null
                for (length in listOf(1.3f,1.1f,.9f,.7f)) {
                    for (angle in listOf(0f,-.524f,.524f,-1.047f,1.047f)) {
                        val direction = V3(forward.x*cos(angle)+forward.z*sin(angle),0f,
                            forward.z*cos(angle)-forward.x*sin(angle))
                        val candidate = feet+direction*length
                        if (safe(feet,candidate)) { target=candidate; leader=feet+direction*.3f; break }
                    }
                    if (target != null) break
                }
            }
            val end = target
            val count = end?.let { (feet.distance(it)/.22f).toInt().coerceIn(1,dots.size) } ?: 0
            dots.forEachIndexed { index, dot ->
                val p = if (index<count && end != null) ground(feet+(end-feet)*((index+1f)/(count+1f))) else null
                dot.enabled=p!=null
                if (p!=null) dot.transform().setPosition(Vector3(p.x,p.y+.018f,p.z))
            }
        }
        val end = target ?: return null
        var lead = leader ?: feet
        if (feet.distance(lead)<1.2f) {
            val delta=end-lead
            lead+=delta.normalized()*minOf(delta.length,.45f*dt)
            leader=lead
        }
        return V3(lead.x,eye.y-.45f+sin(time*2)*.015f,lead.z)
    }
}
