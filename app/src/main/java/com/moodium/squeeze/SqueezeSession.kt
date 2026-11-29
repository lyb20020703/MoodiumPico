package com.moodium.squeeze

import com.moodium.domain.BreathParameters
import com.moodium.domain.BreathScorer
import com.moodium.domain.CandyEnergy
import com.moodium.domain.Mood
import com.moodium.domain.SqueezeTracker
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import com.moodium.domain.SqueezeSample as TrackerSample

enum class SqueezeMode { Free, Rhythm, Breath }

/** Default values of Unity's SqueezeParameters. */
data class SqueezeParameters(
    val bpm: Double = 89.0,
    val beatsPerSqueeze: Double = 2.0,
    val beatOffset: Double = 0.0,
    val inputLatency: Double = 0.05,
    val window: Double = 0.22,
    val assistWindow: Double = 0.34,
    val base: Double = 0.6,
    val rhythm: Double = 1.25,
    val strength: Double = 0.3,
    val comboStep: Double = 0.06,
    val rushBonus: Double = 2.0,
    val spamHard: Double = 0.55,
    val spamHardMultiplier: Double = 0.25,
    val spamSoft: Double = 0.85,
    val spamSoftMultiplier: Double = 0.6,
    val comboCap: Int = 8,
    val rushEvery: Int = 8,
    val adaptMisses: Int = 4,
    val adaptMin: Double = 0.9,
    val adaptMax: Double = 2.2,
    val earlyComboBoost: Boolean = false,
    val breath: BreathParameters = BreathParameters(),
) {
    val rhythmPeriod: Double get() = 60.0 / max(1.0, bpm) * max(1.0, beatsPerSqueeze)

    companion object {
        fun recommend(mood: Mood?): SqueezeMode = when (mood) {
            Mood.Happy, Mood.Low -> SqueezeMode.Rhythm
            Mood.Calm, Mood.Tense -> SqueezeMode.Breath
            else -> SqueezeMode.Free
        }

        fun forMood(mood: Mood?): SqueezeParameters = when (mood) {
            Mood.Low -> SqueezeParameters(window = 0.28, earlyComboBoost = true)
            Mood.Tense -> SqueezeParameters(breath = BreathParameters(exhaleOk = 6.0))
            else -> SqueezeParameters()
        }
    }
}

/** Energy given per contact; the sample carries hand closure and beat time when known. */
data class ScoredSample(
    val time: Double,
    val holdSeconds: Double = 0.0,
    val gapSeconds: Double = Double.POSITIVE_INFINITY,
    val closure: Float? = null,
    val beatTime: Double = Double.NaN,
)

interface SqueezeScorer {
    fun onStarted(sample: ScoredSample): Double
    fun onHeld(sample: ScoredSample, deltaSeconds: Double): Double
    fun onReleased(sample: ScoredSample): Double
}

class FreeScorer : SqueezeScorer {
    override fun onStarted(sample: ScoredSample) = 5.0
    override fun onHeld(sample: ScoredSample, deltaSeconds: Double) = 0.0
    override fun onReleased(sample: ScoredSample) = 0.0
}

class BreathModeScorer(parameters: SqueezeParameters) : SqueezeScorer {
    val scorer = BreathScorer(parameters.breath)
    override fun onStarted(sample: ScoredSample) =
        scorer.started(TrackerSample(sample.time, sample.holdSeconds, sample.gapSeconds))
    override fun onHeld(sample: ScoredSample, deltaSeconds: Double) =
        scorer.held(TrackerSample(sample.time, sample.holdSeconds, sample.gapSeconds), deltaSeconds)
    override fun onReleased(sample: ScoredSample) =
        scorer.released(TrackerSample(sample.time, sample.holdSeconds, sample.gapSeconds))
}

/** Port of Unity's RhythmScorer, including the adaptive tempo after repeated misses. */
class RhythmScorer(private val p: SqueezeParameters) : SqueezeScorer {
    private var misses = 0
    private var hits = 0
    private var last = Double.NaN

    var combo = 0
        private set
    var adaptive = false
        private set
    var lastRush = false
        private set
    var lastAccuracy = 0.0
        private set
    var lastError = 0.0
        private set
    var adaptiveInterval = p.rhythmPeriod
        private set
    val lastStart: Double get() = last

    override fun onStarted(sample: ScoredSample): Double {
        if (!sample.time.isFinite() || (!last.isNaN() && sample.time < last)) return 0.0
        val gap = if (last.isNaN()) Double.POSITIVE_INFINITY else sample.time - last
        val beat = if (sample.beatTime.isNaN()) sample.time else sample.beatTime
        val phase = (beat - p.beatOffset - p.inputLatency) / p.rhythmPeriod
        lastError = if (adaptive && !last.isNaN()) {
            abs(sample.time - last - adaptiveInterval)
        } else {
            abs(phase - round(phase)) * p.rhythmPeriod
        }
        lastAccuracy = accuracy(lastError, if (adaptive) p.assistWindow else p.window)
        if (lastAccuracy > 0) {
            combo++
            misses = 0
            hits++
        } else {
            combo = 0
            misses++
        }
        val multiplier = 1 + p.comboStep * (if (p.earlyComboBoost && hits <= 8) 2 else 1) * min(combo, p.comboCap)
        lastRush = combo > 0 && combo % max(1, p.rushEvery) == 0
        val strength = if ((sample.closure ?: 0f) >= 0.6f) p.strength else 0.0
        val energy = (p.base + p.rhythm * lastAccuracy + strength) * multiplier * spamMultiplier(gap) +
            if (lastRush) p.rushBonus else 0.0
        if (!adaptive && misses >= p.adaptMisses) {
            adaptive = true
            adaptiveInterval = (if (gap.isFinite()) gap else p.rhythmPeriod).coerceIn(p.adaptMin, p.adaptMax)
        } else if (adaptive && gap.isFinite()) {
            adaptiveInterval = (adaptiveInterval * 0.7 + gap * 0.3).coerceIn(p.adaptMin, p.adaptMax)
        }
        last = sample.time
        return max(0.0, energy)
    }

    override fun onHeld(sample: ScoredSample, deltaSeconds: Double) = 0.0
    override fun onReleased(sample: ScoredSample) = 0.0

    private fun spamMultiplier(gap: Double): Double = when {
        gap < p.spamHard -> p.spamHardMultiplier
        gap < p.spamSoft -> p.spamSoftMultiplier
        else -> 1.0
    }

    companion object {
        fun accuracy(error: Double, window: Double): Double = (1 - abs(error) / max(0.001, window)).coerceIn(0.0, 1.0)
    }
}

object EnergyAssist {
    fun multiplier(elapsed: Double, mode: SqueezeMode): Double =
        if (mode == SqueezeMode.Free) 1.0 else 1 + 1.5 * ((elapsed - 75) / 75).coerceIn(0.0, 1.0)
}

/**
 * The rules of Unity's SqueezeModeController without hand tracking or rendering:
 * contacts come in as pinch / held / released calls, energy goes to [energy].
 */
class SqueezeSession(
    private val energy: CandyEnergy,
    private val mood: Mood?,
    private val pace: () -> Int = { 1 },
    private val closure: () -> Float? = { null },
) {
    private val tracker = SqueezeTracker()
    private var began = 0.0
    private var beatTime = 0.0
    private var lastTick = Double.NaN
    private var releasedAt = Double.NaN
    private var contact = ScoredSample(0.0)
    private var manualOverride = false
    private var running = false

    var mode: SqueezeMode = SqueezeParameters.recommend(mood)
        private set
    val recommended: SqueezeMode = SqueezeParameters.recommend(mood)
    var parameters: SqueezeParameters = SqueezeParameters.forMood(mood)
        private set
    var scorer: SqueezeScorer = scorerFor(mode)
        private set
    var squeezeCount = 0
        private set
    var completedAt = -1.0
        private set
    var now = 0.0
        private set

    var onStageReached: (Int) -> Unit = {}
    var onRhythmHit: () -> Unit = {}
    var onBreathInhale: () -> Unit = {}
    var onBreathExhale: () -> Unit = {}
    var onReleased: (holdSeconds: Double) -> Unit = {}
    var onPinch: () -> Unit = {}

    val isHeld: Boolean get() = tracker.isHeld
    val complete: Boolean get() = energy.normalized >= 1f
    val elapsed: Double get() = max(0.0, now - began)
    val sinceRelease: Double get() = if (releasedAt.isNaN()) Double.POSITIVE_INFINITY else max(0.0, now - releasedAt)

    /** Position in the current beat or adaptive interval, 0..1. */
    val rhythmPhase: Double
        get() {
            val rhythm = scorer as? RhythmScorer
            val t = if (rhythm != null && rhythm.adaptive) {
                (now - rhythm.lastStart) / rhythm.adaptiveInterval
            } else {
                (beatTime - parameters.beatOffset - parameters.inputLatency) / parameters.rhythmPeriod
            }
            return t - floor(t)
        }

    init {
        tracker.onStarted = { onStarted(ScoredSample(it.time, it.holdSeconds, it.gapSeconds)) }
        tracker.onHeld = { sample, delta -> pay(scorer.onHeld(enrich(ScoredSample(sample.time, sample.holdSeconds)), delta)) }
        tracker.onReleased = { onTrackerReleased(ScoredSample(it.time, it.holdSeconds)) }
    }

    fun begin(time: Double) {
        running = true
        began = time
        now = time
        lastTick = time
        beatTime = 0.0
        tracker.reset()
    }

    /** A squeeze in place or a new touch on the bag. */
    fun pinch(source: Int, time: Double) {
        if (!running || complete) return
        advance(time)
        if (mode == SqueezeMode.Breath) tracker.contact(source, time) else tracker.pulse(source, time)
        if (mode == SqueezeMode.Free) pay(5.0)
        onPinch()
    }

    fun held(source: Int, time: Double) {
        if (!running || (complete && !tracker.isHeld)) return
        advance(time)
        tracker.contact(source, time)
    }

    fun released(source: Int, time: Double, trackingLost: Boolean = false) {
        advance(time)
        tracker.release(source, time, trackingLost)
    }

    fun tick(time: Double, musicSeconds: Double? = null) {
        if (!running) return
        advance(time, musicSeconds)
        tracker.tick(time)
    }

    fun requestMode(next: SqueezeMode) {
        if (!running || complete || next == mode) return
        mode = next
        manualOverride = true
        parameters = SqueezeParameters()
        scorer = scorerFor(mode)
        releasedAt = Double.NaN
    }

    fun stop(time: Double) {
        if (!running) return
        if (tracker.isHeld) {
            tracker.releaseAllForExit(time)
            tracker.tick(time + 1)
        }
        running = false
        tracker.reset()
    }

    private fun advance(time: Double, musicSeconds: Double? = null) {
        if (musicSeconds != null) {
            beatTime = musicSeconds
        } else if (!lastTick.isNaN()) {
            beatTime += max(0.0, time - lastTick)
        }
        lastTick = time
        now = time
    }

    private fun enrich(sample: ScoredSample) = sample.copy(closure = closure(), beatTime = beatTime)

    private fun onStarted(sample: ScoredSample) {
        if (mode == SqueezeMode.Breath) onBreathInhale()
        contact = enrich(sample)
        squeezeCount++
        releasedAt = Double.NaN
        if (mode != SqueezeMode.Free) pay(scorer.onStarted(contact))
        if (scorer is RhythmScorer) onRhythmHit()
    }

    private fun onTrackerReleased(sample: ScoredSample) {
        if (mode == SqueezeMode.Breath) onBreathExhale()
        pay(scorer.onReleased(enrich(sample)))
        releasedAt = sample.time
        onReleased(sample.holdSeconds)
    }

    private fun pay(amount: Double) {
        if (!amount.isFinite() || amount <= 0) return
        val reached = energy.add((amount * EnergyAssist.multiplier(elapsed, mode)).toFloat(), pace())
        if (complete && completedAt < 0) completedAt = elapsed
        reached.forEach(onStageReached)
    }

    private fun scorerFor(mode: SqueezeMode): SqueezeScorer = when (mode) {
        SqueezeMode.Rhythm -> RhythmScorer(parameters)
        SqueezeMode.Breath -> BreathModeScorer(parameters)
        SqueezeMode.Free -> FreeScorer()
    }
}
