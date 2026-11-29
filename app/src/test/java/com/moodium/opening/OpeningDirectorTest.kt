package com.moodium.opening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningDirectorTest {
    @Test
    fun timelineMatchesUnityFrames() {
        assertEquals(734L, OpeningTimeline.languageLoop.start)
        assertEquals(968L, OpeningTimeline.languageLoop.end)
        assertEquals(OpeningTimeline.languageLoop.end, OpeningTimeline.chinese.entry)
        assertEquals(2507L, OpeningTimeline.english.entry)
        assertEquals("欢迎来到 Moodium 的世界。", OpeningTimeline.subtitleAt(OpeningTimeline.frame(0, 33, 0)))
        assertEquals("", OpeningTimeline.subtitleAt(OpeningTimeline.frame(0, 34, 24)))
    }

    @Test
    fun introLoopsUntilActivated() {
        val director = OpeningDirector()
        assertEquals(0L, director.tick(OpeningTimeline.introPreview.end, 0.03f))
        director.activate()
        assertEquals(OpeningTimeline.introPreview.end, director.tick(10, 0.03f))
        assertEquals(OpeningPhase.ToLanguage, director.phase)
    }

    @Test
    fun introAutoActivatesAfterThirtySeconds() {
        val director = OpeningDirector()
        assertEquals(OpeningTimeline.introPreview.end, director.tick(10, 30f))
        assertEquals(OpeningPhase.ToLanguage, director.phase)
    }

    @Test
    fun chineseBagPathReachesYesBranchAndFinishes() {
        val director = atLanguagePrompt()
        assertTrue(director.languagePromptVisible)
        director.chooseLanguage(OpeningLanguage.Chinese)
        assertFalse(director.languagePromptVisible)
        assertEquals(OpeningTimeline.chinese.entry, director.tick(800, 0.31f))
        assertNull(director.tick(OpeningTimeline.chinese.question.start, 0.03f))
        assertEquals(OpeningPhase.BagPrompt, director.phase)
        director.chooseBag(true)
        director.tick(OpeningTimeline.chinese.question.start + 1, 0.31f)
        assertEquals(OpeningPhase.MoodCheck, director.phase)
        assertEquals(OpeningTimeline.chinese.question.start, director.tick(OpeningTimeline.chinese.question.end, 0.03f))
        director.moodCheckFinished()
        assertEquals(OpeningTimeline.chinese.yes.start, director.tick(OpeningTimeline.chinese.question.start, 0.03f))
        director.tick(OpeningTimeline.chinese.yes.end, 0.03f)
        assertEquals(OpeningPhase.Finished, director.phase)
    }

    @Test
    fun englishNoBagUsesEnglishNoBranch() {
        val director = atLanguagePrompt()
        director.chooseLanguage(OpeningLanguage.English)
        assertEquals(OpeningTimeline.english.entry, director.tick(800, 0.31f))
        director.tick(OpeningTimeline.english.question.start, 0.03f)
        director.chooseBag(false)
        director.tick(OpeningTimeline.english.question.start + 1, 0.31f)
        director.moodCheckFinished()
        assertEquals(OpeningTimeline.english.no.start, director.tick(OpeningTimeline.english.question.start, 0.03f))
    }

    @Test
    fun languageAutoSelectsChineseAfterTimeout() {
        val director = atLanguagePrompt()
        director.tick(800, OpeningTimeline.LANGUAGE_AUTO_SELECT_SECONDS)
        assertEquals(OpeningTimeline.chinese.entry, director.tick(800, 0.31f))
        assertEquals(OpeningLanguage.Chinese, director.language)
    }

    @Test
    fun savedAnswersSkipQuestionsAndBranchVideo() {
        val director = OpeningDirector(
            askLanguage = false,
            savedLanguage = OpeningLanguage.English,
            askBag = false,
            savedHasBag = false,
        )
        director.activate()
        director.tick(100, 0.03f)
        assertEquals(OpeningTimeline.english.entry, director.tick(OpeningTimeline.languageLoop.start, 0.03f))
        director.tick(OpeningTimeline.english.question.start, 0.03f)
        assertEquals(OpeningPhase.MoodCheck, director.phase)
        director.moodCheckFinished()
        assertEquals(OpeningPhase.Finished, director.phase)
    }

    @Test
    fun skipOnlyWorksForReturningUsers() {
        val firstRun = OpeningDirector()
        firstRun.skip()
        assertEquals(OpeningPhase.IntroPreview, firstRun.phase)
        val returning = OpeningDirector(canSkip = true)
        returning.skip()
        assertEquals(OpeningPhase.Finished, returning.phase)
        assertTrue(returning.skipped)
    }

    private fun atLanguagePrompt(): OpeningDirector {
        val director = OpeningDirector()
        director.activate()
        director.tick(10, 0.03f)
        director.tick(OpeningTimeline.languageLoop.start, 0.03f)
        assertEquals(OpeningPhase.LanguagePrompt, director.phase)
        return director
    }
}
