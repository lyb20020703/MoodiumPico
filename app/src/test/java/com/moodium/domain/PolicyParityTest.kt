package com.moodium.domain

import org.junit.Assert.*
import org.junit.Test

class PolicyParityTest {
    @Test fun moodPresetsRoundTripAndBoundaryIsNotNeutral() {
        Mood.entries.forEach { assertEquals(it, MoodPolicy.classify(MoodPolicy.preset(it))) }
        assertEquals(Mood.Neutral, MoodPolicy.classify(MoodPoint(.219f, 0f)))
        assertEquals(Mood.Happy, MoodPolicy.classify(MoodPoint(.22f, 0f)))
    }
    @Test fun recommendationNeverLocksOutAvailableWorld() {
        assertEquals(World.Nature, MoodPolicy.recommend(Mood.Tense))
        assertEquals(World.Candy, MoodPolicy.recommend(Mood.Low))
        assertEquals(World.Candy, MoodPolicy.recommend(Mood.Tense, setOf(World.Candy)))
        assertNull(MoodPolicy.recommend(Mood.Calm, emptySet()))
    }
    @Test fun bubbleExitDefersEndingUntilReturn() {
        val journey = WorldJourney()
        assertFalse(journey.enterBubble())
        journey.rescued()
        assertTrue(journey.enterBubble())
        assertTrue(journey.requestExit())
        assertEquals(JourneyStage.Bubble, journey.stage)
        assertFalse(journey.requestExit())
        journey.returned()
        assertEquals(JourneyStage.Ending, journey.stage)
        assertFalse(journey.enterBubble())
    }
    @Test fun energyReportsAllCrossedThresholdsOnceAndIgnoresInvalidInputs() {
        val energy = CandyEnergy()
        assertEquals(emptyList<Int>(), energy.add(Float.NaN))
        assertEquals(listOf(20, 50, 80), energy.add(20f, 4))
        assertEquals(listOf(100), energy.add(30f))
        assertEquals(100f, energy.energy, 0f)
        assertEquals(emptyList<Int>(), energy.add(5f))
    }
}
