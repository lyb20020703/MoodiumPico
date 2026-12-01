package com.moodium.guide

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import com.moodium.domain.World
import com.pico.spatial.sample.welcomespace.R
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter

private val faces = mapOf(
    "candy_zh" to listOf(R.drawable.guide_explore_candy_zh, R.drawable.guide_card_candy_press_zh, R.drawable.guide_card_candy_free_zh, R.drawable.guide_card_candy_rhythm_zh, R.drawable.guide_card_candy_breath_zh),
    "candy_en" to listOf(R.drawable.guide_explore_candy_en, R.drawable.guide_card_candy_press_en, R.drawable.guide_card_candy_free_en, R.drawable.guide_card_candy_rhythm_en, R.drawable.guide_card_candy_breath_en),
    "nature_zh" to listOf(R.drawable.guide_explore_nature_zh, R.drawable.guide_card_nature_press_zh, R.drawable.guide_card_nature_free_zh, R.drawable.guide_card_nature_rhythm_zh, R.drawable.guide_card_nature_breath_zh),
    "nature_en" to listOf(R.drawable.guide_explore_nature_en, R.drawable.guide_card_nature_press_en, R.drawable.guide_card_nature_free_en, R.drawable.guide_card_nature_rhythm_en, R.drawable.guide_card_nature_breath_en)
)

private val actions = mapOf(
    "candy_zh" to listOf(R.drawable.guide_btn_next_candy_zh, R.drawable.guide_btn_gotit_candy_zh),
    "candy_en" to listOf(R.drawable.guide_btn_next_candy_en, R.drawable.guide_btn_gotit_candy_en),
    "nature_zh" to listOf(R.drawable.guide_btn_next_nature_zh, R.drawable.guide_btn_gotit_nature_zh),
    "nature_en" to listOf(R.drawable.guide_btn_next_nature_en, R.drawable.guide_btn_gotit_nature_en)
)

/** Unity's original bilingual card artwork, docked at 30 cm; buttons retain the authored placement. */
@Composable
fun HelpGuideCard(world: World, english: Boolean, state: HelpGuideState, revision: Int, onChanged: () -> Unit) {
    val converter = LocalPhysicalLengthConverter.current
    val density = LocalDensity.current
    fun metres(value: Float) = converter.lengthToDp(value, LengthUnit.Meters)
    val key = "${if (world == World.Candy) "candy" else "nature"}_${if (english) "en" else "zh"}"
    val explore = state.page == GuidePage.Explore
    val designWidth = if (explore) 640f else 520f
    val designHeight = if (explore) 560f else 660f
    val scale = 0.30f / designWidth
    fun design(value: Float) = metres(value * scale)
    val swipePx = with(density) { metres(0.05f).toPx() }
    Box(Modifier.size(metres(0.30f), design(designHeight)).pointerInput(revision, state.page) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { change, amount -> change.consume(); distance += amount },
            onDragEnd = {
                if (distance < -swipePx) { state.next(); onChanged() }
                else if (distance > swipePx) { state.previous(); onChanged() }
            },
        )
    }) {
        Image(painterResource(faces.getValue(key)[state.page.ordinal]),
            contentDescription = if (english) "How to play: ${state.page}" else "玩法说明：${when (state.page) {
                GuidePage.Explore -> "自由探索"; GuidePage.Press -> "捏袋子"; GuidePage.Free -> "自由";
                GuidePage.Rhythm -> "节奏"; GuidePage.Breath -> "呼吸"
            }}", modifier = Modifier.size(metres(0.30f), design(designHeight)))
        val right = if (explore) 610f else 488f
        Image(painterResource(R.drawable.guide_btn_close), contentDescription = if (english) "Close help" else "关闭说明",
            modifier = Modifier.offset(x = design(right - 34f), y = design(43f - 17f))
                .size(design(34f)).clickable(role = Role.Button) { state.close(); onChanged() })
        Image(painterResource(actions.getValue(key)[if (state.last) 1 else 0]),
            contentDescription = if (state.last) { if (english) "Got it" else "知道了" } else { if (english) "Next page" else "下一页" },
            modifier = Modifier.offset(x = design(right - 140f), y = design((if (explore) 505f else 605f) - 27f))
                .size(design(140f), design(54f)).clickable(role = Role.Button) { state.next(); onChanged() })
    }
}
