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
package com.pico.spatial.sample.welcomespace.data

import android.util.Log
import com.pico.spatial.core.ecs.resource.AssetBundle as SpatialAssetBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val BUNDLE_URI = "asset://editor-asset.bundle"
private const val TAG = "AssetBundleManager"

object AssetBundleLeaseOwner {
    const val ROOM = "room:scene"

    fun preview(modelName: String) = "preview:$modelName"

    fun display(modelName: String) = "display:$modelName"
}

class AssetBundleManager(private val bundleUri: String) {
    private val mutex = Mutex()
    private var bundle: SpatialAssetBundle? = null
    private val modelOwners = mutableMapOf<String, MutableSet<String>>()

    suspend fun await(): SpatialAssetBundle {
        bundle
            ?.takeIf { it.valid }
            ?.let {
                return it
            }
        return mutex.withLock {
            bundle?.takeIf { it.valid }
                ?: withContext(Dispatchers.IO) { SpatialAssetBundle.load(bundleUri) }
                    .also { bundle = it }
        }
    }

    suspend fun acquireModel(modelName: String, owner: String) {
        await()
        mutex.withLock {
            val owners = modelOwners.getOrPut(modelName) { mutableSetOf() }
            if (!owners.add(owner)) {
                Log.d(TAG, "Model already acquired: model=$modelName owner=$owner")
            }
        }
    }

    suspend fun releaseModel(modelName: String, owner: String) {
        mutex.withLock {
            val owners = modelOwners[modelName]
            if (owners == null || !owners.remove(owner)) {
                Log.d(
                    TAG,
                    "Ignoring release for untracked model owner: model=$modelName owner=$owner"
                )
                return@withLock
            }
            if (owners.isEmpty()) {
                modelOwners.remove(modelName)
                bundle?.takeIf { it.valid }?.releaseModel(modelName)
            }
        }
    }

    suspend fun close() {
        mutex.withLock {
            modelOwners.clear()
            bundle?.takeIf { it.valid }?.close()
            bundle = null
        }
    }
}

val assetBundle = AssetBundleManager(BUNDLE_URI)
