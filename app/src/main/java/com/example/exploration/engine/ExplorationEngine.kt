package com.example.exploration.engine

import com.example.exploration.model.CharacterAnimationState
import com.example.exploration.model.CollisionFlags
import com.example.exploration.model.Direction8
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.ExplorationState
import com.example.exploration.model.InteractableType
import com.example.exploration.model.MovementAnimMode
import com.example.exploration.model.NearbyInteractable
import com.example.exploration.model.SceneInteractable
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldRect
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

sealed class DoorToggleResult {
    data class Toggled(val door: SceneInteractable, val isNowOpen: Boolean) : DoorToggleResult()
    data class BlockedByPlayer(val door: SceneInteractable) : DoorToggleResult()
    data class BlockedByEnemy(val door: SceneInteractable) : DoorToggleResult()
    data object NotFound : DoorToggleResult()
}

/**
 * Pure Kotlin frame-rate-independent 2D top-down exploration simulation engine.
 * Handles 8-directional movement, static & dynamic (door) AABB collisions,
 * directional walk/idle animations, smooth clamped camera tracking, and
 * contextual proximity detection for interactive world objects.
 */
class ExplorationEngine(
    initialScene: ExplorationSceneConfig
) {
    private var currentState: ExplorationState = buildInitialState(initialScene)

    val state: ExplorationState get() = currentState

    fun loadScene(
        scene: ExplorationSceneConfig,
        spawnOverride: Vec2? = null,
        facingOverride: Direction8 = Direction8.SOUTH,
        collectedIds: Set<String> = emptySet(),
        doorStates: Map<String, Boolean> = emptyMap(),
        defeatedWorldEnemyIds: Set<String> = emptySet(),
        viewportAspectRatio: Float = DEFAULT_ASPECT_RATIO
    ): ExplorationState {
        val mergedDoors = defaultDoorStates(scene) + doorStates
        val candidate = spawnOverride ?: scene.spawnPosition
        val safePos = if (isPositionWalkable(scene, candidate, mergedDoors)) candidate else scene.spawnPosition
        val snappedCamera = clampCameraCenter(scene, safePos, viewportAspectRatio)
        val nearby = findNearbyInteractable(scene, safePos, facingOverride, collectedIds, mergedDoors)
        val initialEnemies = ExplorationEnemyAi.createInitialEnemies(scene, defeatedWorldEnemyIds)
        currentState = ExplorationState(
            scene = scene,
            playerPosition = safePos,
            playerVelocity = Vec2.ZERO,
            inputVector = Vec2.ZERO,
            facing = facingOverride,
            animation = CharacterAnimationState(
                mode = MovementAnimMode.IDLE,
                direction = facingOverride,
                frameIndex = 0,
                frameElapsedSec = 0f
            ),
            cameraCenter = snappedCamera,
            lastCollision = CollisionFlags(),
            collectedInteractableIds = collectedIds,
            doorOpenStates = mergedDoors,
            nearbyInteractable = nearby,
            enemies = initialEnemies,
            defeatedWorldEnemyIds = defeatedWorldEnemyIds,
            pendingEncounterEnemy = null
        )
        return currentState
    }

    fun resetToSpawn(viewportAspectRatio: Float = DEFAULT_ASPECT_RATIO): ExplorationState =
        loadScene(
            scene = currentState.scene,
            spawnOverride = null,
            facingOverride = Direction8.SOUTH,
            collectedIds = emptySet(),
            doorStates = emptyMap(),
            defeatedWorldEnemyIds = emptySet(),
            viewportAspectRatio = viewportAspectRatio
        )

    /**
     * Restores exact saved world coordinates, facing direction, collected object IDs,
     * door open/closed states, and permanently defeated world enemies without resetting scene config.
     */
    fun restorePosition(
        x: Float,
        y: Float,
        facing: Direction8 = Direction8.SOUTH,
        collectedIds: Set<String> = currentState.collectedInteractableIds,
        doorStates: Map<String, Boolean> = currentState.doorOpenStates,
        defeatedWorldEnemyIds: Set<String> = currentState.defeatedWorldEnemyIds,
        viewportAspectRatio: Float = DEFAULT_ASPECT_RATIO
    ): Boolean {
        val mergedDoors = defaultDoorStates(currentState.scene) + doorStates
        val candidate = Vec2(x, y)
        val valid = x.isFinite() && y.isFinite() && isPositionWalkable(currentState.scene, candidate, mergedDoors)
        loadScene(
            scene = currentState.scene,
            spawnOverride = if (valid) candidate else null,
            facingOverride = facing,
            collectedIds = collectedIds,
            doorStates = mergedDoors,
            defeatedWorldEnemyIds = defeatedWorldEnemyIds,
            viewportAspectRatio = viewportAspectRatio
        )
        return valid
    }

    /**
     * Synchronizes persistent world object states (collected pickups, open/closed doors,
     * and permanently defeated enemies) without moving Suna's current position.
     */
    fun restoreWorldObjects(
        collectedIds: Set<String>,
        doorStates: Map<String, Boolean>,
        defeatedWorldEnemyIds: Set<String> = currentState.defeatedWorldEnemyIds
    ): ExplorationState {
        val mergedDoors = defaultDoorStates(currentState.scene) + doorStates
        val mergedDefeated = currentState.defeatedWorldEnemyIds + defeatedWorldEnemyIds
        val nearby = findNearbyInteractable(
            scene = currentState.scene,
            pos = currentState.playerPosition,
            facing = currentState.facing,
            collectedIds = collectedIds,
            doorStates = mergedDoors
        )
        val updatedEnemies = currentState.enemies.map { enemy ->
            if (enemy.config.id in mergedDefeated) {
                enemy.copy(isDefeated = true, velocity = Vec2.ZERO)
            } else {
                enemy
            }
        }
        val clearedPending = currentState.pendingEncounterEnemy?.takeUnless {
            it.config.id in mergedDefeated
        }
        currentState = currentState.copy(
            collectedInteractableIds = collectedIds,
            doorOpenStates = mergedDoors,
            nearbyInteractable = nearby,
            enemies = updatedEnemies,
            defeatedWorldEnemyIds = mergedDefeated,
            pendingEncounterEnemy = clearedPending
        )
        return currentState
    }

    /**
     * Permanently removes a defeated creature from the exploration stage while preserving
     * Suna's exact position and clearing the pending encounter lock.
     */
    fun markWorldEnemyDefeated(worldEnemyId: String): ExplorationState {
        val updatedDefeated = currentState.defeatedWorldEnemyIds + worldEnemyId
        val updatedEnemies = currentState.enemies.map { enemy ->
            if (enemy.config.id == worldEnemyId) {
                enemy.copy(isDefeated = true, velocity = Vec2.ZERO)
            } else {
                enemy
            }
        }
        currentState = currentState.copy(
            enemies = updatedEnemies,
            defeatedWorldEnemyIds = updatedDefeated,
            pendingEncounterEnemy = null
        )
        return currentState
    }

    fun clearPendingEncounter(): ExplorationState {
        currentState = currentState.copy(pendingEncounterEnemy = null)
        return currentState
    }

    /**
     * Manually toggles Suna's handheld flashlight ON or OFF without batteries or cooldown bars.
     * Directly impacts exploration lighting and enemy visual detection range.
     */
    fun toggleFlashlight(): ExplorationState {
        val nextOn = !currentState.isFlashlightOn
        currentState = currentState.copy(
            isFlashlightOn = nextOn,
            flashlightIntensity = if (nextOn) max(currentState.flashlightIntensity, 0.25f) else min(currentState.flashlightIntensity, 0.75f)
        )
        return currentState
    }

    fun setFlashlightOn(enabled: Boolean): ExplorationState {
        currentState = currentState.copy(
            isFlashlightOn = enabled,
            flashlightIntensity = if (enabled) 1f else 0f
        )
        return currentState
    }

    /**
     * Opens or closes a door interactable, updating dynamic world collisions immediately.
     * Prevents closing a door while Suna's or a living enemy's collider overlaps the doorway.
     */
    fun toggleDoor(doorId: String): DoorToggleResult {
        val door = currentState.scene.interactables.firstOrNull {
            it.id == doorId && it.type == InteractableType.DOOR
        } ?: return DoorToggleResult.NotFound

        val currentlyOpen = currentState.isDoorOpen(doorId)
        if (currentlyOpen && door.blocksWhenClosed) {
            if (currentState.playerCollider.overlaps(door.rect)) {
                return DoorToggleResult.BlockedByPlayer(door)
            }
            if (currentState.activeEnemies.any { it.collider.overlaps(door.rect) }) {
                return DoorToggleResult.BlockedByEnemy(door)
            }
        }

        val nowOpen = !currentlyOpen
        val updatedDoors = currentState.doorOpenStates.toMutableMap().apply {
            put(doorId, nowOpen)
        }
        val nearby = findNearbyInteractable(
            scene = currentState.scene,
            pos = currentState.playerPosition,
            facing = currentState.facing,
            collectedIds = currentState.collectedInteractableIds,
            doorStates = updatedDoors
        )
        currentState = currentState.copy(
            doorOpenStates = updatedDoors,
            nearbyInteractable = nearby
        )
        return DoorToggleResult.Toggled(door = door, isNowOpen = nowOpen)
    }

    /**
     * Permanently marks a collectible interactable ID as consumed so it disappears
     * from the world and can never be picked up twice.
     */
    fun markInteractableCollected(interactableId: String): Boolean {
        val target = currentState.scene.interactables.firstOrNull { it.id == interactableId }
            ?: return false
        if (target.type == InteractableType.DOOR ||
            target.type == InteractableType.INSPECT_POINT ||
            target.type == InteractableType.PUZZLE_TERMINAL ||
            target.type == InteractableType.SCENE_TRANSITION
        ) {
            return false
        }
        if (interactableId in currentState.collectedInteractableIds) return false

        val updatedCollected = currentState.collectedInteractableIds + interactableId
        val nearby = findNearbyInteractable(
            scene = currentState.scene,
            pos = currentState.playerPosition,
            facing = currentState.facing,
            collectedIds = updatedCollected,
            doorStates = currentState.doorOpenStates
        )
        currentState = currentState.copy(
            collectedInteractableIds = updatedCollected,
            nearbyInteractable = nearby
        )
        return true
    }

    /**
     * Advances movement, static + dynamic door AABB collision resolution, directional
     * animation, smooth top-down camera tracking, and nearby interactable detection.
     */
    fun step(
        rawInputX: Float,
        rawInputY: Float,
        deltaTimeSeconds: Float,
        viewportAspectRatio: Float = DEFAULT_ASPECT_RATIO
    ): ExplorationState {
        if (currentState.pendingEncounterEnemy != null) return currentState
        val dt = deltaTimeSeconds.coerceIn(0f, MAX_FRAME_DT_SEC)
        if (dt <= 0f) return currentState

        val scene = currentState.scene
        val clampedInput = clampToUnitCircle(rawInputX, rawInputY)
        val inputDir = Direction8.fromVector(clampedInput.x, clampedInput.y, INPUT_DEADZONE)
        val throttleScale = if (inputDir != null) {
            val mag = clampedInput.length.coerceIn(INPUT_DEADZONE, 1f)
            val normalizedThrottle = ((mag - INPUT_DEADZONE) / (1f - INPUT_DEADZONE)).coerceIn(0f, 1f)
            MIN_THROTTLE_SPEED_SCALE + (1f - MIN_THROTTLE_SPEED_SCALE) * normalizedThrottle
        } else {
            0f
        }

        val activeBlockers = collectActiveBlockingRects(scene, currentState.doorOpenStates)

        val substeps = max(1, ceil(dt / MAX_SUBSTEP_SEC).toInt())
        val subDt = dt / substeps.toFloat()

        var posX = currentState.playerPosition.x
        var posY = currentState.playerPosition.y
        var hitXAny = false
        var hitYAny = false
        var facing = currentState.facing
        var anim = currentState.animation
        var flashlightIntensity = currentState.flashlightIntensity
        val targetFlashlight = if (currentState.isFlashlightOn) 1f else 0f

        repeat(substeps) {
            // Smooth mechanical click fade for flashlight intensity (0.11s)
            val lampRate = subDt / FLASHLIGHT_TRANSITION_SEC
            flashlightIntensity = when {
                flashlightIntensity < targetFlashlight -> min(targetFlashlight, flashlightIntensity + lampRate)
                flashlightIntensity > targetFlashlight -> max(targetFlashlight, flashlightIntensity - lampRate)
                else -> targetFlashlight
            }

            // Advance rotoscoped 5-state locomotion machine at substep precision for 30/60/120 FPS parity
            val locoStep = advancePlayerLocomotion(
                prevAnim = anim,
                currentFacing = facing,
                inputDir = inputDir,
                dt = subDt
            )
            anim = locoStep.animation
            facing = locoStep.facing

            // Weighted footstep-coupled velocity (slow, cautious, grounded — eliminates float/ice-skate)
            val stepSpeedFactor = stepVelocityFactor(anim.mode, anim.frameIndex)
            val effectiveThrottle = when (anim.mode) {
                MovementAnimMode.STOP_WALK -> 0.85f
                MovementAnimMode.TURN -> if (inputDir != null) throttleScale else 0.45f
                else -> throttleScale
            }
            val desiredSpeed = scene.playerSpeedUnitsPerSec * CAUTIOUS_GAIT_SPEED_SCALE * effectiveThrottle * stepSpeedFactor
            val moveDir = if (anim.mode == MovementAnimMode.STOP_WALK) facing else (inputDir ?: facing)
            val vx = moveDir.unitX * desiredSpeed
            val vy = moveDir.unitY * desiredSpeed

            val resolved = integrateAndCollide(
                scene = scene,
                blockers = activeBlockers,
                startX = posX,
                startY = posY,
                vx = vx,
                vy = vy,
                dt = subDt
            )
            val subMoved = hypot(resolved.x - posX, resolved.y - posY)
            posX = resolved.x
            posY = resolved.y
            if (resolved.hitX) hitXAny = true
            if (resolved.hitY) hitYAny = true

            // If pushing squarely into a wall with zero displacement, drop into guarded IDLE rather than moonwalking
            if (inputDir != null && desiredSpeed > 0.1f && subMoved < MOVEMENT_EPSILON * 0.25f &&
                (anim.mode == MovementAnimMode.WALK || anim.mode == MovementAnimMode.START_WALK)
            ) {
                anim = CharacterAnimationState(
                    mode = MovementAnimMode.IDLE,
                    direction = facing,
                    frameIndex = 0,
                    frameElapsedSec = 0f,
                    previousDirection = facing
                )
            }
        }

        val actualVelocity = Vec2(
            (posX - currentState.playerPosition.x) / dt,
            (posY - currentState.playerPosition.y) / dt
        )

        val newPos = Vec2(posX, posY)
        val nextCamera = updateCamera(
            scene = scene,
            currentCamera = currentState.cameraCenter,
            playerPos = newPos,
            facing = facing,
            flashlightIntensity = flashlightIntensity,
            dt = dt,
            viewportAspectRatio = viewportAspectRatio
        )
        val nearby = findNearbyInteractable(
            scene = scene,
            pos = newPos,
            facing = facing,
            collectedIds = currentState.collectedInteractableIds,
            doorStates = currentState.doorOpenStates
        )

        val updatedEnemies = currentState.enemies.map { enemy ->
            ExplorationEnemyAi.stepEnemy(
                enemy = enemy,
                scene = scene,
                playerPos = newPos,
                blockers = activeBlockers,
                dt = dt,
                isFlashlightOn = currentState.isFlashlightOn,
                playerFacing = facing
            )
        }
        val playerBox = WorldRect.fromCenter(
            cx = newPos.x,
            cy = newPos.y,
            halfW = scene.playerColliderHalfWidth,
            halfH = scene.playerColliderHalfHeight
        )
        val contactEnemy = ExplorationEnemyAi.findContactEnemy(
            enemies = updatedEnemies,
            playerPos = newPos,
            playerCollider = playerBox,
            blockers = activeBlockers
        )

        currentState = currentState.copy(
            playerPosition = newPos,
            playerVelocity = actualVelocity,
            inputVector = clampedInput,
            facing = facing,
            animation = anim,
            cameraCenter = nextCamera,
            lastCollision = CollisionFlags(hitX = hitXAny, hitY = hitYAny),
            nearbyInteractable = nearby,
            enemies = updatedEnemies,
            pendingEncounterEnemy = contactEnemy,
            flashlightIntensity = flashlightIntensity
        )
        return currentState
    }

    fun snapCameraToPlayer(viewportAspectRatio: Float = DEFAULT_ASPECT_RATIO): ExplorationState {
        val snapped = clampCameraCenter(currentState.scene, currentState.playerPosition, viewportAspectRatio)
        currentState = currentState.copy(cameraCenter = snapped)
        return currentState
    }

    fun isPositionWalkable(
        scene: ExplorationSceneConfig,
        pos: Vec2,
        doorStates: Map<String, Boolean> = defaultDoorStates(scene)
    ): Boolean {
        val hw = scene.playerColliderHalfWidth
        val hh = scene.playerColliderHalfHeight
        if (pos.x < hw || pos.x > scene.worldWidth - hw) return false
        if (pos.y < hh || pos.y > scene.worldHeight - hh) return false
        val playerBox = WorldRect.fromCenter(pos.x, pos.y, hw, hh)
        val blockers = collectActiveBlockingRects(scene, doorStates)
        return blockers.none { it.overlaps(playerBox) }
    }

    private fun buildInitialState(scene: ExplorationSceneConfig): ExplorationState {
        val spawn = scene.spawnPosition
        val doors = defaultDoorStates(scene)
        val nearby = findNearbyInteractable(scene, spawn, Direction8.SOUTH, emptySet(), doors)
        val enemies = ExplorationEnemyAi.createInitialEnemies(scene, emptySet())
        return ExplorationState(
            scene = scene,
            playerPosition = spawn,
            playerVelocity = Vec2.ZERO,
            inputVector = Vec2.ZERO,
            facing = Direction8.SOUTH,
            animation = CharacterAnimationState(
                mode = MovementAnimMode.IDLE,
                direction = Direction8.SOUTH,
                frameIndex = 0,
                frameElapsedSec = 0f
            ),
            cameraCenter = clampCameraCenter(scene, spawn, DEFAULT_ASPECT_RATIO),
            lastCollision = CollisionFlags(),
            collectedInteractableIds = emptySet(),
            doorOpenStates = doors,
            nearbyInteractable = nearby,
            enemies = enemies,
            defeatedWorldEnemyIds = emptySet(),
            pendingEncounterEnemy = null
        )
    }

    private fun defaultDoorStates(scene: ExplorationSceneConfig): Map<String, Boolean> =
        scene.interactables
            .filter { it.type == InteractableType.DOOR }
            .associate { it.id to it.startsOpen }

    private fun collectActiveBlockingRects(
        scene: ExplorationSceneConfig,
        doorStates: Map<String, Boolean>
    ): List<WorldRect> {
        val rects = ArrayList<WorldRect>(scene.obstacles.size + 4)
        for (obs in scene.obstacles) {
            rects.add(obs.rect)
        }
        for (item in scene.interactables) {
            if (item.type == InteractableType.DOOR && item.blocksWhenClosed) {
                val isOpen = doorStates[item.id] ?: item.startsOpen
                if (!isOpen) {
                    rects.add(item.rect)
                }
            }
        }
        return rects
    }

    private fun findNearbyInteractable(
        scene: ExplorationSceneConfig,
        pos: Vec2,
        facing: Direction8,
        collectedIds: Set<String>,
        doorStates: Map<String, Boolean>
    ): NearbyInteractable? {
        var best: NearbyInteractable? = null
        var bestScore = Float.POSITIVE_INFINITY

        for (item in scene.interactables) {
            val isReusable = item.type == InteractableType.DOOR ||
                item.type == InteractableType.INSPECT_POINT ||
                item.type == InteractableType.PUZZLE_TERMINAL ||
                item.type == InteractableType.SCENE_TRANSITION
            if (!isReusable && item.id in collectedIds) continue

            val closestX = pos.x.coerceIn(item.rect.left, item.rect.right)
            val closestY = pos.y.coerceIn(item.rect.top, item.rect.bottom)
            val dist = hypot(pos.x - closestX, pos.y - closestY)
            if (dist > item.interactionRadius) continue

            // Gentle facing bias breaks ties in favor of the object Suna is facing
            val toCenterX = item.rect.centerX - pos.x
            val toCenterY = item.rect.centerY - pos.y
            val toCenterLen = hypot(toCenterX, toCenterY)
            val alignmentBonus = if (toCenterLen > 0.001f) {
                val dot = (toCenterX / toCenterLen) * facing.unitX + (toCenterY / toCenterLen) * facing.unitY
                dot * 0.14f
            } else {
                0f
            }
            val score = dist - alignmentBonus

            if (score < bestScore) {
                bestScore = score
                val doorOpen = if (item.type == InteractableType.DOOR) {
                    doorStates[item.id] ?: item.startsOpen
                } else {
                    false
                }
                val actionLabel = when (item.type) {
                    InteractableType.DOOR -> if (doorOpen) "CERRAR PUERTA" else "ABRIR PUERTA"
                    InteractableType.AMMO_BOX -> "RECOGER MUNICIÓN"
                    InteractableType.JOKER_BOX -> "ABRIR CAJA JOKER"
                    InteractableType.MEDICAL_SUPPLY -> "RECOGER SUMINISTRO"
                    InteractableType.WEAPON_PICKUP -> "RECOGER ARMA"
                    InteractableType.INSPECT_POINT -> "INSPECCIONAR"
                    InteractableType.EVIDENCE_PICKUP -> "RECOGER EVIDENCIA"
                    InteractableType.KEY_PICKUP -> "RECOGER LLAVE"
                    InteractableType.PUZZLE_TERMINAL -> "EXAMINAR ACERTIJO"
                    InteractableType.SCENE_TRANSITION ->
                        item.transitionCategory?.actionLabelEs ?: "CRUZAR ACCESO"
                }
                best = NearbyInteractable(
                    interactable = item,
                    distance = dist,
                    actionLabel = actionLabel,
                    isDoorOpen = doorOpen
                )
            }
        }
        return best
    }

    private data class StepCollisionResult(
        val x: Float,
        val y: Float,
        val hitX: Boolean,
        val hitY: Boolean
    )

    private fun integrateAndCollide(
        scene: ExplorationSceneConfig,
        blockers: List<WorldRect>,
        startX: Float,
        startY: Float,
        vx: Float,
        vy: Float,
        dt: Float
    ): StepCollisionResult {
        val hw = scene.playerColliderHalfWidth
        val hh = scene.playerColliderHalfHeight

        val rawNextX = startX + vx * dt
        var resolvedX = rawNextX.coerceIn(hw, scene.worldWidth - hw)
        var hitX = resolvedX != rawNextX

        if (vx != 0f) {
            var boxX = WorldRect.fromCenter(resolvedX, startY, hw, hh)
            for (rect in blockers) {
                if (boxX.overlaps(rect)) {
                    resolvedX = if (vx > 0f) {
                        min(resolvedX, rect.left - hw - COLLISION_SKIN)
                    } else {
                        max(resolvedX, rect.right + hw + COLLISION_SKIN)
                    }
                    hitX = true
                    boxX = WorldRect.fromCenter(resolvedX, startY, hw, hh)
                }
            }
        }

        val rawNextY = startY + vy * dt
        var resolvedY = rawNextY.coerceIn(hh, scene.worldHeight - hh)
        var hitY = resolvedY != rawNextY

        if (vy != 0f) {
            var boxY = WorldRect.fromCenter(resolvedX, resolvedY, hw, hh)
            for (rect in blockers) {
                if (boxY.overlaps(rect)) {
                    resolvedY = if (vy > 0f) {
                        min(resolvedY, rect.top - hh - COLLISION_SKIN)
                    } else {
                        max(resolvedY, rect.bottom + hh + COLLISION_SKIN)
                    }
                    hitY = true
                    boxY = WorldRect.fromCenter(resolvedX, resolvedY, hw, hh)
                }
            }
        }

        return StepCollisionResult(
            x = resolvedX.coerceIn(hw, scene.worldWidth - hw),
            y = resolvedY.coerceIn(hh, scene.worldHeight - hh),
            hitX = hitX,
            hitY = hitY
        )
    }

    private data class LocomotionStepResult(
        val animation: CharacterAnimationState,
        val facing: Direction8
    )

    private fun isSharpTurn(from: Direction8, to: Direction8): Boolean {
        if (from == to) return false
        val dot = from.unitX * to.unitX + from.unitY * to.unitY
        return dot <= SHARP_TURN_MAX_DOT // >= 90 degrees pivot
    }

    private fun frameDurationFor(mode: MovementAnimMode): Float = when (mode) {
        MovementAnimMode.IDLE -> IDLE_FRAME_DURATION_SEC
        MovementAnimMode.START_WALK -> START_WALK_FRAME_DURATION_SEC
        MovementAnimMode.WALK -> WALK_FRAME_DURATION_SEC
        MovementAnimMode.STOP_WALK -> STOP_WALK_FRAME_DURATION_SEC
        MovementAnimMode.TURN -> TURN_FRAME_DURATION_SEC
    }

    private fun frameCountFor(mode: MovementAnimMode): Int = when (mode) {
        MovementAnimMode.IDLE -> IDLE_FRAME_COUNT
        MovementAnimMode.START_WALK -> START_WALK_FRAME_COUNT
        MovementAnimMode.WALK -> WALK_FRAME_COUNT
        MovementAnimMode.STOP_WALK -> STOP_WALK_FRAME_COUNT
        MovementAnimMode.TURN -> TURN_FRAME_COUNT
    }

    /**
     * Weighted bipedal velocity profile per rotoscoped keyframe:
     * Dips during heel-strike/down weight absorption and pushes smoothly through passing/reach.
     * Average across the 8-frame WALK cycle is exactly 1.0f.
     */
    private fun stepVelocityFactor(mode: MovementAnimMode, frameIndex: Int): Float = when (mode) {
        MovementAnimMode.IDLE -> 0f
        MovementAnimMode.START_WALK -> when (frameIndex.coerceIn(0, 3)) {
            0 -> 0.10f // anticipation crouch & forward lean
            1 -> 0.36f // lead foot lift
            2 -> 0.74f // cautious forward probe
            else -> 0.92f // first weighted footfall
        }
        MovementAnimMode.WALK -> when (frameIndex.coerceIn(0, 7)) {
            0, 4 -> 0.86f // heel-strike contact
            1, 5 -> 0.74f // heavy weight-drop absorption
            2, 6 -> 1.16f // body passes over planted sole
            else -> 1.24f // cautious push-off & forward reach
        }
        MovementAnimMode.STOP_WALK -> when (frameIndex.coerceIn(0, 3)) {
            0 -> 0.52f // braking front plant
            1 -> 0.22f // knee compression deceleration
            2 -> 0.06f // trailing foot gather
            else -> 0.00f // grounded settle
        }
        MovementAnimMode.TURN -> when (frameIndex.coerceIn(0, 3)) {
            0 -> 0.12f // head/ears lead while feet anchor
            1 -> 0.26f // torso twist on ball of foot
            2 -> 0.58f // step-around recovery
            else -> 0.86f // grounded commit into new facing
        }
    }

    private fun advancePlayerLocomotion(
        prevAnim: CharacterAnimationState,
        currentFacing: Direction8,
        inputDir: Direction8?,
        dt: Float
    ): LocomotionStepResult {
        var mode = prevAnim.mode
        var facing = currentFacing
        var prevDir = prevAnim.previousDirection
        var frame = prevAnim.frameIndex
        var elapsed = prevAnim.frameElapsedSec

        // 1. Immediate intent transitions before advancing timer
        when (mode) {
            MovementAnimMode.IDLE -> {
                if (inputDir != null) {
                    if (isSharpTurn(facing, inputDir)) {
                        mode = MovementAnimMode.TURN
                        prevDir = facing
                        facing = inputDir
                        frame = 0
                        elapsed = 0f
                    } else {
                        mode = MovementAnimMode.START_WALK
                        prevDir = facing
                        facing = inputDir
                        frame = 0
                        elapsed = 0f
                    }
                }
            }

            MovementAnimMode.START_WALK -> {
                if (inputDir == null) {
                    mode = if (frame >= 2) MovementAnimMode.STOP_WALK else MovementAnimMode.IDLE
                    frame = if (mode == MovementAnimMode.STOP_WALK) 1 else 0
                    elapsed = 0f
                } else if (isSharpTurn(facing, inputDir)) {
                    mode = MovementAnimMode.TURN
                    prevDir = facing
                    facing = inputDir
                    frame = 0
                    elapsed = 0f
                } else {
                    facing = inputDir
                }
            }

            MovementAnimMode.WALK -> {
                if (inputDir == null) {
                    mode = MovementAnimMode.STOP_WALK
                    prevDir = facing
                    frame = 0
                    elapsed = 0f
                } else if (isSharpTurn(facing, inputDir)) {
                    mode = MovementAnimMode.TURN
                    prevDir = facing
                    facing = inputDir
                    frame = 0
                    elapsed = 0f
                } else {
                    facing = inputDir
                }
            }

            MovementAnimMode.STOP_WALK -> {
                if (inputDir != null) {
                    if (isSharpTurn(facing, inputDir)) {
                        mode = MovementAnimMode.TURN
                        prevDir = facing
                        facing = inputDir
                        frame = 0
                        elapsed = 0f
                    } else {
                        mode = MovementAnimMode.START_WALK
                        prevDir = facing
                        facing = inputDir
                        frame = 1
                        elapsed = 0f
                    }
                }
            }

            MovementAnimMode.TURN -> {
                // Allow gentle correction while pivoting; finish the rotoscoped pivot naturally
                if (inputDir != null && !isSharpTurn(facing, inputDir)) {
                    facing = inputDir
                }
            }
        }

        // 2. Advance discrete sprite frame clock independently of 60 FPS physics
        elapsed += dt
        while (true) {
            val dur = frameDurationFor(mode)
            if (elapsed < dur) break
            elapsed -= dur
            val count = frameCountFor(mode)
            val nextFrame = frame + 1
            if (nextFrame < count) {
                frame = nextFrame
            } else {
                when (mode) {
                    MovementAnimMode.IDLE, MovementAnimMode.WALK -> {
                        frame = 0
                    }
                    MovementAnimMode.START_WALK -> {
                        mode = MovementAnimMode.WALK
                        frame = 2 // seamlessly enters passing phase after first weighted footfall
                    }
                    MovementAnimMode.STOP_WALK -> {
                        mode = MovementAnimMode.IDLE
                        frame = 0
                    }
                    MovementAnimMode.TURN -> {
                        mode = if (inputDir != null) MovementAnimMode.WALK else MovementAnimMode.IDLE
                        prevDir = facing
                        frame = 0
                    }
                }
            }
        }

        return LocomotionStepResult(
            animation = CharacterAnimationState(
                mode = mode,
                direction = facing,
                frameIndex = frame,
                frameElapsedSec = elapsed,
                previousDirection = prevDir
            ),
            facing = facing
        )
    }

    private fun updateCamera(
        scene: ExplorationSceneConfig,
        currentCamera: Vec2,
        playerPos: Vec2,
        facing: Direction8,
        flashlightIntensity: Float,
        dt: Float,
        viewportAspectRatio: Float
    ): Vec2 {
        // Subtle psychological-horror look-ahead: extends with flashlight ON, tightens claustrophobically when OFF
        val lookAheadTiles = CAMERA_LOOKAHEAD_DARK + (CAMERA_LOOKAHEAD_LIT - CAMERA_LOOKAHEAD_DARK) * flashlightIntensity
        val desired = Vec2(
            x = playerPos.x + facing.unitX * lookAheadTiles,
            y = playerPos.y + facing.unitY * lookAheadTiles
        )
        val target = clampCameraCenter(scene, desired, viewportAspectRatio)
        val dampedFollow = scene.cameraFollowSpeed * CAMERA_WEIGHT_DAMPING
        val alpha = (1f - exp(-dampedFollow * dt)).coerceIn(0f, 1f)
        val next = Vec2(
            x = currentCamera.x + (target.x - currentCamera.x) * alpha,
            y = currentCamera.y + (target.y - currentCamera.y) * alpha
        )
        return clampCameraCenter(scene, next, viewportAspectRatio)
    }

    private fun clampCameraCenter(
        scene: ExplorationSceneConfig,
        desired: Vec2,
        viewportAspectRatio: Float
    ): Vec2 {
        val safeAspect = viewportAspectRatio.coerceIn(1.0f, 3.0f)
        val viewH = scene.cameraVisibleTilesY
        val viewW = viewH * safeAspect
        val halfW = viewW * 0.5f
        val halfH = viewH * 0.5f

        val cx = if (viewW >= scene.worldWidth) {
            scene.worldWidth * 0.5f
        } else {
            desired.x.coerceIn(halfW, scene.worldWidth - halfW)
        }
        val cy = if (viewH >= scene.worldHeight) {
            scene.worldHeight * 0.5f
        } else {
            desired.y.coerceIn(halfH, scene.worldHeight - halfH)
        }
        return Vec2(cx, cy)
    }

    private fun clampToUnitCircle(x: Float, y: Float): Vec2 {
        if (!x.isFinite() || !y.isFinite()) return Vec2.ZERO
        val len = hypot(x, y)
        return if (len > 1f) Vec2(x / len, y / len) else Vec2(x, y)
    }

    companion object {
        const val INPUT_DEADZONE = 0.15f
        const val MIN_THROTTLE_SPEED_SCALE = 0.38f
        const val CAUTIOUS_GAIT_SPEED_SCALE = 0.64f
        const val MAX_FRAME_DT_SEC = 0.1f
        const val MAX_SUBSTEP_SEC = 1f / 120f
        const val MOVEMENT_EPSILON = 0.0005f
        const val COLLISION_SKIN = 0.0005f

        const val IDLE_FRAME_COUNT = 6
        const val IDLE_FRAME_DURATION_SEC = 0.23f
        const val START_WALK_FRAME_COUNT = 4
        const val START_WALK_FRAME_DURATION_SEC = 0.075f
        const val WALK_FRAME_COUNT = 8
        const val WALK_FRAME_DURATION_SEC = 0.105f
        const val STOP_WALK_FRAME_COUNT = 4
        const val STOP_WALK_FRAME_DURATION_SEC = 0.072f
        const val TURN_FRAME_COUNT = 4
        const val TURN_FRAME_DURATION_SEC = 0.068f

        const val SHARP_TURN_MAX_DOT = 0.05f // >= ~87 deg triggers rotoscoped pivot turn
        const val FLASHLIGHT_TRANSITION_SEC = 0.11f
        const val CAMERA_LOOKAHEAD_LIT = 0.52f
        const val CAMERA_LOOKAHEAD_DARK = 0.20f
        const val CAMERA_WEIGHT_DAMPING = 0.68f
        const val DEFAULT_ASPECT_RATIO = 16f / 9f
    }
}
