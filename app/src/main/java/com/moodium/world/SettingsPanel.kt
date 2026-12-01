package com.moodium.world

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlinx.coroutines.launch

/** MoodiumUIRefreshLayout's settings numbers in design pixels (1 px = 0.42 / 520 m), from the panel centre, y up. */
object SettingsLayout {
    const val PX = 0.42f / 520f
    const val ABOVE_KEY = (220f + 28f) * PX + 0.02f
    const val CLOSE_X = 139f
    const val TOP_Y = 179f
    const val ROW_X = 56f
    val ROW_Y = floatArrayOf(108f, 40f, -28f, -96f, -164f)
    const val OPTION_X = 48f
    const val STEPPER_X = 75f
    const val DOT_SPACING = 21f
    const val PACE_X = 39f
    const val PACE_SPACING = 78f
    const val LEVELS = 5
    const val SLIDE_MS = 250
    const val PAGE_MS = 200
    const val SHOW_MS = 300
    const val HIDE_MS = 200
    val Ink = Color(0xFF1E1A28)

    fun labelColor(selected: Boolean) = if (selected) Ink else Color.White.copy(alpha = 0.82f)
    fun optionX(option: Int) = ROW_X + if (option == 0) -OPTION_X else OPTION_X
    fun dotX(index: Int) = ROW_X + (index - 2) * DOT_SPACING
    fun paceX(option: Int) = PACE_X + (option - 1) * PACE_SPACING
    fun step(level: Int, delta: Int) = (level + delta).coerceIn(1, LEVELS)
}

/** What the panel shows and changes; every choice applies at once. */
data class SettingsValues(
    val english: Boolean,
    val hasBag: Boolean,
    val askLanguage: Boolean,
    val askBag: Boolean,
    val sensitivity: Int,
    val pace: Int,
)

/** UIRefreshVisuals.Ease: cubic ease-out. */
private val EaseOut: Easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

@Composable
private fun px(value: Float): Dp =
    LocalPhysicalLengthConverter.current.lengthToDp(value * SettingsLayout.PX, LengthUnit.Meters)

@Composable
private fun at(x: Float, y: Float): Modifier = Modifier.offset(x = px(x), y = px(-y))

/** A 1.5x sprite at its real size. */
@Composable
private fun Art(@DrawableRes image: Int, x: Float, y: Float, width: Float, height: Float, tint: Color? = null, alpha: Float = 1f) {
    Image(
        painter = painterResource(image),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        alpha = alpha,
        colorFilter = tint?.let { ColorFilter.tint(it, BlendMode.Modulate) },
        modifier = at(x, y).size(px(width), px(height)),
    )
}

@Composable
private fun Hit(label: String, x: Float, y: Float, width: Float, height: Float, selected: Boolean? = null, onClick: () -> Unit) {
    Box(
        at(x, y)
            .size(px(width), px(height))
            .semantics {
                contentDescription = label
                if (selected != null) this.selected = selected
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
    )
}

/** A label sprite keeps its own width; its height is always 44 design px. */
@Composable
private fun Word(@DrawableRes image: Int, x: Float, y: Float, color: Color) {
    val painter = painterResource(image)
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        colorFilter = ColorFilter.tint(color, BlendMode.Modulate),
        modifier = at(x, y).size(px(painter.intrinsicSize.width / 1.5f), px(44f)),
    )
}

@Composable
private fun TwoOptions(
    row: Int,
    selected: Int,
    @DrawableRes first: Int,
    @DrawableRes second: Int,
    firstLabel: String,
    secondLabel: String,
    onChoose: (Int) -> Unit,
) {
    val y = SettingsLayout.ROW_Y[row]
    val thumb by animateFloatAsState(
        SettingsLayout.optionX(selected),
        tween(SettingsLayout.SLIDE_MS, easing = EaseOut),
        label = "thumb",
    )
    Art(R.drawable.settings_seg_track, SettingsLayout.ROW_X, y, 216f, 60f)
    Art(R.drawable.settings_seg_thumb, thumb, y, 120f, 60f)
    Word(first, SettingsLayout.optionX(0), y, SettingsLayout.labelColor(selected == 0))
    Word(second, SettingsLayout.optionX(1), y, SettingsLayout.labelColor(selected == 1))
    Hit(firstLabel, SettingsLayout.optionX(0), y, 100f, 44f, selected == 0) { onChoose(0) }
    Hit(secondLabel, SettingsLayout.optionX(1), y, 100f, 44f, selected == 1) { onChoose(1) }
}

/** Glass circle button with idle / pressed art (settings gear, replay). */
@Composable
fun GlassKey(@DrawableRes idle: Int, @DrawableRes pressed: Int, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val isPressed by source.collectIsPressedAsState()
    Box(Modifier.size(px(104f)), contentAlignment = Alignment.Center) {
        Art(if (isPressed) pressed else idle, 0f, 0f, 104f, 104f)
        Box(
            Modifier
                .size(px(0.06f / SettingsLayout.PX))
                .semantics { contentDescription = label }
                .clickable(source, indication = null, role = Role.Button, onClick = onClick),
        )
    }
}

/** SelectionSettingsVisual: main page (language, bag, opening, sensitivity, pace) and the opening's questions. */
@Composable
fun SettingsPanel(values: SettingsValues, onChange: (SettingsValues) -> Unit, onClose: () -> Unit) {
    var intro by remember { mutableStateOf(false) }
    val show = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { show.animateTo(1f, tween(SettingsLayout.SHOW_MS, easing = EaseOut)) }
    val page by animateFloatAsState(if (intro) 1f else 0f, tween(SettingsLayout.PAGE_MS, easing = EaseOut), label = "page")
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            show.animateTo(0f, tween(SettingsLayout.HIDE_MS, easing = EaseOut))
            onClose()
        }
    }
    val scale = if (closing) 1f else 0.92f + 0.08f * show.value
    val english = values.english

    Box(Modifier.size(px(440f), px(2f * (SettingsLayout.ABOVE_KEY / SettingsLayout.PX + 52f))), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(px(440f), px(520f))
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = show.value
                },
            contentAlignment = Alignment.Center,
        ) {
            if (page < 0.99f) {
                Box(Modifier.size(px(440f), px(520f)).alpha(1f - page), contentAlignment = Alignment.Center) {
                    MainPage(values, onChange, onIntro = { intro = true })
                }
            }
            if (page > 0.01f) {
                Box(Modifier.size(px(440f), px(520f)).alpha(page), contentAlignment = Alignment.Center) {
                    IntroPage(values, onChange, onBack = { intro = false })
                }
            }
            Art(R.drawable.settings_close, SettingsLayout.CLOSE_X, SettingsLayout.TOP_Y, 60f, 60f)
            Hit(if (english) "Close settings" else "关闭设置", SettingsLayout.CLOSE_X, SettingsLayout.TOP_Y, 44f, 44f) { close() }
        }
        // The open gear stands where the selection gear was pressed.
        val gearY = -SettingsLayout.ABOVE_KEY / SettingsLayout.PX
        Art(R.drawable.settings_btn_open, 0f, gearY, 104f, 104f, alpha = show.value)
        Hit(if (english) "Settings" else "设置", 0f, gearY, 0.06f / SettingsLayout.PX, 0.06f / SettingsLayout.PX) { close() }
    }
}

@Composable
private fun MainPage(values: SettingsValues, onChange: (SettingsValues) -> Unit, onIntro: () -> Unit) {
    val english = values.english
    Art(if (english) R.drawable.settings_panel_en else R.drawable.settings_panel_zh, 0f, 0f, 440f, 520f)
    TwoOptions(
        0, if (english) 1 else 0,
        R.drawable.settings_label_lang_zh, R.drawable.settings_label_lang_en, "中文", "English",
    ) { onChange(values.copy(english = it == 1)) }
    TwoOptions(
        1, if (values.hasBag) 0 else 1,
        if (english) R.drawable.settings_label_bag_has_en else R.drawable.settings_label_bag_has_zh,
        if (english) R.drawable.settings_label_bag_none_en else R.drawable.settings_label_bag_none_zh,
        if (english) "I have a sensory bag" else "我有感官袋",
        if (english) "I don't have a sensory bag" else "我没有感官袋",
    ) { onChange(values.copy(hasBag = it == 0)) }

    val linkY = SettingsLayout.ROW_Y[2]
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Art(
        when {
            english && pressed -> R.drawable.settings_link_en_pressed
            english -> R.drawable.settings_link_en_idle
            pressed -> R.drawable.settings_link_zh_pressed
            else -> R.drawable.settings_link_zh_idle
        },
        SettingsLayout.ROW_X, linkY, 216f, 60f,
    )
    Box(
        at(SettingsLayout.ROW_X, linkY)
            .size(px(200f), px(44f))
            .semantics { contentDescription = if (english) "Set up the opening" else "去设置开机动画" }
            .clickable(source, indication = null, role = Role.Button, onClick = onIntro),
    )

    val stepY = SettingsLayout.ROW_Y[3]
    Art(R.drawable.settings_seg_track, SettingsLayout.ROW_X, stepY, 216f, 60f)
    for (i in 0 until SettingsLayout.LEVELS) {
        Art(
            R.drawable.settings_step_dot, SettingsLayout.dotX(i), stepY, 16f, 16f,
            tint = Color.White.copy(alpha = if (i < values.sensitivity) 0.95f else 0.28f),
        )
    }
    fun step(delta: Int) {
        val level = SettingsLayout.step(values.sensitivity, delta)
        if (level != values.sensitivity) onChange(values.copy(sensitivity = level))
    }
    val minusX = SettingsLayout.ROW_X - SettingsLayout.STEPPER_X
    val plusX = SettingsLayout.ROW_X + SettingsLayout.STEPPER_X
    Art(R.drawable.settings_step_minus, minusX, stepY, 44f, 44f, alpha = if (values.sensitivity > 1) 1f else 0.35f)
    Art(R.drawable.settings_step_plus, plusX, stepY, 44f, 44f, alpha = if (values.sensitivity < SettingsLayout.LEVELS) 1f else 0.35f)
    Hit(if (english) "Less sensitive" else "灵敏度减一级", minusX, stepY, 48f, 44f) { step(-1) }
    Hit(if (english) "More sensitive" else "灵敏度加一级", plusX, stepY, 48f, 44f) { step(1) }

    val paceY = SettingsLayout.ROW_Y[4]
    val thumb by animateFloatAsState(
        SettingsLayout.paceX(values.pace),
        tween(SettingsLayout.SLIDE_MS, easing = EaseOut),
        label = "pace",
    )
    Art(R.drawable.settings_seg3_track, SettingsLayout.PACE_X, paceY, 250f, 60f)
    Art(R.drawable.settings_seg3_thumb, thumb, paceY, 102f, 60f)
    val words = if (english) {
        intArrayOf(R.drawable.settings_label_pace_0_en, R.drawable.settings_label_pace_1_en, R.drawable.settings_label_pace_2_en)
    } else {
        intArrayOf(R.drawable.settings_label_pace_0_zh, R.drawable.settings_label_pace_1_zh, R.drawable.settings_label_pace_2_zh)
    }
    val names = if (english) listOf("Standard pace", "Brisk pace", "Quick pace") else listOf("标准", "轻快", "速览")
    for (i in 0..2) {
        Word(words[i], SettingsLayout.paceX(i), paceY, SettingsLayout.labelColor(i == values.pace))
        Hit(names[i], SettingsLayout.paceX(i), paceY, 76f, 40f, i == values.pace) { onChange(values.copy(pace = i)) }
    }
}

@Composable
private fun IntroPage(values: SettingsValues, onChange: (SettingsValues) -> Unit, onBack: () -> Unit) {
    val english = values.english
    Art(if (english) R.drawable.settings_intro_panel_en else R.drawable.settings_intro_panel_zh, 0f, 0f, 440f, 520f)
    val ask = if (english) R.drawable.settings_label_ask_en else R.drawable.settings_label_ask_zh
    val skip = if (english) R.drawable.settings_label_skip_en else R.drawable.settings_label_skip_zh
    TwoOptions(
        0, if (values.askLanguage) 0 else 1, ask, skip,
        if (english) "Ask the language every time" else "每次问语言",
        if (english) "Don't ask the language" else "不用问语言",
    ) { onChange(values.copy(askLanguage = it == 0)) }
    TwoOptions(
        1, if (values.askBag) 0 else 1, ask, skip,
        if (english) "Ask about the bag every time" else "每次问感官袋",
        if (english) "Don't ask about the bag" else "不用问感官袋",
    ) { onChange(values.copy(askBag = it == 0)) }
    Art(R.drawable.settings_back, -SettingsLayout.CLOSE_X, SettingsLayout.TOP_Y, 60f, 60f)
    Hit(if (english) "Back" else "返回", -SettingsLayout.CLOSE_X, SettingsLayout.TOP_Y, 44f, 44f, onClick = onBack)
}
