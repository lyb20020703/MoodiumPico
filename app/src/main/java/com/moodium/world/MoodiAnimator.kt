package com.moodium.world

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.AnimationResource

enum class MoodiClip { Emerge, FallIn, Happy, Idle, Peek, Strain, Touched, Walk, Wave }

/** Plays the clips baked into Moodi_Rigged.glb. */
object MoodiAnimator {
    private const val TAG = "MoodiAnimator"
    private const val LOOP_FOREVER = -1

    fun play(root: Entity, clip: MoodiClip, loop: Boolean = false): Boolean = play(root, clip.name, loop)

    /** Plays the first clip under [root] whose last `|` segment is [clip], e.g. the trees' "swaying". */
    fun play(root: Entity, clip: String, loop: Boolean = false): Boolean {
        val (owner, resource) = find(root, clip) ?: run {
            Log.w(TAG, "Clip $clip was not found on ${root.getName()}")
            return false
        }
        owner.stopAllAnimations()
        owner.playAnimation(if (loop) resource.repeat(LOOP_FOREVER) else resource)
        return true
    }

    private fun find(entity: Entity, clip: String): Pair<Entity, AnimationResource>? {
        entity.getAnimationResources()
            .firstOrNull { it.getName().substringAfterLast('|') == clip }
            ?.let { return entity to it }
        entity.getChildren().forEach { child -> find(child, clip)?.let { return it } }
        return null
    }
}
