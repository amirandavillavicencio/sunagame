package com.example.exploration.engine

import com.example.exploration.model.CharacterAnimationState
import com.example.exploration.model.Direction8
import com.example.exploration.model.EnemyAiBehaviorState
import com.example.exploration.model.ExplorationEnemyRuntime
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.MovementAnimMode
import com.example.exploration.model.SceneEnemySpawn
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldRect
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin frame-rate-independent AI, line-of-sight, collision, and contact solver
 * for enemies roaming the 2D top-down exploration stage.
 */
object ExplorationEnemyAi {

    private const val WAYPOINT_ARRIVAL_DIST = 0.14f
    private const val LAST_KNOWN_ARRIVAL_DIST = 0.28f
    private const val RETURN_ARRIVAL_DIST = 0.26f
    private const val MAX_STUCK_CHASE_SEC = 1.15f
    private const val MAX_STUCK_PATROL_SEC = 1.4f
    private const val MOVEMENT_EPSILON = 0.0005f
    private const val COLLISION_SKIN = 0.0005f
    private const val MAX_SUBSTEP_SEC = 1f / 120f
    private const val WALK_FRAME_COUNT = 4
    private const val WALK_FRAME_DURATION_SEC = 0.14f
    private const val IDLE_FRAME_COUNT = 2
    private const val IDLE_FRAME_DURATION_SEC = 0.55f

    fun createInitialEnemies(
        scene: ExplorationSceneConfig,
        defeatedWorldEnemyIds: Set<String>
    ): List<ExplorationEnemyRuntime> = scene.enemies.map { spawn ->
        val defeated = spawn.id in defeatedWorldEnemyIds
        val initialFacing = if (spawn.patrolWaypoints.size > 1) {
            val firstTarget = spawn.patrolWaypoints[1]
            Direction8.fromVector(
                firstTarget.x - spawn.spawnPosition.x,
                firstTarget.y - spawn.spawnPosition.y,
                deadzone = 0.05f
            ) ?: Direction8.SOUTH
        } else {
            Direction8.SOUTH
        }
        ExplorationEnemyRuntime(
            config = spawn,
            position = spawn.spawnPosition,
            velocity = Vec2.ZERO,
            facing = initialFacing,
            aiState = EnemyAiBehaviorState.PATROL,
            waypointIndex = if (spawn.patrolWaypoints.size > 1) 1 else 0,
            stateTimerSec = 0f,
            stuckTimerSec = 0f,
            lastKnownPlayerPos = null,
            animation = CharacterAnimationState(
                mode = MovementAnimMode.IDLE,
                direction = initialFacing,
                frameIndex = 0,
                frameElapsedSec = 0f
            ),
            isDefeated = defeated
        )
    }

    private const val DARK_DETECTION_MULTIPLIER = 0.52f
    private const val DARK_LOSE_SIGHT_MULTIPLIER = 0.65f
    private const val BEAM_EXPOSURE_MULTIPLIER = 1.15f
    private const val BEAM_EXPOSURE_MAX_DIST = 6.0f
    private const val BEAM_EXPOSURE_MIN_DOT = 0.74f
    private const val MIN_DARK_DETECTION_RADIUS = 1.65f

    fun stepEnemy(
        enemy: ExplorationEnemyRuntime,
        scene: ExplorationSceneConfig,
        playerPos: Vec2,
        blockers: List<WorldRect>,
        dt: Float,
        isFlashlightOn: Boolean = true,
        playerFacing: Direction8 = Direction8.SOUTH
    ): ExplorationEnemyRuntime {
        if (enemy.isDefeated || dt <= 0f) return enemy

        val cfg = enemy.config
        val dxToEnemy = enemy.position.x - playerPos.x
        val dyToEnemy = enemy.position.y - playerPos.y
        val distToPlayer = hypot(dxToEnemy, dyToEnemy)

        val litBySunaBeam = if (isFlashlightOn && distToPlayer > 0.01f && distToPlayer <= BEAM_EXPOSURE_MAX_DIST) {
            val dot = (dxToEnemy / distToPlayer) * playerFacing.unitX + (dyToEnemy / distToPlayer) * playerFacing.unitY
            dot >= BEAM_EXPOSURE_MIN_DOT
        } else {
            false
        }

        val effectiveDetectionRadius = when {
            !isFlashlightOn -> max(MIN_DARK_DETECTION_RADIUS, cfg.detectionRadius * DARK_DETECTION_MULTIPLIER)
            litBySunaBeam -> cfg.detectionRadius * BEAM_EXPOSURE_MULTIPLIER
            else -> cfg.detectionRadius
        }
        val effectiveLoseSightRadius = if (isFlashlightOn) {
            cfg.loseSightRadius
        } else {
            max(2.4f, cfg.loseSightRadius * DARK_LOSE_SIGHT_MULTIPLIER)
        }

        val hasLos = distToPlayer <= max(effectiveLoseSightRadius, effectiveDetectionRadius) + 0.5f &&
            hasLineOfSight(enemy.position, playerPos, blockers)
        val canDetectPlayer = distToPlayer <= effectiveDetectionRadius && hasLos
        val canTrackPlayer = distToPlayer <= effectiveLoseSightRadius && hasLos

        var aiState = enemy.aiState
        var wpIndex = enemy.waypointIndex
        var stateTimer = enemy.stateTimerSec
        var stuckTimer = enemy.stuckTimerSec
        var lastKnown = enemy.lastKnownPlayerPos

        // 1. State transitions
        when (aiState) {
            EnemyAiBehaviorState.PATROL -> {
                if (canDetectPlayer) {
                    aiState = EnemyAiBehaviorState.ALERT
                    stateTimer = 0f
                    stuckTimer = 0f
                    lastKnown = playerPos
                }
            }
            EnemyAiBehaviorState.ALERT -> {
                if (canTrackPlayer) {
                    lastKnown = playerPos
                }
                stateTimer += dt
                if (!canTrackPlayer && distToPlayer > cfg.loseSightRadius) {
                    aiState = EnemyAiBehaviorState.PATROL
                    stateTimer = 0f
                    lastKnown = null
                } else if (stateTimer >= cfg.alertDurationSec) {
                    aiState = EnemyAiBehaviorState.CHASE
                    stateTimer = 0f
                    stuckTimer = 0f
                }
            }
            EnemyAiBehaviorState.CHASE -> {
                if (canTrackPlayer) {
                    lastKnown = playerPos
                    stuckTimer = 0f
                } else {
                    val target = lastKnown
                    if (target == null || hypot(target.x - enemy.position.x, target.y - enemy.position.y) <= LAST_KNOWN_ARRIVAL_DIST) {
                        aiState = EnemyAiBehaviorState.RETURN
                        stateTimer = 0f
                        stuckTimer = 0f
                        lastKnown = null
                        wpIndex = nearestWaypointIndex(enemy.position, cfg)
                    } else if (stuckTimer >= MAX_STUCK_CHASE_SEC) {
                        aiState = EnemyAiBehaviorState.RETURN
                        stateTimer = 0f
                        stuckTimer = 0f
                        lastKnown = null
                        wpIndex = nearestWaypointIndex(enemy.position, cfg)
                    }
                }
            }
            EnemyAiBehaviorState.RETURN -> {
                if (canDetectPlayer) {
                    aiState = EnemyAiBehaviorState.ALERT
                    stateTimer = 0f
                    stuckTimer = 0f
                    lastKnown = playerPos
                }
            }
        }

        // 2. Desired steering vector & speed based on active AI state
        var desiredVx = 0f
        var desiredVy = 0f
        var facing = enemy.facing

        when (aiState) {
            EnemyAiBehaviorState.ALERT -> {
                val lookTarget = lastKnown ?: playerPos
                facing = Direction8.fromVector(
                    lookTarget.x - enemy.position.x,
                    lookTarget.y - enemy.position.y,
                    deadzone = 0.05f
                ) ?: facing
            }

            EnemyAiBehaviorState.PATROL -> {
                val waypoints = cfg.patrolWaypoints
                if (waypoints.isNotEmpty()) {
                    val safeIdx = wpIndex % waypoints.size
                    val target = waypoints[safeIdx]
                    val dx = target.x - enemy.position.x
                    val dy = target.y - enemy.position.y
                    val dist = hypot(dx, dy)
                    if (dist <= WAYPOINT_ARRIVAL_DIST) {
                        stateTimer += dt
                        stuckTimer = 0f
                        if (stateTimer >= cfg.patrolPauseSec && waypoints.size > 1) {
                            wpIndex = (safeIdx + 1) % waypoints.size
                            stateTimer = 0f
                        }
                    } else {
                        val stepSpeed = min(cfg.patrolSpeed, dist / dt)
                        desiredVx = (dx / dist) * stepSpeed
                        desiredVy = (dy / dist) * stepSpeed
                        facing = Direction8.fromVector(dx, dy, deadzone = 0.05f) ?: facing
                    }
                }
            }

            EnemyAiBehaviorState.CHASE -> {
                val target = if (canTrackPlayer) playerPos else (lastKnown ?: playerPos)
                val dx = target.x - enemy.position.x
                val dy = target.y - enemy.position.y
                val dist = hypot(dx, dy)
                if (dist > 0.02f) {
                    val stepSpeed = min(cfg.chaseSpeed, dist / dt)
                    desiredVx = (dx / dist) * stepSpeed
                    desiredVy = (dy / dist) * stepSpeed
                    facing = Direction8.fromVector(dx, dy, deadzone = 0.05f) ?: facing
                }
            }

            EnemyAiBehaviorState.RETURN -> {
                val waypoints = cfg.patrolWaypoints
                val target = if (waypoints.isNotEmpty()) {
                    waypoints[wpIndex % waypoints.size]
                } else {
                    cfg.spawnPosition
                }
                val dx = target.x - enemy.position.x
                val dy = target.y - enemy.position.y
                val dist = hypot(dx, dy)
                if (dist <= RETURN_ARRIVAL_DIST || stuckTimer >= MAX_STUCK_PATROL_SEC * 1.6f) {
                    aiState = EnemyAiBehaviorState.PATROL
                    stateTimer = 0f
                    stuckTimer = 0f
                } else {
                    val stepSpeed = min(cfg.patrolSpeed, dist / dt)
                    desiredVx = (dx / dist) * stepSpeed
                    desiredVy = (dy / dist) * stepSpeed
                    facing = Direction8.fromVector(dx, dy, deadzone = 0.05f) ?: facing
                }
            }
        }

        // 3. Frame-rate-independent substepped AABB collision integration
        val substeps = max(1, ceil(dt / MAX_SUBSTEP_SEC).toInt())
        val subDt = dt / substeps.toFloat()
        var posX = enemy.position.x
        var posY = enemy.position.y
        var hitAny = false

        repeat(substeps) {
            val resolved = integrateEntity(
                scene = scene,
                blockers = blockers,
                startX = posX,
                startY = posY,
                halfW = cfg.colliderHalfWidth,
                halfH = cfg.colliderHalfHeight,
                vx = desiredVx,
                vy = desiredVy,
                dt = subDt
            )
            posX = resolved.x
            posY = resolved.y
            if (resolved.hitX || resolved.hitY) hitAny = true
        }

        val movedDist = hypot(posX - enemy.position.x, posY - enemy.position.y)
        val wantedMove = hypot(desiredVx, desiredVy) > 0.05f
        if (wantedMove && hitAny && movedDist < hypot(desiredVx, desiredVy) * dt * 0.25f) {
            stuckTimer += dt
            if (aiState == EnemyAiBehaviorState.PATROL && stuckTimer >= MAX_STUCK_PATROL_SEC && cfg.patrolWaypoints.size > 1) {
                wpIndex = (wpIndex + 1) % cfg.patrolWaypoints.size
                stuckTimer = 0f
                stateTimer = 0f
            }
        } else if (movedDist > MOVEMENT_EPSILON * 2f) {
            stuckTimer = 0f
        }

        val isMoving = wantedMove && movedDist > MOVEMENT_EPSILON
        val animMode = if (isMoving) MovementAnimMode.WALK else MovementAnimMode.IDLE
        val animSpeedScale = if (aiState == EnemyAiBehaviorState.CHASE && isMoving) 1.45f else 1.0f
        val nextAnim = advanceEnemyAnimation(
            prev = enemy.animation,
            mode = animMode,
            facing = facing,
            dt = dt * animSpeedScale
        )

        return enemy.copy(
            position = Vec2(posX, posY),
            velocity = Vec2((posX - enemy.position.x) / dt, (posY - enemy.position.y) / dt),
            facing = facing,
            aiState = aiState,
            waypointIndex = wpIndex,
            stateTimerSec = stateTimer,
            stuckTimerSec = stuckTimer,
            lastKnownPlayerPos = lastKnown,
            animation = nextAnim
        )
    }

    /**
     * Checks whether any living enemy is in direct physical contact with Suna
     * (without a wall or closed door separating their centers).
     */
    fun findContactEnemy(
        enemies: List<ExplorationEnemyRuntime>,
        playerPos: Vec2,
        playerCollider: WorldRect,
        blockers: List<WorldRect>
    ): ExplorationEnemyRuntime? {
        for (enemy in enemies) {
            if (enemy.isDefeated) continue
            val dist = hypot(enemy.position.x - playerPos.x, enemy.position.y - playerPos.y)
            val touches = enemy.collider.overlaps(playerCollider) || dist <= enemy.config.contactRadius
            if (touches && hasLineOfSight(enemy.position, playerPos, blockers)) {
                return enemy
            }
        }
        return null
    }

    /**
     * Segment-vs-AABB slab test against walls, obstacles, and closed doors.
     */
    fun hasLineOfSight(
        from: Vec2,
        to: Vec2,
        blockers: List<WorldRect>
    ): Boolean {
        val dx = to.x - from.x
        val dy = to.y - from.y
        if (abs(dx) < 0.0001f && abs(dy) < 0.0001f) return true

        for (rect in blockers) {
            if (segmentIntersectsRect(from.x, from.y, dx, dy, rect)) {
                return false
            }
        }
        return true
    }

    private fun segmentIntersectsRect(
        ox: Float,
        oy: Float,
        dx: Float,
        dy: Float,
        rect: WorldRect
    ): Boolean {
        var tMin = 0f
        var tMax = 1f

        if (abs(dx) < 1e-6f) {
            if (ox < rect.left || ox > rect.right) return false
        } else {
            val invDx = 1f / dx
            var t1 = (rect.left - ox) * invDx
            var t2 = (rect.right - ox) * invDx
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
            }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return false
        }

        if (abs(dy) < 1e-6f) {
            if (oy < rect.top || oy > rect.bottom) return false
        } else {
            val invDy = 1f / dy
            var t1 = (rect.top - oy) * invDy
            var t2 = (rect.bottom - oy) * invDy
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
            }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return false
        }

        return tMax >= 0.001f && tMin <= 0.999f
    }

    private fun nearestWaypointIndex(pos: Vec2, cfg: SceneEnemySpawn): Int {
        if (cfg.patrolWaypoints.isEmpty()) return 0
        var bestIdx = 0
        var bestDist = Float.POSITIVE_INFINITY
        cfg.patrolWaypoints.forEachIndexed { idx, wp ->
            val d = hypot(wp.x - pos.x, wp.y - pos.y)
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        return bestIdx
    }

    private data class EntityStepResult(
        val x: Float,
        val y: Float,
        val hitX: Boolean,
        val hitY: Boolean
    )

    private fun integrateEntity(
        scene: ExplorationSceneConfig,
        blockers: List<WorldRect>,
        startX: Float,
        startY: Float,
        halfW: Float,
        halfH: Float,
        vx: Float,
        vy: Float,
        dt: Float
    ): EntityStepResult {
        val rawNextX = startX + vx * dt
        var resolvedX = rawNextX.coerceIn(halfW, scene.worldWidth - halfW)
        var hitX = resolvedX != rawNextX

        if (vx != 0f) {
            var boxX = WorldRect.fromCenter(resolvedX, startY, halfW, halfH)
            for (rect in blockers) {
                if (boxX.overlaps(rect)) {
                    resolvedX = if (vx > 0f) {
                        min(resolvedX, rect.left - halfW - COLLISION_SKIN)
                    } else {
                        max(resolvedX, rect.right + halfW + COLLISION_SKIN)
                    }
                    hitX = true
                    boxX = WorldRect.fromCenter(resolvedX, startY, halfW, halfH)
                }
            }
        }

        val rawNextY = startY + vy * dt
        var resolvedY = rawNextY.coerceIn(halfH, scene.worldHeight - halfH)
        var hitY = resolvedY != rawNextY

        if (vy != 0f) {
            var boxY = WorldRect.fromCenter(resolvedX, resolvedY, halfW, halfH)
            for (rect in blockers) {
                if (boxY.overlaps(rect)) {
                    resolvedY = if (vy > 0f) {
                        min(resolvedY, rect.top - halfH - COLLISION_SKIN)
                    } else {
                        max(resolvedY, rect.bottom + halfH + COLLISION_SKIN)
                    }
                    hitY = true
                    boxY = WorldRect.fromCenter(resolvedX, resolvedY, halfW, halfH)
                }
            }
        }

        return EntityStepResult(
            x = resolvedX.coerceIn(halfW, scene.worldWidth - halfW),
            y = resolvedY.coerceIn(halfH, scene.worldHeight - halfH),
            hitX = hitX,
            hitY = hitY
        )
    }

    private fun advanceEnemyAnimation(
        prev: CharacterAnimationState,
        mode: MovementAnimMode,
        facing: Direction8,
        dt: Float
    ): CharacterAnimationState {
        val frameDuration = if (mode == MovementAnimMode.WALK) WALK_FRAME_DURATION_SEC else IDLE_FRAME_DURATION_SEC
        val frameCount = if (mode == MovementAnimMode.WALK) WALK_FRAME_COUNT else IDLE_FRAME_COUNT
        if (prev.mode != mode) {
            return CharacterAnimationState(mode = mode, direction = facing, frameIndex = 0, frameElapsedSec = 0f)
        }
        var elapsed = prev.frameElapsedSec + dt
        var frame = prev.frameIndex
        while (elapsed >= frameDuration) {
            elapsed -= frameDuration
            frame = (frame + 1) % frameCount
        }
        return CharacterAnimationState(mode = mode, direction = facing, frameIndex = frame, frameElapsedSec = elapsed)
    }
}
