package com.moodium.domain

data class SqueezeSample(val time: Double, val holdSeconds: Double = 0.0, val gapSeconds: Double = Double.POSITIVE_INFINITY)

/** Port of the Unity tracker. Time must be monotonic seconds, not wall clock. */
class SqueezeTracker {
    private val sources = mutableSetOf<Int>()
    private var start = 0.0
    private var lastPaid = 0.0
    private var lastRelease = Double.NaN
    private var pending = Double.NaN
    private var grace = .15
    var isHeld = false
        private set
    var onStarted: (SqueezeSample) -> Unit = {}
    var onReleased: (SqueezeSample) -> Unit = {}
    var onHeld: (SqueezeSample, Double) -> Unit = { _, _ -> }
    fun contact(source: Int, now: Double) {
        if (!now.isFinite()) return
        tick(now); sources.add(source); pending = Double.NaN; grace = .15
        if (isHeld) return
        isHeld = true; start = now; lastPaid = now
        onStarted(SqueezeSample(now, 0.0, if (lastRelease.isNaN()) Double.POSITIVE_INFINITY else maxOf(0.0, now - lastRelease)))
    }
    fun pulse(source: Int, now: Double) {
        if (!now.isFinite()) return
        tick(now)
        if (!isHeld || (pending.isNaN() && source !in sources)) { contact(source, now); return }
        val end = if (pending.isNaN()) now else pending
        sources.clear(); pending = Double.NaN; grace = .15; lastRelease = end
        onReleased(SqueezeSample(end, maxOf(0.0, end - start)))
        sources.add(source); start = now; lastPaid = now
        onStarted(SqueezeSample(now, 0.0, maxOf(0.0, now - end)))
    }
    fun release(source: Int, now: Double, trackingLost: Boolean = false) {
        sources.remove(source)
        if (!isHeld || sources.isNotEmpty()) return
        if (pending.isNaN()) { pending = now; grace = if (trackingLost) .3 else .15 }
        else if (trackingLost) grace = maxOf(grace, .3)
    }
    fun tick(now: Double) {
        if (!isHeld || !now.isFinite()) return
        val through = if (pending.isNaN()) now else minOf(now, pending)
        if (through > lastPaid) {
            onHeld(SqueezeSample(through, through - start), through - lastPaid)
            lastPaid = through
        }
        if (!pending.isNaN() && now - pending >= grace) {
            val end = pending
            isHeld = false; sources.clear(); pending = Double.NaN; lastRelease = end
            onReleased(SqueezeSample(end, maxOf(0.0, end - start)))
        }
    }
    fun reset() { sources.clear(); isHeld = false; pending = Double.NaN; lastRelease = Double.NaN }
    fun releaseAllForExit(now: Double) { sources.clear(); if (isHeld && pending.isNaN()) pending = now }
}
