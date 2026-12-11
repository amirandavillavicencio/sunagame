package com.example.exploration.model

/**
 * Classifies an interconnected exit/portal between rooms, sectors, or floors.
 */
enum class TransitionCategory(val labelEs: String, val actionLabelEs: String) {
    ROOM("HABITACIÓN", "CRUZAR ACCESO"),
    SECTOR("SECTOR", "CAMBIAR DE SECTOR"),
    FLOOR("PISO", "CAMBIAR DE PISO");

    companion object {
        fun fromId(id: String?): TransitionCategory =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: ROOM
    }
}

/**
 * Named arrival point inside a scene where Suna spawns after transitioning from another scene.
 */
data class SceneEntryPoint(
    val id: String,
    val position: Vec2,
    val facing: Direction8 = Direction8.SOUTH,
    val label: String = id
)

/**
 * Manifest reference for one externally configured scene and its optional satellite JSON layers.
 */
data class WorldManifestSceneEntry(
    val sceneId: String,
    val scenePath: String,
    val interactablesPath: String? = null,
    val enemiesPath: String? = null,
    val investigationNodesPath: String? = null,
    val transitionsPath: String? = null
)

/**
 * Top-level external JSON manifest describing all interconnected exploration scenes.
 */
data class WorldManifest(
    val worldId: String,
    val startSceneId: String,
    val startEntryPointId: String? = null,
    val scenes: List<WorldManifestSceneEntry>
)

/**
 * Loaded, ready-to-validate graph of all interconnected exploration scenes.
 */
data class ExplorationWorldBundle(
    val worldId: String,
    val startSceneId: String,
    val startEntryPointId: String? = null,
    val scenes: Map<String, ExplorationSceneConfig>
) {
    fun getScene(sceneId: String): ExplorationSceneConfig? = scenes[sceneId]

    val startScene: ExplorationSceneConfig
        get() = scenes[startSceneId] ?: scenes.values.first()
}

/**
 * Independent persisted runtime state for a single scene (enemies, pickups, doors).
 */
data class SceneRuntimeMemory(
    val sceneId: String,
    val collectedInteractableIds: Set<String> = emptySet(),
    val doorOpenStates: Map<String, Boolean> = emptyMap(),
    val defeatedWorldEnemyIds: Set<String> = emptySet()
)

enum class WorldValidationSeverity {
    ERROR,
    WARNING
}

data class WorldValidationIssue(
    val code: String,
    val sceneId: String?,
    val elementId: String?,
    val message: String,
    val severity: WorldValidationSeverity = WorldValidationSeverity.ERROR
)

data class WorldValidationResult(
    val issues: List<WorldValidationIssue>
) {
    val isValid: Boolean
        get() = issues.none { it.severity == WorldValidationSeverity.ERROR }

    val errors: List<WorldValidationIssue>
        get() = issues.filter { it.severity == WorldValidationSeverity.ERROR }
}
