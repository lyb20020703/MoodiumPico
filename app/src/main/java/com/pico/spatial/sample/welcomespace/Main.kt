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

import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Immersion
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage

fun mainApp(scope: SpatialAppScope) = with(scope) {
    DefaultWindowContainer { PicoTheme { com.moodium.MoodiumPrototype() } }
    Stage(id = "moodium-models", immersion = Immersion(default = 0, min = 0, max = 100)) {
        PicoTheme { com.moodium.spatial.MoodiumModelScene() }
    }
}

// Retained for the unregistered upstream reference screens.
const val STAGE_ROOM_ID = "room"
const val WINDOW_CONTAINER_DISPLAY_BOX_ID = "display_box"
const val CROSS_CONTAINER_BUNDLE_MODEL_NAME = "model_name"
const val CROSS_CONTAINER_BUNDLE_TITLE = "title"
