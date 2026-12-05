package com.moodium.room

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.moodium.calibration.Point3
import com.moodium.calibration.ViewerPose
import com.moodium.domain.World
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Stereo stand-in for Unity's AudioSource.PlayClipAtPoint(clip, position, 0.7). */
object RoomSoundRules {
    const val VOLUME = 0.7f
    private const val MIN_DISTANCE = 1f

    /** Left and right gains: logarithmic roll-off past one metre, constant-power pan toward the source. */
    fun gains(viewer: ViewerPose, at: Point3, volume: Float = VOLUME): Pair<Float, Float> {
        val dx = at.x - viewer.position.x
        val dz = at.z - viewer.position.z
        val distance = sqrt(dx * dx + dz * dz)
        val level = volume * (MIN_DISTANCE / distance.coerceAtLeast(MIN_DISTANCE))
        // Viewer right on a Y-up right-handed floor is (-forwardZ, forwardX).
        val pan = if (distance < 0.0001f) 0f else ((dx * -viewer.forwardZ + dz * viewer.forwardX) / distance).coerceIn(-1f, 1f)
        val angle = (pan + 1f) * (PI.toFloat() / 4f)
        // Scaled so a source straight ahead plays at the full level in both ears.
        val centre = sqrt(2f)
        return level * cos(angle) * centre to level * sin(angle) * centre
    }
}

/** Loads grow_candy / grow_nature from assets/sfx and plays them for room rewards and trees. */
class RoomSounds(context: Context, world: World) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val grow = context.assets.openFd("sfx/${if (world == World.Candy) "grow_candy" else "grow_nature"}.m4a")
        .use { pool.load(it, 1) }

    private val touch = context.assets.openFd("wish/chime_ring_${if(world==World.Candy) "candy" else "nature"}_1.wav")
        .use { pool.load(it,1) }
    fun playTouch(at: Point3) {
        val listener = viewer ?: return
        val (left,right) = RoomSoundRules.gains(listener,at,.4f)
        pool.play(touch,left.coerceIn(0f,1f),right.coerceIn(0f,1f),1,0,1f)
    }
    private val vine = (1..3).map { n -> context.assets.openFd("sfx/vine_grow_$n.m4a").use { pool.load(it, 1) } }

    /** The listener for sounds that are not tied to a pose of their own (the vines). */
    var viewer: ViewerPose? = null

    /** NatureVineSound: one of three light vine sounds at half volume where the vine starts. */
    fun playVine(variant: Int, at: Point3) {
        val listener = viewer ?: return
        val (left, right) = RoomSoundRules.gains(listener, at, VineRules.SOUND_VOLUME)
        pool.play(vine[variant.coerceIn(0, 2)], left.coerceIn(0f, 1f), right.coerceIn(0f, 1f), 1, 0, 1f)
    }

    fun playGrow(at: Point3, viewer: ViewerPose) {
        val (left, right) = RoomSoundRules.gains(viewer, at)
        pool.play(grow, left.coerceIn(0f, 1f), right.coerceIn(0f, 1f), 1, 0, 1f)
    }

    fun release() = pool.release()
}
