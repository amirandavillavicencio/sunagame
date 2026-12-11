package com.example.exploration.engine

import com.example.combat.save.SavedExplorationRecord
import com.example.combat.save.SavedSceneWorldState
import com.example.exploration.model.Direction8
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.ExplorationState
import com.example.exploration.model.ExplorationWorldBundle
import com.example.exploration.model.SceneEntryPoint
import com.example.exploration.model.SceneRuntimeMemory

sealed class SceneTransitionResult {
    data class Transitioned(
        val fromSceneId: String,
        val toScene: ExplorationSceneConfig,
        val arrivalEntryPoint: SceneEntryPoint,
        val state: ExplorationState
    ) : SceneTransitionResult()

    data class InvalidDestination(val reason: String) : SceneTransitionResult()
}

/**
 * Coordinates multi-scene top-down exploration over an ExplorationWorldBundle.
 * Preserves each scene's independent runtime state (collected objects, door open/closed states,
 * and defeated creatures) across bidirectional transitions and full local save/load cycles.
 */
class ExplorationWorldManager(
    val world: ExplorationWorldBundle
) {
    val engine: ExplorationEngine = ExplorationEngine(world.startScene)

    private val sceneMemories: MutableMap<String, SceneRuntimeMemory> = LinkedHashMap()
    private val visitedSceneIds: MutableSet<String> = LinkedHashSet()

    init {
        resetToWorldStart()
    }

    val currentSceneId: String get() = engine.state.scene.sceneId
    val currentScene: ExplorationSceneConfig get() = engine.state.scene
    val state: ExplorationState get() = engine.state
    val visitedScenes: Set<String> get() = visitedSceneIds.toSet()

    fun getSceneMemory(sceneId: String): SceneRuntimeMemory {
        if (sceneId == currentSceneId) {
            snapshotCurrentScene()
        }
        return sceneMemories[sceneId] ?: SceneRuntimeMemory(sceneId = sceneId)
    }

    fun allSceneMemories(): Map<String, SceneRuntimeMemory> {
        snapshotCurrentScene()
        return sceneMemories.toMap()
    }

    /**
     * Flushes the active scene's mutable state (pickups, doors, defeated enemies) into its
     * dedicated SceneRuntimeMemory slot.
     */
    fun snapshotCurrentScene(): SceneRuntimeMemory {
        val s = engine.state
        val memory = SceneRuntimeMemory(
            sceneId = s.scene.sceneId,
            collectedInteractableIds = s.collectedInteractableIds,
            doorOpenStates = s.doorOpenStates,
            defeatedWorldEnemyIds = s.defeatedWorldEnemyIds
        )
        sceneMemories[s.scene.sceneId] = memory
        visitedSceneIds.add(s.scene.sceneId)
        return memory
    }

    fun resetToWorldStart(viewportAspectRatio: Float = ExplorationEngine.DEFAULT_ASPECT_RATIO): ExplorationState {
        sceneMemories.clear()
        visitedSceneIds.clear()
        val startScene = world.startScene
        val startEntry = world.startEntryPointId?.let { startScene.findEntryPoint(it) }
        val loaded = engine.loadScene(
            scene = startScene,
            spawnOverride = startEntry?.position,
            facingOverride = startEntry?.facing ?: Direction8.SOUTH,
            collectedIds = emptySet(),
            doorStates = emptyMap(),
            defeatedWorldEnemyIds = emptySet(),
            viewportAspectRatio = viewportAspectRatio
        )
        visitedSceneIds.add(startScene.sceneId)
        snapshotCurrentScene()
        return loaded
    }

    /**
     * Saves the departing scene's exact runtime state and loads the target scene at its
     * designated unique entry point while restoring any previously saved state for that scene.
     */
    fun transitionTo(
        targetSceneId: String,
        targetEntryPointId: String,
        viewportAspectRatio: Float = ExplorationEngine.DEFAULT_ASPECT_RATIO
    ): SceneTransitionResult {
        val targetScene = world.getScene(targetSceneId)
            ?: return SceneTransitionResult.InvalidDestination("Escenario destino inexistente: '$targetSceneId'")
        val entryPoint = targetScene.findEntryPoint(targetEntryPointId)
            ?: return SceneTransitionResult.InvalidDestination(
                "Punto de entrada inexistente '$targetEntryPointId' en escenario '$targetSceneId'"
            )

        val fromSceneId = currentSceneId
        snapshotCurrentScene()

        val targetMemory = sceneMemories[targetSceneId] ?: SceneRuntimeMemory(sceneId = targetSceneId)
        val loadedState = engine.loadScene(
            scene = targetScene,
            spawnOverride = entryPoint.position,
            facingOverride = entryPoint.facing,
            collectedIds = targetMemory.collectedInteractableIds,
            doorStates = targetMemory.doorOpenStates,
            defeatedWorldEnemyIds = targetMemory.defeatedWorldEnemyIds,
            viewportAspectRatio = viewportAspectRatio
        )
        visitedSceneIds.add(targetSceneId)
        snapshotCurrentScene()

        return SceneTransitionResult.Transitioned(
            fromSceneId = fromSceneId,
            toScene = targetScene,
            arrivalEntryPoint = entryPoint,
            state = loadedState
        )
    }

    /**
     * Restores the active scene, exact saved coordinates/facing, and every scene's independent
     * state from a persistent SavedExplorationRecord (with full backward compatibility for
     * pre-multi-scene save files).
     */
    fun restoreFromSaveRecord(
        record: SavedExplorationRecord,
        viewportAspectRatio: Float = ExplorationEngine.DEFAULT_ASPECT_RATIO
    ): ExplorationState {
        sceneMemories.clear()
        visitedSceneIds.clear()
        visitedSceneIds.addAll(record.visitedRoomIds.filter { it in world.scenes })

        // Restore per-scene persisted states
        record.sceneStates.forEach { (sceneId, saved) ->
            if (sceneId in world.scenes) {
                sceneMemories[sceneId] = SceneRuntimeMemory(
                    sceneId = sceneId,
                    collectedInteractableIds = saved.collectedInteractableIds,
                    doorOpenStates = saved.doorStates,
                    defeatedWorldEnemyIds = saved.defeatedWorldEnemyIds
                )
            }
        }

        val targetSceneId = record.currentZoneId?.takeIf { it in world.scenes } ?: world.startSceneId
        val targetScene = world.getScene(targetSceneId) ?: world.startScene

        // Backward-compatible fallback if an older save stored flat arrays without sceneStates
        val activeMemory = sceneMemories[targetSceneId] ?: SceneRuntimeMemory(
            sceneId = targetSceneId,
            collectedInteractableIds = record.openedContainerIds,
            doorOpenStates = record.doorStates,
            defeatedWorldEnemyIds = record.defeatedWorldEnemyIds
        )

        val restoredFacing = Direction8.fromId(record.playerFacing) ?: Direction8.SOUTH
        val loaded = if (record.playerPosX != null && record.playerPosY != null) {
            engine.loadScene(
                scene = targetScene,
                spawnOverride = null,
                facingOverride = restoredFacing,
                collectedIds = activeMemory.collectedInteractableIds,
                doorStates = activeMemory.doorOpenStates,
                defeatedWorldEnemyIds = activeMemory.defeatedWorldEnemyIds,
                viewportAspectRatio = viewportAspectRatio
            )
            engine.restorePosition(
                x = record.playerPosX,
                y = record.playerPosY,
                facing = restoredFacing,
                collectedIds = activeMemory.collectedInteractableIds,
                doorStates = activeMemory.doorOpenStates,
                defeatedWorldEnemyIds = activeMemory.defeatedWorldEnemyIds,
                viewportAspectRatio = viewportAspectRatio
            )
            engine.state
        } else {
            val startEntry = if (targetScene.sceneId == world.startSceneId) {
                world.startEntryPointId?.let { targetScene.findEntryPoint(it) }
            } else {
                null
            }
            engine.loadScene(
                scene = targetScene,
                spawnOverride = startEntry?.position,
                facingOverride = startEntry?.facing ?: restoredFacing,
                collectedIds = activeMemory.collectedInteractableIds,
                doorStates = activeMemory.doorOpenStates,
                defeatedWorldEnemyIds = activeMemory.defeatedWorldEnemyIds,
                viewportAspectRatio = viewportAspectRatio
            )
        }

        visitedSceneIds.add(targetScene.sceneId)
        snapshotCurrentScene()
        return loaded
    }

    /**
     * Writes the active scene, exact player coordinates, visited scenes, and every scene's
     * independent state into SavedExplorationRecord while keeping flat fields aligned for
     * compatibility with single-scene callers.
     */
    fun applyToSaveRecord(prev: SavedExplorationRecord): SavedExplorationRecord {
        val currentMem = snapshotCurrentScene()
        val expState = engine.state
        val savedSceneMap = sceneMemories.mapValues { (_, mem) ->
            SavedSceneWorldState(
                collectedInteractableIds = mem.collectedInteractableIds,
                doorStates = mem.doorOpenStates,
                defeatedWorldEnemyIds = mem.defeatedWorldEnemyIds
            )
        }
        return prev.copy(
            currentZoneId = expState.scene.sceneId,
            playerPosX = expState.playerPosition.x,
            playerPosY = expState.playerPosition.y,
            playerFacing = expState.facing.name,
            visitedRoomIds = prev.visitedRoomIds + visitedSceneIds,
            openedContainerIds = currentMem.collectedInteractableIds,
            doorStates = currentMem.doorOpenStates,
            defeatedWorldEnemyIds = currentMem.defeatedWorldEnemyIds,
            sceneStates = savedSceneMap
        )
    }
}
