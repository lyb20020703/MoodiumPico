package com.moodium.squeeze

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.moodium.domain.World
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Colours of Unity's MoodiumUIRefreshLayout and TableVisuals. */
object SqueezeColors {
    val CandyRing = Color(0xFFF27DB6)
    val NatureRing = Color(0xFF55C47F)
    val CandyAccent = Color(0xFFFF8DC7)
    val NatureAccent = Color(0xFF6FD39A)
    val CandySoft = Color(0xFFFFD1EA)
    val NatureSoft = Color(0xFFD6F8E0)

    fun ring(world: World) = if (world == World.Nature) NatureRing else CandyRing
    fun accent(world: World) = if (world == World.Nature) NatureAccent else CandyAccent
    fun soft(world: World) = if (world == World.Nature) NatureSoft else CandySoft
}

/** Port of Unity's energy-ring layout: 40 dots, gifts at 20 / 50 / 80 / 100 %. */
object EnergyRingLayout {
    const val DOT_COUNT = 40
    private const val DESIGN_PX = 0.42f / 520f
    const val DOT_RADIUS = 54f * DESIGN_PX
    const val GEM_RADIUS = 67f * DESIGN_PX
    val GIFT_DOTS = intArrayOf(7, 19, 31, 39)

    fun dotAngle(i: Int): Float = 90f - (i + 1) * (360f / DOT_COUNT)

    fun litCount(energy01: Float): Int =
        floor(energy01.coerceIn(0f, 1f) * DOT_COUNT + 1e-4f).toInt().coerceIn(0, DOT_COUNT)

    fun headIndex(energy01: Float): Int {
        val n = litCount(energy01)
        return if (n in 1 until DOT_COUNT) n - 1 else -1
    }

    fun giftReached(gift: Int, energy01: Float): Boolean = litCount(energy01) > GIFT_DOTS[gift]

    /** Visible for 1.6 s after reaching full, dimmed to 60 % after 8 s without a squeeze. */
    fun alphaTarget(sinceFull: Float, sincePress: Float): Float = when {
        sinceFull >= 0f -> if (sinceFull < 1.6f) 1f else 0f
        sincePress > 8f -> 0.6f
        else -> 1f
    }
}

@Composable
private fun metres(value: Float): Dp = LocalPhysicalLengthConverter.current.lengthToDp(value, LengthUnit.Meters)

@Composable
fun EnergyRing(progress: Float, world: World, alpha: Float, pulseSeconds: Float) {
    val ring = SqueezeColors.ring(world)
    val head = lerp(ring, Color.White, 0.45f)
    val lit = EnergyRingLayout.litCount(progress)
    val headIndex = EnergyRingLayout.headIndex(progress)
    val size = metres(0.15f)
    val density = LocalDensity.current
    Box(Modifier.size(size).alpha(alpha), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.energy_halo), null, Modifier.size(metres(0.13f)))
        for (i in 0 until EnergyRingLayout.DOT_COUNT) {
            val angle = EnergyRingLayout.dotAngle(i) * PI.toFloat() / 180f
            val isHead = i == headIndex
            val isLit = i < lit
            val dot = when {
                isHead -> metres(0.0085f)
                isLit -> metres(0.006f)
                else -> metres(0.0045f)
            }
            val breathe = if (isHead) 1f + 0.075f * (1f + sin(pulseSeconds * 2f * PI.toFloat() / 1.6f)) else 1f
            Image(
                painter = painterResource(
                    when {
                        isHead -> R.drawable.energy_dot_head
                        isLit -> R.drawable.energy_dot_on
                        else -> R.drawable.energy_dot_off
                    },
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(if (isHead) head else if (isLit) ring else Color.White),
                modifier = Modifier
                    .offset(
                        x = metres(EnergyRingLayout.DOT_RADIUS * cos(angle)),
                        y = metres(-EnergyRingLayout.DOT_RADIUS * sin(angle)),
                    )
                    .size(dot)
                    .graphicsLayer {
                        scaleX = breathe
                        scaleY = breathe
                    },
            )
        }
        EnergyRingLayout.GIFT_DOTS.forEachIndexed { gift, dotIndex ->
            val angle = EnergyRingLayout.dotAngle(dotIndex) * PI.toFloat() / 180f
            val full = EnergyRingLayout.giftReached(gift, progress)
            Image(
                painter = painterResource(if (full) R.drawable.energy_gem_full else R.drawable.energy_gem_empty),
                contentDescription = null,
                colorFilter = ColorFilter.tint(if (full) ring else Color.White),
                modifier = Modifier
                    .offset(
                        x = metres(EnergyRingLayout.GEM_RADIUS * cos(angle)),
                        y = metres(-EnergyRingLayout.GEM_RADIUS * sin(angle)),
                    )
                    .size(if (full) metres(0.0085f) else metres(0.0055f)),
            )
        }
        val numberSize = with(density) { metres(30f * 0.42f / 520f).toSp() }
        BasicText(
            text = buildAnnotatedString {
                append("${(progress * 100).toInt()}")
                withStyle(SpanStyle(fontSize = numberSize * 0.47f, color = Color.White.copy(alpha = 0.72f))) { append("%") }
            },
            modifier = Modifier.semantics { contentDescription = "${(progress * 100).toInt()}%" },
            style = TextStyle(color = Color.White, fontSize = numberSize, fontWeight = FontWeight.Bold),
        )
    }
}

private data class PuckArt(@DrawableRes val icon: Int, @DrawableRes val labelCn: Int, @DrawableRes val labelEn: Int)

private fun art(mode: SqueezeMode?) = when (mode) {
    SqueezeMode.Free -> PuckArt(R.drawable.mode_icon_free, R.drawable.mode_label_free_cn, R.drawable.mode_label_free_en)
    SqueezeMode.Rhythm -> PuckArt(R.drawable.mode_icon_rhythm, R.drawable.mode_label_rhythm_cn, R.drawable.mode_label_rhythm_en)
    SqueezeMode.Breath -> PuckArt(R.drawable.mode_icon_breath, R.drawable.mode_label_breath_cn, R.drawable.mode_label_breath_en)
    null -> PuckArt(R.drawable.mode_icon_help, R.drawable.mode_label_help_cn, R.drawable.mode_label_help_en)
}

private fun modeName(mode: SqueezeMode?, english: Boolean) = when (mode) {
    SqueezeMode.Free -> if (english) "Free" else "自由"
    SqueezeMode.Rhythm -> if (english) "Rhythm" else "节奏"
    SqueezeMode.Breath -> if (english) "Breath" else "呼吸"
    null -> if (english) "Help" else "帮助"
}

/** One glass puck lying on the table; [mode] null is the help puck. */
@Composable
fun ModePuck(
    mode: SqueezeMode?,
    world: World,
    english: Boolean,
    selected: Boolean,
    recommended: Boolean,
    pulseSeconds: Float = -1f,
    onClick: () -> Unit,
) {
    val accent = SqueezeColors.accent(world)
    val pieces = art(mode)
    val base = if (mode == null) 0.06f else 0.08f
    Box(
        modifier = Modifier
            .size(metres(0.12f), metres(0.15f))
            .semantics {
                contentDescription = modeName(mode, english)
                this.selected = selected
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.size(metres(0.12f)), contentAlignment = Alignment.Center) {
            if (mode == null && !selected && pulseSeconds >= 0f && pulseSeconds < 2.4f) {
                val phase = (pulseSeconds % 1.2f) / 1.2f
                Image(painterResource(R.drawable.mode_btn_press_ripple), null,
                    colorFilter = ColorFilter.tint(accent),
                    modifier = Modifier.size(metres(base * 1.6f * (0.75f + phase * 0.7f))).alpha((1f-phase)*0.85f))
            }
            if (selected) {
                Image(
                    painterResource(R.drawable.mode_btn_selected_glow),
                    null,
                    colorFilter = ColorFilter.tint(accent),
                    modifier = Modifier.size(metres(base)),
                )
            }
            Image(painterResource(R.drawable.mode_btn_base), null, Modifier.size(metres(base)))
            Image(
                painterResource(pieces.icon),
                null,
                colorFilter = ColorFilter.tint(if (selected) accent else Color.White.copy(alpha = 0.55f)),
                modifier = Modifier.size(metres(base * 0.375f)),
            )
            if (recommended) {
                Image(
                    painterResource(R.drawable.rhythm_combo_bead_full),
                    null,
                    colorFilter = ColorFilter.tint(accent),
                    modifier = Modifier.offset(x = metres(-0.027f), y = metres(-0.025f)).size(metres(0.012f)),
                )
            }
        }
        Image(
            painterResource(if (english) pieces.labelEn else pieces.labelCn),
            null,
            colorFilter = ColorFilter.tint(if (selected) accent else Color.White.copy(alpha = 0.8f)),
            modifier = Modifier.offset(y = metres(0.116f)).size(metres(0.075f), metres(0.0225f)),
        )
    }
}

/** Puck row behind the bag: Free, Rhythm, Breath from left to right, help to the right. */
@Composable
fun ModePuckRow(
    world: World,
    english: Boolean,
    current: SqueezeMode,
    recommended: SqueezeMode,
    onMode: (SqueezeMode) -> Unit,
    onHelp: () -> Unit,
    helpSelected: Boolean = false,
    helpNew: Boolean = false,
    helpPulseSeconds: Float = -1f,
) {
    // Row centre sits at x = 0.23 m; each puck box is 0.12 m wide.
    Box(Modifier.size(metres(0.46f), metres(0.15f))) {
        SqueezeMode.entries.forEachIndexed { index, mode ->
            Box(Modifier.offset(x = metres(0.23f + (index - 1) * 0.085f - 0.06f))) {
                ModePuck(mode, world, english, current == mode, recommended == mode) { onMode(mode) }
            }
        }
        Box(Modifier.offset(x = metres(0.23f + 0.17f - 0.06f))) {
            ModePuck(null, world, english, selected = helpSelected, recommended = helpNew, onClick = onHelp, pulseSeconds = helpPulseSeconds)
        }
    }
}
