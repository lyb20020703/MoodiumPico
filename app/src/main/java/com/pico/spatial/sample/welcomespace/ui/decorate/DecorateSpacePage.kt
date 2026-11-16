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
package com.pico.spatial.sample.welcomespace.ui.decorate

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.sample.welcomespace.data.modelCards
import com.pico.spatial.sample.welcomespace.di.DECORATE_SPACE_SCOPE_ID
import com.pico.spatial.sample.welcomespace.ui.common.ItemInteractionMode
import com.pico.spatial.sample.welcomespace.ui.common.ItemsLayout
import com.pico.spatial.sample.welcomespace.ui.common.NavTitleBar
import org.koin.androidx.compose.getKoin
import org.koin.androidx.compose.koinViewModel
import org.koin.core.qualifier.named

@Composable
fun DecorateSpacePage(
    viewModel: DecorateSpaceViewModel =
        koinViewModel(
            scope =
                getKoin().getOrCreateScope(DECORATE_SPACE_SCOPE_ID, named(DECORATE_SPACE_SCOPE_ID))
        )
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NavTitleBar(ItemInteractionMode.ADD_TO_SPACE)
        Spacer(modifier = Modifier.height(8.dp))
        ItemsLayout(
            mode = ItemInteractionMode.ADD_TO_SPACE,
            items = modelCards,
            selectionMap = viewModel.selectionMap,
            onSelect = { modelName, _ -> viewModel.placeTargetItem(modelName) },
        )
    }
}
