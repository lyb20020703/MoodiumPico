package com.moodium.rescue

import com.moodium.voice.MoodiVoiceRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RescueRulesTest {
    @Test
    fun muffleFadesOutByEightyFivePercent() {
        assertEquals(1f, RescueRules.muffleForProgress(0f), 0f)
        assertEquals(0.5f, RescueRules.muffleForProgress(0.425f), 0.001f)
        assertEquals(0f, RescueRules.muffleForProgress(0.85f), 0f)
    }

    @Test
    fun cheerNeedsFivePressesTenSecondsApartBelowEightyPercent() {
        assertTrue(RescueRules.shouldCheer(5, 10f, 0.4f))
        assertFalse(RescueRules.shouldCheer(4, 10f, 0.4f))
        assertFalse(RescueRules.shouldCheer(5, 9f, 0.4f))
        assertFalse(RescueRules.shouldCheer(5, 10f, 0.8f))
    }

    @Test
    fun nudgeWaitsTwelveSecondsAndRepeatsEveryThirty() {
        assertTrue(RescueRules.shouldNudge(true, 0.3f, 12f, 30f))
        assertFalse(RescueRules.shouldNudge(true, 0.3f, 11f, 30f))
        assertFalse(RescueRules.shouldNudge(true, 0.3f, 12f, 29f))
        assertFalse(RescueRules.shouldNudge(false, 0.3f, 12f, 30f))
        assertFalse(RescueRules.shouldNudge(true, 0f, 12f, 30f))
    }

    @Test
    fun stageLinesMatchUnity() {
        assertEquals("K5", RescueRules.stageLine(20))
        assertEquals("K6", RescueRules.stageLine(50))
        assertEquals("K7", RescueRules.stageLine(80))
        assertNull(RescueRules.stageLine(100))
    }

    @Test
    fun teachingLineIsSaidOncePerSession() {
        val rules = MoodiVoiceRules()
        assertEquals("K3", rules.choose("K3", 0.0, false))
        assertNull(rules.choose("K3", 5.0, false))
        rules.resetSession()
        assertEquals("K3", rules.choose("K3", 6.0, false))
    }

    @Test
    fun optionalLineIsDroppedWhileSpeakingAndNudgeCoolsDown() {
        val rules = MoodiVoiceRules()
        assertNull(rules.choose("K5", 0.0, true))
        assertEquals("K9", rules.choose("K9", 0.0, false))
        assertNull(rules.choose("K9", 29.0, false))
        assertEquals("K9", rules.choose("K9", 30.0, false))
    }

    @Test
    fun variantsDoNotRepeatTheLastPick() {
        val rules = MoodiVoiceRules(Random(7))
        var last = rules.choose("K8", 0.0, false)
        repeat(20) {
            val next = rules.choose("K8", 0.0, false)
            assertNotEquals(last, next)
            last = next
        }
    }

    @Test
    fun muffleCutoffSpansUnityRange() {
        assertEquals(22000f, MoodiVoiceRules.muffleCutoff(0f), 0.5f)
        assertEquals(1400f, MoodiVoiceRules.muffleCutoff(1f), 0.5f)
    }
}
