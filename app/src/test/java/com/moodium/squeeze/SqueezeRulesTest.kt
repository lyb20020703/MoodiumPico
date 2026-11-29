package com.moodium.squeeze

import com.moodium.domain.CandyEnergy
import com.moodium.domain.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SqueezeRulesTest {
    @Test
    fun sensitivityProfilesMatchUnity() {
        assertEquals(3, SqueezeSensitivity.DEFAULT_LEVEL)
        assertEquals(0.006f, SqueezeSensitivity.profile(3).pressDepth, 0f)
        assertEquals(0.010f, SqueezeSensitivity.profile(0).pressDepth, 0f)
        assertEquals(0.0035f, SqueezeSensitivity.profile(9).pressDepth, 0f)
        assertEquals(0.02f, HandContactStabilityGate.releaseRadius(SqueezeSensitivity.profile(3)), 0.0001f)
    }

    @Test
    fun pressAfterRiseIsDetectedOnce() {
        val signal = SqueezePulseSignal(press = 0.006f, release = 0.004f, smoothingSeconds = 0f)
        assertNull(signal.update(1.00f, 0.02f))
        assertNull(signal.update(1.01f, 0.02f))
        assertNotNull(signal.update(1.003f, 0.02f))
        assertNull(signal.update(1.000f, 0.02f))
    }

    @Test
    fun handPulseReportsCloseWhenFingersCurl() {
        val pulse = HandSqueezePulse()
        pulse.update(HandSqueezeSample(1f, 0.10f), 0.02f)
        val signalSamples = listOf(0.11f, 0.11f, 0.10f)
        var result: String? = null
        signalSamples.forEach { result = pulse.update(HandSqueezeSample(1f, it), 0.2f) ?: result }
        assertEquals("close", result)
    }

    @Test
    fun contactGateCoolsDownAndHoldsThroughShortGaps() {
        val gate = HandContactStabilityGate()
        assertTrue(gate.update(true, 0f))
        assertFalse(gate.tryPulse(0.2f))
        assertTrue(gate.tryPulse(0.4f))
        gate.update(true, 0.4f)
        gate.update(false, 0.5f)
        assertTrue(gate.isContactActive)
        gate.update(false, 0.7f)
        assertFalse(gate.isContactActive)
    }

    @Test
    fun recommendationAndMoodTuningMatchUnity() {
        assertEquals(SqueezeMode.Rhythm, SqueezeParameters.recommend(Mood.Low))
        assertEquals(SqueezeMode.Breath, SqueezeParameters.recommend(Mood.Tense))
        assertEquals(SqueezeMode.Free, SqueezeParameters.recommend(null))
        assertEquals(0.28, SqueezeParameters.forMood(Mood.Low).window, 0.0)
        assertEquals(6.0, SqueezeParameters.forMood(Mood.Tense).breath.exhaleOk, 0.0)
    }

    @Test
    fun onBeatRhythmSqueezeEarnsMoreThanOffBeat() {
        val p = SqueezeParameters()
        val onBeat = RhythmScorer(p).onStarted(ScoredSample(time = 10.0, beatTime = p.rhythmPeriod * 3 + p.inputLatency))
        val offBeat = RhythmScorer(p).onStarted(ScoredSample(time = 10.0, beatTime = p.rhythmPeriod * 3.5 + p.inputLatency))
        assertEquals(1.85 * 1.06, onBeat, 0.001)
        assertEquals(0.6, offBeat, 0.001)
    }

    @Test
    fun rhythmBecomesAdaptiveAfterFourMisses() {
        val p = SqueezeParameters()
        val scorer = RhythmScorer(p)
        repeat(4) { scorer.onStarted(ScoredSample(time = 10.0 + it * 1.5, beatTime = p.rhythmPeriod * (3.5 + it))) }
        assertTrue(scorer.adaptive)
        assertEquals(1.5, scorer.adaptiveInterval, 0.0001)
    }

    @Test
    fun assistOnlyBoostsGuidedModesAfterSeventyFiveSeconds() {
        assertEquals(1.0, EnergyAssist.multiplier(200.0, SqueezeMode.Free), 0.0)
        assertEquals(1.0, EnergyAssist.multiplier(75.0, SqueezeMode.Rhythm), 0.0)
        assertEquals(2.5, EnergyAssist.multiplier(150.0, SqueezeMode.Breath), 0.0)
    }

    @Test
    fun freeModePaysFivePerSqueezeAndReportsStages() {
        val energy = CandyEnergy()
        val session = SqueezeSession(energy, mood = null)
        val stages = mutableListOf<Int>()
        session.onStageReached = { stages += it }
        session.begin(0.0)
        repeat(20) { session.pinch(1, 1.0 + it) }
        assertEquals(100f, energy.energy, 0f)
        assertEquals(listOf(20, 50, 80, 100), stages)
        assertTrue(session.complete)
    }

    @Test
    fun paceMultipliesEnergy() {
        val energy = CandyEnergy()
        val session = SqueezeSession(energy, mood = null, pace = { 4 })
        session.begin(0.0)
        session.pinch(1, 1.0)
        assertEquals(20f, energy.energy, 0f)
    }

    @Test
    fun breathHoldPaysOnInhaleAndRelease() {
        val energy = CandyEnergy()
        val session = SqueezeSession(energy, mood = Mood.Calm)
        assertEquals(SqueezeMode.Breath, session.mode)
        session.begin(0.0)
        session.pinch(1, 1.0)
        session.held(1, 1.0)
        session.tick(5.0)
        session.released(1, 5.0)
        session.tick(5.5)
        assertFalse(session.isHeld)
        assertTrue(energy.energy > 7f)
    }

    @Test
    fun manualModeSwitchUsesDefaultTuning() {
        val session = SqueezeSession(CandyEnergy(), mood = Mood.Low)
        session.begin(0.0)
        session.requestMode(SqueezeMode.Free)
        assertEquals(SqueezeMode.Free, session.mode)
        assertEquals(0.22, session.parameters.window, 0.0)
    }
}
