package com.moodium.domain

import kotlin.math.hypot

enum class Mood { Neutral, Happy, Calm, Low, Tense }
enum class World { Candy, Nature }
enum class Comparison { Better, Same, Worse }
data class MoodPoint(val valence: Float, val arousal: Float)

/** Port of Unity MoodClassifier; no Android or Spatial dependencies. */
object MoodPolicy {
    fun classify(point: MoodPoint): Mood {
        val v = point.valence.coerceIn(-1f, 1f)
        val a = point.arousal.coerceIn(-1f, 1f)
        if (hypot(v, a) < .22f) return Mood.Neutral
        return if (v >= 0) {
            if (a >= 0) Mood.Happy else Mood.Calm
        } else if (a >= 0) Mood.Tense else Mood.Low
    }
    fun intensity(point: MoodPoint) = hypot(
        point.valence.coerceIn(-1f, 1f), point.arousal.coerceIn(-1f, 1f)
    ).coerceIn(0f, 1f)
    fun preset(mood: Mood) = when (mood) {
        Mood.Happy -> MoodPoint(.6f, .6f)
        Mood.Calm -> MoodPoint(.6f, -.6f)
        Mood.Low -> MoodPoint(-.6f, -.6f)
        Mood.Tense -> MoodPoint(-.6f, .6f)
        Mood.Neutral -> MoodPoint(0f, 0f)
    }
    fun recommend(mood: Mood, available: Set<World> = World.entries.toSet()): World? {
        val preferred = if (mood == Mood.Happy || mood == Mood.Low) World.Candy else World.Nature
        return preferred.takeIf { it in available }
            ?: World.Candy.takeIf { it in available }
            ?: World.Nature.takeIf { it in available }
    }
    fun compare(before: MoodPoint, after: MoodPoint, target: MoodPoint = MoodPoint(.5f, -.1f), threshold: Float = .15f): Comparison {
        val delta = hypot(before.valence - target.valence, before.arousal - target.arousal) -
            hypot(after.valence - target.valence, after.arousal - target.arousal)
        return when {
            delta >= threshold -> Comparison.Better
            delta <= -threshold -> Comparison.Worse
            else -> Comparison.Same
        }
    }
}
