package com.moodium

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moodium.domain.*
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import kotlinx.coroutines.launch

/** Temporary policy-verification UI. Buttons are explicitly simulation, not MR input. */
@Composable
fun MoodiumPrototype() {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    var mood by remember { mutableStateOf(Mood.Neutral) }
    var world by remember { mutableStateOf<World?>(null) }
    var stage by remember { mutableStateOf(JourneyStage.Rescue) }
    var energy by remember { mutableStateOf(0f) }
    val journey = remember { WorldJourney() }
    val controller = remember { CandyEnergy() }
    Column(Modifier.padding(32.dp)) {
        Text("Moodium · 原生迁移验证")
        Text("当前可验证流程规则与原模型预览；手部交互、现实追踪和完整世界尚未接入。")
        Button(onClick = {
            scope.launch { navigator.openStage(id = "moodium-models", style = StageStyle.Mixed) }
        }) { Text("打开原模型空间预览（手部交互待接入）") }
        Spacer(Modifier.height(24.dp))
        if (world == null) {
            Text("现在的心情：${mood.name}")
            Row {
                Mood.entries.forEach { value ->
                    Button(onClick = { mood = value }) { Text(when(value) {
                        Mood.Neutral -> "平常"; Mood.Happy -> "开心"; Mood.Calm -> "平静"
                        Mood.Low -> "低落"; Mood.Tense -> "紧张"
                    }) }
                }
            }
            Text("推荐：${if (MoodPolicy.recommend(mood) == World.Candy) "糖果世界" else "自然世界"}，也可以自由选择")
            Row {
                World.entries.forEach { value ->
                    Button(onClick = {
                        world = value; journey.begin(); controller.reset()
                        stage = journey.stage; energy = 0f
                    }) { Text(if (value == World.Candy) "选择糖果世界" else "选择自然世界") }
                }
            }
        } else {
            Text("流程模拟：${world!!.name} · ${stage.name} · 能量 ${energy.toInt()}")
            Button(onClick = { journey.rescued(); stage = journey.stage }) { Text("模拟完成救援") }
            Button(onClick = { controller.add(5f); energy = controller.energy }) { Text("模拟一次挤压 +5") }
            Button(onClick = { journey.enterBubble(); stage = journey.stage }) { Text("模拟进入泡泡") }
            Button(onClick = { journey.returned(); stage = journey.stage }) { Text("模拟返回房间") }
            Button(onClick = { journey.requestExit(); stage = journey.stage }) { Text("模拟请求结束") }
            if (stage == JourneyStage.Ending) {
                Button(onClick = { world = null }) { Text("返回世界选择") }
            }
        }
    }
}
