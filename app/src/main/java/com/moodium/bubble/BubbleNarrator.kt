package com.moodium.bubble

import android.content.Context
import com.moodium.audio.AssetAudio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Delayed listener-centred welcome, independent of Moodi's muffled rescue voice. */
class BubbleNarrator(context: Context, private val scope: CoroutineScope, private val english: Boolean) {
    private val audio = AssetAudio(context, speech = true)
    private val rules = BubbleNarrationRules()
    private var job: Job? = null
    val speaking: Boolean get() = rules.pending != null || audio.playing

    fun enter(world: BubbleWorld) {
        leave(immediate = true)
        val id = rules.begin(world) ?: return
        job = scope.launch {
            delay(1000)
            val language = if (english) "en" else "zh"
            if (!audio.play("voice/$language/moodi_vo_${id}_$language.m4a", 0.9f, onCompleted = { rules.completed() })) {
                rules.interrupted(0, 0)
            }
        }
    }

    fun leave(immediate: Boolean = false) {
        rules.interrupted(audio.positionMs, audio.durationMs)
        job?.cancel()
        job = null
        if (immediate || !audio.playing) { audio.stop(); return }
        job = scope.launch {
            for (i in 1..10) { audio.volume(0.9f * (1 - i / 10f)); delay(50) }
            audio.stop()
        }
    }

    fun release() = leave(immediate = true)
}
