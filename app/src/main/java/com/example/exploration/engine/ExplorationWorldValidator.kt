package com.example.exploration.engine

import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.ExplorationWorldBundle
import com.example.exploration.model.InteractableType
import com.example.exploration.model.WorldRect
import com.example.exploration.model.WorldValidationIssue
import com.example.exploration.model.WorldValidationResult
import com.example.exploration.model.WorldValidationSeverity

/**
 * Validates cross-scene references and structural integrity of an interconnected
 * ExplorationWorldBundle (missing scenes, missing entry points, duplicate IDs,
 * out-of-bounds or wall-blocked entry points, invalid portal targets).
 */
object ExplorationWorldValidator {

    fun validate(world: ExplorationWorldBundle): WorldValidationResult {
        val issues = mutableListOf<WorldValidationIssue>()

        if (world.worldId.isBlank()) {
            issues += WorldValidationIssue(
                code = "EMPTY_WORLD_ID",
                sceneId = null,
                elementId = null,
                message = "El identificador worldId está vacío"
            )
        }

        if (world.scenes.isEmpty()) {
            issues += WorldValidationIssue(
                code = "EMPTY_WORLD",
                sceneId = null,
                elementId = null,
                message = "El mundo no contiene escenarios cargados"
            )
            return WorldValidationResult(issues)
        }

        val startScene = world.scenes[world.startSceneId]
        if (startScene == null) {
            issues += WorldValidationIssue(
                code = "MISSING_START_SCENE",
                sceneId = world.startSceneId,
                elementId = null,
                message = "El escenario inicial '${world.startSceneId}' no existe en el manifiesto"
            )
        } else if (world.startEntryPointId != null && startScene.findEntryPoint(world.startEntryPointId) == null) {
            issues += WorldValidationIssue(
                code = "MISSING_START_ENTRY_POINT",
                sceneId = startScene.sceneId,
                elementId = world.startEntryPointId,
                message = "El punto de entrada inicial '${world.startEntryPointId}' no existe en '${startScene.sceneId}'"
            )
        }

        world.scenes.forEach { (mapKey, scene) ->
            if (mapKey != scene.sceneId) {
                issues += WorldValidationIssue(
                    code = "SCENE_KEY_MISMATCH",
                    sceneId = scene.sceneId,
                    elementId = mapKey,
                    message = "Clave de registro '$mapKey' difiere de sceneId '${scene.sceneId}'"
                )
            }
            validateScene(scene, world, issues)
        }

        return WorldValidationResult(issues)
    }

    private fun validateScene(
        scene: ExplorationSceneConfig,
        world: ExplorationWorldBundle,
        issues: MutableList<WorldValidationIssue>
    ) {
        if (scene.sceneId.isBlank()) {
            issues += WorldValidationIssue(
                code = "EMPTY_SCENE_ID",
                sceneId = scene.sceneId,
                elementId = null,
                message = "Escenario con sceneId vacío"
            )
        }

        // Validate unique entry point IDs and walkable placement
        val seenEntries = HashSet<String>()
        scene.entryPoints.forEach { entry ->
            if (entry.id.isBlank()) {
                issues += WorldValidationIssue(
                    code = "EMPTY_ENTRY_POINT_ID",
                    sceneId = scene.sceneId,
                    elementId = entry.id,
                    message = "Punto de entrada con ID vacío en '${scene.sceneId}'"
                )
            } else if (!seenEntries.add(entry.id)) {
                issues += WorldValidationIssue(
                    code = "DUPLICATE_ENTRY_POINT_ID",
                    sceneId = scene.sceneId,
                    elementId = entry.id,
                    message = "Punto de entrada duplicado '${entry.id}' en '${scene.sceneId}'"
                )
            }

            if (!isPointClearOfStaticObstacles(scene, entry.position.x, entry.position.y)) {
                issues += WorldValidationIssue(
                    code = "BLOCKED_ENTRY_POINT",
                    sceneId = scene.sceneId,
                    elementId = entry.id,
                    message = "El punto de entrada '${entry.id}' (${entry.position.x}, ${entry.position.y}) está fuera de límites o superpuesto a un obstáculo en '${scene.sceneId}'"
                )
            }
        }

        // Validate unique interactable IDs & cross-scene transition references
        val seenInteractables = HashSet<String>()
        scene.interactables.forEach { item ->
            if (item.id.isBlank()) {
                issues += WorldValidationIssue(
                    code = "EMPTY_INTERACTABLE_ID",
                    sceneId = scene.sceneId,
                    elementId = item.id,
                    message = "Interactuable con ID vacío en '${scene.sceneId}'"
                )
            } else if (!seenInteractables.add(item.id)) {
                issues += WorldValidationIssue(
                    code = "DUPLICATE_INTERACTABLE_ID",
                    sceneId = scene.sceneId,
                    elementId = item.id,
                    message = "Interactuable duplicado '${item.id}' en '${scene.sceneId}'"
                )
            }

            if (item.type == InteractableType.SCENE_TRANSITION) {
                val targetSceneId = item.targetSceneId?.trim()
                val targetEntryId = item.targetEntryPointId?.trim()

                if (targetSceneId.isNullOrEmpty()) {
                    issues += WorldValidationIssue(
                        code = "MISSING_TARGET_SCENE_ID",
                        sceneId = scene.sceneId,
                        elementId = item.id,
                        message = "Salida '${item.id}' no define targetSceneId"
                    )
                    return@forEach
                }

                if (targetEntryId.isNullOrEmpty()) {
                    issues += WorldValidationIssue(
                        code = "MISSING_TARGET_ENTRY_ID",
                        sceneId = scene.sceneId,
                        elementId = item.id,
                        message = "Salida '${item.id}' no define targetEntryPointId"
                    )
                    return@forEach
                }

                val targetScene = world.scenes[targetSceneId]
                if (targetScene == null) {
                    issues += WorldValidationIssue(
                        code = "UNKNOWN_TARGET_SCENE",
                        sceneId = scene.sceneId,
                        elementId = item.id,
                        message = "Salida '${item.id}' apunta a un escenario inexistente '$targetSceneId'"
                    )
                    return@forEach
                }

                if (targetScene.findEntryPoint(targetEntryId) == null) {
                    issues += WorldValidationIssue(
                        code = "UNKNOWN_TARGET_ENTRY_POINT",
                        sceneId = scene.sceneId,
                        elementId = item.id,
                        message = "Salida '${item.id}' apunta al punto de entrada inexistente '$targetEntryId' en '$targetSceneId'"
                    )
                }

                if (targetSceneId == scene.sceneId) {
                    issues += WorldValidationIssue(
                        code = "SELF_SCENE_TRANSITION",
                        sceneId = scene.sceneId,
                        elementId = item.id,
                        message = "Salida '${item.id}' apunta al mismo escenario '${scene.sceneId}'",
                        severity = WorldValidationSeverity.WARNING
                    )
                }
            }
        }

        // Validate unique enemy IDs inside scene
        val seenEnemies = HashSet<String>()
        scene.enemies.forEach { enemy ->
            if (!seenEnemies.add(enemy.id)) {
                issues += WorldValidationIssue(
                    code = "DUPLICATE_ENEMY_ID",
                    sceneId = scene.sceneId,
                    elementId = enemy.id,
                    message = "Enemigo duplicado '${enemy.id}' en '${scene.sceneId}'"
                )
            }
        }
    }

    private fun isPointClearOfStaticObstacles(
        scene: ExplorationSceneConfig,
        x: Float,
        y: Float
    ): Boolean {
        if (!x.isFinite() || !y.isFinite()) return false
        val hw = scene.playerColliderHalfWidth
        val hh = scene.playerColliderHalfHeight
        if (x < hw || x > scene.worldWidth - hw) return false
        if (y < hh || y > scene.worldHeight - hh) return false
        val box = WorldRect.fromCenter(x, y, hw, hh)
        return scene.obstacles.none { it.rect.overlaps(box) }
    }
}
