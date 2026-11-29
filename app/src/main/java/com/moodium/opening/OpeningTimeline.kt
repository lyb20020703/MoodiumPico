package com.moodium.opening

enum class OpeningLanguage { Chinese, English }

data class FrameSegment(val start: Long, val end: Long)

data class LanguageTimeline(
    val entry: Long,
    val question: FrameSegment,
    val yes: FrameSegment,
    val no: FrameSegment,
)

/** Frame-accurate port of Unity's OpeningVideoTimeline for VideoPLUS.mp4 (30 fps). */
object OpeningTimeline {
    const val FPS = 30
    const val AUTO_ACTIVATE_SECONDS = 30f
    const val LANGUAGE_AUTO_SELECT_SECONDS = 30f
    const val SELECTION_SETTLE_SECONDS = 0.3f

    val introPreview = FrameSegment(0, 92)
    val languageLoop = FrameSegment(frame(0, 24, 14), frame(0, 32, 8))

    val chinese = LanguageTimeline(
        entry = languageLoop.end,
        question = FrameSegment(frame(0, 41, 10), frame(0, 47, 0)),
        yes = FrameSegment(frame(0, 47, 0), frame(1, 2, 13)),
        no = FrameSegment(frame(1, 8, 18), frame(1, 20, 9)),
    )

    val english = LanguageTimeline(
        entry = frame(1, 23, 17),
        question = FrameSegment(frame(1, 33, 21), frame(1, 38, 19)),
        yes = FrameSegment(frame(1, 38, 19), frame(1, 53, 27)),
        no = FrameSegment(frame(1, 58, 27), frame(2, 10, 29)),
    )

    val stickerSelectionLoop = FrameSegment(frame(0, 41, 10), frame(0, 46, 0))

    fun frame(minutes: Int, seconds: Int, frames: Int): Long =
        (minutes * 60L + seconds) * FPS + frames

    fun timeline(language: OpeningLanguage): LanguageTimeline =
        if (language == OpeningLanguage.English) english else chinese

    fun frameToMillis(frame: Long): Long = frame * 1000L / FPS

    fun millisToFrame(millis: Long): Long = millis * FPS / 1000L

    private data class Cue(val start: Long, val end: Long, val text: String)

    private val cues = listOf(
        Cue(frame(0, 20, 28), frame(0, 23, 13), "Hi, I'm Moodi"),
        Cue(frame(0, 32, 19), frame(0, 34, 24), "欢迎来到 Moodium 的世界。"),
        Cue(frame(0, 35, 7), frame(0, 38, 12), "接下来，我会带你用触碰和想象"),
        Cue(frame(0, 38, 19), frame(0, 41, 7), "探索每一个属于你的疗愈世界。"),
        Cue(frame(0, 47, 21), frame(0, 51, 4), "太好了！请先在感官袋里装入"),
        Cue(frame(0, 51, 4), frame(0, 53, 7), "让你感到舒服的触觉材料"),
        Cue(frame(0, 53, 20), frame(0, 57, 10), "然后，选择与你喜欢的世界对应的贴纸"),
        Cue(frame(0, 57, 14), frame(0, 58, 20), "贴在袋子上"),
        Cue(frame(0, 59, 2), frame(1, 1, 21), "准备好后，就可以开始体验了"),
        Cue(frame(1, 8, 25), frame(1, 11, 4), "没关系，你也可以使用"),
        Cue(frame(1, 11, 4), frame(1, 13, 7), "身边容易找到的袋子或材料"),
        Cue(frame(1, 13, 13), frame(1, 15, 11), "然后贴上对应的贴纸"),
        Cue(frame(1, 15, 22), frame(1, 19, 10), "准备好后，就可以开始探索 Moodium 的世界了"),
        Cue(frame(1, 24, 14), frame(1, 26, 23), "Welcome to the world of Moodium."),
        Cue(frame(1, 27, 4), frame(1, 30, 21), "From now on, I’ll guide you through calming worlds"),
        Cue(frame(1, 30, 21), frame(1, 32, 21), "made from touch and imagination."),
        Cue(frame(1, 38, 28), frame(1, 39, 19), "Great!"),
        Cue(frame(1, 39, 19), frame(1, 44, 17), "First, fill your sensory bag with a tactile material you’d like to use."),
        Cue(frame(1, 44, 28), frame(1, 47, 19), "Then, choose the sticker that matches the World"),
        Cue(frame(1, 47, 19), frame(1, 50, 11), "you want to enter and place it on the bag."),
        Cue(frame(1, 50, 22), frame(1, 51, 17), "When you’re ready,"),
        Cue(frame(1, 51, 22), frame(1, 53, 18), "you can start experiencing."),
        Cue(frame(1, 59, 8), frame(2, 0, 18), "That’s totally fine."),
        Cue(frame(2, 0, 28), frame(2, 4, 15), "You can also use any suitable bag or material around you."),
        Cue(frame(2, 4, 23), frame(2, 6, 27), "Then place a Moodium sticker on it."),
        Cue(frame(2, 7, 2), frame(2, 7, 26), "When you’re ready"),
        Cue(frame(2, 8, 2), frame(2, 9, 20), "you can start experiencing"),
    )

    fun subtitleAt(frame: Long): String =
        cues.firstOrNull { frame >= it.start && frame < it.end }?.text.orEmpty()
}
