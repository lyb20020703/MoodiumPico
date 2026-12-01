package com.moodium.audio

import org.junit.Assert.*
import org.junit.Test

class MusicClockTest {
    @Test fun loopingMusicDoesNotResetTheRhythmBeatClock() {
        val clock=MusicClock()
        assertEquals(59.99,clock.read(59.99,60.0),0.0001)
        assertEquals(60.02,clock.read(0.02,60.0),0.0001)
        assertEquals(60.02,clock.read(0.02,60.0),0.0001) // paused
        clock.read(59.99,60.0)
        assertEquals(120.01,clock.read(0.01,60.0),0.0001)
        clock.reset();assertEquals(0.0,clock.read(0.0,60.0),0.0001)
    }
}
