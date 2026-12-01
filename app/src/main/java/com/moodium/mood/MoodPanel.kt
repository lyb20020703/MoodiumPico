package com.moodium.mood

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import com.moodium.domain.Mood
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlin.math.exp

/** MoodCheckPanel as laid out by Unity's MoodCheckUISetup; all numbers are metres from the panel centre, y up. */
object MoodPanelLayout {
    const val WIDTH = 0.462f
    const val HEIGHT = 0.566f
    const val RADIUS = 0.034f
    const val DISTANCE = 0.75f
    const val DROP_BELOW_EYES = 0.12f
    const val PLATE_Y = 0.005f
    const val PLATE_SIZE = 0.28f
    /** Token travel: the plate's effective radius. */
    const val PLATE_RADIUS = 0.112f
    const val CONFIRM_FADE_SECONDS = 0.25f
    val CHIPS = listOf(Mood.Happy, Mood.Calm, Mood.Neutral, Mood.Low, Mood.Tense)

    fun chipX(index: Int) = (index - 2) * 0.082f

    fun tint(mood: Mood) = when (mood) {
        Mood.Happy -> Color(1f, 207f / 255f, 110f / 255f)
        Mood.Calm -> Color(127f / 255f, 221f / 255f, 190f / 255f)
        Mood.Low -> Color(142f / 255f, 168f / 255f, 230f / 255f)
        Mood.Tense -> Color(240f / 255f, 134f / 255f, 118f / 255f)
        Mood.Neutral -> Color(228f / 255f, 230f / 255f, 240f / 255f)
    }

    /** Unity's SmoothStep over the confirm step's fade-in. */
    fun confirmAlpha(seconds: Float): Float {
        val t = (seconds / CONFIRM_FADE_SECONDS).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Frame-rate independent blend of Unity's MoodCheckPlate (rate 10). */
    fun blend(delta: Float) = 1f - exp(-10f * delta)
}

private val Ink = Color(0xFF1E1A28)

@Composable
private fun m(value: Float): Dp = LocalPhysicalLengthConverter.current.lengthToDp(value, LengthUnit.Meters)

@DrawableRes
private fun moodi(mood: Mood) = when (mood) {
    Mood.Happy -> R.drawable.moodi_happy
    Mood.Calm -> R.drawable.moodi_calm
    Mood.Neutral -> R.drawable.moodi_neutral
    Mood.Low -> R.drawable.moodi_low
    Mood.Tense -> R.drawable.moodi_tense
}

/** A child centred at ([x], [y]) metres from its box's centre, y up. */
@Composable
private fun at(x: Float, y: Float): Modifier = Modifier.offset(x = m(x), y = m(-y))

@Composable
private fun Sprite(
    @DrawableRes image: Int,
    x: Float,
    y: Float,
    size: Float,
    alpha: Float = 1f,
    tint: Color? = null,
    height: Float = size,
) {
    Image(
        painter = painterResource(image),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        alpha = alpha,
        colorFilter = tint?.let { ColorFilter.tint(it, BlendMode.Modulate) },
        modifier = at(x, y).size(m(size), m(height)),
    )
}

/** Text whose height in metres is given the way Unity's CreateText takes it. */
@Composable
private fun Label(
    text: String,
    height: Float,
    modifier: Modifier = Modifier,
    color: Color = Color.White.copy(alpha = 0.96f),
    bold: Boolean = false,
    spacing: Float = 0f,
    shadow: Boolean = false,
) {
    val size = with(LocalDensity.current) { m(height * 1.034f).toSp() }
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        softWrap = false,
        style = TextStyle(
            color = color,
            fontSize = size,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            letterSpacing = spacing.em,
            shadow = if (shadow) Shadow(Color(20, 10, 40, 128), blurRadius = 6f) else null,
        ),
    )
}

/**
 * The mood panel: drag Moodi over the plate (pleasant to the right, energy upward) or tap a mood, then confirm.
 * [onConfirmed] is called once, after the "对 / That's right" button.
 */
@Composable
fun MoodPanel(english: Boolean, onConfirmed: (MoodCheck) -> Unit) {
    val check = remember { MoodCheck(english) }
    var version by remember { mutableIntStateOf(0) }
    var confirmSeconds by remember { mutableFloatStateOf(0f) }
    val tints = remember { Mood.entries.associateWith { mutableFloatStateOf(0.45f) } }
    var halo by remember { mutableStateOf(MoodPanelLayout.tint(Mood.Neutral)) }
    var glow by remember { mutableFloatStateOf(0.30f) }

    LaunchedEffect(check) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
            last = now
            val blend = MoodPanelLayout.blend(delta)
            halo = lerp(halo, MoodPanelLayout.tint(check.mood), blend)
            glow += ((if (check.dragging) 0.42f else 0.30f) - glow) * blend
            tints.forEach { (mood, value) ->
                value.floatValue += ((if (mood == check.mood) 0.95f else 0.45f) - value.floatValue) * blend
            }
            confirmSeconds = if (check.state == MoodCheck.State.Confirming) confirmSeconds + delta else 0f
        }
    }

    fun changed() { version++ }
    // Everything below reads the check through this key so drags and taps recompose the panel.
    val mood = check.mood.also { version }
    val point = check.point.also { version }
    val confirming = (check.state != MoodCheck.State.Dragging).also { version }

    Box(Modifier.size(m(MoodPanelLayout.WIDTH), m(MoodPanelLayout.HEIGHT)), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(m(MoodPanelLayout.WIDTH), m(MoodPanelLayout.HEIGHT))
                .background(
                    // The settings panel's smoky glass, sampled from its art.
                    Brush.verticalGradient(
                        0f to Color(0xB0615B74),
                        0.25f to Color(0xAE403B54),
                        0.45f to Color(0xB4373248),
                        0.65f to Color(0xBA2D293C),
                        1f to Color(0xBC292538),
                    ),
                    RoundedCornerShape(m(MoodPanelLayout.RADIUS)),
                ),
        )
        Sprite(R.drawable.mood_panel_rim, 0f, 0f, MoodPanelLayout.WIDTH, height = MoodPanelLayout.HEIGHT)
        Label(MoodCopy.kicker(english), 0.011f, at(0f, 0.246f), Color.White.copy(alpha = 0.6f), spacing = 0.08f)
        Label(MoodCopy.title(english), 0.019f, at(0f, 0.2175f), bold = true)
        Row(
            modifier = at(0f, 0.1815f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.mood_chip_dot),
                null,
                colorFilter = ColorFilter.tint(halo, BlendMode.Modulate),
                modifier = Modifier.size(m(0.010f)),
            )
            Label(MoodCopy.name(mood, english), 0.023f, Modifier.padding(start = m(0.007f)), bold = true)
            Label(
                MoodCopy.description(mood, english),
                0.012f,
                Modifier.padding(start = m(0.006f)),
                Color.White.copy(alpha = 0.66f),
            )
        }

        Plate(check, point.valence, point.arousal, mood, halo, glow, tints.mapValues { it.value.floatValue }, ::changed)

        val axis = Color.White.copy(alpha = 0.88f)
        Label(MoodCopy.up(english), 0.0105f, at(0f, 0.120f), axis, shadow = true)
        Label(MoodCopy.down(english), 0.0105f, at(0f, -0.110f), axis, shadow = true)
        Box(at(0f, 0.005f).width(m(0.242f))) {
            Label(MoodCopy.left(english), 0.0105f, Modifier.align(Alignment.CenterStart), axis, shadow = true)
            Label(MoodCopy.right(english), 0.0105f, Modifier.align(Alignment.CenterEnd), axis, shadow = true)
        }

        MoodPanelLayout.CHIPS.forEachIndexed { index, value ->
            Chip(
                mood = value,
                english = english,
                selected = value == mood,
                faded = confirming && value != mood,
                modifier = at(MoodPanelLayout.chipX(index), -0.17f),
            ) {
                check.quick(value)
                changed()
            }
        }

        if (!confirming) {
            Label(MoodCopy.hint(english), 0.0115f, at(0f, -0.2375f), Color.White.copy(alpha = 0.58f))
        } else {
            val alpha = MoodPanelLayout.confirmAlpha(confirmSeconds)
            val lift = -0.006f * (1f - alpha)
            Label(MoodCopy.confirm(mood, english), 0.015f, at(0f, -0.2105f + lift).alpha(alpha), bold = true)
            Confirm(MoodCopy.yes(english), at(0f, -0.247f + lift).alpha(alpha)) {
                onConfirmed(check)
                changed()
            }
        }
    }
}

@Composable
private fun BoxScope.Plate(
    check: MoodCheck,
    x: Float,
    y: Float,
    mood: Mood,
    halo: Color,
    glow: Float,
    icons: Map<Mood, Float>,
    changed: () -> Unit,
) {
    val size = m(MoodPanelLayout.PLATE_SIZE)
    val r = MoodPanelLayout.PLATE_RADIUS
    Box(at(0f, MoodPanelLayout.PLATE_Y).size(size).align(Alignment.Center), contentAlignment = Alignment.Center) {
        Sprite(R.drawable.mood_plate_well, 0f, -0.007f, MoodPanelLayout.PLATE_SIZE)
        Sprite(R.drawable.mood_plate_colorfield, 0f, 0f, MoodPanelLayout.PLATE_SIZE, alpha = 0.92f)
        Sprite(R.drawable.glow_radial, x * r, y * r, 0.17f, alpha = glow)
        Sprite(R.drawable.mood_plate_lens, 0f, 0f, MoodPanelLayout.PLATE_SIZE)
        Glyph(R.drawable.mood_glyph_happy, 0.075f, 0.075f, icons[Mood.Happy], mood == Mood.Happy)
        Glyph(R.drawable.mood_glyph_calm, 0.075f, -0.075f, icons[Mood.Calm], mood == Mood.Calm)
        Glyph(R.drawable.mood_glyph_low, -0.075f, -0.075f, icons[Mood.Low], mood == Mood.Low)
        Glyph(R.drawable.mood_glyph_tense, -0.075f, 0.075f, icons[Mood.Tense], mood == Mood.Tense)
        val lift = if (check.dragging) 1.12f else 1f
        Sprite(
            R.drawable.glow_radial,
            x * r,
            y * r - 0.027f,
            0.043f * if (check.dragging) 1.25f else 1f,
            alpha = 0.34f,
            tint = Color(24, 14, 48),
            height = 0.043f * 0.23f,
        )
        Sprite(R.drawable.mood_token_halo, x * r, y * r, 0.10f * if (check.dragging) 1.15f else 1f, alpha = 0.95f, tint = halo)
        Sprite(moodi(mood), x * r, y * r, 0.073f * lift)
        Box(
            Modifier
                .size(size)
                .semantics { contentDescription = "Mood plate" }
                .pointerInput(check) {
                    fun normalised(px: Float, py: Float): Pair<Float, Float> {
                        val half = this.size.width * 0.5f
                        val radius = half * (r / (MoodPanelLayout.PLATE_SIZE * 0.5f))
                        return (px - half) / radius to -(py - this.size.height * 0.5f) / radius
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        normalised(down.position.x, down.position.y).let { (nx, ny) -> check.beginDrag(nx, ny) }
                        changed()
                        var finished = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                normalised(change.position.x, change.position.y).let { (nx, ny) -> check.drag(nx, ny) }
                                if (change.positionChanged()) change.consume()
                                changed()
                                if (!change.pressed) {
                                    finished = true
                                    break
                                }
                            }
                        } finally {
                            if (finished) check.endDrag() else check.cancelDrag()
                            changed()
                        }
                    }
                },
        )
    }
}

@Composable
private fun Glyph(@DrawableRes image: Int, x: Float, y: Float, alpha: Float?, active: Boolean) {
    Sprite(image, x, y, 0.024f * if (active) 1.15f else 1f, alpha = alpha ?: 0.45f)
}

/** Unity's two 9-slice pills (mood_btn_primary / mood_btn_glass), drawn as shapes so the caps never stretch. */
@Composable
private fun Pill(
    primary: Boolean,
    width: Float,
    height: Float,
    modifier: Modifier,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(m(height * 0.5f))
    val fill = if (primary) {
        Brush.verticalGradient(listOf(Color(0xFFFDFDFD), Color(0xFFE4E0EE)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.12f)))
    }
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.22f)))
    Box(
        modifier
            .widthIn(min = m(width))
            .height(m(height))
            .background(fill, shape)
            .then(if (primary) Modifier else Modifier.border(m(0.0005f), rim, shape))
            .semantics {
                contentDescription = label
                this.selected = selected
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Chip(mood: Mood, english: Boolean, selected: Boolean, faded: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = MoodCopy.name(mood, english)
    Pill(selected, 0.074f, 0.032f, modifier.alpha(if (faded) 0.55f else 1f), name, selected, onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.mood_chip_dot),
                null,
                colorFilter = ColorFilter.tint(MoodPanelLayout.tint(mood), BlendMode.Modulate),
                modifier = Modifier.size(m(0.007f)),
            )
            Label(name, 0.012f, Modifier.padding(start = m(0.005f)), if (selected) Ink else Color.White.copy(alpha = 0.96f))
        }
    }
}

@Composable
private fun Confirm(text: String, modifier: Modifier, onClick: () -> Unit) {
    Pill(true, 0.12f, 0.036f, modifier, text, true, onClick) {
        Label(text, 0.014f, Modifier.padding(horizontal = m(0.02f)), Ink, bold = true)
    }
}

/** The glass entry under the carousel ("不知道选哪个？测测心情"); it turns into the chosen mood afterwards. */
@Composable
fun MoodEntryChip(sample: MoodSample?, english: Boolean, seconds: Float, onClick: () -> Unit) {
    val shown = ((seconds - 1.5f) / 0.6f).coerceIn(0f, 1f)
    val image = moodChip(sample?.mood, english)
    Box(Modifier.size(m(0.32f), m(0.064f)).alpha(shown), contentAlignment = Alignment.Center) {
        Image(painterResource(image), null, Modifier.size(m(0.32f), m(0.064f)), contentScale = ContentScale.FillBounds)
        if (shown > 0.1f) {
            Box(
                Modifier
                    .size(m(0.27f), m(0.056f))
                    .semantics { contentDescription = MoodCopy.entry(english) }
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
            )
        }
    }
}

@DrawableRes
private fun moodChip(mood: Mood?, english: Boolean): Int = when (mood) {
    null -> if (english) R.drawable.mood_chip_default_en else R.drawable.mood_chip_default_cn
    Mood.Happy -> if (english) R.drawable.mood_chip_happy_en else R.drawable.mood_chip_happy_cn
    Mood.Calm -> if (english) R.drawable.mood_chip_calm_en else R.drawable.mood_chip_calm_cn
    Mood.Neutral -> if (english) R.drawable.mood_chip_neutral_en else R.drawable.mood_chip_neutral_cn
    Mood.Low -> if (english) R.drawable.mood_chip_low_en else R.drawable.mood_chip_low_cn
    Mood.Tense -> if (english) R.drawable.mood_chip_tense_en else R.drawable.mood_chip_tense_cn
}

/** "★ Moodi 推荐" above the recommended world. */
@Composable
fun RecommendationTag(english: Boolean) {
    Box(Modifier.size(m(0.38f), m(0.04f)), contentAlignment = Alignment.Center) {
        Label(MoodCopy.pick(english), 0.018f, shadow = true)
    }
}
