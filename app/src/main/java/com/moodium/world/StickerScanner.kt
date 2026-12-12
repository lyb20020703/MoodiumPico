package com.moodium.world

import android.Manifest
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moodium.domain.World
import com.moodium.spatial.hasPermission
import com.moodium.wish.WishButton
import com.pico.spatial.ml.readback.readbackContent
import com.pico.spatial.ml.securemr.*
import kotlinx.coroutines.*
import java.nio.ByteOrder
import kotlin.math.sqrt

internal fun stickerTemplate(context: Context, name: String): String {
    val bitmap = context.assets.open("sticker/$name.png").use { BitmapFactory.decodeStream(it) }
    val values = DoubleArray(144) { i ->
        val pixel = bitmap.getPixel(i % 12, i / 12)
        .299 * Color.red(pixel) + .587 * Color.green(pixel) + .114 * Color.blue(pixel)
    }
    bitmap.recycle()
    val mean = values.average()
    val norm = sqrt(values.sumOf { (it - mean) * (it - mean) })
    return values.joinToString(",", "[", "]") { ((it - mean) / norm).toString() }
}

/** On-device matching with explicit camera consent. The app only reads a class identifier. */
private suspend fun detectSticker(context: Context): World = withContext(Dispatchers.IO) {
    val templates = listOf("candy", "nature").joinToString(",", "[", "]") { stickerTemplate(context, it) }
    val script=context.assets.open("sticker/classify.js").bufferedReader().use { it.readText() }
        .replace("REFERENCE_VALUES",templates)
    val ml=SpatialMLInstance.create(context.applicationContext)
    withTimeout(8000) { while (!ml.ready) delay(100) }
    val session=checkNotNull(ml.createSession(SpatialMLSession.InitInfo(192,144,0,0,0,SpatialMLSession.ContainerType.DISABLED)))
    val answer=session.newGlobalTensor(Tensor.ScalarInitInfo(Tensor.DataType.INT32))
    val pipeline=session.newPipeline()
    val output=pipeline.newPlaceholderLike(answer)
    pipeline.apply {
        val rgb=newLocalTensor(Tensor.MultiDimensionalInitInfo(Tensor.DataType.Image.R8G8B8_U,intArrayOf(144,192)))
        val gray=newLocalTensor(Tensor.MultiDimensionalInitInfo(Tensor.DataType.Image.R8_U,intArrayOf(144,192)))
        rectifiedVSTAccess(null,rgb,null,null)
        convertColor(Pipeline.ColorConversion.RGB_TO_GRAY,rgb,gray)
        runJavaScript(script,listOf(gray into "pixels",output outFrom "result"))
    }
    var last=0
    var hits=0
    while (true) {
        ensureActive()
        pipeline.submit(mapOf(output to answer),null,null)
        val id=answer.readbackContent().use { it.buffer.duplicate().order(ByteOrder.nativeOrder()).getInt(0) }
        hits=if (id!=0 && id==last) hits+1 else 1
        last=id
        if (hits>=3 && id in 1..2) return@withContext if (id==1) World.Candy else World.Nature
        delay(300)
    }
    @Suppress("UNREACHABLE_CODE")
    error("Scanner stopped")
}

@Composable
internal fun StickerScanner(english: Boolean, close: () -> Unit, choose: (World) -> Unit) {
    val context=LocalContext.current
    var granted by remember { mutableStateOf(context.hasPermission(Manifest.permission.CAMERA)) }
    var failed by remember { mutableStateOf(false) }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted=it }
    val currentChoose by rememberUpdatedState(choose)
    LaunchedEffect(granted,failed) {
        if (!granted || failed || Build.VERSION.SDK_INT<27) return@LaunchedEffect
        try { currentChoose(detectSticker(context)) }
        catch (e: TimeoutCancellationException) { failed=true }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { android.util.Log.w("MoodiumSticker","Sticker scanner unavailable",e); failed=true }
    }
    Column(Modifier.background(UiColor(0xDD322B39)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        BasicText(when {
            failed || Build.VERSION.SDK_INT<27 -> if(english) "Scanner unavailable. You can choose a world manually." else "扫描暂不可用，可以返回手动选世界。"
            granted -> if(english) "Look straight at the centre of the sticker and hold still." else "正对贴纸，让它位于视野中央，稍停片刻。"
            else -> if(english) "Allow camera access to recognise the bag sticker." else "允许使用相机，以识别感官袋上的贴纸。"
        },style=TextStyle(color=UiColor.White,fontSize=17.sp))
        if(!granted) WishButton(if(english) "Allow camera" else "允许使用相机") { launcher.launch(Manifest.permission.CAMERA) }
        if(failed) WishButton(if(english) "Retry" else "重试") { failed=false }
        WishButton(if(english) "Back" else "返回") { close() }
    }
}
