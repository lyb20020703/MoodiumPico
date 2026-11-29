package com.moodium.world

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import com.moodium.domain.World
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter

private data class SliderTheme(val tint: Color, val glow: Color, val fill: Color, @DrawableRes val knob: Int)

private fun themeFor(world: World) = if (world == World.Candy) {
    SliderTheme(
        tint = Color(1f, 0.67f, 0.84f),
        glow = Color(1f, 0.55f, 0.78f),
        fill = Color(0.96f, 0.51f, 0.75f),
        knob = R.drawable.slider_knob_candy,
    )
} else {
    SliderTheme(
        tint = Color(0.67f, 0.9f, 0.75f),
        glow = Color(0.47f, 0.86f, 0.59f),
        fill = Color(0.38f, 0.77f, 0.47f),
        knob = R.drawable.slider_knob_nature,
    )
}

/** Port of Unity's GlassSlideToEnter, sized in physical metres. */
@Composable
fun GlassSlider(
    label: String,
    completedLabel: String,
    world: World,
    onCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = remember { GlassSliderState() }
    val converter = LocalPhysicalLengthConverter.current
    val density = LocalDensity.current
    val latestOnCompleted by rememberUpdatedState(onCompleted)
    var frame by remember { mutableIntStateOf(0) }

    LaunchedEffect(state) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
            last = now
            if (state.step(delta)) latestOnCompleted()
            frame++
        }
    }

    fun metres(value: Float): Dp = converter.lengthToDp(value, LengthUnit.Meters)
    fun pxToMetres(px: Float): Float = with(density) { converter.dpToLength(px.toDp(), LengthUnit.Meters) }

    val theme = themeFor(world)
    val width = metres(state.width)
    val height = metres(state.height)
    // Reading the frame counter keeps the layers below in step with the motion.
    val tick = frame
    val p = state.progress.coerceAtLeast(0f) + tick * 0f
    val knobX = state.knobCenterX() + state.nudge
    val knobSize = metres(state.knobDiameter)
    val knobScale = (if (state.dragging) 1.06f else 1f) + state.thresholdPulse * 0.08f
    val left = -state.width * 0.5f + state.margin
    val right = if (state.completed) state.width * 0.5f - state.margin else knobX + state.knobDiameter * 0.5f
    val fillWidth = maxOf(state.knobDiameter, right - left)
    val labelLeft = left + state.knobDiameter
    val labelRight = state.width * 0.5f - state.margin
    val labelCenter = if (state.completed) 0f else (labelLeft + labelRight) * 0.5f
    val labelAlpha = if (state.completed) 1f else (1f - p * 1.6f).coerceIn(0f, 1f)
    val glowAlpha = if (state.completed) 0.75f else 0.28f + 0.22f * state.hover + 0.35f * p
    val chevronAlpha = if (state.completed) 0f else (0.6f - p * 12f).coerceIn(0f, 1f)
    val labelSize = with(density) { metres(LABEL_HEIGHT).toSp() }

    Box(
        modifier = modifier.size(metres(state.width * 1.25f), metres(state.height * 2.06f)),
        contentAlignment = Alignment.Center,
    ) {
        Layer(R.drawable.slider_track_glow, theme.glow, glowAlpha, Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .size(width, height)
                .background(Color(0x33242030), RoundedCornerShape(height / 2))
                .semantics {
                    contentDescription = label
                    onClick {
                        state.complete()
                        true
                    }
                }
                .pointerInput(state) {
                    fun toLocal(x: Float) = pxToMetres(x) - state.width * 0.5f
                    detectHorizontalDragGestures(
                        onDragStart = { state.pointerDown(toLocal(it.x)) },
                        onDragEnd = { state.pointerUp() },
                        onDragCancel = { state.pointerUp() },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            state.pointerMove(toLocal(change.position.x))
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Layer(R.drawable.slider_track_tint, theme.tint, 0.32f + 0.10f * state.hover, Modifier.fillMaxSize())
            Box(
                Modifier
                    .offset(x = metres(left + fillWidth * 0.5f))
                    .size(metres(fillWidth), knobSize)
                    .alpha(if (state.completed) 1f else (p * 3f).coerceIn(0f, 1f))
                    .background(theme.fill, RoundedCornerShape(knobSize / 2)),
            )
            Layer(R.drawable.slider_track_rim, Color.White, 0.8f + 0.2f * state.hover, Modifier.fillMaxSize())
            BasicText(
                text = if (state.completed) completedLabel else label,
                modifier = Modifier.offset(x = metres(labelCenter)).alpha(labelAlpha),
                style = TextStyle(
                    color = Color.White,
                    fontSize = labelSize,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.04.em,
                    textAlign = TextAlign.Center,
                ),
            )
            Layer(
                R.drawable.slider_icon_chevrons,
                Color.White,
                chevronAlpha,
                Modifier
                    .offset(x = metres(state.width * 0.5f - state.margin - state.knobDiameter * 0.45f))
                    .size(knobSize * 0.72f, knobSize * 0.24f),
            )
            Layer(
                R.drawable.slider_knob_glow,
                theme.glow,
                0.35f + 0.5f * p + 0.2f * state.thresholdPulse,
                Modifier.offset(x = metres(knobX)).size(knobSize * 1.7f),
            )
            Image(
                painter = painterResource(theme.knob),
                contentDescription = null,
                modifier = Modifier
                    .offset(x = metres(knobX))
                    .size(knobSize)
                    .graphicsLayer {
                        scaleX = knobScale
                        scaleY = knobScale
                    },
            )
            Image(
                painter = painterResource(if (state.completed) R.drawable.slider_icon_check else R.drawable.slider_icon_arrow),
                contentDescription = null,
                modifier = Modifier
                    .offset(x = metres(knobX))
                    .size(knobSize * 0.42f)
                    .graphicsLayer {
                        scaleX = knobScale
                        scaleY = knobScale
                    },
            )
        }
    }
}

@Composable
private fun Layer(@DrawableRes image: Int, color: Color, alpha: Float, modifier: Modifier) {
    Image(
        painter = painterResource(image),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        colorFilter = ColorFilter.tint(color.copy(alpha = alpha.coerceIn(0f, 1f)), androidx.compose.ui.graphics.BlendMode.Modulate),
        modifier = modifier,
    )
}

private const val LABEL_HEIGHT = 0.017f
