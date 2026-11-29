package com.moodium.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlin.math.pow
import kotlin.random.Random

/** Pure speaking rules of Unity's MoodiVoice, kept separate from playback so they can be tested. */
class MoodiVoiceRules(private val random: Random = Random.Default) {
    private val taught = mutableSetOf<String>()
    private val nextAllowed = mutableMapOf<String, Double>()
    private val lastVariant = mutableMapOf<String, String>()

    /** Returns the clip to start now, or null when the line should be skipped. */
    fun choose(id: String, now: Double, anyoneSpeaking: Boolean): String? {
        VARIANTS[id]?.let { group ->
            if (anyoneSpeaking) return null
            var pick = group[random.nextInt(group.size)]
            if (group.size > 1 && pick == lastVariant[id]) pick = group[(group.indexOf(pick) + 1) % group.size]
            lastVariant[id] = pick
            return pick
        }
        if (id in TEACHING) {
            if (id in taught) return null
            taught += id
            return id
        }
        if (id in OPTIONAL && anyoneSpeaking) return null
        if ((nextAllowed[id] ?: Double.NEGATIVE_INFINITY) > now) return null
        COOLDOWNS[id]?.let { nextAllowed[id] = now + it }
        return id
    }

    fun isTeaching(id: String) = id in TEACHING

    fun resetSession() = taught.clear()

    companion object {
        val TEACHING = setOf("A2", "A3", "C1", "C6", "D3", "E2", "K3", "F2", "F4", "V1", "V2")
        val OPTIONAL = setOf(
            "K4", "K5", "K6", "K7", "K8a", "K8b", "K8c", "K9", "B1a", "B1b", "C2a", "C2b", "C2c", "C3", "C4", "C5", "D1",
        )
        val COOLDOWNS = mapOf("C5" to 20.0, "D5" to 15.0, "E1" to 60.0, "K9" to 30.0, "F5" to 20.0)
        val VARIANTS = mapOf(
            "B1" to listOf("B1a", "B1b"),
            "C2" to listOf("C2a", "C2b", "C2c"),
            "D4" to listOf("D4a", "D4b"),
            "K8" to listOf("K8a", "K8b", "K8c"),
        )

        /** Unity low-pass cutoff: 22 kHz open, 1.4 kHz fully muffled. */
        fun muffleCutoff(amount: Float): Float = 22000f * (1400f / 22000f).pow(amount.coerceIn(0f, 1f))
    }
}

/**
 * One shared emitter for Moodi's recorded lines (assets/voice/{zh,en}/moodi_vo_{id}_{lang}.m4a).
 * Required lines wait in a short queue; optional ones are dropped while Moodi is talking.
 */
class MoodiVoice(context: Context, private val english: () -> Boolean) {
    private val appContext = context.applicationContext
    private val rules = MoodiVoiceRules()
    private val handler = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Pair<String, Long>>()
    private var player: MediaPlayer? = null
    private var equalizer: Equalizer? = null
    private var busyUntil = 0L
    private var muffle = 0f

    var currentLine: String? = null
        private set

    val isSpeaking: Boolean get() = player?.isPlaying == true
    val hasPending: Boolean get() = queue.isNotEmpty()

    fun say(id: String): Boolean {
        val now = SystemClock.uptimeMillis()
        if (rules.isTeaching(id) || id == "K1" || id == "K2" || id == "K10") {
            val clip = rules.choose(id, now / 1000.0, anyoneSpeaking = false) ?: return false
            if (isSpeaking || now < busyUntil) {
                if (queue.size >= QUEUE_LIMIT) return false
                queue.addLast(clip to now + RESERVED_TIMEOUT_MS)
                return true
            }
            return play(clip)
        }
        val clip = rules.choose(id, now / 1000.0, isSpeaking) ?: return false
        if (isSpeaking || now < busyUntil) return false
        return play(clip)
    }

    fun sayAfter(id: String, delaySeconds: Float) {
        handler.postDelayed({ say(id) }, (delaySeconds * 1000).toLong())
    }

    /** 0 = clear, 1 = fully behind the bag. Approximated with the equalizer's upper bands. */
    fun muffle(amount: Float) {
        muffle = amount.coerceIn(0f, 1f)
        applyMuffle()
    }

    fun stop() {
        queue.clear()
        release()
        busyUntil = SystemClock.uptimeMillis() + GLOBAL_GAP_MS
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        equalizer?.release()
        equalizer = null
        player?.release()
        player = null
        currentLine = null
    }

    private fun play(clip: String): Boolean {
        val language = if (english()) "en" else "zh"
        val path = "voice/$language/moodi_vo_${clip}_$language.m4a"
        release()
        return try {
            val media = MediaPlayer()
            appContext.assets.openFd(path).use { media.setDataSource(it) }
            media.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            media.setVolume(VOLUME, VOLUME)
            media.setOnCompletionListener { onFinished() }
            media.prepare()
            player = media
            currentLine = clip
            equalizer = runCatching { Equalizer(0, media.audioSessionId).apply { enabled = true } }.getOrNull()
            applyMuffle()
            media.start()
            true
        } catch (error: Exception) {
            Log.w(TAG, "Unable to play $path", error)
            false
        }
    }

    private fun onFinished() {
        currentLine = null
        busyUntil = SystemClock.uptimeMillis() + GLOBAL_GAP_MS
        handler.postDelayed({ playNextQueued() }, GLOBAL_GAP_MS)
    }

    private fun playNextQueued() {
        val now = SystemClock.uptimeMillis()
        while (queue.isNotEmpty() && !isSpeaking) {
            val (clip, expires) = queue.removeFirst()
            if (now <= expires && play(clip)) return
        }
    }

    private fun applyMuffle() {
        val eq = equalizer ?: return
        runCatching {
            val cutoffMilliHz = (MoodiVoiceRules.muffleCutoff(muffle) * 1000).toInt()
            val minLevel = eq.bandLevelRange[0]
            for (band in 0 until eq.numberOfBands) {
                val center = eq.getCenterFreq(band.toShort())
                val level = if (muffle > 0.001f && center > cutoffMilliHz) minLevel else 0
                eq.setBandLevel(band.toShort(), level.toShort())
            }
        }
    }

    private companion object {
        const val TAG = "MoodiVoice"
        const val VOLUME = 0.9f
        const val GLOBAL_GAP_MS = 350L
        const val RESERVED_TIMEOUT_MS = 20_000L
        const val QUEUE_LIMIT = 3
    }
}
