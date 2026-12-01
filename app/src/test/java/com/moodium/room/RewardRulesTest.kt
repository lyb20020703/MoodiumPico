package com.moodium.room

import com.moodium.calibration.Point3
import com.moodium.domain.World
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class RewardRulesTest {
    @Test fun showerStaysRightOfBagAsViewerTurnsInsteadOfFollowingTheirEyes() {
        val bag=Point3(3f,0.8f,5f)
        val forward=RewardRules.showerCentre(bag,0.2f,0f,-1f)
        assertEquals(3.38f,forward.x,0.0001f);assertEquals(0.8f,forward.y,0.0001f)
        val turned=RewardRules.showerCentre(bag,0.2f,1f,0f)
        assertEquals(3f,turned.x,0.0001f);assertEquals(5.38f,turned.z,0.0001f)
    }
    @Test fun burstsAndShowersKeepTheAuthoredNatureAndCandyPoolsSeparate() {
        val random=Random(27);val bag=Point3(0f,0.8f,0f)
        for (world in World.entries) repeat(100) {
            for (shower in listOf(false,true)) {
                val body=RewardRules.create(world,bag,shower,random)
                assertTrue(body.model in RewardRules.models(world))
                assertTrue(RewardRules.size(body.model,shower)>0f)
                assertTrue(if(shower) body.velocity.y<0 else body.velocity.y>0)
            }
        }
    }
}
