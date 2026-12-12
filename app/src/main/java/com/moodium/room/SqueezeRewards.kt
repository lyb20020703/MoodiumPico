package com.moodium.room

import com.moodium.calibration.Point3
import com.moodium.domain.World
import com.moodium.spatial.fitModel
import com.moodium.spatial.transform
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.random.Random

/** Bounded cloned props with the existing ambient gravity rules; no per-frame asset loading. */
class SqueezeRewards(
    private val scope: CoroutineScope,
    private val root: Entity,
    private val world: World,
    private val bag: Point3,
    private val bagTop: Float,
    private val floorY: Float,
    forwardX: Float,
    forwardZ: Float,
    private val loadModel: suspend (String) -> Entity?,
    private val bagHalfWidth: Float = .20f,
    private val onTouch: (Point3) -> Unit = {},
    private val random: Random = Random.Default,
    private val burstOrigin: () -> Point3 = { Point3(bag.x, bag.y + bagTop, bag.z) },
) {
    private data class Item(val body: AmbientCandy, val entity: Entity, val size: Float, val shower: Boolean,
        var landedFor: Float = 0f, var disappearing: Float = -1f,
        var cracking: Boolean = false)
    private data class Pop(val entity: Entity, var position: Point3, val velocity: Point3, val size: Float,
        val lifetime: Float, var age: Float = 0f)
    private val templates = mutableMapOf<String, Entity>()
    private val items = mutableListOf<Item>()
    private val pops = mutableListOf<Pop>()
    private val dust = mutableListOf<Pop>()
    private var frostIntensity = 0f
    private var dustOwed = 0f
    private var frostComplete = false
    private val jobs = mutableListOf<Job>()
    private val showerCentre = RewardRules.showerCentre(bag, bagHalfWidth, forwardX, forwardZ)
    private var owed = 0f
    private var reserved = 0
    private var closed = false
    var raining = false
        private set
    init {
        jobs += scope.launch {
            for (name in RewardRules.models(world) + "WhitePop" + if (world == World.Candy) listOf("SugarDust") else emptyList()) {
                val model = loadModel(name) ?: continue
                if (closed) { model.destroy(); break }
                model.enabled = false
                root.addChild(model)
                templates[name] = model
            }
        }
    }
    fun toggleRain() {
        if (closed) return
        raining = !raining
        owed = 0f
        if (!raining) {
            items.filter { it.shower }.forEach { it.entity.destroy() }
            items.removeAll { it.shower }
        }
    }
    fun burst() {
        if (closed) return
        pop(burstOrigin())
        val count = minOf(random.nextInt(2,5), (RewardRules.MAX_BURST - reserved - items.count { !it.shower }).coerceAtLeast(0))
        reserved += count
        jobs.removeAll { !it.isActive }
        jobs += scope.launch {
            repeat(count) {
                if (!closed) spawn(burstOrigin(), false)
                reserved--
                delay(45)
            }
        }
    }
    fun hands(left: HandTips?, right: HandTips?) {
        val tips = listOfNotNull(left?.index,left?.thumb,right?.index,right?.thumb)
        items.forEach { item ->
            if (item.body.age >= 0.2f && item.disappearing < 0 && tips.any {
                RewardRules.near(item.body.position,it,(item.size * 0.35f).coerceIn(0.035f,0.09f))
            }) {
                onTouch(item.body.position)
                if (item.body.model == "Chocolate_Capsule") {
                    shells(item.entity, true)
                    item.cracking = com.moodium.world.MoodiAnimator.play(item.entity,"ChocolateCrack")
                }
                disappear(item)
            }
        }
    }
    fun tick(delta: Float, eye: Point3, energy: Float) {
        if (closed) return
        val dt = delta.coerceIn(0f,0.05f)
        if (world == World.Candy) tickFrost(dt, eye, energy)
        if (raining) {
            owed = (owed + dt * RewardRules.RATE).coerceAtMost(1f)
            if (owed >= 1f && items.count { it.shower } < RewardRules.MAX_SHOWER) {
                owed -= 1f
                spawn(showerCentre,true)
            }
        }
        val iterator=items.iterator()
        while(iterator.hasNext()) {
            val item=iterator.next()
            if (item.disappearing >= 0) {
                item.disappearing += dt
                val crackTime = if (item.cracking) 1.033f else 0f
                if (item.disappearing < crackTime) continue
                val scale=(1f-(item.disappearing-crackTime)/RewardRules.DISSOLVE_SECONDS).coerceAtLeast(0.0001f)
                item.entity.transform().setScaleVector(Vector3(scale))
                if (item.disappearing >= crackTime+RewardRules.DISSOLVE_SECONDS) { item.entity.destroy();iterator.remove() }
                continue
            }
            val p=item.body.position
            val onTable=RoomGrowthRules.distanceXZ(p,bag) < 0.65f
            val overBag=kotlin.math.abs(p.x-bag.x)<0.20f && kotlin.math.abs(p.z-bag.z)<0.125f
            val ground=(if(onTable) bag.y + if(overBag) bagTop else 0f else floorY) + item.size * 0.2f
            AmbientCandyRules.step(item.body,dt,ground)
            if (item.body.resting) item.landedFor += dt
            place(item)
            if (item.body.age >= 20f || item.shower && item.landedFor >= RewardRules.GROUNDED_SECONDS) disappear(item)
        }
        val popIterator=pops.iterator()
        while(popIterator.hasNext()) {
            val pop=popIterator.next();pop.age+=dt
            if(pop.age>=pop.lifetime) {pop.entity.destroy();popIterator.remove();continue}
            pop.position=Point3(pop.position.x+pop.velocity.x*dt,pop.position.y+pop.velocity.y*dt,pop.position.z+pop.velocity.z*dt)
            val p=pop.position
            val x=eye.x-p.x; val y=eye.y-p.y;val z=eye.z-p.z
            pop.entity.transform().setPosition(Vector3(p.x,p.y,p.z))
                .setEulerAngles(EulerAngles((-atan2(y,sqrt(x*x+z*z))*180f/Math.PI.toFloat()),atan2(x,z)*180f/Math.PI.toFloat(),0f))
                .setScaleVector(Vector3(pop.size*(1f-pop.age/pop.lifetime)))
        }
    }
    fun suspendFrost() {
        dust.forEach { it.entity.destroy() }
        dust.clear()
        dustOwed = 0f
    }

    private fun tickFrost(dt: Float, eye: Point3, energy: Float) {
        val template = templates["SugarDust"] ?: return
        frostIntensity += (energy - frostIntensity).coerceIn(-dt * .22f, dt * .22f)
        fun smooth(value: Float): Float {
            val k = value.coerceIn(0f, 1f)
            return k * k * (3f - 2f * k)
        }
        val intensity = frostIntensity
        val curve = if (intensity < .2f) intensity / .2f * .035f else .035f + .965f * smooth((intensity-.2f)/.8f)
        val full = smooth((intensity - .82f)/.18f)
        val rate = 34f * curve + (115f - 34f * curve) * full
        dustOwed += dt * rate
        if (energy >= .999f && !frostComplete) { dustOwed += 38f; frostComplete = true }
        while (dustOwed >= 16f) {
            dustOwed -= 16f
            val mesh = template.clone(Entity.CloneOptions(true, true)) ?: break
            root.addChild(mesh)
            val position = Point3(eye.x + random.nextFloat() - .5f, eye.y + .6f, eye.z + random.nextFloat() - .5f)
            mesh.transform().setPosition(Vector3(position.x, position.y, position.z))
                .setEulerAngles(EulerAngles(0f, random.nextFloat() * 360f, 0f))
            mesh.enabled = true
            dust += Pop(mesh, position, Point3((random.nextFloat()-.5f)*.07f,
                -.03f - random.nextFloat()*.065f - .17f*full, (random.nextFloat()-.5f)*.06f),
                1f, 4.2f + random.nextFloat()*2.6f - full)
        }
        val iterator = dust.iterator()
        while (iterator.hasNext()) {
            val batch = iterator.next()
            batch.age += dt
            if (batch.age >= batch.lifetime) { batch.entity.destroy(); iterator.remove(); continue }
            val p = batch.position
            val v = batch.velocity
            batch.position = Point3(p.x + v.x*dt, p.y + v.y*dt, p.z + v.z*dt)
            batch.entity.transform().setPosition(Vector3(batch.position.x,batch.position.y,batch.position.z))
        }
    }
    fun clear() {
        suspendFrost()
        closed=true;raining=false
        jobs.forEach { it.cancel() };jobs.clear();reserved=0
        items.forEach { it.entity.destroy() };items.clear()
        pops.forEach { it.entity.destroy() };pops.clear()
        templates.values.forEach { it.destroy() };templates.clear()
    }
    private fun spawn(centre: Point3, shower: Boolean) {
        val body=RewardRules.create(world,centre,shower,random)
        val model=templates[body.model]?.clone(Entity.CloneOptions(true,true)) ?: return
        model.enabled=true
        val holder=Entity();root.addChild(holder);holder.addChild(model)
        val size=RewardRules.size(body.model,shower)
        if (body.model == "Chocolate_Capsule") shells(model,false)
        fitModel(model,holder,size)
        val item=Item(body,holder,size,shower);items+=item;place(item)
    }
    private fun shells(entity: Entity, cracked: Boolean) {
        when(entity.getName()) {
            "Shell_Normal" -> entity.enabled = !cracked
            "Shell_Crack_Pieces_New" -> entity.enabled = cracked
        }
        entity.getChildren().forEach { shells(it,cracked) }
    }
    private fun place(item: Item) {
        val p=item.body.position;val r=item.body.rotation
        item.entity.transform().setPosition(Vector3(p.x,p.y,p.z)).setEulerAngles(EulerAngles(r.x,r.y,r.z))
    }
    private fun disappear(item: Item) {
        if(item.disappearing>=0) return
        item.disappearing=0f;pop(item.body.position)
    }
    private fun pop(centre: Point3) {
        val template=templates["WhitePop"] ?: return
        repeat(minOf(18,(96-pops.size).coerceAtLeast(0))) {
            val entity=template.clone(Entity.CloneOptions(true,true)) ?: return@repeat
            entity.enabled=true;root.addChild(entity)
            val x=random.nextFloat()*2-1;val y=random.nextFloat()*2-1;val z=random.nextFloat()*2-1
            val normal=sqrt(x*x+y*y+z*z).coerceAtLeast(0.01f)
            val speed=0.32f+random.nextFloat()*0.38f
            pops+=Pop(entity,centre,Point3(x/normal*speed,y/normal*speed,z/normal*speed),
                0.008f+random.nextFloat()*0.01f,0.26f+random.nextFloat()*0.2f)
        }
    }
}
