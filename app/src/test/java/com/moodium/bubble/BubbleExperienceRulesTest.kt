package com.moodium.bubble

import com.moodium.domain.Mood
import com.moodium.domain.World
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class BubbleExperienceRulesTest {
    @Test fun calmAndTenseStartWithQuietWorldWithoutMixingFamilies() {
        for (mood in listOf(Mood.Calm,Mood.Tense)) {
            assertEquals(BubbleWorld.Mint,BubbleEntryRules.first(World.Candy,mood))
            assertEquals(BubbleWorld.Snow,BubbleEntryRules.first(World.Nature,mood))
        }
        for (mood in listOf(null,Mood.Low,Mood.Happy,Mood.Neutral)) {
            assertEquals(BubbleWorld.Candy,BubbleEntryRules.first(World.Candy,mood))
            assertEquals(BubbleWorld.Forest,BubbleEntryRules.first(World.Nature,mood))
        }
    }
    @Test fun staleInvalidOrFutureMoodDoesNotInfluenceEntry() {
        val now=Instant.parse("2026-12-01T04:00:00Z")
        assertEquals(Mood.Calm,BubbleEntryRules.freshMood(Mood.Calm,now.minusSeconds(3600).toString(),now))
        assertNull(BubbleEntryRules.freshMood(Mood.Calm,now.minusSeconds(3600).minusMillis(1).toString(),now))
        assertNull(BubbleEntryRules.freshMood(Mood.Calm,now.plusSeconds(61).toString(),now))
        assertNull(BubbleEntryRules.freshMood(Mood.Calm,"invalid",now))
    }
    @Test fun leavingDuringDelayOrEarlySpeechAllowsReentryWelcome() {
        val rules=BubbleNarrationRules()
        assertEquals("W1c",rules.begin(BubbleWorld.Candy))
        rules.interrupted(0,0)
        assertEquals("W1c",rules.begin(BubbleWorld.Candy))
        rules.interrupted(7999,10000)
        assertEquals("W1c",rules.begin(BubbleWorld.Candy))
        rules.interrupted(8000,10000)
        assertNull(rules.begin(BubbleWorld.Candy))
        assertEquals("W2c",rules.begin(BubbleWorld.Mint))
    }
    @Test fun completedWelcomesAreOncePerVisitAndForestStaysSilent() {
        val rules=BubbleNarrationRules()
        assertNull(rules.begin(BubbleWorld.Forest))
        assertEquals("W2n",rules.begin(BubbleWorld.Snow))
        rules.completed()
        assertNull(rules.begin(BubbleWorld.Snow))
        assertEquals("W2n",BubbleNarrationRules().begin(BubbleWorld.Snow))
    }
}
