package com.moodium

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.moodium.opening.OpeningLanguage
import com.moodium.opening.OpeningScreen
import com.moodium.domain.World
import com.moodium.squeeze.SqueezeScene
import com.moodium.world.WorldSelectionScene
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle

const val JOURNEY_STAGE_ID = "moodium-journey"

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
    val prefs = remember { MoodiumPrefs(context) }
    val english = prefs.language == OpeningLanguage.English
    var world by remember { mutableStateOf<World?>(null) }
    val chosen = world
    if (chosen == null) {
        WorldSelectionScene(english = english, onEnter = { world = it })
    } else {
        SqueezeScene(
            world = chosen,
            english = english,
            mood = null,
            onStage = { stage -> Log.i("MoodiumFlow", "Energy stage $stage in $chosen") },
        )
    }
}
