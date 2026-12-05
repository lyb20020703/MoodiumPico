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
import androidx.compose.ui.platform.LocalContext
import com.moodium.mood.MoodCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
fun WishEditor(english: Boolean, presets: List<WishPreset>, onWriting: (Boolean) -> Unit, onClose: () -> Unit,
    onSave: (Ink, String?) -> Boolean) {
    var ink by remember { mutableStateOf<Ink>(emptyList()) }
    var active by remember { mutableStateOf<List<InkPoint>>(emptyList()) }
    var preset by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { onWriting(false) } }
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
                    onWriting(true)
                    if (preset != null) ink = emptyList()
                    preset = null
                    active = listOf(point(it))
                },
                onDragEnd = {
                    onWriting(false)
                    if (active.size >= 2 && ink.size < 128) ink = ink + listOf(active)
                    active = emptyList()
                },
                onDragCancel = { onWriting(false); active = emptyList() },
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
    val directory = LocalContext.current.filesDir
    val history by produceState<JournalHistory?>(null, directory, wishes) {
        value = withContext(Dispatchers.IO) { JournalHistory.load(directory) }
    }
    val zone = ZoneId.systemDefault()
    fun day(at: Instant) = at.atZone(zone).toLocalDate()
    val dated = remember(wishes) { wishes.mapNotNull { wish ->
        runCatching { Instant.parse(wish.createdAt) to wish }.getOrNull()
    }.sortedByDescending { it.first } }
    val days = (dated.map { day(it.first) } + history?.visits.orEmpty().map { day(it.entered) } +
        history?.standalone.orEmpty().map { day(it.time) }).distinct().sortedDescending()
    var page by remember(days) { mutableIntStateOf(0) }
    val date = days.getOrNull(page)
    val entries = dated.filter { day(it.first) == date }
    var selected by remember(date) { mutableIntStateOf(0) }
    Column(Modifier.width(340.dp).heightIn(max = 460.dp)
        .background(Color(0xEF251E30), RoundedCornerShape(22.dp)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        WishButton(if (english) "Close" else "关闭", onClose)
        WishText(if (english) "Wish journal" else "许愿日记")
        var calendar by remember { mutableStateOf(false) }
        val months = days.map { java.time.YearMonth.from(it) }.distinct()
        var monthPage by remember(months) { mutableIntStateOf(0) }
        if (months.isNotEmpty()) WishButton(if (english) "Calendar" else "日历") {
            if (!calendar && date != null) monthPage = months.indexOf(java.time.YearMonth.from(date)).coerceAtLeast(0)
            calendar = !calendar
        }
        if (calendar && monthPage in months.indices) {
            val month = months[monthPage]
            val dates = days.filter { java.time.YearMonth.from(it) == month }
            val count = dated.count { java.time.YearMonth.from(day(it.first)) == month }
            WishText(if (english) "$month   $count wishes, ${dates.size} active days" else "$month   ${count} 个愿望，${dates.size} 天有记录")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (monthPage < months.lastIndex) WishButton(if (english) "Earlier month" else "上个月") { monthPage++ }
                if (monthPage > 0) WishButton(if (english) "Later month" else "下个月") { monthPage-- }
            }
            for (week in dates.sorted().chunked(5)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (recorded in week) WishButton(recorded.dayOfMonth.toString()) {
                    page = days.indexOf(recorded)
                    calendar = false
                }
            }
        }
        if (days.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (page > 0) WishButton(if (english) "Later day" else "后一天") { page-- }
            if (page < days.lastIndex) WishButton(if (english) "Earlier day" else "前一天") { page++ }
        }
        date?.let { WishText(it.toString()) }
        history?.visits.orEmpty().filter { day(it.entered) == date }.forEach { visit ->
            val name = if (visit.world == "candy") (if (english) "Candy" else "糖果世界")
                else (if (english) "Nature" else "自然世界")
            val time = visit.entered.atZone(zone).toLocalTime().withSecond(0).withNano(0)
            WishText("$time  $name")
            visit.seconds?.let { WishText(if (english) "${it / 60} min  ${visit.pinches} squeezes" else "${it / 60} 分钟  捏了 ${visit.pinches} 次") }
            visit.before?.let { WishText((if (english) "Before  " else "进入前  ") + MoodCopy.name(it, english)) }
            visit.after?.let { WishText((if (english) "After  " else "离开后  ") + MoodCopy.name(it, english)) }
        }
        history?.standalone.orEmpty().filter { day(it.time) == date }.forEach {
            WishText("${it.time.atZone(zone).toLocalTime().withSecond(0).withNano(0)}  ${MoodCopy.name(it.mood, english)}")
        }
        val entry = entries.getOrNull(selected)
        if (entry == null) {
            WishText(if (english) "No wishes yet" else "还没有留下愿望")
        } else {
            val (at, wish) = entry
            val visit = history?.visitFor(wish, at)
            val before = if (visit == null) history?.preceding(at, zone) else visit.before
            before?.let { WishText((if (english) "Wish mood  " else "许愿时的心情  ") + MoodCopy.name(it, english)) }
            BubbleWorld.entries.firstOrNull { it.wishFolder == wish.folder }?.let { WishText(if (english) it.nameEn else it.nameZh) }
            var replay by remember(wish.id) { mutableIntStateOf(0) }
            var visibleInk by remember(wish.id) { mutableStateOf(wish.ink) }
            LaunchedEffect(wish.id, replay) {
                if (replay > 0) {
                    val completed = mutableListOf<List<InkPoint>>()
                    visibleInk = emptyList()
                    for (stroke in wish.ink) {
                        if (completed.isNotEmpty() && completed.last().lastOrNull() != stroke.firstOrNull()) delay(90)
                        for (end in stroke.indices step 3) {
                            visibleInk = completed + listOf(stroke.take(end + 1))
                            delay(16)
                        }
                        completed.add(stroke)
                    }
                    visibleInk = wish.ink
                }
            }
            WishPaper(visibleInk, Modifier.size(82.dp, 205.dp))
            WishButton(if (english) "Replay handwriting" else "回看笔迹") { replay++ }
            if (onRing != null) WishButton(if (english) "Ring chime" else "轻响风铃") { onRing(wish) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (selected > 0) WishButton(if (english) "Newer" else "更新的愿望") { selected-- }
                if (selected < entries.lastIndex) WishButton(if (english) "Older" else "更早的愿望") { selected++ }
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
        WishPaper(wish.ink, Modifier.size(32.dp, 98.dp))
    }
}
