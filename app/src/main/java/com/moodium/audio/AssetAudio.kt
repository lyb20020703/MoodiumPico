package com.moodium.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One non-spatial source. Ownership belongs to the current world visit. */
class AssetAudio(private val context: Context, private val speech: Boolean = false) {
    private var player: MediaPlayer? = null
    private val clock = MusicClock()
    private var paused = false
    val playing: Boolean get() = player?.isPlaying == true
    val positionMs: Int get() = player?.currentPosition ?: 0
    val durationMs: Int get() = player?.duration ?: 0
    val musicSeconds: Double get() = clock.read(positionMs / 1000.0, durationMs / 1000.0)

    fun pause() { if (playing) { player?.pause(); paused = true } }
    fun resume() { if (paused) { player?.start(); paused = false } }

    fun play(path: String, volume: Float, loop: Boolean = false, onCompleted: () -> Unit = {}): Boolean {
        stop()
        val media = MediaPlayer()
        return try {
            context.assets.openFd(path).use { media.setDataSource(it) }
            media.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(if (speech) AudioAttributes.CONTENT_TYPE_SPEECH else AudioAttributes.CONTENT_TYPE_MUSIC).build())
            media.isLooping = loop
            media.setVolume(volume, volume)
            media.setOnCompletionListener { onCompleted() }
            media.prepare()
            player = media
            media.start()
            true
        } catch (error: Exception) {
            media.release()
            Log.w("MoodiumAudio", "Unable to play $path", error)
            false
        }
    }

    fun volume(value: Float) { player?.setVolume(value.coerceIn(0f, 1f), value.coerceIn(0f, 1f)) }
    fun stop() {
        player?.setOnCompletionListener(null)
        player?.release()
        player = null
        paused = false
        clock.reset()
    }
}

/** BreathAudioGuide: 0.1 s out / 0.12 s in; speech ducks the guide to a quarter volume. */
class BreathAudio(context: Context, private val scope: CoroutineScope) {
    private val audio = AssetAudio(context)
    private var change: Job? = null
    private var envelope = 0f
    private var volume = 0f

    fun inhale() = play("inhale")
    fun exhale() = play("exhale")
    private fun play(phase: String) {
        change?.cancel()
        change = scope.launch {
            val start = envelope
            if (audio.playing) for (i in 1..5) { envelope = start * (1f - i / 5f); delay(20) }
            envelope = 0f
            volume = 0f
            audio.play("sfx/breath_$phase.m4a", 0f)
            for (i in 1..6) { envelope = i / 6f; delay(20) }
        }
    }
    fun tick(delta: Float, speaking: Boolean) {
        val target = 0.2f * (if (speaking) 0.25f else 1f) * envelope
        volume += (target - volume).coerceIn(-delta * 2f, delta * 2f)
        audio.volume(volume)
    }
    fun stop() { change?.cancel(); change = null; envelope = 0f; volume = 0f; audio.stop() }
}
