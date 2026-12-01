package com.moodium.guide

import com.moodium.squeeze.SqueezeMode
import org.junit.Assert.*
import org.junit.Test

class HelpGuideStateTest {
    @Test fun helpIsOnDemandAndTracksModeOnlyWhileOpen() {
        val help=HelpGuideState()
        assertFalse(help.open)
        help.mode(SqueezeMode.Breath)
        help.toggle()
        assertEquals(GuidePage.Press,help.page)
        help.mode(SqueezeMode.Rhythm)
        assertEquals(GuidePage.Rhythm,help.page)
        help.next();assertEquals(GuidePage.Breath,help.page)
        help.next();assertFalse(help.open)
    }
    @Test fun completionClosesHelpThenQuietlyUnlocksExploreWithoutReopening() {
        val help=HelpGuideState();help.toggle()
        help.tick(1f,20f);assertFalse(help.open)
        help.tick(1f,30.99f);assertFalse(help.exploreUnlocked)
        help.tick(1f,31f);assertTrue(help.newContent);assertFalse(help.open)
        help.toggle();assertEquals(GuidePage.Explore,help.page);assertFalse(help.newContent)
        help.next();assertEquals(GuidePage.Press,help.page)
        help.previous();assertEquals(GuidePage.Explore,help.page)
        help.close();help.tick(1f,100f);assertFalse(help.newContent)
    }
}
