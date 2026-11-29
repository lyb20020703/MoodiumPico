package com.moodium.opening

enum class OpeningPhase {
    IntroPreview,
    ToLanguage,
    LanguagePrompt,
    ToQuestion,
    BagPrompt,
    MoodCheck,
    Branch,
    Finished,
}

/**
 * Playback rules of Unity's OpeningManager without any player or UI dependency.
 * The caller feeds the current video frame to [tick] and seeks when it returns a frame.
 */
class OpeningDirector(
    private val askLanguage: Boolean = true,
    savedLanguage: OpeningLanguage = OpeningLanguage.Chinese,
    private val askBag: Boolean = true,
    savedHasBag: Boolean = true,
    val canSkip: Boolean = false,
) {
    var phase: OpeningPhase = OpeningPhase.IntroPreview
        private set
    var language: OpeningLanguage = savedLanguage
        private set
    var hasBag: Boolean = savedHasBag
        private set
    var skipped: Boolean = false
        private set

    private var idleSeconds = 0f
    private var promptSeconds = 0f
    private var settleSeconds = -1f
    private var pendingSeek: Long? = null

    val languagePromptVisible: Boolean get() = phase == OpeningPhase.LanguagePrompt && settleSeconds < 0f
    val bagPromptVisible: Boolean get() = phase == OpeningPhase.BagPrompt && settleSeconds < 0f

    fun activate() {
        if (phase != OpeningPhase.IntroPreview) return
        phase = OpeningPhase.ToLanguage
        pendingSeek = OpeningTimeline.introPreview.end
    }

    fun chooseLanguage(value: OpeningLanguage) {
        if (phase != OpeningPhase.LanguagePrompt || settleSeconds >= 0f) return
        language = value
        settleSeconds = 0f
    }

    fun chooseBag(value: Boolean) {
        if (phase != OpeningPhase.BagPrompt || settleSeconds >= 0f) return
        hasBag = value
        settleSeconds = 0f
    }

    fun moodCheckFinished() {
        if (phase != OpeningPhase.MoodCheck) return
        if (!askBag) {
            finish()
            return
        }
        val timeline = OpeningTimeline.timeline(language)
        phase = OpeningPhase.Branch
        pendingSeek = (if (hasBag) timeline.yes else timeline.no).start
    }

    fun skip() {
        if (!canSkip || phase == OpeningPhase.Finished) return
        skipped = true
        finish()
    }

    /** Returns the frame to seek to, or null when playback should simply continue. */
    fun tick(frame: Long, deltaSeconds: Float): Long? {
        pendingSeek?.let {
            pendingSeek = null
            return it
        }
        return when (phase) {
            OpeningPhase.IntroPreview -> tickIntro(frame, deltaSeconds)
            OpeningPhase.ToLanguage -> tickToLanguage(frame)
            OpeningPhase.LanguagePrompt -> tickLanguage(frame, deltaSeconds)
            OpeningPhase.ToQuestion -> tickToQuestion(frame)
            OpeningPhase.BagPrompt -> tickBag(frame, deltaSeconds)
            OpeningPhase.MoodCheck -> loopQuestion(frame)
            OpeningPhase.Branch -> tickBranch(frame)
            OpeningPhase.Finished -> null
        }
    }

    private fun tickIntro(frame: Long, delta: Float): Long? {
        idleSeconds += delta
        if (idleSeconds >= OpeningTimeline.AUTO_ACTIVATE_SECONDS) {
            phase = OpeningPhase.ToLanguage
            return OpeningTimeline.introPreview.end
        }
        return if (frame >= OpeningTimeline.introPreview.end) OpeningTimeline.introPreview.start else null
    }

    private fun tickToLanguage(frame: Long): Long? {
        if (frame < OpeningTimeline.languageLoop.start) return null
        if (askLanguage) {
            phase = OpeningPhase.LanguagePrompt
            promptSeconds = 0f
            return null
        }
        return enterHardware()
    }

    private fun tickLanguage(frame: Long, delta: Float): Long? {
        if (settleSeconds >= 0f) {
            settleSeconds += delta
            if (settleSeconds >= OpeningTimeline.SELECTION_SETTLE_SECONDS) {
                settleSeconds = -1f
                return enterHardware()
            }
        } else {
            promptSeconds += delta
            if (promptSeconds >= OpeningTimeline.LANGUAGE_AUTO_SELECT_SECONDS) {
                chooseLanguage(OpeningLanguage.Chinese)
            }
        }
        return if (frame >= OpeningTimeline.languageLoop.end) OpeningTimeline.languageLoop.start else null
    }

    private fun enterHardware(): Long {
        phase = OpeningPhase.ToQuestion
        return OpeningTimeline.timeline(language).entry
    }

    private fun tickToQuestion(frame: Long): Long? {
        if (frame < OpeningTimeline.timeline(language).question.start) return null
        phase = if (askBag) OpeningPhase.BagPrompt else OpeningPhase.MoodCheck
        return null
    }

    private fun tickBag(frame: Long, delta: Float): Long? {
        if (settleSeconds >= 0f) {
            settleSeconds += delta
            if (settleSeconds >= OpeningTimeline.SELECTION_SETTLE_SECONDS) {
                settleSeconds = -1f
                phase = OpeningPhase.MoodCheck
            }
        }
        return loopQuestion(frame)
    }

    private fun loopQuestion(frame: Long): Long? {
        val question = OpeningTimeline.timeline(language).question
        return if (frame >= question.end) question.start else null
    }

    private fun tickBranch(frame: Long): Long? {
        val timeline = OpeningTimeline.timeline(language)
        val branch = if (hasBag) timeline.yes else timeline.no
        if (frame >= branch.end) finish()
        return null
    }

    private fun finish() {
        phase = OpeningPhase.Finished
        pendingSeek = null
        settleSeconds = -1f
    }
}
