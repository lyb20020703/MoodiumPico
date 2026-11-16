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
package com.pico.spatial.sample.welcomespace.ui.room

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.ResourceLoadingException
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sample.welcomespace.data.AssetBundleLeaseOwner
import com.pico.spatial.sample.welcomespace.data.SCENE_ROOM
import com.pico.spatial.sample.welcomespace.data.assetBundle
import com.pico.spatial.sample.welcomespace.data.modelCards
import com.pico.spatial.sample.welcomespace.di.DecorateSpaceScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinScopeComponent

class FullSpaceRoomViewModel : ViewModel(), KoinScopeComponent by DecorateSpaceScope() {
    private val disposeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val targetItems = mutableMapOf<String, TargetRoomItem>()
    private val fresnelResetJobs = mutableMapOf<String, Job>()
    private var roomEntity: Entity? = null
    private var roomModelAcquired = false
    private var isDisposed = false

    val room =
        viewModelScope.async {
            val loadedRoom =
                try {
                    withContext(Dispatchers.IO) { assetBundle.await().loadModel(SCENE_ROOM) }
                } catch (e: ResourceLoadingException) {
                    Log.e(TAG, "Failed to load scene [$SCENE_ROOM] from bundle: ${e.message}")
                    null
                }

            loadedRoom?.apply {
                if (isDisposed) {
                    takeIf { it.valid }?.destroy()
                    assetBundle.releaseModel(SCENE_ROOM, AssetBundleLeaseOwner.ROOM)
                    return@async null
                }
                assetBundle.acquireModel(SCENE_ROOM, AssetBundleLeaseOwner.ROOM)
                roomModelAcquired = true
                components[TransformComponent::class.java]?.apply {
                    setPosition(ROOM_INITIAL_POSITION)
                    setEulerAngles(ROOM_INITIAL_ROTATION)
                }
                findTargetItems()
                hideTargetItems()
            }
            roomEntity = loadedRoom
            loadedRoom
        }

    fun showTargetItem(modelName: String) {
        targetItems[modelName]?.apply {
            entity.enabled = true
            updateFresnelEffect(modelName, playFresnel = true)
        }
    }

    fun onRoomDisposed() {
        if (isDisposed) {
            return
        }
        isDisposed = true
        cancelFresnelResetJobs()
        targetItems.values.forEach { targetItem ->
            targetItem.resetFresnelEffect()
            targetItem.entity.enabled = false
            targetItem.closeMaterial()
        }
        targetItems.clear()
        roomEntity?.takeIf { it.valid }?.destroy()
        roomEntity = null
        if (roomModelAcquired) {
            roomModelAcquired = false
            disposeScope.launch { assetBundle.releaseModel(SCENE_ROOM, AssetBundleLeaseOwner.ROOM) }
        }
    }

    override fun onCleared() {
        onRoomDisposed()
        super.onCleared()
    }

    private fun Entity.findTargetItems() {
        modelCards.forEach { model ->
            // Finds the entity that has a ModelComponent (mesh and material) by name
            requireNotNull(findEntity(model.targetItemNodeName)?.getChildren()?.firstOrNull()) {
                    "Failed to find entity with mesh and material: ${model.targetItemNodeName}"
                }
                .let { entity ->
                    val material =
                        requireNotNull(
                            entity.components[ModelComponent::class.java]?.materials?.get(0)
                                as? ShaderGraphMaterial
                        ) {
                            "Failed to find shader graph material: ${model.targetItemNodeName}"
                        }
                    material.toGlobal()
                    targetItems[model.targetItemSceneName] = TargetRoomItem(entity, material)
                }
        }
    }

    private fun hideTargetItems() {
        targetItems.forEach { (modelName, targetItem) ->
            targetItem.entity.enabled = false
            targetItem.updateFresnelEffect(modelName, playFresnel = false)
        }
    }

    private fun TargetRoomItem.updateFresnelEffect(modelName: String, playFresnel: Boolean) {
        resetFresnelJob(modelName)
        if (!material.valid) {
            return
        }

        material.setParameter(
            parameterName = SHADER_GRAPH_PARAMETER_NAME,
            value = if (playFresnel) 1f else 0f,
        )
        if (playFresnel) {
            val resetJob =
                viewModelScope.launch {
                    delay(FRESNEL_EFFECT_TIME)
                    resetFresnelEffect()
                }
            fresnelResetJobs[modelName] = resetJob
            resetJob.invokeOnCompletion { fresnelResetJobs.remove(modelName, resetJob) }
        }
    }

    private fun TargetRoomItem.resetFresnelEffect() {
        if (material.valid) {
            material.setParameter(SHADER_GRAPH_PARAMETER_NAME, 0f)
        }
    }

    private fun TargetRoomItem.closeMaterial() {
        if (material.valid) {
            material.close()
        }
    }

    private fun cancelFresnelResetJobs() {
        fresnelResetJobs.keys.toList().forEach(::resetFresnelJob)
    }

    private fun resetFresnelJob(modelName: String) {
        fresnelResetJobs.remove(modelName)?.cancel()
    }

    private data class TargetRoomItem(
        val entity: Entity,
        val material: ShaderGraphMaterial,
    )

    companion object {
        private const val TAG = "RoomScene"
        private val ROOM_INITIAL_POSITION = Vector3(0.15f, 0f, -3.6f)
        private val ROOM_INITIAL_ROTATION = EulerAngles(0f, -30f, 0f)
        const val FRESNEL_EFFECT_TIME = 15000L
    }
}

private const val SHADER_GRAPH_PARAMETER_NAME = "fresnel_effect_value"
