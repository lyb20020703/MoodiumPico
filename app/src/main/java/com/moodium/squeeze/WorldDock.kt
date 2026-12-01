package com.moodium.squeeze

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.moodium.calibration.Point3
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** WorldActionDock on the table: the exit key stands to the right of the bag, turned to the eyes. */
object WorldDockRules {
    const val GAP = 0.18f
    const val ABOVE_BAG_CENTRE = 0.07f
    const val BUTTON_WIDTH = 0.10f
    const val BUTTON_HEIGHT = 0.037f
    const val HIT_PAD = 0.006f
    /** Art is 1140 x 648 px at 7800 px per metre. */
    const val ART_WIDTH = 1140f / 7800f
    const val ART_HEIGHT = 648f / 7800f
    const val PITCH = 0.058f
    const val SETTLE_SECONDS = 0.5
    const val COOLDOWN = 0.4

    /** Dock position from the bag centre and the direction the viewer faced when the bag was placed. */
    fun position(bag: Point3, halfWidth: Float, forwardX: Float, forwardZ: Float): Point3 {
        val reach = halfWidth + GAP
        // Right of a viewer who looks along (fx, fz) in a right-handed, y-up frame is (-fz, fx).
        return Point3(bag.x - forwardZ * reach, bag.y + ABOVE_BAG_CENTRE, bag.z + forwardX * reach)
    }

    /** Level quaternion (x, y, z, w) that turns a panel's +Z to the eye: yaw first, then its own pitch, no roll. */
    fun facing(dock: Point3, eye: Point3): FloatArray {
        val (yaw, pitch) = face(dock, eye)
        val y = Math.toRadians(yaw * 0.5).let { sin(it).toFloat() to cos(it).toFloat() }
        val x = Math.toRadians(pitch * 0.5).let { sin(it).toFloat() to cos(it).toFloat() }
        return floatArrayOf(y.second * x.first, y.first * x.second, -y.first * x.first, y.second * x.second)
    }

    /** Yaw and pitch (degrees) that turn a panel's +Z to the eye. */
    fun face(dock: Point3, eye: Point3): Pair<Float, Float> {
        val x = eye.x - dock.x
        val y = eye.y - dock.y
        val z = eye.z - dock.z
        val flat = sqrt(x * x + z * z)
        return Math.toDegrees(atan2(x, z).toDouble()).toFloat() to -Math.toDegrees(atan2(y, flat).toDouble()).toFloat()
    }

    fun canPress(sinceShown: Double, sinceLast: Double) = sinceShown >= SETTLE_SECONDS && sinceLast >= COOLDOWN
}

/** The "exit world" capsule; it fades out and takes no input while [visible] is false. */
@Composable
fun ExitKey(english: Boolean, visible: Boolean, onExit: () -> Unit) {
    val converter = LocalPhysicalLengthConverter.current
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(if (visible) 250 else 180), label = "dock")
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    Box(
        Modifier.size(
            converter.lengthToDp(WorldDockRules.ART_WIDTH, LengthUnit.Meters),
            converter.lengthToDp(WorldDockRules.ART_HEIGHT, LengthUnit.Meters),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (alpha > 0.01f) {
            Image(
                painterResource(
                    when {
                        english && pressed -> R.drawable.dock_exit_en_pressed
                        english && hovered -> R.drawable.dock_exit_en_gaze
                        english -> R.drawable.dock_exit_en_idle
                        pressed -> R.drawable.dock_exit_zh_pressed
                        hovered -> R.drawable.dock_exit_zh_gaze
                        else -> R.drawable.dock_exit_zh_idle
                    },
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(
                        converter.lengthToDp(WorldDockRules.ART_WIDTH, LengthUnit.Meters),
                        converter.lengthToDp(WorldDockRules.ART_HEIGHT, LengthUnit.Meters),
                    )
                    .alpha(alpha),
            )
        }
        if (visible && alpha > 0.9f) {
            Box(
                Modifier
                    .size(
                        converter.lengthToDp(WorldDockRules.BUTTON_WIDTH + 2 * WorldDockRules.HIT_PAD, LengthUnit.Meters),
                        converter.lengthToDp(WorldDockRules.BUTTON_HEIGHT + 2 * WorldDockRules.HIT_PAD, LengthUnit.Meters),
                    )
                    .hoverable(source)
                    .semantics { contentDescription = if (english) "Exit world" else "退出世界" }
                    .clickable(source, indication = null, role = Role.Button, onClick = onExit),
            )
        }
    }
}
