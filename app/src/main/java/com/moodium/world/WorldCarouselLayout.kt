package com.moodium.world

import kotlin.math.abs
import kotlin.math.pow

/** Port of Unity's WorldCarouselLayout plus the serialized values of its controller. */
object WorldCarouselLayout {
    const val DISTANCE = 0.75f
    const val DROP_BELOW_EYES = 0.08f
    const val RECENTER_ANGLE = 50f
    const val ITEM_SPACING = 0.58f
    const val SIDE_SCALE = 0.7f
    const val SIDE_ALPHA = 0.55f
    const val SIDE_YAW = 20f
    const val SWIPE_THRESHOLD = 0.06f
    const val SWITCH_SECONDS = 0.35f
    const val MODEL_SIZE = 0.44f
    const val DEPTH_PER_STEP = 0.06f

    fun resolveSwipe(selected: Int, displacement: Float, threshold: Float = SWIPE_THRESHOLD, count: Int = 2): Int =
        if (abs(displacement) < threshold) {
            selected
        } else {
            (selected + if (displacement < 0) 1 else -1).coerceIn(0, count - 1)
        }

    fun ease(t: Float): Float = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)

    fun x(index: Int, selection: Float, spacing: Float = ITEM_SPACING): Float = (index - selection) * spacing

    fun depth(index: Int, selection: Float): Float = abs(index - selection) * DEPTH_PER_STEP

    fun yaw(index: Int, selection: Float): Float = -(index - selection) * SIDE_YAW

    fun scale(index: Int, selection: Float, sideScale: Float = SIDE_SCALE): Float =
        lerp(1f, sideScale, abs(index - selection).coerceIn(0f, 1f))

    fun alpha(index: Int, selection: Float, sideAlpha: Float = SIDE_ALPHA): Float =
        lerp(1f, sideAlpha, abs(index - selection).coerceIn(0f, 1f))

    private fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t
}
