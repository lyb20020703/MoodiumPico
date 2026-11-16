package com.moodium.domain

enum class JourneyStage { Rescue, Explore, Bubble, Ending }

/** Mirrors WorldJourneyDirector, including deferred exit while inside a bubble. */
class WorldJourney {
    var stage = JourneyStage.Rescue
        private set
    private var exitPending = false
    val canGrowInRoom get() = stage == JourneyStage.Rescue || stage == JourneyStage.Explore
    fun begin() { exitPending = false; stage = JourneyStage.Rescue }
    fun rescued() { if (stage == JourneyStage.Rescue) stage = JourneyStage.Explore }
    fun energyFull(hasRescue: Boolean) { if (!hasRescue) rescued() }
    fun enterBubble(): Boolean {
        if (stage != JourneyStage.Explore || exitPending) return false
        stage = JourneyStage.Bubble
        return true
    }
    fun requestExit(): Boolean {
        if (exitPending || stage == JourneyStage.Ending) return false
        exitPending = true
        if (stage != JourneyStage.Bubble) stage = JourneyStage.Ending
        return true
    }
    fun returned() {
        if (stage == JourneyStage.Bubble)
            stage = if (exitPending) JourneyStage.Ending else JourneyStage.Explore
    }
    fun end() { exitPending = true; stage = JourneyStage.Ending }
}

class CandyEnergy(private val maxEnergy: Float = 100f) {
    init { require(maxEnergy.isFinite() && maxEnergy > 0) }
    var energy = 0f
        private set
    val normalized get() = energy / maxEnergy
    fun reset() { energy = 0f }
    fun add(amount: Float, pace: Int = 1): List<Int> {
        require(pace in setOf(1, 2, 4))
        if (!amount.isFinite() || amount <= 0 || energy >= maxEnergy) return emptyList()
        val previous = energy
        energy = (energy + amount * pace).coerceAtMost(maxEnergy)
        return listOf(20, 50, 80, 100).filter { previous < it && energy >= it }
    }
}
