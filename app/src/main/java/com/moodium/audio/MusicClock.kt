package com.moodium.audio

/** Keep beat time continuous when Android's looping MediaPlayer wraps its currentPosition. */
class MusicClock {
    private var previous: Double? = null
    private var offset = 0.0
    fun read(position: Double, duration: Double): Double {
        if (previous?.let { position < it - 0.2 } == true && duration > 0) offset += duration
        previous = position
        return offset + position
    }
    fun reset() { previous = null; offset = 0.0 }
}
