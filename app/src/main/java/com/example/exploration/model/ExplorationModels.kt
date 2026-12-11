package com.example.exploration.model

import com.example.combat.model.EnemyArchetype
import com.example.combat.model.HealingItemType
import com.example.combat.model.WeaponId
import com.example.investigation.model.UnlockCondition
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Immutable 2D vector in frame-rate-independent world coordinate units (tiles).
 */
data class Vec2(
    val x: Float,
    val y: Float
) {
    val length: Float get() = hypot(x, y)

    operator fun plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)
    operator fun times(scalar: Float): Vec2 = Vec2(x * scalar, y * scalar)

    companion object {
        val ZERO = Vec2(0f, 0f)
    }
}

/**
 * Axis-aligned bounding rectangle in world coordinate units.
 */
data class WorldRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
) {
    val left: Float get() = x
    val top: Float get() = y
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val centerX: Float get() = x + width * 0.5f
    val centerY: Float get() = y + height * 0.5f

    fun overlaps(other: WorldRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top

    companion object {
        fun fromCenter(cx: Float, cy: Float, halfW: Float, halfH: Float): WorldRect =
            WorldRect(
                x = cx - halfW,
                y = cy - halfH,
                width = halfW * 2f,
                height = halfH * 2f
            )
    }
}

/**
 * Eight cardinal and diagonal movement/facing directions with normalized unit vectors.
 */
enum class Direction8(
    val unitX: Float,
    val unitY: Float,
    val shortLabel: String
) {
    NORTH(0f, -1f, "N"),
    NORTH_EAST(INV_SQRT2, -INV_SQRT2, "NE"),
    EAST(1f, 0f, "E"),
    SOUTH_EAST(INV_SQRT2, INV_SQRT2, "SE"),
    SOUTH(0f, 1f, "S"),
    SOUTH_WEST(-INV_SQRT2, INV_SQRT2, "SO"),
    WEST(-1f, 0f, "O"),
    NORTH_WEST(-INV_SQRT2, -INV_SQRT2, "NO");

    val unitVector: Vec2 get() = Vec2(unitX, unitY)

    companion object {
        fun fromId(id: String?): Direction8? =
            if (id == null) null else entries.firstOrNull { it.name.equals(id, ignoreCase = true) }

        /**
         * Quantizes an analog 2D stick vector into one of the 8 discrete directions,
         * or returns null if inside the radial deadzone.
         */
        fun fromVector(x: Float, y: Float, deadzone: Float = 0.15f): Direction8? {
            val mag = hypot(x, y)
            if (mag < deadzone) return null
            // Screen/world coordinates: +X right (EAST), +Y down (SOUTH)
            val angleDeg = Math.toDegrees(atan2(y.toDouble(), x.toDouble())).let {
                if (it < 0.0) it + 360.0 else it
            }
            val sector = (((angleDeg + 22.5) % 360.0) / 45.0).toInt()
            return when (sector) {
                0 -> EAST
                1 -> SOUTH_EAST
                2 -> SOUTH
                3 -> SOUTH_WEST
                4 -> WEST
                5 -> NORTH_WEST
                6 -> NORTH
                else -> NORTH_EAST
            }
        }
    }
}

private const val INV_SQRT2 = 0.70710677f

enum class ObstacleKind {
    WALL,
    OBSTACLE;

    companion object {
        fun fromId(id: String?): ObstacleKind =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: OBSTACLE
    }
}

data class SceneObstacle(
    val id: String,
    val kind: ObstacleKind,
    val rect: WorldRect
)

enum class InteractableType {
    DOOR,
    AMMO_BOX,
    JOKER_BOX,
    MEDICAL_SUPPLY,
    WEAPON_PICKUP,
    INSPECT_POINT,
    EVIDENCE_PICKUP,
    KEY_PICKUP,
    PUZZLE_TERMINAL,
    SCENE_TRANSITION;

    companion object {
        fun fromId(id: String?): InteractableType? =
            if (id == null) null else entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

/**
 * External JSON-defined interactive world object with globally unique ID.
 */
data class SceneInteractable(
    val id: String,
    val type: InteractableType,
    val label: String,
    val rect: WorldRect,
    val interactionRadius: Float = 1.3f,
    val startsOpen: Boolean = false,
    val blocksWhenClosed: Boolean = true,
    val weaponId: WeaponId? = null,
    val ammoCount: Int = 0,
    val healingItemType: HealingItemType? = null,
    val quantity: Int = 1,
    val inspectionId: String? = null,
    val evidenceId: String? = null,
    val keyId: String? = null,
    val puzzleId: String? = null,
    val requiredKeyId: String? = null,
    val unlockCondition: UnlockCondition? = null,
    val lockHint: String? = null,
    val targetSceneId: String? = null,
    val targetEntryPointId: String? = null,
    val transitionCategory: TransitionCategory? = null
)

data class NearbyInteractable(
    val interactable: SceneInteractable,
    val distance: Float,
    val actionLabel: String,
    val isDoorOpen: Boolean = false
)

enum class EnemyAiBehaviorState {
    PATROL,
    ALERT,
    CHASE,
    RETURN
}

/**
 * External JSON-defined enemy placement and behavior profile for top-down exploration.
 */
data class SceneEnemySpawn(
    val id: String,
    val combatEnemyId: String,
    val archetype: EnemyArchetype,
    val label: String,
    val spawnPosition: Vec2,
    val patrolWaypoints: List<Vec2>,
    val patrolSpeed: Float,
    val chaseSpeed: Float,
    val detectionRadius: Float,
    val loseSightRadius: Float,
    val alertDurationSec: Float = 0.32f,
    val patrolPauseSec: Float = 0.45f,
    val colliderHalfWidth: Float = 0.35f,
    val colliderHalfHeight: Float = 0.35f,
    val contactRadius: Float = 0.74f
)

/**
 * Runtime simulation state for an enemy roaming the top-down exploration stage.
 */
data class ExplorationEnemyRuntime(
    val config: SceneEnemySpawn,
    val position: Vec2,
    val velocity: Vec2 = Vec2.ZERO,
    val facing: Direction8 = Direction8.SOUTH,
    val aiState: EnemyAiBehaviorState = EnemyAiBehaviorState.PATROL,
    val waypointIndex: Int = 0,
    val stateTimerSec: Float = 0f,
    val stuckTimerSec: Float = 0f,
    val lastKnownPlayerPos: Vec2? = null,
    val animation: CharacterAnimationState = CharacterAnimationState(),
    val isDefeated: Boolean = false
) {
    val collider: WorldRect
        get() = WorldRect.fromCenter(
            cx = position.x,
            cy = position.y,
            halfW = config.colliderHalfWidth,
            halfH = config.colliderHalfHeight
        )
}

data class ExplorationSceneConfig(
    val sceneId: String,
    val displayName: String,
    val worldWidth: Float,
    val worldHeight: Float,
    val tileSizeWorld: Float = 1.0f,
    val spawnPosition: Vec2,
    val playerSpeedUnitsPerSec: Float = 4.8f,
    val playerColliderHalfWidth: Float = 0.34f,
    val playerColliderHalfHeight: Float = 0.34f,
    val cameraFollowSpeed: Float = 8.5f,
    val cameraVisibleTilesY: Float = 9.5f,
    val obstacles: List<SceneObstacle>,
    val interactables: List<SceneInteractable> = emptyList(),
    val enemies: List<SceneEnemySpawn> = emptyList(),
    val sectorId: String = "sector_default",
    val floorLevel: Int = 1,
    val floorLabel: String = "P1",
    val entryPoints: List<SceneEntryPoint> = emptyList()
) {
    fun findEntryPoint(entryPointId: String): SceneEntryPoint? =
        entryPoints.firstOrNull { it.id == entryPointId }
}

enum class MovementAnimMode {
    IDLE,
    START_WALK,
    WALK,
    STOP_WALK,
    TURN
}

/**
 * Pure simulation animation state separated from sprite/canvas drawing.
 * Frame cadence is artistically controlled per locomotion phase while the
 * simulation runs independently at 60 FPS.
 */
data class CharacterAnimationState(
    val mode: MovementAnimMode = MovementAnimMode.IDLE,
    val direction: Direction8 = Direction8.SOUTH,
    val frameIndex: Int = 0,
    val frameElapsedSec: Float = 0f,
    val previousDirection: Direction8 = direction,
    val frameTravel: Vec2 = Vec2(0f, 0f),
    val gaitThrottle: Float = 1f
)

data class CollisionFlags(
    val hitX: Boolean = false,
    val hitY: Boolean = false
) {
    val any: Boolean get() = hitX || hitY
}

data class ExplorationState(
    val scene: ExplorationSceneConfig,
    val playerPosition: Vec2,
    val playerVelocity: Vec2 = Vec2.ZERO,
    val inputVector: Vec2 = Vec2.ZERO,
    val facing: Direction8 = Direction8.SOUTH,
    val animation: CharacterAnimationState = CharacterAnimationState(),
    val cameraCenter: Vec2 = playerPosition,
    val lastCollision: CollisionFlags = CollisionFlags(),
    val collectedInteractableIds: Set<String> = emptySet(),
    val doorOpenStates: Map<String, Boolean> = emptyMap(),
    val nearbyInteractable: NearbyInteractable? = null,
    val enemies: List<ExplorationEnemyRuntime> = emptyList(),
    val defeatedWorldEnemyIds: Set<String> = emptySet(),
    val pendingEncounterEnemy: ExplorationEnemyRuntime? = null,
    val isFlashlightOn: Boolean = true,
    val flashlightIntensity: Float = 1f
) {
    val playerCollider: WorldRect
        get() = WorldRect.fromCenter(
            cx = playerPosition.x,
            cy = playerPosition.y,
            halfW = scene.playerColliderHalfWidth,
            halfH = scene.playerColliderHalfHeight
        )

    val activeEnemies: List<ExplorationEnemyRuntime>
        get() = enemies.filterNot { it.isDefeated || it.config.id in defeatedWorldEnemyIds }

    val isAnyEnemyChasing: Boolean
        get() = activeEnemies.any {
            it.aiState == EnemyAiBehaviorState.CHASE || it.aiState == EnemyAiBehaviorState.ALERT
        }

    fun isDoorOpen(doorId: String): Boolean {
        val explicit = doorOpenStates[doorId]
        if (explicit != null) return explicit
        return scene.interactables.firstOrNull { it.id == doorId }?.startsOpen ?: false
    }

    fun isInteractableCollected(interactableId: String): Boolean =
        interactableId in collectedInteractableIds

    fun isWorldEnemyDefeated(worldEnemyId: String): Boolean =
        worldEnemyId in defeatedWorldEnemyIds
}
