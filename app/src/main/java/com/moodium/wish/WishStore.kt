package com.moodium.wish

import android.content.Context
import android.util.AtomicFile
import com.moodium.bubble.BubbleWorld
import com.moodium.calibration.Point3
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.time.Instant
import java.util.UUID

data class InkPoint(val u: Float, val v: Float)
typealias Ink = List<List<InkPoint>>

data class Wish(
    val id: String, val folder: String, val createdAt: String, val ink: Ink,
    val position: Point3, val yaw: Float, val preset: String? = null,
)
data class WishPreset(val id: String, val label: String, val ink: Ink)

val BubbleWorld.wishFolder: String
    get() = when (this) {
        BubbleWorld.Candy -> "MoodiumBubbleWorld/Candy/"
        BubbleWorld.Mint -> "MoodiumBubbleWorld/Candy/Nested/"
        BubbleWorld.Forest -> "MoodiumBubbleWorld/"
        BubbleWorld.Snow -> "MoodiumBubbleWorld/NestedNature/"
    }

class WishStore(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "wish_chimes.json"))

    private fun document(): JSONObject = try {
        JSONObject(file.readFully().decodeToString()).also {
            require(it.getInt("version") == 1)
            it.getJSONArray("chimes")
        }
    } catch (_: FileNotFoundException) {
        JSONObject().put("version", 1).put("chimes", JSONArray())
    }

    fun load(): List<Wish> = synchronized(lock) {
        val records = document().getJSONArray("chimes")
        (0 until records.length()).mapNotNull { index ->
            runCatching {
                val record = records.getJSONObject(index)
                val coordinates = record.getJSONArray("position")
                val position = Point3(coordinates.getDouble(0).toFloat(), coordinates.getDouble(1).toFloat(),
                    coordinates.getDouble(2).toFloat())
                val yaw = record.optDouble("yaw", 0.0).toFloat()
                require(listOf(position.x, position.y, position.z, yaw).all(Float::isFinite))
                Wish(record.getString("id"), record.getString("folder"), record.getString("createdAt"),
                    decodeInk(record.getJSONArray("strokes")), position, yaw,
                    record.optString("preset").takeUnless { it.isBlank() || it == "null" })
            }.getOrNull()?.takeIf { wish -> wish.ink.any { it.size >= 2 } }
        }.asReversed()
    }

    fun presets(english: Boolean): List<WishPreset> {
        val language = if (english) "en" else "zh"
        val data = context.assets.open("wish/wish_presets.json").bufferedReader().use { it.readText() }
        val entries = JSONObject(data).getJSONArray("presets")
        return listOf("peace_joy", "happy", "good_vibes", "stay_well", "let_go").mapNotNull { id ->
            (0 until entries.length()).asSequence().map(entries::getJSONObject).firstOrNull {
                it.getString("lang") == language && it.getString("id") == id
            }?.let { WishPreset(id, it.getString("chip"), decodeInk(it.getJSONArray("strokes"))) }
        }
    }

    fun save(world: BubbleWorld, layer: Int, position: Point3, yaw: Float, ink: Ink, preset: String?) = synchronized(lock) {
        require(ink.any { it.size >= 2 })
        val doc = document()
        val candy = world == BubbleWorld.Candy || world == BubbleWorld.Mint
        doc.getJSONArray("chimes").put(JSONObject()
            .put("id", UUID.randomUUID().toString()).put("world", if (candy) "candy" else "nature")
            .put("folder", world.wishFolder)
            .put("layer", layer)
            .put("createdAt", Instant.now().toString())
            .put("position", JSONArray(listOf(position.x, position.y, position.z))).put("yaw", yaw.toDouble())
            .put("preset", preset ?: JSONObject.NULL)
            .put("strokes", JSONArray(ink.map { stroke -> JSONArray(stroke.map { JSONArray(listOf(it.u, it.v)) }) })))
        val output = file.startWrite()
        try {
            output.write(doc.toString().encodeToByteArray())
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    private fun decodeInk(value: JSONArray): Ink = (0 until value.length()).map { i ->
        val stroke = value.getJSONArray(i)
        (0 until stroke.length()).map { j ->
            val point = stroke.getJSONArray(j)
            val u = point.getDouble(0).toFloat()
            val v = point.getDouble(1).toFloat()
            require(u.isFinite() && v.isFinite())
            InkPoint(u.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        }
    }

    private companion object { val lock = Any() }
}
