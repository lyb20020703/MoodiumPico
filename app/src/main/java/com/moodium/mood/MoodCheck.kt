package com.moodium.mood

import com.moodium.domain.Mood
import com.moodium.domain.MoodPoint
import com.moodium.domain.MoodPolicy
import com.moodium.domain.World
import java.io.File
import java.util.UUID
import kotlin.math.hypot

enum class MoodInput { Plate, Quick }

/** One check-in, as Unity's MoodCheckSample (pre check only: Unity no longer shows the post-visit panel). */
data class MoodSample(
    val point: MoodPoint,
    val mood: Mood,
    val intensity: Float,
    val input: MoodInput,
    val recommended: World?,
    val english: Boolean,
    val timestampUtc: String,
    val sessionId: String = "",
    val visitId: String = "",
    val entered: World? = null,
)

/** MoodCheckController without its visuals: drag or tap a mood, then confirm. */
class MoodCheck(private val english: Boolean) {
    enum class State { Dragging, Confirming, Done }

    var state = State.Dragging
        private set
    var point = MoodPoint(0f, 0f)
        private set
    var dragging = false
        private set
    private var input = MoodInput.Plate
    val mood: Mood get() = MoodPolicy.classify(point)

    /** Unity: the token can be picked up again only while the panel still asks (also from the confirm step). */
    fun beginDrag(x: Float, y: Float) {
        if (state == State.Done) return
        dragging = true
        place(x, y)
    }

    fun drag(x: Float, y: Float) {
        if (dragging) place(x, y)
    }

    fun endDrag() {
        if (!dragging) return
        dragging = false
        if (state != State.Dragging) return
        input = MoodInput.Plate
        state = State.Confirming
    }

    /** A drag cut short leaves the token where it is without asking to confirm. */
    fun cancelDrag() {
        dragging = false
    }

    fun quick(value: Mood) {
        if (state == State.Done) return
        input = MoodInput.Quick
        point = MoodPolicy.preset(value)
        state = State.Confirming
    }

    fun confirm(timestampUtc: String): MoodSample? {
        if (state != State.Confirming) return null
        state = State.Done
        return MoodSample(
            point = point,
            mood = mood,
            intensity = MoodPolicy.intensity(point),
            input = input,
            recommended = MoodPolicy.recommend(mood),
            english = english,
            timestampUtc = timestampUtc,
        )
    }

    private fun place(x: Float, y: Float) {
        val length = hypot(x, y)
        val k = if (length > 1f) 1f / length else 1f
        point = MoodPoint(x * k, y * k)
    }
}

/** One visitor's session: the check-in before the world and the visit being made (MoodCheckContext). */
class MoodContext(
    private val log: MoodLog? = null,
    private val newId: () -> String = { UUID.randomUUID().toString().replace("-", "") },
) {
    val sessionId = newId()
    var sample: MoodSample? = null
        private set
    var visitId: String? = null
        private set
    var pinches = 0
        private set
    private var world: World? = null
    private var enteredAt = 0.0

    fun checked(value: MoodSample) {
        val stored = value.copy(sessionId = sessionId)
        sample = stored
        log?.mood(stored)
    }

    fun beginVisit(to: World, seconds: Double, timestampUtc: String) {
        val id = newId()
        visitId = id
        world = to
        enteredAt = seconds
        pinches = 0
        sample = sample?.copy(visitId = id, entered = to)
        log?.visit(id, to, "enter", timestampUtc)
    }

    fun pinched() {
        if (visitId != null) pinches++
    }

    fun endVisit(seconds: Double, timestampUtc: String) {
        val id = visitId ?: return
        log?.visit(id, world ?: World.Candy, "leave", timestampUtc, (seconds - enteredAt).coerceAtLeast(0.0), pinches)
        visitId = null
        world = null
        pinches = 0
    }
}

/**
 * The two on-device logs the wish journal reads, one JSON object per line with Unity's names and fields
 * (MoodCheckLog, WishJournalVisitLog). Nothing is sent anywhere; a failed write is only reported.
 */
class MoodLog(private val directory: File, private val onError: (Exception) -> Unit = {}) {
    fun mood(sample: MoodSample) = append(MOOD_FILE, moodLine(sample))

    fun visit(id: String, world: World, event: String, timestampUtc: String, seconds: Double = 0.0, pinches: Int = 0) =
        append(VISIT_FILE, visitLine(id, world, event, timestampUtc, seconds, pinches))

    private fun append(name: String, line: String) {
        try {
            directory.mkdirs()
            File(directory, name).appendText(line + "\n")
        } catch (error: Exception) {
            onError(error)
        }
    }

    companion object {
        const val MOOD_FILE = "moodium_mood_log.json"
        const val VISIT_FILE = "moodium_visits.json"

        fun worldId(world: World?): String = when (world) {
            World.Candy -> "candy"
            World.Nature -> "nature"
            null -> ""
        }

        fun moodLine(s: MoodSample): String = json(
            "sessionId" to s.sessionId,
            "visitId" to s.visitId,
            "phase" to "pre",
            "valence" to s.point.valence.coerceIn(-1f, 1f),
            "arousal" to s.point.arousal.coerceIn(-1f, 1f),
            "mood" to s.mood.name.lowercase(),
            "intensity" to s.intensity.coerceIn(0f, 1f),
            "inputMethod" to s.input.name.lowercase(),
            "recommendedWorldId" to worldId(s.recommended),
            "enteredWorldId" to worldId(s.entered),
            "timestampUtc" to s.timestampUtc,
            "language" to if (s.english) "en" else "zh-CN",
        )

        fun visitLine(id: String, world: World, event: String, timestampUtc: String, seconds: Double, pinches: Int): String =
            json(
                "visitId" to id,
                "world" to worldId(world),
                "event" to event,
                "timestampUtc" to timestampUtc,
                "seconds" to seconds.toFloat(),
                "pinches" to pinches,
            )

        private fun json(vararg fields: Pair<String, Any>): String = fields.joinToString(",", "{", "}") { (key, value) ->
            "\"$key\":" + if (value is Number) value.toString() else "\"" + escape(value.toString()) + "\""
        }

        private fun escape(text: String): String = buildString {
            for (c in text) when {
                c == '"' || c == '\\' -> append('\\').append(c)
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
    }
}

/** MoodCheckCopy; the mood's name and its description are separate lines here (Unity splits them at the dot). */
object MoodCopy {
    fun name(mood: Mood, english: Boolean) = when (mood) {
        Mood.Happy -> if (english) "Happy" else "开心"
        Mood.Calm -> if (english) "Calm" else "平静"
        Mood.Neutral -> if (english) "Okay" else "一般"
        Mood.Low -> if (english) "Low" else "低落"
        Mood.Tense -> if (english) "Tense" else "烦躁"
    }

    fun description(mood: Mood, english: Boolean) = when (mood) {
        Mood.Happy -> if (english) "cheerful, energetic" else "愉快、有活力"
        Mood.Calm -> if (english) "relaxed, settled" else "放松、安稳"
        Mood.Neutral -> if (english) "somewhere in between" else "说不上好坏"
        Mood.Low -> if (english) "tired, a bit down" else "有点累、提不起劲"
        Mood.Tense -> if (english) "stressed, on edge" else "紧张、有压力"
    }

    fun kicker(english: Boolean) = if (english) "Moodi wants to know" else "Moodi 想知道"
    fun title(english: Boolean) = if (english) "How are you feeling right now?" else "你现在的心情怎么样？"
    fun hint(english: Boolean) = if (english) "Drag Moodi, or tap a mood" else "拖动 Moodi，或直接点一个心情"
    fun up(english: Boolean) = if (english) "Energized" else "精力充沛"
    fun down(english: Boolean) = if (english) "Tired" else "有点累"
    fun left(english: Boolean) = if (english) "Not great" else "不太好"
    fun right(english: Boolean) = if (english) "Pretty good" else "还不错"
    fun yes(english: Boolean) = if (english) "That's right" else "对"
    fun pick(english: Boolean) = if (english) "★ Moodi's pick" else "★ Moodi 推荐"
    fun entry(english: Boolean) = if (english) "Not sure? Check your mood" else "不知道选哪个？测测心情"
    fun confirm(mood: Mood, english: Boolean) = name(mood, english).let {
        if (english) "So you're feeling $it?" else "你现在感觉$it，对吗？"
    }
}
