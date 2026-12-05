package com.moodium.wish

import com.moodium.domain.Mood
import com.moodium.mood.MoodLog
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId

internal data class JournalMood(val time: Instant, val mood: Mood, val post: Boolean, val visit: String)
internal data class JournalVisit(val id: String, val world: String, val entered: Instant,
    val left: Instant?, val seconds: Int?, val pinches: Int?, val before: Mood?, val after: Mood?)
internal data class JournalHistory(val visits: List<JournalVisit>, val moods: List<JournalMood>,
    val standalone: List<JournalMood>) {
    fun visitFor(wish: Wish, at: Instant): JournalVisit? {
        val world = if (wish.folder.contains("Candy")) "candy" else "nature"
        return visits.lastOrNull { it.world == world && at >= it.entered &&
            at <= (it.left ?: it.entered.plusSeconds(10800)) }
    }

    fun preceding(at: Instant, zone: ZoneId): Mood? = moods.lastOrNull {
        !it.post && it.time <= at && it.time >= at.minusSeconds(10800) &&
            it.time.atZone(zone).toLocalDate() == at.atZone(zone).toLocalDate()
    }?.mood

    companion object {
        fun load(directory: File): JournalHistory {
            fun lines(name: String): List<Pair<Instant, JSONObject>> {
                val file = File(directory, name)
                if (!file.exists()) return emptyList()
                return file.useLines { lines -> lines.mapNotNull { line -> runCatching {
                    val entry = JSONObject(line)
                    Instant.parse(entry.getString("timestampUtc")) to entry
                }.getOrNull() }.sortedBy { it.first }.toList() }
            }
            val moods = lines(MoodLog.MOOD_FILE).mapNotNull { (time, entry) ->
                val mood = Mood.entries.find { it.name.equals(entry.optString("mood"), true) }
                mood?.let { JournalMood(time, it, entry.optString("phase").equals("post", true), entry.optString("visitId")) }
            }
            val available = moods.toMutableList()
            val visits = lines(MoodLog.VISIT_FILE).filter { it.second.optString("event") in setOf("enter", "leave") }
                .groupBy { it.second.optString("visitId") }.filterKeys { it.isNotEmpty() }.values.map { events ->
                    val enter = events.lastOrNull { it.second.optString("event") == "enter" } ?: events.first()
                    val leave = events.lastOrNull { it.second.optString("event") == "leave" }
                    JournalVisit(enter.second.optString("visitId"), enter.second.optString("world"), enter.first,
                        leave?.first, leave?.second?.optInt("seconds"), leave?.second?.optInt("pinches"), null, null)
                }.sortedBy { it.entered }.map { visit ->
                    val before = available.lastOrNull { !it.post && it.time <= visit.entered && it.time >= visit.entered.minusSeconds(1800) }
                    val after = available.firstOrNull { it.post && (it.visit == visit.id ||
                        (it.visit.isEmpty() && visit.left != null && it.time >= visit.entered && it.time <= visit.left.plusSeconds(600))) }
                    before?.let(available::remove)
                    after?.let(available::remove)
                    visit.copy(before = before?.mood, after = after?.mood)
                }
            return JournalHistory(visits, moods, available)
        }
    }
}
