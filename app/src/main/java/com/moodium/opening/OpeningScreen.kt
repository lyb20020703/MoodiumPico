package com.moodium.opening

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.moodium.MoodiumPrefs
import com.moodium.video.StackedAlphaVideoView
import com.pico.spatial.sample.welcomespace.R
import kotlin.math.PI
import kotlin.math.sin

private const val MAIN_VIDEO = "video/VideoPLUS.mp4"
private const val BAG_VIDEO = "video/BagIntro.mp4"

// Unity lays this out in metres around the video centre; here 1 dp stands for 1 mm.
private val VideoWidth = 1280.dp
private val VideoHeight = 720.dp
private val PromptY = 281.dp
private val QuestionY = (-276).dp
private val ChoiceX = 198.dp
private val ChoiceY = 228.dp
private val ChoiceWidth = 396.dp
private val ChoiceHeight = 224.dp
private val ChoiceHitWidth = 288.dp
private val ChoiceHitHeight = 115.dp
private val BagIntroX = (-614).dp
private val BagIntroWidth = 560.dp
private val BagIntroHeight = 315.dp
private val SkipX = 384.dp
private val SkipY = (-424).dp

private val OutlineColor = Color(0.08f, 0.02f, 0.16f, 0.85f)

@Composable
fun OpeningScreen(onFinished: (language: OpeningLanguage, hasBag: Boolean) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { MoodiumPrefs(context) }
    val director = remember {
        OpeningDirector(
            askLanguage = prefs.shouldAskLanguage(),
            savedLanguage = prefs.language,
            askBag = prefs.shouldAskBag(),
            savedHasBag = prefs.hasBag,
            canSkip = prefs.openingCompleted,
        )
    }
    val video = remember { StackedAlphaVideoView(context, MAIN_VIDEO) }
    DisposableEffect(video) { onDispose { video.release() } }

    var phase by remember { mutableStateOf(director.phase) }
    var subtitle by remember { mutableStateOf("") }
    var showLanguage by remember { mutableStateOf(false) }
    var showBag by remember { mutableStateOf(false) }
    var showBagIntro by remember { mutableStateOf(false) }
    var bagIntroPlayed by remember { mutableStateOf(false) }
    var promptAlpha by remember { mutableFloatStateOf(0f) }
    var promptDrift by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(director, video) {
        var last = withFrameNanos { it }
        var introSeconds = 0f
        while (director.phase != OpeningPhase.Finished) {
            val now = withFrameNanos { it }
            val delta = ((now - last) / 1_000_000_000f).coerceAtMost(0.25f)
            last = now
            if (!video.isPrepared || video.isSeeking) continue

            val frame = OpeningTimeline.millisToFrame(video.positionMillis)
            // Unity deliberately keeps the mood panel out of the opening.
            if (director.phase == OpeningPhase.MoodCheck) director.moodCheckFinished()
            director.tick(frame, delta)?.let { video.seekToMillis(OpeningTimeline.frameToMillis(it)) }
            if (director.phase != OpeningPhase.Finished && !video.isPlaying) video.play()

            if (director.phase == OpeningPhase.Branch && director.hasBag && !bagIntroPlayed) {
                bagIntroPlayed = true
                showBagIntro = true
            }
            introSeconds += delta
            promptAlpha = ((introSeconds - 1f) / 0.5f).coerceIn(0f, 1f)
            promptDrift = sin(introSeconds * PI.toFloat() * 0.8f) * 6f
            phase = director.phase
            subtitle = OpeningTimeline.subtitleAt(frame)
            showLanguage = director.languagePromptVisible
            showBag = director.bagPromptVisible
        }
        video.pause()
        prefs.language = director.language
        prefs.hasBag = director.hasBag
        if (!director.skipped) prefs.openingCompleted = true
        onFinished(director.language, director.hasBag)
    }

    val english = director.language == OpeningLanguage.English
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(factory = { video }, modifier = Modifier.size(VideoWidth, VideoHeight))
        if (phase == OpeningPhase.IntroPreview) {
            Box(
                Modifier
                    .size(VideoWidth, VideoHeight)
                    .semantics { contentDescription = "打开惊喜" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                    ) { director.activate() },
            )
        }

        if (showBagIntro) {
            BagIntroPanel(onDone = { showBagIntro = false })
        }

        if (phase == OpeningPhase.IntroPreview) {
            OutlinedText(
                text = "捏一下，打开惊喜\nPinch to discover the surprise",
                size = 36.sp,
                modifier = Modifier.offset(y = PromptY + promptDrift.dp).alpha(promptAlpha),
            )
        }
        if (subtitle.isNotEmpty()) {
            OutlinedText(text = subtitle, size = 32.sp, modifier = Modifier.offset(y = PromptY))
        }
        if (showLanguage) {
            OutlinedText(
                text = "你更希望 Moodi 用哪种语言陪你探索？\nWhich language would you like Moodi to use?",
                size = 36.sp,
                modifier = Modifier.offset(y = QuestionY),
            )
            ChoiceButton(
                label = "中文",
                x = -ChoiceX,
                idle = R.drawable.opening_btn_lang_zh_idle,
                gaze = R.drawable.opening_btn_lang_zh_gaze,
                pressed = R.drawable.opening_btn_lang_zh_pressed,
            ) { director.chooseLanguage(OpeningLanguage.Chinese) }
            ChoiceButton(
                label = "English",
                x = ChoiceX,
                idle = R.drawable.opening_btn_lang_en_idle,
                gaze = R.drawable.opening_btn_lang_en_gaze,
                pressed = R.drawable.opening_btn_lang_en_pressed,
            ) { director.chooseLanguage(OpeningLanguage.English) }
        }
        if (showBag) {
            OutlinedText(
                text = if (english) "Do you have a Moodium sensory bag with you?" else "你手边有 Moodium 的感官袋吗？",
                size = 36.sp,
                modifier = Modifier.offset(y = QuestionY),
            )
            ChoiceButton(
                label = if (english) "Yes" else "有",
                x = -ChoiceX,
                idle = if (english) R.drawable.opening_btn_bag_yes_en_idle else R.drawable.opening_btn_bag_yes_zh_idle,
                gaze = if (english) R.drawable.opening_btn_bag_yes_en_gaze else R.drawable.opening_btn_bag_yes_zh_gaze,
                pressed = if (english) R.drawable.opening_btn_bag_yes_en_pressed else R.drawable.opening_btn_bag_yes_zh_pressed,
            ) { director.chooseBag(true) }
            ChoiceButton(
                label = if (english) "No" else "没有",
                x = ChoiceX,
                idle = if (english) R.drawable.opening_btn_bag_no_en_idle else R.drawable.opening_btn_bag_no_zh_idle,
                gaze = if (english) R.drawable.opening_btn_bag_no_en_gaze else R.drawable.opening_btn_bag_no_zh_gaze,
                pressed = if (english) R.drawable.opening_btn_bag_no_en_pressed else R.drawable.opening_btn_bag_no_zh_pressed,
            ) { director.chooseBag(false) }
        }
        if (director.canSkip && phase != OpeningPhase.Finished) {
            Box(
                modifier = Modifier
                    .offset(x = SkipX, y = SkipY)
                    .size(264.dp, 120.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { director.skip() },
                contentAlignment = Alignment.Center,
            ) {
                OutlinedText(text = "Skip", size = 36.sp)
            }
        }
    }
}

@Composable
private fun BagIntroPanel(onDone: () -> Unit) {
    val context = LocalContext.current
    val view = remember { StackedAlphaVideoView(context, BAG_VIDEO) }
    DisposableEffect(view) {
        view.onCompleted = onDone
        onDispose {
            view.onCompleted = null
            view.release()
        }
    }
    AndroidView(
        factory = { view },
        modifier = Modifier.offset(x = BagIntroX).size(BagIntroWidth, BagIntroHeight),
    )
}

@Composable
private fun ChoiceButton(
    label: String,
    x: Dp,
    @DrawableRes idle: Int,
    @DrawableRes gaze: Int,
    @DrawableRes pressed: Int,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val isPressed by source.collectIsPressedAsState()
    val isHovered by source.collectIsHoveredAsState()
    var chosen by remember { mutableStateOf(false) }
    val sprite = when {
        chosen || isPressed -> pressed
        isHovered -> gaze
        else -> idle
    }
    Box(
        modifier = Modifier.offset(x = x, y = ChoiceY).size(ChoiceWidth, ChoiceHeight),
        contentAlignment = Alignment.Center,
    ) {
        Image(painter = painterResource(sprite), contentDescription = null, modifier = Modifier.fillMaxSize())
        // The sprite includes a soft shadow; only the visible capsule takes input.
        Box(
            Modifier
                .size(ChoiceHitWidth, ChoiceHitHeight)
                .hoverable(source)
                .semantics { contentDescription = label }
                .clickable(interactionSource = source, indication = null, role = Role.Button) {
                    chosen = true
                    onClick()
                },
        )
    }
}

@Composable
private fun OutlinedText(text: String, size: TextUnit, modifier: Modifier = Modifier) {
    val base = TextStyle(fontSize = size, lineHeight = size * 1.35f, textAlign = TextAlign.Center)
    Box(modifier, contentAlignment = Alignment.Center) {
        BasicText(text, style = base.copy(color = OutlineColor, drawStyle = Stroke(width = size.value * 0.16f)))
        BasicText(text, style = base.copy(color = Color.White))
    }
}
