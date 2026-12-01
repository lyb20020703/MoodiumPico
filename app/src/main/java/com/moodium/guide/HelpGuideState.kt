package com.moodium.guide

import com.moodium.squeeze.SqueezeMode

enum class GuidePage { Explore, Press, Free, Rhythm, Breath }

/** GuideHelpController: on demand, with an explore page unlocked 11 seconds after completion. */
class HelpGuideState {
    var open = false
        private set
    var page = GuidePage.Press
        private set
    var exploreUnlocked = false
        private set
    var newContent = false
        private set
    private var fullAt: Float? = null
    val pages: List<GuidePage> get() = GuidePage.entries.filter { it != GuidePage.Explore || exploreUnlocked }
    val last: Boolean get() = page == pages.last()

    fun tick(progress: Float, clock: Float) {
        if (progress >= 0.999f && fullAt == null) { fullAt = clock; close() }
        val at = fullAt ?: return
        if (!exploreUnlocked && clock - at >= 11f) { exploreUnlocked = true; newContent = true }
    }
    fun toggle() {
        if (open) close() else { open = true; page = pages.first(); newContent = false }
    }
    fun close() { open = false }
    fun mode(mode: SqueezeMode) {
        if (open) page = when (mode) {
            SqueezeMode.Free -> GuidePage.Free
            SqueezeMode.Rhythm -> GuidePage.Rhythm
            SqueezeMode.Breath -> GuidePage.Breath
        }
    }
    fun next() {
        if (last) close() else page = pages[pages.indexOf(page) + 1]
    }
    fun previous() { page = pages[(pages.indexOf(page) - 1).coerceAtLeast(0)] }
}
