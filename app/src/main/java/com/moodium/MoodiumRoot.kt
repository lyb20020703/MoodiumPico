package com.moodium

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.moodium.mood.MoodContext
import com.moodium.mood.MoodLog
import com.moodium.opening.OpeningLanguage
import com.moodium.opening.OpeningScreen
import com.moodium.calibration.BagCalibration
import com.moodium.calibration.BagCalibrationScene
import com.moodium.domain.World
import com.moodium.squeeze.SqueezeScene
import com.moodium.world.WorldSelectionScene
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import kotlinx.coroutines.launch

const val JOURNEY_STAGE_ID = "moodium-journey"
/** The opening again, opened from the stage by the replay key. */
const val OPENING_WINDOW_ID = "moodium-opening"

/** Main window: plays the opening, then hands the journey to the Mixed stage. */
@Composable
fun MoodiumRoot() {
    val navigator = LocalSpatialNavigator.current
    var openingDone by rememberSaveable { mutableStateOf(false) }
    if (!openingDone) {
        OpeningScreen(onFinished = { _, _ -> openingDone = true })
        return
    }
    LaunchedEffect(Unit) {
        navigator.openStage(id = JOURNEY_STAGE_ID, style = StageStyle.Mixed)
        navigator.closeWindowContainer()
    }
}

/** Mixed stage that hosts the spatial part of the journey. */
@Composable
fun MoodiumJourney() {
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val prefs = remember { MoodiumPrefs(context) }
    val moods = remember {
        MoodContext(MoodLog(context.filesDir) { Log.w(TAG, "Could not write the local mood log", it) })
    }
    var sample by remember { mutableStateOf(moods.sample) }
    var english by remember { mutableStateOf(prefs.language == OpeningLanguage.English) }
    var world by remember { mutableStateOf<World?>(null) }
    var visit by remember { mutableIntStateOf(0) }
    var calibration by remember(visit) { mutableStateOf<BagCalibration?>(null) }
    val chosen = world
    // A fresh screen per visit: entities must not be reused after their SpatialView is gone.
    key(visit) {
        if (chosen == null) {
            WorldSelectionScene(
                english = english,
                sample = sample,
                prefs = prefs,
                onLanguage = { english = it },
                onMood = {
                    moods.checked(it)
                    sample = moods.sample
                    Log.i(TAG, "Mood check: ${it.mood}, recommends ${it.recommended}")
                },
                onReplay = {
                    Log.i(TAG, "Replay the opening for the next person")
                    scope.launch {
                        navigator.openWindowContainer(OPENING_WINDOW_ID)
                        navigator.closeStage()
                    }
                },
                onEnter = {
                    if (prefs.hasBag) moods.beginVisit(it, seconds(), utcNow())
                    visit++
                    world = it
                },
            )
        } else if (!prefs.hasBag && calibration == null) {
            BagCalibrationScene(english) { frame ->
                moods.beginVisit(chosen, seconds(), utcNow())
                calibration = frame
            }
        } else {
            SqueezeScene(
                calibration = calibration,
                world = chosen,
                english = english,
                mood = com.moodium.bubble.BubbleEntryRules.freshMood(sample?.mood, sample?.timestampUtc, java.time.Instant.now()),
                onStage = { stage -> Log.i(TAG, "Energy stage $stage in $chosen") },
                onSqueeze = { moods.pinched() },
                onExit = {
                    Log.i(TAG, "Leaving $chosen after ${moods.pinches} squeezes")
                    moods.endVisit(seconds(), utcNow())
                    visit++
                    world = null
                },
            )
        }
    }
}

private const val TAG = "MoodiumFlow"

private fun seconds(): Double = SystemClock.elapsedRealtime() / 1000.0

/** ISO 8601 in UTC, as Unity's DateTime.ToString("O"). */
fun utcNow(): String = java.time.Instant.now().toString()
