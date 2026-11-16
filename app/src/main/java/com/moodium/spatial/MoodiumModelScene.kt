package com.moodium.spatial

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.sample.welcomespace.ui.room.IblViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Asset smoke scene, not yet the migrated world or hand interaction system. */
class MoodiumModelSceneViewModel : ViewModel() {
    private var bundle: AssetBundle? = null
    private val entities = mutableListOf<Entity>()
    private var disposed = false
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val models = viewModelScope.async {
        try {
            val loaded = AssetBundle.load("asset://moodium-models.bundle")
            if (disposed) { loaded.close(); return@async emptyList<Entity>() }
            bundle = loaded
            listOf(
                Triple("Moodi_Rigged", Vector3(-.25f, 1.45f, -1.5f), .15f),
                Triple("Chocolate_Capsule", Vector3(.25f, 1.3f, -1.5f), 1f),
            ).forEach { (name, position, scale) ->
                val entity = loaded.loadModel(name)
                if (disposed) {
                    entity.takeIf { it.valid }?.destroy()
                    loaded.releaseModel(name)
                } else {
                    entity.components[TransformComponent::class.java]?.apply {
                        setPosition(position)
                        scaleBy(scale)
                    }
                    entities.add(entity)
                }
            }
            entities.toList()
        } catch (error: Exception) {
            Log.e("MoodiumScene", "Unable to load original Moodium models", error)
            disposeScene()
            emptyList()
        }
    }
    fun disposeScene() {
        if (disposed) return
        disposed = true
        entities.forEach { it.takeIf { entity -> entity.valid }?.destroy() }
        entities.clear()
        val loaded = bundle
        bundle = null
        cleanup.launch { loaded?.takeIf { it.valid }?.close() }
    }
    override fun onCleared() { disposeScene() }
}

@Composable
fun MoodiumModelScene(
    model: MoodiumModelSceneViewModel = viewModel(),
    lighting: IblViewModel = viewModel(),
) {
    val models = remember(model) { model.models }
    val light = remember(lighting) { lighting.entity() }
    DisposableEffect(model, lighting) {
        onDispose { model.disposeScene(); lighting.destroyEntity() }
    }
    SpatialView(initial = { content, _ ->
        content.addEntity(light.await())
        models.await().forEach { content.addEntity(it) }
    })
}
