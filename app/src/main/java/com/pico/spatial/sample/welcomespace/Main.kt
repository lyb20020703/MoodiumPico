/*
 * Copyright 2025 - 2026 PICO. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.pico.spatial.sample.welcomespace

import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Immersion
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize

fun mainApp(scope: SpatialAppScope) = with(scope) {
    DefaultWindowContainer { PicoTheme { com.moodium.MoodiumRoot() } }
    // The manifest's default window again (same size, no glass plate), for the replay key on the stage.
    WindowContainer(
        id = com.moodium.OPENING_WINDOW_ID,
        defaultSize = WindowContainerSize(1800.dp, 960.dp),
        enableMaterialBackground = false,
    ) { PicoTheme { com.moodium.MoodiumRoot() } }
    Stage(id = com.moodium.JOURNEY_STAGE_ID, immersion = Immersion(default = 0, min = 0, max = 100)) {
        PicoTheme { com.moodium.MoodiumJourney() }
    }
}

// Retained for the unregistered upstream reference screens.
const val STAGE_ROOM_ID = "room"
const val WINDOW_CONTAINER_DISPLAY_BOX_ID = "display_box"
const val CROSS_CONTAINER_BUNDLE_MODEL_NAME = "model_name"
const val CROSS_CONTAINER_BUNDLE_TITLE = "title"
