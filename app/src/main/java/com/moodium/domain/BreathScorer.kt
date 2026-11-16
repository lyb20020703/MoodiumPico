package com.moodium.domain

/** Pure port of BreathScorer and the default breath fields of SqueezeParameters. */
data class BreathParameters(
    val rate: Double = .5, val inhale: Double = 4.0, val fadeEnd: Double = 6.0,
    val bonus: Double = 5.5, val qualityLow: Double = 1.2,
    val qualityOkLow: Double = 3.0, val qualityOkHigh: Double = 5.5, val qualityHigh: Double = 8.0,
    val exhaleBonus: Double = 3.5, val exhaleOk: Double = 5.0,
    val floor: Double = .8, val floorMinGap: Double = 1.2, val floorSpamMultiplier: Double = .2,
)

class BreathScorer(private val parameters: BreathParameters = BreathParameters()) {
    private var released = Double.NaN
    var lastQuality = 0.0
        private set
    var lastExhaleQuality = 0.0
        private set
    var breathCount = 0
        private set
    fun started(sample: SqueezeSample): Double {
        lastExhaleQuality = if (released.isNaN()) 0.0 else
            ((maxOf(0.0, sample.time - released) - 2) / maxOf(.001, parameters.exhaleOk - 2)).coerceIn(0.0, 1.0)
        return parameters.exhaleBonus * lastExhaleQuality + parameters.floor *
            if (sample.gapSeconds >= parameters.floorMinGap) 1.0 else parameters.floorSpamMultiplier
    }
    fun held(sample: SqueezeSample, deltaSeconds: Double): Double =
        integral(sample.holdSeconds) - integral(maxOf(0.0, sample.holdSeconds - maxOf(0.0, deltaSeconds)))
    fun released(sample: SqueezeSample): Double {
        released = sample.time
        val time = sample.holdSeconds
        lastQuality = when {
            time < parameters.qualityLow || time > parameters.qualityHigh -> 0.0
            time < parameters.qualityOkLow -> (time - parameters.qualityLow) / (parameters.qualityOkLow - parameters.qualityLow)
            time <= parameters.qualityOkHigh -> 1.0
            else -> (parameters.qualityHigh - time) / (parameters.qualityHigh - parameters.qualityOkHigh)
        }
        if (lastQuality > 0) breathCount++
        return parameters.bonus * lastQuality
    }
    private fun integral(hold: Double): Double {
        val first = hold.coerceIn(0.0, parameters.inhale)
        val tailDuration = maxOf(.001, parameters.fadeEnd - parameters.inhale)
        val tail = (hold - parameters.inhale).coerceIn(0.0, tailDuration)
        return parameters.rate * (first + tail - tail * tail / (2 * tailDuration))
    }
}
