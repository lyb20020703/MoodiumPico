package com.moodium.wish

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moodium.bubble.BubbleWorld
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

@Composable
fun WishButton(label: String, onClick: () -> Unit) {
    BasicText(label, Modifier
        .background(Color(0xFF483E58), RoundedCornerShape(14.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 10.dp),
        style = TextStyle(color = Color.White, fontSize = 17.sp))
}

@Composable
fun WishEditor(english: Boolean, presets: List<WishPreset>, onClose: () -> Unit,
    onSave: (Ink, String?) -> Boolean) {
    var ink by remember { mutableStateOf<Ink>(emptyList()) }
    var active by remember { mutableStateOf<List<InkPoint>>(emptyList()) }
    var preset by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    Column(Modifier.width(400.dp).background(Color(0xEF251E30), RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WishButton(if (english) "Close" else "关闭", onClose)
            WishButton(if (english) "Clear" else "清空") { ink = emptyList(); active = emptyList(); preset = null; error = false }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            presets.take(3).forEach { option ->
                WishButton(option.label) { preset = option.id; ink = option.ink; error = false }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            presets.drop(3).forEach { option ->
                WishButton(option.label) { preset = option.id; ink = option.ink; error = false }
            }
        }
        WishPaper(ink + listOf(active), Modifier.size(100.dp, 235.dp).pointerInput(Unit) {
            fun point(at: Offset) = InkPoint((at.x / size.width).coerceIn(0f, 1f),
                (1f - at.y / size.height).coerceIn(0f, 1f))
            detectDragGestures(
                onDragStart = {
                    if (preset != null) ink = emptyList()
                    preset = null
                    active = listOf(point(it))
                },
                onDragEnd = {
                    if (active.size >= 2 && ink.size < 128) ink = ink + listOf(active)
                    active = emptyList()
                },
                onDragCancel = { active = emptyList() },
                onDrag = { change, _ ->
                    change.consume()
                    val next = point(change.position)
                    if (active.size < 1024 && active.lastOrNull() != next) active = active + next
                })
        })
        if (ink.any { it.size >= 2 }) WishButton(if (english) "Release wish" else "放飞愿望") {
            error = !onSave(ink, preset)
        }
        if (error) WishText(if (english) "Could not save. Try again." else "愿望暂未保存，可以再试一次。")
    }
}

@Composable
fun WishJournal(english: Boolean, wishes: List<Wish>, onClose: () -> Unit, onRing: ((Wish) -> Unit)? = null) {
    var selected by remember(wishes) { mutableIntStateOf(0) }
    Column(Modifier.width(340.dp).heightIn(max = 460.dp)
        .background(Color(0xEF251E30), RoundedCornerShape(22.dp)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        WishButton(if (english) "Close" else "关闭", onClose)
        WishText(if (english) "Wish journal" else "许愿日记")
        val wish = wishes.getOrNull(selected)
        if (wish == null) {
            WishText(if (english) "No wishes yet" else "还没有留下愿望")
        } else {
            val layer = BubbleWorld.entries.firstOrNull { it.wishFolder == wish.folder }
            val date = runCatching { Instant.parse(wish.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toString() }
                .getOrDefault(wish.createdAt)
            WishText(date)
            layer?.let { WishText(if (english) it.nameEn else it.nameZh) }
            WishPaper(wish.ink, Modifier.size(82.dp, 205.dp))
            if (onRing != null) WishButton(if (english) "Ring chime" else "轻响风铃") { onRing(wish) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (selected > 0) WishButton(if (english) "Newer" else "更新的愿望") { selected-- }
                if (selected < wishes.lastIndex) WishButton(if (english) "Older" else "更早的愿望") { selected++ }
            }
        }
    }
}

@Composable
private fun WishText(text: String) = BasicText(text, style = TextStyle(color = Color.White, fontSize = 17.sp))

@Composable
private fun WishPaper(ink: Ink, modifier: Modifier) {
    Canvas(modifier.background(Color(0xFFFFE9CF), RoundedCornerShape(6.dp))) {
        ink.forEach { stroke ->
            stroke.zipWithNext { a, b ->
                drawLine(Color(0xFF593D70), Offset(a.u * size.width, (1f - a.v) * size.height),
                    Offset(b.u * size.width, (1f - b.v) * size.height), 2.4.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

/** A paper pendant placed at its saved position inside the current bubble. */
@Composable
fun WishPendant(wish: Wish, english: Boolean, ring: () -> Unit) {
    var ringing by remember(wish.id) { mutableStateOf(false) }
    val tilt by animateFloatAsState(if (ringing) 11f else 0f, tween(160), label = "chime")
    LaunchedEffect(ringing) {
        if (ringing) {
            delay(210)
            ringing = false
        }
    }
    Column(
        Modifier.graphicsLayer { rotationZ = tilt }
            .clickable(role = Role.Button, onClickLabel = if (english) "Ring chime" else "轻响风铃") {
                ringing = true
                ring()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(2.dp, 13.dp).background(Color(0xFFF2D5A5)))
        Box(Modifier.size(34.dp, 13.dp).background(Color(0xFFE3B977), RoundedCornerShape(8.dp)))
        WishPaper(wish.ink, Modifier.size(32.dp, 98.dp))
    }
}
