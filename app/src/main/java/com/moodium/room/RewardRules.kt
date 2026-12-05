package com.moodium.room

import com.moodium.calibration.Point3
import com.moodium.domain.World
import kotlin.math.sqrt
import kotlin.random.Random

/** CandyRainRewardController + CandyBurstController. Reward centre is on the bag's right-hand tabletop. */
object RewardRules {
    const val MAX_SHOWER = 35
    const val MAX_BURST = 32
    const val RATE = 8f
    const val GROUNDED_SECONDS = 5f
    const val DISSOLVE_SECONDS = 0.22f
    val natureModels = listOf("MiniFlower", "MiniClover", "MiniMushroom")
    val natureSizes = mapOf("MiniFlower" to 0.97761515f, "MiniClover" to 0.97904605f, "MiniMushroom" to 0.99860346f)
    fun models(world: World) = if (world == World.Candy) AmbientCandyRules.MODELS + "Chocolate_Capsule" else natureModels
    fun size(model: String, shower: Boolean): Float = if (model in natureSizes) {
        natureSizes.getValue(model) * if (shower) 0.375f else 0.05f * 1.5f
    } else {
        (AmbientCandyRules.SIZES[model] ?: 0.08f) * if (shower) 0.15f / 0.04f else 0.05f * 1.25f / 0.04f
    }
    fun showerCentre(bag: Point3, halfWidth: Float, forwardX: Float, forwardZ: Float): Point3 {
        val distance = halfWidth + 0.18f
        return Point3(bag.x - forwardZ * distance, bag.y, bag.z + forwardX * distance)
    }
    fun near(point: Point3, hand: V3, radius: Float): Boolean {
        val x = point.x - hand.x; val y = point.y - hand.y; val z = point.z - hand.z
        return x*x + y*y + z*z <= radius*radius
    }
    fun create(world: World, centre: Point3, shower: Boolean, random: Random): AmbientCandy {
        fun range(a: Float, b: Float) = a + random.nextFloat() * (b-a)
        val angle = range(0f, Math.PI.toFloat() * 2f)
        val side = if (shower) 0.1f else 0.025f
        return AmbientCandy(
            (if (!shower && world == World.Candy) AmbientCandyRules.MODELS else models(world)).random(random),
            Point3(centre.x + range(-side, side), centre.y + if (shower) range(0.45f,0.62f) else 0.025f,
                centre.z + range(-side,side)),
            Point3(kotlin.math.cos(angle) * if (shower) 0.06f else 0.24f,
                if (shower) range(-0.08f,-0.02f) else range(0.55f,0.85f),
                kotlin.math.sin(angle) * if (shower) 0.05f else 0.24f),
            Point3(range(-240f,240f),range(-240f,240f),range(-240f,240f)),
            Point3(range(0f,360f),range(0f,360f),range(0f,360f)),
        )
    }
}
