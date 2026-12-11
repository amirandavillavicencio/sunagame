package com.example.exploration

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.save.LocalSaveRepository
import com.example.combat.save.SaveLoadResult
import com.example.combat.save.SaveStateValidator
import com.example.combat.save.SaveTrigger
import com.example.combat.save.SaveWriteResult
import com.example.exploration.config.DefaultProvisionalScene
import com.example.exploration.config.ExplorationSceneLoader
import com.example.exploration.engine.ExplorationEngine
import com.example.exploration.model.Direction8
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.MovementAnimMode
import com.example.exploration.model.ObstacleKind
import com.example.exploration.model.SceneObstacle
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class ExplorationEngineTest {

    private fun openArenaScene(): ExplorationSceneConfig = ExplorationSceneConfig(
        sceneId = "test_open_arena",
        displayName = "OPEN TEST ARENA",
        worldWidth = 30f,
        worldHeight = 20f,
        tileSizeWorld = 1f,
        spawnPosition = Vec2(15f, 10f),
        playerSpeedUnitsPerSec = 5.0f,
        playerColliderHalfWidth = 0.35f,
        playerColliderHalfHeight = 0.35f,
        cameraFollowSpeed = 8.0f,
        cameraVisibleTilesY = 9.0f,
        obstacles = listOf(
            SceneObstacle("wall_n", ObstacleKind.WALL, WorldRect(0f, 0f, 30f, 1f)),
            SceneObstacle("wall_s", ObstacleKind.WALL, WorldRect(0f, 19f, 30f, 1f)),
            SceneObstacle("wall_w", ObstacleKind.WALL, WorldRect(0f, 1f, 1f, 18f)),
            SceneObstacle("wall_e", ObstacleKind.WALL, WorldRect(29f, 1f, 1f, 18f)),
            SceneObstacle("center_block", ObstacleKind.OBSTACLE, WorldRect(18f, 9f, 2f, 2f))
        )
    )

    @Test
    fun externalProvisionalSceneJsonLoadsCorrectlyWithValidSpawnAndObstacles() {
        val assetFile = listOf(
            File("app/src/main/assets/${ExplorationSceneLoader.DEFAULT_PROVISIONAL_SCENE_PATH}"),
            File("src/main/assets/${ExplorationSceneLoader.DEFAULT_PROVISIONAL_SCENE_PATH}")
        ).firstOrNull { it.exists() }

        assertTrue("External provisional scene JSON asset must exist", assetFile != null)
        val raw = assetFile!!.readText(Charsets.UTF_8)
        val parsedResult = ExplorationSceneLoader.parseSceneJson(raw)
        assertTrue("External scene JSON must parse cleanly", parsedResult.isSuccess)

        val scene = parsedResult.getOrThrow()
        assertEquals("provisional_test_stage", scene.sceneId)
        assertTrue(scene.worldWidth >= 20f)
        assertTrue(scene.worldHeight >= 14f)
        assertTrue(scene.obstacles.any { it.kind == ObstacleKind.WALL })
        assertTrue(scene.obstacles.any { it.kind == ObstacleKind.OBSTACLE })

        val engine = ExplorationEngine(scene)
        assertTrue(
            "Spawn position must be walkable and free of obstacles",
            engine.isPositionWalkable(scene, scene.spawnPosition)
        )
    }

    @Test
    fun movementSupportsAllEightDirectionsWithNormalizedSpeedAndDeadzone() {
        val scene = openArenaScene().copy(obstacles = emptyList())
        val testVectors = mapOf(
            Direction8.NORTH to Vec2(0f, -1f),
            Direction8.NORTH_EAST to Vec2(1f, -1f),
            Direction8.EAST to Vec2(1f, 0f),
            Direction8.SOUTH_EAST to Vec2(1f, 1f),
            Direction8.SOUTH to Vec2(0f, 1f),
            Direction8.SOUTH_WEST to Vec2(-1f, 1f),
            Direction8.WEST to Vec2(-1f, 0f),
            Direction8.NORTH_WEST to Vec2(-1f, -1f)
        )

        val normalizedDistances = mutableListOf<Float>()

        testVectors.forEach { (expectedDir, stick) ->
            val engine = ExplorationEngine(scene)
            // Warm up through START_WALK / TURN so we measure steady-state WALK cadence cleanly
            repeat(36) {
                engine.step(stick.x, stick.y, 1f / 60f)
            }
            assertEquals("Facing for $expectedDir", expectedDir, engine.state.facing)
            assertEquals("Mode should settle into WALK for $expectedDir", MovementAnimMode.WALK, engine.state.animation.mode)

            val start = engine.state.playerPosition
            val frameDuration = if (ExplorationEngine.isLateral(expectedDir)) {
                ExplorationEngine.LATERAL_WALK_FRAME_DURATION_SEC
            } else {
                ExplorationEngine.WALK_FRAME_DURATION_SEC
            }
            val cycleDuration = frameDuration * ExplorationEngine.WALK_FRAME_COUNT
            val cautiousSteadySpeed = scene.playerSpeedUnitsPerSec * ExplorationEngine.gaitSpeedScale(expectedDir)
            val ticksPerCycle = 40
            repeat(ticksPerCycle) {
                engine.step(stick.x, stick.y, cycleDuration / ticksPerCycle)
            }
            val end = engine.state.playerPosition
            val dx = end.x - start.x
            val dy = end.y - start.y
            val dist = hypot(dx, dy)
            normalizedDistances.add(dist / (cautiousSteadySpeed * cycleDuration))

            assertEquals("Facing maintained for $expectedDir", expectedDir, engine.state.facing)
            assertEquals("Mode stays WALK for $expectedDir", MovementAnimMode.WALK, engine.state.animation.mode)
            assertEquals(
                "Cautious travel distance for $expectedDir must match grounded gait (no diagonal boost)",
                cautiousSteadySpeed * cycleDuration,
                dist,
                0.15f
            )
            assertEquals("Direction X alignment for $expectedDir", expectedDir.unitX, dx / dist, 0.01f)
            assertEquals("Direction Y alignment for $expectedDir", expectedDir.unitY, dy / dist, 0.01f)
        }

        val spread = normalizedDistances.max() - normalizedDistances.min()
        assertTrue("Direction vectors must preserve their configured pace, spread=$spread", spread < 0.02f)

        // Inside deadzone -> zero displacement and IDLE state
        val idleEngine = ExplorationEngine(scene)
        val before = idleEngine.state.playerPosition
        idleEngine.step(0.05f, -0.05f, 1f / 60f)
        assertEquals(before, idleEngine.state.playerPosition)
        assertEquals(MovementAnimMode.IDLE, idleEngine.state.animation.mode)
    }

    @Test
    fun movementSpeedIsIndependentOfFrameRateAcross30_60_120Fps() {
        val scene = openArenaScene()
        val engine30 = ExplorationEngine(scene)
        val engine60 = ExplorationEngine(scene)
        val engine120 = ExplorationEngine(scene)

        // Simulate exactly 1.0 second moving NORTH_EAST at 30, 60, and 120 FPS
        repeat(30) { engine30.step(1f, -1f, 1f / 30f) }
        repeat(60) { engine60.step(1f, -1f, 1f / 60f) }
        repeat(120) { engine120.step(1f, -1f, 1f / 120f) }

        assertEquals(engine60.state.playerPosition.x, engine30.state.playerPosition.x, 0.015f)
        assertEquals(engine60.state.playerPosition.y, engine30.state.playerPosition.y, 0.015f)
        assertEquals(engine60.state.playerPosition.x, engine120.state.playerPosition.x, 0.015f)
        assertEquals(engine60.state.playerPosition.y, engine120.state.playerPosition.y, 0.015f)

        val actualTravel = hypot(
            engine60.state.playerPosition.x - scene.spawnPosition.x,
            engine60.state.playerPosition.y - scene.spawnPosition.y
        )
        assertTrue(
            "Cautious survival gait should travel deliberately slower than arcade base speed, got $actualTravel",
            actualTravel in (scene.playerSpeedUnitsPerSec * 0.28f)..(scene.playerSpeedUnitsPerSec * 0.40f)
        )
    }

    @Test
    fun collisionsBlockWallsAndObstaclesAndSupportDiagonalWallSlidingWithoutTunneling() {
        val scene = openArenaScene()
        val engine = ExplorationEngine(scene)

        // Move straight EAST into center_block (x=18..20, y=9..11) from spawn (15, 10)
        repeat(120) {
            engine.step(1f, 0f, 1f / 60f)
        }
        val expectedStopX = 18f - scene.playerColliderHalfWidth
        assertTrue("Player must stop flush before obstacle left edge", engine.state.playerPosition.x <= expectedStopX + 0.001f)
        assertTrue("Collision X flag should be set", engine.state.lastCollision.hitX)
        assertFalse("Player collider must not overlap any obstacle", scene.obstacles.any { it.rect.overlaps(engine.state.playerCollider) })

        // Now push SOUTH_EAST diagonally against the left edge of center_block -> X stays blocked, Y slides cleanly!
        val yBeforeSlide = engine.state.playerPosition.y
        repeat(42) {
            engine.step(1f, 1f, 1f / 60f)
        }
        assertTrue("Player must slide downward along wall when pressing diagonally", engine.state.playerPosition.y > yBeforeSlide + 0.5f)
        assertFalse("Player collider must remain collision-free while sliding", scene.obstacles.any { it.rect.overlaps(engine.state.playerCollider) })

        // Push NORTH hard with large dt spikes into north wall (y=0..1) -> zero tunneling
        repeat(100) {
            engine.step(0f, -1f, 0.08f)
        }
        assertTrue("Player must stay inside north wall boundary", engine.state.playerPosition.y >= 1f + scene.playerColliderHalfHeight - 0.001f)
        assertFalse(scene.obstacles.any { it.rect.overlaps(engine.state.playerCollider) })
    }

    @Test
    fun directionalWalkAndIdleAnimationsAdvanceByDeltaTimeAndPreserveLastFacing() {
        val scene = openArenaScene()
        val engine = ExplorationEngine(scene)

        // 1. From IDLE facing SOUTH, push SOUTH_WEST -> enters START_WALK then full 8-frame WALK
        val seenModes = mutableSetOf<MovementAnimMode>()
        val seenWalkFrames = mutableSetOf<Int>()
        repeat(90) {
            engine.step(-1f, 1f, 1f / 60f)
            assertEquals(Direction8.SOUTH_WEST, engine.state.animation.direction)
            seenModes.add(engine.state.animation.mode)
            if (engine.state.animation.mode == MovementAnimMode.WALK) {
                seenWalkFrames.add(engine.state.animation.frameIndex)
            }
        }
        assertTrue("Must transition through START_WALK anticipation", MovementAnimMode.START_WALK in seenModes)
        assertTrue("Must reach WALK gait", MovementAnimMode.WALK in seenModes)
        assertEquals((0 until ExplorationEngine.WALK_FRAME_COUNT).toSet(), seenWalkFrames)

        // 2. Sharp ~180 reversal to NORTH_EAST -> enters rotoscoped TURN pivot before walking NORTH_EAST
        val turnModes = mutableSetOf<MovementAnimMode>()
        repeat(40) {
            engine.step(1f, -1f, 1f / 60f)
            turnModes.add(engine.state.animation.mode)
        }
        assertTrue("Sharp reversal must play TURN pivot", MovementAnimMode.TURN in turnModes)
        assertEquals(Direction8.NORTH_EAST, engine.state.facing)
        assertEquals(MovementAnimMode.WALK, engine.state.animation.mode)

        // 3. Release stick -> enters STOP_WALK braking deceleration then settles into 6-frame IDLE preserving NORTH_EAST
        val stopAndIdleModes = mutableSetOf<MovementAnimMode>()
        val seenIdleFrames = mutableSetOf<Int>()
        repeat(130) {
            engine.step(0f, 0f, 1f / 60f)
            assertEquals(Direction8.NORTH_EAST, engine.state.facing)
            assertEquals(Direction8.NORTH_EAST, engine.state.animation.direction)
            stopAndIdleModes.add(engine.state.animation.mode)
            if (engine.state.animation.mode == MovementAnimMode.IDLE) {
                seenIdleFrames.add(engine.state.animation.frameIndex)
            }
        }
        assertTrue("Stopping must play STOP_WALK braking sequence", MovementAnimMode.STOP_WALK in stopAndIdleModes)
        assertTrue("Must settle into IDLE", MovementAnimMode.IDLE in stopAndIdleModes)
        assertEquals((0 until ExplorationEngine.IDLE_FRAME_COUNT).toSet(), seenIdleFrames)
    }

    @Test
    fun playerDrawingHoldsItsGroundAnchorDuringExposureAndPivotsInPlace() {
        val scene = openArenaScene().copy(obstacles = emptyList())
        val engine = ExplorationEngine(scene)
        assertTrue(engine.restorePosition(10f, 10f, Direction8.EAST))
        repeat(42) { engine.step(0.55f, 0f, 1f / 60f) }

        var heldWalkFrames = 0
        repeat(36) {
            val before = engine.state
            val after = engine.step(0.55f, 0f, 1f / 60f)
            if (before.animation.mode == MovementAnimMode.WALK &&
                after.animation.mode == MovementAnimMode.WALK &&
                before.animation.frameIndex == after.animation.frameIndex
            ) {
                assertTrue(after.playerPosition.x > before.playerPosition.x)
                assertEquals(
                    before.playerPosition.x - before.animation.frameTravel.x,
                    after.playerPosition.x - after.animation.frameTravel.x,
                    0.00001f
                )
                heldWalkFrames++
            }
        }
        assertTrue(heldWalkFrames > 0)

        var turnOrigin: Vec2? = null
        val turnFrames = mutableSetOf<Int>()
        repeat(30) {
            val state = engine.step(-1f, 0f, 1f / 60f)
            if (state.animation.mode == MovementAnimMode.TURN) {
                if (turnOrigin == null) turnOrigin = state.playerPosition
                assertEquals(turnOrigin, state.playerPosition)
                turnFrames += state.animation.frameIndex
            }
        }
        assertEquals((0 until ExplorationEngine.TURN_FRAME_COUNT).toSet(), turnFrames)
    }

    @Test
    fun lateralLoadPreservesAtlasStrideAtDifferentFrameRates() {
        val scene = openArenaScene().copy(obstacles = emptyList(), playerSpeedUnitsPerSec = 4.8f)
        val stride = 4.8f * ExplorationEngine.LATERAL_GAIT_SPEED_SCALE *
            ExplorationEngine.LATERAL_WALK_FRAME_DURATION_SEC * ExplorationEngine.WALK_FRAME_COUNT
        for (direction in listOf(Direction8.EAST, Direction8.WEST)) {
            for (ticks in listOf(16, 32, 64)) {
                val engine = ExplorationEngine(scene)
                assertTrue(engine.restorePosition(10f, 10f, direction))
                repeat(30) { engine.step(direction.unitX, 0f, 0.01f) }
                val start = engine.state.playerPosition.x
                repeat(ticks) { engine.step(direction.unitX, 0f, 0.64f / ticks) }
                assertEquals(stride, (engine.state.playerPosition.x - start) * direction.unitX, 0.001f)
            }
        }
    }

    @Test
    fun lateralWalkLandsBeforeBrakingOrReversing() {
        val scene = openArenaScene().copy(obstacles = emptyList())
        for (nextInput in listOf(0f, -1f)) {
            val engine = ExplorationEngine(scene)
            assertTrue(engine.restorePosition(10f, 10f, Direction8.EAST))
            repeat(30) { engine.step(1f, 0f, 1f / 60f) }
            assertEquals(MovementAnimMode.WALK, engine.state.animation.mode)
            assertEquals(2, engine.state.animation.frameIndex)
            val pending = engine.step(nextInput, 0f, 1f / 60f)
            assertEquals(MovementAnimMode.WALK, pending.animation.mode)
            assertEquals(Direction8.EAST, pending.facing)

            val phases = (0 until 70).map { engine.step(nextInput, 0f, 1f / 60f).animation.mode }
            if (nextInput == 0f) {
                assertTrue(MovementAnimMode.STOP_WALK in phases)
                assertEquals(MovementAnimMode.IDLE, phases.last())
            } else {
                assertTrue(MovementAnimMode.TURN in phases)
                assertTrue(MovementAnimMode.START_WALK in phases)
                assertEquals(Direction8.WEST, engine.state.facing)
            }
        }
    }

    @Test
    fun manualFlashlightToggleControlsLightingAndEnemyStealthDetection() {
        val arena = openArenaScene().copy(
            spawnPosition = Vec2(10f, 10f),
            enemies = listOf(
                com.example.exploration.model.SceneEnemySpawn(
                    id = "stealth_test_nurse",
                    combatEnemyId = "nurse_hollow",
                    archetype = com.example.combat.model.EnemyArchetype.NURSE,
                    label = "Enfermera",
                    spawnPosition = Vec2(13.6f, 10f),
                    patrolWaypoints = listOf(Vec2(13.6f, 10f)),
                    patrolSpeed = 1.5f,
                    chaseSpeed = 3.0f,
                    detectionRadius = 4.6f,
                    loseSightRadius = 6.5f,
                    alertDurationSec = 0.25f
                )
            )
        )
        val engine = ExplorationEngine(arena)
        assertTrue(engine.state.isFlashlightOn)

        // Turn flashlight OFF manually -> smoothly fades to 0f and enemy at 3.6 tiles stays in PATROL!
        engine.toggleFlashlight()
        assertFalse(engine.state.isFlashlightOn)
        repeat(20) { engine.step(0f, 0f, 1f / 60f) }
        assertEquals(0f, engine.state.flashlightIntensity, 0.01f)
        assertEquals(
            "Enemy at 3.6 tiles should NOT spot Suna while flashlight is OFF (dark radius = 4.6*0.52 = 2.39)",
            com.example.exploration.model.EnemyAiBehaviorState.PATROL,
            engine.state.enemies.first().aiState
        )

        // Turn flashlight back ON -> intensity returns to 1f and enemy immediately detects Suna!
        engine.toggleFlashlight()
        assertTrue(engine.state.isFlashlightOn)
        repeat(12) { engine.step(0f, 0f, 1f / 60f) }
        assertEquals(1f, engine.state.flashlightIntensity, 0.01f)
        assertTrue(
            "Turning flashlight ON at 3.6 tiles must expose Suna to detection",
            engine.state.enemies.first().aiState == com.example.exploration.model.EnemyAiBehaviorState.ALERT ||
                engine.state.enemies.first().aiState == com.example.exploration.model.EnemyAiBehaviorState.CHASE
        )

        // Even with flashlight OFF, close proximity (<= 1.65 tiles) still triggers detection!
        val closeEngine = ExplorationEngine(arena)
        closeEngine.setFlashlightOn(false)
        assertTrue(closeEngine.restorePosition(12.2f, 10f, Direction8.WEST))
        closeEngine.setFlashlightOn(false)
        repeat(6) { closeEngine.step(0f, 0f, 1f / 60f) }
        assertTrue(
            "Close proximity (1.4 tiles) must still detect Suna even with flashlight OFF",
            closeEngine.state.enemies.first().aiState == com.example.exploration.model.EnemyAiBehaviorState.ALERT ||
                closeEngine.state.enemies.first().aiState == com.example.exploration.model.EnemyAiBehaviorState.CHASE
        )
    }

    @Test
    fun cameraFollowsCharacterSmoothlyAndClampsWithinSceneBoundaries() {
        val scene = DefaultProvisionalScene.create()
        val engine = ExplorationEngine(scene)
        val aspect = 16f / 9f
        val halfViewH = scene.cameraVisibleTilesY * 0.5f
        val halfViewW = halfViewH * aspect

        val initialCam = engine.state.cameraCenter
        assertTrue(initialCam.x >= halfViewW - 0.01f)
        assertTrue(initialCam.y >= halfViewH - 0.01f)

        // Move character toward the middle-right corridor through the central gap (y ~ 9)
        repeat(290) {
            engine.step(1f, 0f, 1f / 60f, viewportAspectRatio = aspect)
        }

        val movedCam = engine.state.cameraCenter
        assertTrue("Camera X must follow player movement rightward", movedCam.x > initialCam.x + 1.0f)
        assertTrue(movedCam.x in (halfViewW - 0.01f)..(scene.worldWidth - halfViewW + 0.01f))
        assertTrue(movedCam.y in (halfViewH - 0.01f)..(scene.worldHeight - halfViewH + 0.01f))

        // Move far toward north-west corner -> camera clamps strictly inside world bounds
        repeat(240) {
            engine.step(-1f, -1f, 1f / 60f, viewportAspectRatio = aspect)
        }
        val clampedCam = engine.state.cameraCenter
        assertTrue(clampedCam.x >= halfViewW - 0.01f)
        assertTrue(clampedCam.y >= halfViewH - 0.01f)
    }

    @Test
    fun characterPositionAndFacingPersistThroughExistingSaveLoadSystemWithoutAlteringCombatResources() {
        val dir = Files.createTempDirectory("suna_exploration_save_").toFile()
        try {
            val config = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)
            val scene = DefaultProvisionalScene.create()

            val combatEngine = CombatEngine(config, Random(2026))
            combatEngine.enterOutOfCombatMode()
            val explorationEngine = ExplorationEngine(scene)

            // Walk Suna away from spawn in a diagonal + cardinal path
            repeat(55) { explorationEngine.step(1f, -0.35f, 1f / 60f) }
            repeat(25) { explorationEngine.step(0f, 1f, 1f / 60f) }
            val savedPos = explorationEngine.state.playerPosition
            val savedFacing = explorationEngine.state.facing
            assertTrue(abs(savedPos.x - scene.spawnPosition.x) > 1.0f)

            // Sync position into CombatEngine's existing explorationProgress & save via LocalSaveRepository
            combatEngine.updateExplorationProgress { prev ->
                prev.copy(
                    currentZoneId = scene.sceneId,
                    playerPosX = savedPos.x,
                    playerPosY = savedPos.y,
                    playerFacing = savedFacing.name
                )
            }
            val expectedHp = combatEngine.state.playerHp
            val expectedPistolHand = combatEngine.state.weaponStates.getValue(com.example.combat.model.WeaponId.PISTOL).hand

            val savePayload = combatEngine.exportSaveData(SaveTrigger.MANUAL)!!
            val writeResult = repo.save(savePayload, config)
            assertTrue(writeResult is SaveWriteResult.Success)

            // Restore into fresh CombatEngine + fresh ExplorationEngine
            val loadResult = repo.load(config)
            assertTrue(loadResult is SaveLoadResult.Loaded)
            val loadedData = (loadResult as SaveLoadResult.Loaded).data

            val freshCombat = CombatEngine(config, Random(77))
            assertTrue(freshCombat.restoreFromSaveData(loadedData).isSuccess)
            assertEquals(CombatPhase.OUT_OF_COMBAT, freshCombat.state.phase)
            assertEquals(expectedHp, freshCombat.state.playerHp)
            assertEquals(expectedPistolHand, freshCombat.state.weaponStates.getValue(com.example.combat.model.WeaponId.PISTOL).hand)

            val expRec = freshCombat.state.explorationProgress
            assertEquals(scene.sceneId, expRec.currentZoneId)
            assertEquals(savedFacing.name, expRec.playerFacing)

            val freshExploration = ExplorationEngine(scene)
            val restoredValid = freshExploration.restorePosition(
                x = expRec.playerPosX!!,
                y = expRec.playerPosY!!,
                facing = Direction8.fromId(expRec.playerFacing)!!
            )
            assertTrue(restoredValid)
            assertEquals(savedPos.x, freshExploration.state.playerPosition.x, 0.002f)
            assertEquals(savedPos.y, freshExploration.state.playerPosition.y, 0.002f)
            assertEquals(savedFacing, freshExploration.state.facing)

            // Tampered negative coordinates or invalid facing are rejected by SaveStateValidator
            val badCoordPayload = savePayload.copy(
                exploration = savePayload.exploration.copy(playerPosX = -5f, playerPosY = 2f)
            )
            assertTrue(SaveStateValidator.validate(badCoordPayload, config).isFailure)

            val badFacingPayload = savePayload.copy(
                exploration = savePayload.exploration.copy(playerFacing = "INVALID_DIR")
            )
            assertTrue(SaveStateValidator.validate(badFacingPayload, config).isFailure)
        } finally {
            dir.deleteRecursively()
        }
    }
}
