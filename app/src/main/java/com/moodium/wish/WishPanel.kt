package com.moodium.wish

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.time.YearMonth
import java.time.LocalDate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
fun WishEditor(english: Boolean, presets: List<WishPreset>, candy: Boolean, onWriting: (Boolean) -> Unit, onClose: () -> Unit,
    onSave: (Ink, String?) -> Boolean) {
    var ink by remember { mutableStateOf<Ink>(emptyList()) }
    var active by remember { mutableStateOf<List<InkPoint>>(emptyList()) }
    var preset by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { onWriting(false) } }
    var error by remember { mutableStateOf(false) }
    val lang = if (english) "en" else "zh"
    val family = if (candy) "candy" else "nature"
    fun clear() {
        ink = emptyList()
        active = emptyList()
        preset = null
        error = false
    }
    Box(Modifier.size(470.dp, 320.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.offset(x = (-146).dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            presets.forEach { option ->
                SpriteKey("wish_chip_${option.id}_$lang", option.label, Modifier.size(132.dp, 34.dp),
                    selected = if (preset == option.id) "selected_$family" else null) {
                    preset = option.id
                    ink = option.ink
                    error = false
                }
            }
            Spacer(Modifier.height(2.dp))
            SpriteKey("wish_chip_write_own_$lang", if (english) "Write my own" else "自己写",
                Modifier.size(132.dp, 34.dp)) { clear() }
        }
        SpriteKey("journal_icon_close", if (english) "Close" else "关闭",
            Modifier.align(Alignment.TopEnd).size(46.dp), action = onClose)
        WishPaper(ink + listOf(active), Modifier.size(85.dp, 275.dp).pointerInput(Unit) {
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
        }, candy)
        Column(Modifier.offset(x = 146.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            SpriteKey("wish_btn_release_${family}_$lang", if (english) "Release wish" else "放飞愿望",
                Modifier.size(138.dp, 50.dp), enabled = ink.any { it.size >= 2 }) {
                error = !onSave(ink, preset)
            }
            SpriteKey("wish_btn_rewrite_$lang", if (english) "Rewrite" else "清空",
                Modifier.size(138.dp, 50.dp)) { clear() }
        }
        if (error) Box(Modifier.align(Alignment.BottomCenter).background(Color(0x99322B39))) {
            WishText(if (english) "Could not save. Try again." else "愿望暂未保存，可以再试一次。")
        }
    }
}

@Composable
private fun Sprite(name: String, modifier: Modifier) {
    val assets = LocalContext.current.assets
    val bitmap = remember(name) {
        assets.open("wish/ui/$name.png").use { android.graphics.BitmapFactory.decodeStream(it).asImageBitmap() }
    }
    Image(bitmap, null, modifier, contentScale = ContentScale.FillBounds)
}

@Composable
private fun SpriteKey(name: String, label: String, modifier: Modifier, enabled: Boolean = true,
    selected: String? = null, action: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val state = when {
        !enabled && name.startsWith("wish_btn_release") -> "disabled"
        pressed -> "pressed"
        selected != null -> selected
        hovered && name.startsWith("wish_") -> "gaze"
        else -> "idle"
    }
    // Unity exports the glass controls with a transparent margin around their touch area.
    val artwork = when {
        name.startsWith("wish_chip_") -> Modifier.graphicsLayer { scaleX = 1.39f; scaleY = 2.52f }
        name.startsWith("wish_btn_") -> Modifier.graphicsLayer { scaleX = 1.34f; scaleY = 2.1f }
        else -> Modifier
    }
    Sprite("${name}_$state", modifier.alpha(if (!enabled && state == "idle") .35f else 1f)
        .semantics { contentDescription = label }.hoverable(source, enabled)
        .clickable(source, null, enabled, role = Role.Button, onClick = action).then(artwork))
}

private fun at(x: Int, y: Int, w: Int, h: Int) = Modifier
    .offset(((x + 40 - w / 2f) * .8f).dp, ((y + 40 - h / 2f) * .8f).dp)
    .size((w * .8f).dp, (h * .8f).dp)

@Composable
private fun Caption(text: String, x: Int, y: Int, width: Int, font: Int = 18) {
    Box(at(x, y, width, font + 12), contentAlignment = Alignment.Center) {
        BasicText(text, maxLines = 1, style = TextStyle(color = Color.White, fontSize = (font * .8f).sp))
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
    val lang = if (english) "en" else "zh"
    var calendar by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var rail by remember(date) { mutableIntStateOf(0) }
    var selected by remember(date) { mutableStateOf<Pair<Instant, Wish>?>(null) }
    fun time(at: Instant) = at.atZone(zone).toLocalTime().withSecond(0).withNano(0).toString()
    fun place(wish: Wish) = BubbleWorld.entries.firstOrNull { it.wishFolder == wish.folder }
        ?.let { if (english) it.nameEn else it.nameZh }.orEmpty()
    Box(Modifier.size(624.dp, 464.dp)) {
        Sprite("journal_panel", Modifier.matchParentSize())
        val detail = selected
        if (detail != null) {
            val (at, wish) = detail
            val visit = history?.visitFor(wish, at)
            val before = if (visit == null) history?.preceding(at, zone) else visit.before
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
            Sprite("journal_card", at(500, 255, 440, 480))
            WishPaper(visibleInk, at(186, 231, 105, 340), "Candy" in wish.folder)
            Sprite("journal_knot", at(186, 60, 20, 20))
            Caption("$date   ${time(at)}", 484, 102, 304, 23)
            Caption(place(wish), 484, 159, 304, 22)
            val moods = listOfNotNull(before, visit?.after).joinToString("  →  ") { MoodCopy.name(it, english) }
            Caption(moods, 484, 220, 302)
            visit?.seconds?.let {
                Caption(if (english) "${it / 60} min · ${visit.pinches ?: 0} squeezes"
                    else "${it / 60} 分钟 · 捏了 ${visit.pinches ?: 0} 次", 484, 283, 300)
            }
            if (onRing != null) Box(at(484, 340, 220, 58), contentAlignment = Alignment.Center) {
                WishButton(if (english) "Ring chime" else "轻响风铃") { onRing(wish) }
            }
            SpriteKey("journal_pill_replay_$lang", if (english) "Replay handwriting" else "回看笔迹",
                at(414, 406, 164, 58)) { replay++ }
            SpriteKey("journal_pill_putback_$lang", if (english) "Put back" else "放回",
                at(578, 406, 164, 58)) { selected = null }
        } else if (calendar) {
            Caption(month.toString(), 184, 42, 200, 27)
            SpriteKey("journal_icon_prev", if (english) "Earlier month" else "上个月", at(42, 42, 60, 60),
                days.lastOrNull()?.let { month > YearMonth.from(it) } == true) { month = month.minusMonths(1) }
            SpriteKey("journal_icon_next", if (english) "Later month" else "下个月", at(326, 42, 60, 60),
                month < maxOf(YearMonth.now(), YearMonth.from(days.first()))) { month = month.plusMonths(1) }
            SpriteKey("journal_pill_today_$lang", if (english) "Today" else "今天", at(560, 42, 108, 46)) {
                month = YearMonth.now()
                days.indexOf(LocalDate.now()).takeIf { it >= 0 }?.let { page = it; calendar = false }
            }
            Sprite("journal_label_weekdays_$lang", at(350, 92, 630, 22))
            for (number in 1..month.lengthOfMonth()) {
                val recorded = month.atDay(number)
                val index = month.atDay(1).dayOfWeek.value - 1 + number - 1
                val x = 80 + index % 7 * 90
                val y = 135 + index / 7 * 60
                val target = days.indexOf(recorded)
                if (target >= 0) {
                    SpriteKey("journal_cell_has", recorded.toString(), at(x, y, 80, 54)) {
                        page = target
                        calendar = false
                    }
                    dated.filter { day(it.first) == recorded }.take(3).forEachIndexed { i, (_, item) ->
                        val family = if ("Candy" in item.folder) "candy" else "nature"
                        Sprite("journal_mini_$family", at(x + 7 + i * 10, y, 10, 24))
                    }
                }
                if (recorded == LocalDate.now()) Sprite("journal_cell_today", at(x, y, 80, 54))
                Caption(number.toString(), x - 17, y, 40)
            }
            val count = dated.count { YearMonth.from(day(it.first)) == month }
            val activeDays = days.count { YearMonth.from(it) == month }
            Caption(if (english) "$count wishes · $activeDays active days" else "$count 个愿望 · $activeDays 天有记录", 350, 482, 500, 15)
        } else if (date == null) {
            Sprite("journal_label_title_$lang", at(110, 42, 154, 46))
            Sprite("journal_rail", at(350, 180, 520, 16))
            Sprite("journal_string", at(350, 194, 4, 16))
            Sprite("journal_empty_moodi", at(350, 250, 100, 100))
            Sprite("journal_label_empty_title_$lang", at(350, 330, 154, 32))
            Sprite("journal_label_empty_body_$lang", at(350, 378, 320, 48))
        } else {
            SpriteKey("journal_icon_prev", if (english) "Earlier day" else "前一天",
                at(42, 42, 60, 60), page < days.lastIndex) { page++ }
            Caption(date.toString(), 254, 42, 320, 29)
            SpriteKey("journal_icon_next", if (english) "Later day" else "后一天",
                at(490, 42, 60, 60), page > 0) { page-- }
            SpriteKey("journal_icon_cal", if (english) "Calendar" else "日历", at(596, 42, 60, 60)) {
                month = YearMonth.from(date)
                calendar = true
            }
            val visits = history?.visits.orEmpty().filter { day(it.entered) == date }
            val standalone = history?.standalone.orEmpty().filter { day(it.time) == date }
            val rows = visits.map { visit ->
                val family = if (visit.world == "candy") (if (english) "Candy" else "糖果世界")
                    else (if (english) "Nature" else "自然世界")
                val duration = visit.seconds?.let {
                    if (english) "   ${it / 60} min · ${visit.pinches ?: 0} squeezes" else "   ${it / 60} 分钟 · 捏了 ${visit.pinches ?: 0} 次"
                }.orEmpty()
                Triple(visit.entered, "$family$duration", listOfNotNull(visit.before, visit.after))
            } + standalone.map { Triple(it.time, "", listOf(it.mood)) }
            var rowPage by remember(date) { mutableIntStateOf(0) }
            rows.sortedByDescending { it.first }.drop(rowPage * 2).take(2).forEachIndexed { i, (instant, text, moods) ->
                val y = 103 + 42 * i
                Caption(time(instant), 84, y, 80)
                Caption(text, 258, y, 264, 16)
                moods.forEachIndexed { j, mood ->
                    Sprite("journal_moodi_${mood.name.lowercase()}", at(410 + 100 * j, y, 28, 28))
                    Caption(MoodCopy.name(mood, english), 457 + 100 * j, y, 66, 15)
                }
            }
            if (rows.size > 2) {
                SpriteKey("journal_icon_prev", if (english) "Previous visits" else "上一组记录",
                    at(610, 124, 45, 45), rowPage > 0) { rowPage-- }
                SpriteKey("journal_icon_next", if (english) "More visits" else "更多记录",
                    at(656, 124, 45, 45), (rowPage + 1) * 2 < rows.size) { rowPage++ }
            }
            Sprite("journal_line", at(350, 182, 660, 6))
            Sprite("journal_rail", at(310, 206, 520, 16))
            if (entries.isEmpty()) Sprite("journal_label_no_wish_$lang", at(310, 320, 140, 25))
            else Sprite("journal_label_legend_$lang", at(625, 252, 84, 46))
            if (rail > 0) SpriteKey("journal_icon_prev", if (english) "Newer" else "更新的愿望",
                at(32, 206, 44, 44)) { rail-- }
            if ((rail + 1) * 5 < entries.size) SpriteKey("journal_icon_next", if (english) "Older" else "更早的愿望",
                at(586, 206, 44, 44)) { rail++ }
            val strips = entries.drop(rail * 5).take(5)
            val pitch = minOf(160f, 430f / maxOf(1, strips.size - 1))
            strips.forEachIndexed { index, entry ->
                val x = (310 + (index - (strips.size - 1) / 2f) * pitch).toInt()
                val wish = entry.second
                Sprite("journal_string", at(x, 215, 4, 16))
                Sprite("journal_knot", at(x, 206, 20, 20))
                WishPaper(wish.ink, at(x, 318, 60, 194).semantics {
                    contentDescription = place(wish) + " " + time(entry.first)
                }.clickable(role = Role.Button) { selected = entry }, "Candy" in wish.folder)
                Sprite(if (wish.preset == null) "journal_badge_hand" else "journal_badge_preset",
                    at(x + 32, 431, 20, 20))
                Caption(time(entry.first), x - 6, 431, 68, 16)
                Caption(place(wish), x, 467, 106, 15)
            }
        }
        SpriteKey("journal_icon_close", if (english) "Close" else "关闭", at(650, 42, 60, 60)) {
            if (calendar) calendar = false else onClose()
        }
    }
}

@Composable
private fun WishText(text: String) = BasicText(text, style = TextStyle(color = Color.White, fontSize = 17.sp))

@Composable
private fun WishPaper(ink: Ink, modifier: Modifier, candy: Boolean) {
    val paper = if (candy) Color(0xFFFFE6F0) else Color(0xFFC9A574)
    val pen = if (candy) Color(0xFFC93D78) else Color(0xFF3E2A16)
    Canvas(modifier.background(paper, RoundedCornerShape(2.dp))) {
        ink.forEach { stroke ->
            stroke.zipWithNext { a, b ->
                drawLine(pen, Offset(a.u * size.width, (1f - a.v) * size.height),
                    Offset(b.u * size.width, (1f - b.v) * size.height), size.width * .022f, StrokeCap.Round)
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
        WishPaper(wish.ink, Modifier.size(32.dp, 104.dp), "Candy" in wish.folder)
    }
}
