package com.moodium.wish

import com.moodium.calibration.Point3
import com.moodium.domain.Mood
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class JournalHistoryTest {
    private val start = Instant.parse("2026-12-05T15:55:00Z")
    private val wish = Wish("a", "MoodiumBubbleWorld/Candy/Nested/", start.toString(),
        emptyList(), Point3(0f, 0f, 0f), 0f)
    private val open = JournalVisit("a", "candy", start, null, null, null, Mood.Happy, null)

    @Test fun unfinishedVisitExpiresAndOverlappingWorldsStaySeparate() {
        val history = JournalHistory(listOf(open, open.copy(id = "b", world = "nature")), emptyList(), emptyList())
        assertEquals(open, history.visitFor(wish, start.plusSeconds(10800)))
        assertNull(history.visitFor(wish, start.plusSeconds(10801)))
        assertNull(history.visitFor(wish, start.minusSeconds(1)))
    }

    @Test fun fallbackRespectsTheLocalCalendarAndIgnoresPostCheckIns() {
        val history = JournalHistory(emptyList(), listOf(JournalMood(start, Mood.Calm, false, ""),
            JournalMood(start.plusSeconds(10), Mood.Tense, true, "a")), emptyList())
        val zone = ZoneId.of("Asia/Shanghai")
        assertEquals(Mood.Calm, history.preceding(start.plusSeconds(299), zone))
        assertNull(history.preceding(start.plusSeconds(300), zone))
    }
}
