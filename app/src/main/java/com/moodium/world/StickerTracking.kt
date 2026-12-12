package com.moodium.world

import android.content.Context
import com.moodium.domain.World
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ml.readback.readbackContent
import com.pico.spatial.ml.securemr.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteOrder

internal data class StickerPose(val centre: Vector3, val right: Vector3, val down: Vector3)

internal suspend fun trackSticker(context: Context, world: World, update: (StickerPose?) -> Unit) {
    withContext(Dispatchers.IO) {
        val name = if (world == World.Candy) "candy" else "nature"
        val script = context.assets.open("sticker/pose.js").bufferedReader().use { it.readText() }
            .replace("POSE_REFERENCE", stickerTemplate(context, name))
        val ml = SpatialMLInstance.create(context.applicationContext)
        if (withTimeoutOrNull(8000) { while (!ml.ready) delay(100); true } != true) return@withContext
        val session = checkNotNull(ml.createSession(
            SpatialMLSession.InitInfo(192, 144, 0, 0, 0, SpatialMLSession.ContainerType.DISABLED)
        ))
        val answer = session.newGlobalTensor(Tensor.MultiDimensionalInitInfo(Tensor.DataType.FLOAT32, intArrayOf(1, 10)))
        val pipeline = session.newPipeline()
        val output = pipeline.newPlaceholderLike(answer)
        pipeline.apply {
            val rgb = newLocalTensor(Tensor.MultiDimensionalInitInfo(Tensor.DataType.Image.R8G8B8_U, intArrayOf(144, 192)))
            val gray = newLocalTensor(Tensor.MultiDimensionalInitInfo(Tensor.DataType.Image.R8_U, intArrayOf(144, 192)))
            val intrinsics = newLocalTensor(Tensor.MultiDimensionalInitInfo(Tensor.DataType.FLOAT32, intArrayOf(3, 3)))
            rectifiedVSTAccess(null, rgb, null, intrinsics)
            convertColor(Pipeline.ColorConversion.RGB_TO_GRAY, rgb, gray)
            runJavaScript(script, listOf(gray into "pixels", intrinsics into "intrinsics", output outFrom "result"))
        }
        while (isActive) {
            pipeline.submit(mapOf(output to answer), null, null)
            val pose = answer.readbackContent().use {
                val values = it.buffer.duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer()
                fun vector(i: Int) = Vector3(values[i], values[i + 1], values[i + 2])
                if (values[0] > 0f && (1..9).all { i -> values[i].isFinite() }) {
                    StickerPose(vector(1), vector(4), vector(7))
                } else null
            }
            withContext(Dispatchers.Main.immediate) { update(pose) }
            delay(85)
        }
    }
}

/** The tracker supplies sticker X and Z axes. Rebuild an orthonormal bag transform. */
internal fun StickerPose.bagRotation(): com.pico.spatial.core.math.Quat {
    val x = right
    val y = cross(down, x).let { unit ->
        val length = kotlin.math.sqrt(unit.x * unit.x + unit.y * unit.y + unit.z * unit.z)
        Vector3(unit.x / length, unit.y / length, unit.z / length)
    }
    val z = cross(x, y)
    val w = kotlin.math.sqrt(maxOf(0f, 1f + x.x + y.y + z.z)) / 2f
    fun signed(magnitude: Float, sign: Float) = if (sign < 0f) -magnitude else magnitude
    fun root(v: Float) = kotlin.math.sqrt(maxOf(0f, v)) / 2f
    return com.pico.spatial.core.math.Quat(
        signed(root(1f + x.x - y.y - z.z), y.z - z.y),
        signed(root(1f - x.x + y.y - z.z), z.x - x.z),
        signed(root(1f - x.x - y.y + z.z), x.y - y.x),
        w,
    )
}

private fun cross(a: Vector3, b: Vector3) =
    Vector3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)

internal fun rotateStickerVector(q: com.pico.spatial.core.math.Quat, v: Vector3): Vector3 {
    val axis = Vector3(q.x, q.y, q.z)
    val first = cross(axis, v)
    val second = cross(axis, first)
    return Vector3(v.x + 2f * (q.w * first.x + second.x),
        v.y + 2f * (q.w * first.y + second.y), v.z + 2f * (q.w * first.z + second.z))
}
