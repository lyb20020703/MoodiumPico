package com.moodium.bubble

import com.moodium.domain.Mood
import com.moodium.domain.World
import java.time.Duration
import java.time.Instant

/** BubbleChoiceRules: only the pre-check from the last hour can choose the first layer. */
object BubbleEntryRules {
    fun freshMood(mood: Mood?, timestampUtc: String?, now: Instant): Mood? {
        val at = runCatching { Instant.parse(timestampUtc) }.getOrNull() ?: return null
        val age = Duration.between(at, now)
        return mood.takeIf { age >= Duration.ofMinutes(-1) && age <= Duration.ofMinutes(60) }
    }

    fun first(world: World, mood: Mood?): BubbleWorld {
        val still = mood == Mood.Tense || mood == Mood.Calm
        return when (world) {
            World.Candy -> if (still) BubbleWorld.Mint else BubbleWorld.Candy
            World.Nature -> if (still) BubbleWorld.Snow else BubbleWorld.Forest
        }
    }
}

/** A cancelled welcome is replayable unless at least 80% was heard, as in BubbleWorldNarrator. */
class BubbleNarrationRules {
    private val said = mutableSetOf<String>()
    var pending: String? = null
        private set

    fun begin(world: BubbleWorld): String? {
        val id = when (world) {
            BubbleWorld.Candy -> "W1c"
            BubbleWorld.Mint -> "W2c"
            BubbleWorld.Forest -> return null // Intentionally silent in Unity.
            BubbleWorld.Snow -> "W2n"
        }
        if (id in said || id == pending) return null
        pending = id
        return id
    }

    fun interrupted(playedMs: Int, durationMs: Int) {
        if (durationMs > 0 && playedMs.toDouble() / durationMs + 1e-6 >= 0.8) pending?.let(said::add)
        pending = null
    }

    fun completed() {
        pending?.let(said::add)
        pending = null
    }
}
