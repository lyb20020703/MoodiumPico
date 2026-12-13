package com.moodium.calibration

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.pico.spatial.sample.welcomespace.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moodium.spatial.*
import com.moodium.squeeze.findTable
import com.moodium.wish.WishButton
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlinx.coroutines.delay
import kotlin.math.*

data class BagCalibration(val centre: Point3, val yaw: Float, val width: Float = .4f, val depth: Float = .25f)

@Composable
fun BagCalibrationScene(english: Boolean, onDone: (BagCalibration) -> Unit) {
    val context = LocalContext.current
    val frame = remember { Entity() }
    val controls = remember { Entity() }
    var initial by remember { mutableStateOf<BagCalibration?>(null) }
    var bag by remember { mutableStateOf<BagCalibration?>(null) }
    var pointerDrag by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { context.requestSpatialPermissions() }
    LaunchedEffect(initial) {
        if (initial == null) return@LaunchedEffect
        while (!context.hasPermission(PERMISSION_HAND_TRACKING)) delay(250)
        val provider = HandTrackingProvider()
        var wasPinched = false
        var owner = -1
        var start = Vector3(0f)
        var saved = initial!!
        var edgeX = 0
        var edgeZ = 0
        provider.start()
        try {
            provider.dataFlow.collect { sample ->
                if (pointerDrag) { held=false; wasPinched=false; owner=-1; return@collect }
                val hands = listOf(sample.left,sample.right)
                val candidates = hands.map { pose ->
                    val joints = pose?.handJoints
                    val a = joints?.firstOrNull { it.index == HandJoint.Index.INDEX_TIP }?.position
                    val b = joints?.firstOrNull { it.index == HandJoint.Index.THUMB_TIP }?.position
                    if (a == null || b == null || sqrt((a.x-b.x).pow(2)+(a.y-b.y).pow(2)+(a.z-b.z).pow(2)) > .035f)
                        null else frame.getParent()?.convertPositionFrom(a,null)
                }
                val side = if (owner >= 0) owner else candidates.indexOfFirst { it != null }
                val p = candidates.getOrNull(side)
                val current = bag ?: return@collect
                if (p == null) { wasPinched=false; owner=-1; held=false; return@collect }
                if (!wasPinched) {
                    val local = frame.convertPositionFrom(p,frame.getParent())
                    wasPinched = true
                    if (abs(local.x) > current.width/2+.045f || abs(local.z) > current.depth/2+.045f || abs(local.y) > .09f) return@collect
                    start=p; saved=current; owner=side; held=true
                    edgeX = if (abs(abs(local.x)-saved.width/2)<.04f) sign(local.x).toInt() else 0
                    edgeZ = if (abs(abs(local.z)-saved.depth/2)<.04f) sign(local.z).toInt() else 0
                }
                if (!held) return@collect
                val dx=p.x-start.x
                val dz=p.z-start.z
                val radians=Math.toRadians(saved.yaw.toDouble()).toFloat()
                val c=cos(radians); val s=sin(radians)
                if (edgeX==0 && edgeZ==0) {
                    bag=saved.copy(centre=Point3(saved.centre.x+dx, (saved.centre.y+p.y-start.y)
                        .coerceIn(initial!!.centre.y-.25f,initial!!.centre.y+.1f), saved.centre.z+dz))
                } else {
                    val w=(saved.width+(dx*c-dz*s)*edgeX).coerceIn(.08f,.6f)
                    val d=(saved.depth+(dx*s+dz*c)*edgeZ).coerceIn(.06f,.45f)
                    val x=(w-saved.width)*edgeX/2
                    val z=(d-saved.depth)*edgeZ/2
                    bag=saved.copy(width=w,depth=d,centre=Point3(saved.centre.x+c*x+s*z,saved.centre.y,saved.centre.z-s*x+c*z))
                }
            }
        } finally { provider.stop() }
    }
    SpatialView(initial = { content, attachments ->
        content.addEntity(frame)
        content.addEntity(controls)
        val viewer = readViewer(frame.getParent())
        val pos = findTable(frame.getParent() ?: frame,viewer)
        val yaw = Math.toDegrees(atan2(-viewer.forwardX,-viewer.forwardZ).toDouble()).toFloat()
        initial=BagCalibration(pos,yaw)
        bag=initial
        attachments.entity("outline")?.let { frame.addChild(it); it.transform().setEulerAngles(EulerAngles(-90f,0f,0f)) }
        attachments.entity("confirmBag")?.let { controls.addChild(it) }

    }, update = { _,_ ->
        bag?.let { frame.transform().setPosition(Vector3(it.centre.x,it.centre.y+.003f,it.centre.z))
            .setEulerAngles(EulerAngles(0f,it.yaw,0f))
            val yaw = Math.toRadians(it.yaw.toDouble()).toFloat()
            val behind = it.depth / 2 + .06f
            controls.transform().setPosition(Vector3(it.centre.x - sin(yaw)*behind,
                it.centre.y + .14f, it.centre.z - cos(yaw)*behind))
                .setEulerAngles(EulerAngles(0f,it.yaw,0f))
        }
    }, attachments = {
        AttachmentPanel(id="outline") {
            bag?.let { value ->
                val units=LocalPhysicalLengthConverter.current
                val width = units.lengthToDp(value.width, LengthUnit.Meters)
                val depth = units.lengthToDp(value.depth, LengthUnit.Meters)
                Box(Modifier.requiredSize(width, depth)
                    .background(Color.White.copy(alpha = .08f))
                    .border(3.dp, if (held || pointerDrag) Color.Yellow else Color.White)
                    .pointerInput(Unit) {
                        var edgeX = 0
                        var edgeZ = 0
                        var grabX = 0f
                        var grabZ = 0f
                        detectDragGestures(
                            onDragStart = { pos ->
                                bag?.let { current ->
                                    val x = (pos.x / size.width - .5f) * current.width
                                    val z = (pos.y / size.height - .5f) * current.depth
                                    edgeX = if (current.width / 2 - abs(x) < .04f) sign(x).toInt() else 0
                                    edgeZ = if (current.depth / 2 - abs(z) < .04f) sign(z).toInt() else 0
                                    grabX = x - edgeX * current.width / 2
                                    grabZ = z - edgeZ * current.depth / 2
                                    pointerDrag = true
                                }
                            },
                            onDragEnd = { pointerDrag = false },
                            onDragCancel = { pointerDrag = false },
                        ) { change, _ ->
                            val current = bag ?: return@detectDragGestures
                            val x = (change.position.x / size.width - .5f) * current.width - grabX
                            val z = (change.position.y / size.height - .5f) * current.depth - grabZ
                            val w = (current.width / 2 + edgeX * x).coerceIn(.08f, .6f)
                            val d = (current.depth / 2 + edgeZ * z).coerceIn(.06f, .45f)
                            val move = edgeX == 0 && edgeZ == 0
                            val dx = if (move) x else edgeX * (w - current.width) / 2
                            val dz = if (move) z else edgeZ * (d - current.depth) / 2
                            val angle = Math.toRadians(current.yaw.toDouble()).toFloat()
                            bag = current.copy(
                                width = if (edgeX == 0) current.width else w,
                                depth = if (edgeZ == 0) current.depth else d,
                                centre = Point3(current.centre.x + cos(angle)*dx + sin(angle)*dz,
                                    current.centre.y, current.centre.z - sin(angle)*dx + cos(angle)*dz))
                            change.consume()
                        }
                    }) {
                    for ((align, angle) in listOf(Alignment.TopStart to 0f, Alignment.TopEnd to 90f,
                        Alignment.BottomEnd to 180f, Alignment.BottomStart to 270f)) {
                        Image(painterResource(R.drawable.calib_corner), null,
                            Modifier.align(align).size(24.dp).rotate(angle), contentScale = ContentScale.FillBounds)
                    }
                    for ((align, angle) in listOf(Alignment.TopCenter to 0f, Alignment.BottomCenter to 0f,
                        Alignment.CenterStart to 90f, Alignment.CenterEnd to 90f)) {
                        Image(painterResource(R.drawable.calib_grip), null,
                            Modifier.align(align).size(26.dp).rotate(angle), contentScale = ContentScale.Fit)
                    }
                }
            }
        }
        AttachmentPanel(id="confirmBag") {
            bag?.let { value ->
                Column(Modifier.background(Color(0xEE302936)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    BasicText(if (english) "Pinch the frame to move it. Drag an edge or corner to size the virtual bag, then confirm."
                        else "捏住框内移动，拖动边缘或角调整虚拟感官袋的大小，然后点确定。",style=TextStyle(color=Color.White,fontSize=16.sp))
                    BasicText("${(value.width*100).roundToInt()} × ${(value.depth*100).roundToInt()} cm",style=TextStyle(color=Color.White))
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        WishButton("↶ 5°") { bag=value.copy(yaw=value.yaw-5f) }
                        WishButton("↷ 5°") { bag=value.copy(yaw=value.yaw+5f) }
                        WishButton(if (english) "Reset" else "重置") { bag=initial }
                        WishButton(if (english) "Confirm" else "确定") { onDone(value) }
                    }
                }
            }
        }
    })
}
