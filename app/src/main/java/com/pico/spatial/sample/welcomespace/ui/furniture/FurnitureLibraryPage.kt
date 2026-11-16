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
package com.pico.spatial.sample.welcomespace.ui.furniture

import android.os.Bundle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.sample.welcomespace.CROSS_CONTAINER_BUNDLE_MODEL_NAME
import com.pico.spatial.sample.welcomespace.CROSS_CONTAINER_BUNDLE_TITLE
import com.pico.spatial.sample.welcomespace.WINDOW_CONTAINER_DISPLAY_BOX_ID
import com.pico.spatial.sample.welcomespace.data.modelCards
import com.pico.spatial.sample.welcomespace.di.FURNITURE_LIBRARY_SCOPE_ID
import com.pico.spatial.sample.welcomespace.ui.common.ItemInteractionMode
import com.pico.spatial.sample.welcomespace.ui.common.ItemsLayout
import com.pico.spatial.sample.welcomespace.ui.common.NavTitleBar
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import org.koin.androidx.compose.getKoin
import org.koin.androidx.compose.koinViewModel
import org.koin.core.qualifier.named

@Composable
fun FurnitureLibraryPage(
    viewModel: FurnitureLibraryViewModel =
        koinViewModel(
            scope =
                getKoin()
                    .getOrCreateScope(FURNITURE_LIBRARY_SCOPE_ID, named(FURNITURE_LIBRARY_SCOPE_ID))
        )
) {
    val spatialNavigator = LocalSpatialNavigator.current
    DisposableEffect(Unit) {
        onDispose {
            viewModel.selectionMap
                .filter { it.value }
                .forEach { (name, _) ->
                    spatialNavigator.closeWindowContainer(WINDOW_CONTAINER_DISPLAY_BOX_ID, name)
                }
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NavTitleBar(ItemInteractionMode.CHECK_DETAIL)
        Spacer(modifier = Modifier.height(8.dp))
        ItemsLayout(
            mode = ItemInteractionMode.CHECK_DETAIL,
            items = modelCards,
            selectionMap = viewModel.selectionMap,
            onSelect = { modelName, title ->
                viewModel.select(modelName)
                // Open WindowContainer for item display
                spatialNavigator.openWindowContainer(
                    WINDOW_CONTAINER_DISPLAY_BOX_ID,
                    modelName,
                    Bundle().apply {
                        putString(CROSS_CONTAINER_BUNDLE_MODEL_NAME, modelName)
                        putString(CROSS_CONTAINER_BUNDLE_TITLE, title)
                    }
                )
            },
        )
    }
}
