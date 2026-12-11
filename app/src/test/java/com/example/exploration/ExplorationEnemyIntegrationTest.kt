package com.example.exploration

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.model.EnemyArchetype
import com.example.combat.model.WeaponId
import com.example.combat.save.LocalSaveRepository
import com.example.combat.save.SaveLoadResult
import com.example.combat.save.SaveStateValidator
import com.example.combat.save.SaveTrigger
import com.example.combat.save.SaveWriteResult
import com.example.exploration.config.ExplorationSceneLoader
import com.example.exploration.engine.DoorToggleResult
import com.example.exploration.engine.ExplorationEngine
import com.example.exploration.engine.ExplorationInteractionHandler
import com.example.exploration.model.Direction8
import com.example.exploration.model.EnemyAiBehaviorState
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.MovementAnimMode
import com.example.exploration.model.ObstacleKind
import com.example.exploration.model.SceneEnemySpawn
import com.example.exploration.model.SceneObstacle
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.hypot
import kotlin.random.Random

class ExplorationEnemyIntegrationTest {

    private fun resolveAssetFile(relativePath: String): File = listOf(
        File("app/src/main/assets/$relativePath"),
        File("src/main/assets/$relativePath")
    ).first { it.exists() }

    private fun loadFullProvisionalStage(): ExplorationSceneConfig {
        val sceneRaw = resolveAssetFile(ExplorationSceneLoader.DEFAULT_PROVISIONAL_SCENE_PATH)
            .readText(Charsets.UTF_8)
        val interactablesRaw = resolveAssetFile(ExplorationSceneLoader.DEFAULT_PROVISIONAL_INTERACTABLES_PATH)
            .readText(Charsets.UTF_8)
        val enemiesRaw = resolveAssetFile(ExplorationSceneLoader.DEFAULT_PROVISIONAL_ENEMIES_PATH)
            .readText(Charsets.UTF_8)

        val scene = ExplorationSceneLoader.parseSceneJson(sceneRaw).getOrThrow()
        val interactables = ExplorationSceneLoader.parseInteractablesJson(interactablesRaw).getOrThrow()
        val enemies = ExplorationSceneLoader.parseEnemiesJson(enemiesRaw).getOrThrow()
        return scene.copy(interactables = interactables, enemies = enemies)
    }

    @Test
    fun externalEnemiesJsonDefinesOnlyThreeExistingCreaturesWithDistinctSpeedsAndDetectionRadii() {
        val combatConfig = DefaultCombatConfigs.create()
        val validCombatEnemyIds = combatConfig.enemies.map { it.id }.toSet()
        val scene = loadFullProvisionalStage()

        assertEquals(3, scene.enemies.size)
        assertEquals(3, scene.enemies.map { it.id }.toSet().size)
        assertEquals(validCombatEnemyIds, scene.enemies.map { it.combatEnemyId }.toSet())

        // Distinct configurable patrol speeds, chase speeds, and detection radii
        assertEquals(3, scene.enemies.map { it.patrolSpeed }.toSet().size)
        assertEquals(3, scene.enemies.map { it.chaseSpeed }.toSet().size)
        assertEquals(3, scene.enemies.map { it.detectionRadius }.toSet().size)

        // All enemy spawns are walkable and safely clear of obstacles
        val engine = ExplorationEngine(scene)
        scene.enemies.forEach { spawn ->
            assertTrue(
                "Enemy ${spawn.id} spawn must be walkable",
                engine.isPositionWalkable(scene, spawn.spawnPosition)
            )
            assertTrue(spawn.patrolWaypoints.isNotEmpty())
            assertTrue(spawn.chaseSpeed > spawn.patrolSpeed)
        }

        // Duplicate IDs and invalid archetypes are rejected
        val dupJson = """
            {
              "sceneId": "provisional_test_stage",
              "enemies": [
                {"id": "dup", "combatEnemyId": "nurse_hollow", "archetype": "NURSE", "spawn": {"x": 3.0, "y": 3.0}, "patrolSpeed": 1.5, "chaseSpeed": 3.0, "detectionRadius": 4.0, "waypoints": [{"x": 3.0, "y": 3.0}]},
                {"id": "dup", "combatEnemyId": "patient_restraint", "archetype": "PATIENT", "spawn": {"x": 5.0, "y": 3.0}, "patrolSpeed": 1.5, "chaseSpeed": 3.0, "detectionRadius": 4.0, "waypoints": [{"x": 5.0, "y": 3.0}]}
              ]
            }
        """.trimIndent()
        assertTrue(ExplorationSceneLoader.parseEnemiesJson(dupJson).isFailure)
    }

    @Test
    fun enemiesPatrolAlongWaypointsWithWalkAnimationWhilePlayerIsOutOfRange() {
        val scene = loadFullProvisionalStage()
        val engine = ExplorationEngine(scene)

        // At default spawn (4.5, 9.0), all 3 enemies are out of detection range or behind closed doors
        val initialNursePos = engine.state.enemies.first { it.config.id == "enemy_west_nurse" }.position
        val seenFrames = mutableSetOf<Int>()

        repeat(90) { // 1.5 seconds
            engine.step(0f, 0f, 1f / 60f)
            val nurse = engine.state.enemies.first { it.config.id == "enemy_west_nurse" }
            assertEquals(EnemyAiBehaviorState.PATROL, nurse.aiState)
            if (nurse.animation.mode == MovementAnimMode.WALK) {
                seenFrames.add(nurse.animation.frameIndex)
            }
        }

        val movedNurse = engine.state.enemies.first { it.config.id == "enemy_west_nurse" }
        val travel = hypot(movedNurse.position.x - initialNursePos.x, movedNurse.position.y - initialNursePos.y)
        assertTrue("Patrolling enemy must travel along waypoint path, moved=$travel", travel > 1.5f)
        assertTrue("Patrolling enemy must animate multiple walk frames", seenFrames.size >= 2)
        assertNull("No combat should trigger when player is safely away", engine.state.pendingEncounterEnemy)
    }

    @Test
    fun enemyDetectsPlayerWithinRadiusAlertsAndChasesAtConfiguredSpeed() {
        val arena = ExplorationSceneConfig(
            sceneId = "test_chase_arena",
            displayName = "CHASE TEST",
            worldWidth = 24f,
            worldHeight = 14f,
            spawnPosition = Vec2(10f, 7f),
            obstacles = listOf(
                SceneObstacle("w_n", ObstacleKind.WALL, WorldRect(0f, 0f, 24f, 1f)),
                SceneObstacle("w_s", ObstacleKind.WALL, WorldRect(0f, 13f, 24f, 1f)),
                SceneObstacle("w_w", ObstacleKind.WALL, WorldRect(0f, 1f, 1f, 12f)),
                SceneObstacle("w_e", ObstacleKind.WALL, WorldRect(23f, 1f, 1f, 12f))
            ),
            enemies = listOf(
                SceneEnemySpawn(
                    id = "slow_nurse",
                    combatEnemyId = "nurse_hollow",
                    archetype = EnemyArchetype.NURSE,
                    label = "Enfermera",
                    spawnPosition = Vec2(5.5f, 7f),
                    patrolWaypoints = listOf(Vec2(5.5f, 7f), Vec2(2.5f, 7f)),
                    patrolSpeed = 1.5f,
                    chaseSpeed = 3.0f,
                    detectionRadius = 5.0f,
                    loseSightRadius = 7.0f,
                    alertDurationSec = 0.2f
                ),
                SceneEnemySpawn(
                    id = "fast_patient",
                    combatEnemyId = "patient_restraint",
                    archetype = EnemyArchetype.PATIENT,
                    label = "Paciente",
                    spawnPosition = Vec2(14.5f, 7f),
                    patrolWaypoints = listOf(Vec2(14.5f, 7f), Vec2(18.5f, 7f)),
                    patrolSpeed = 1.5f,
                    chaseSpeed = 4.0f,
                    detectionRadius = 5.0f,
                    loseSightRadius = 7.0f,
                    alertDurationSec = 0.2f
                )
            )
        )

        val engine = ExplorationEngine(arena)
        // Step 1 frame -> both are 4.5 tiles away (< 5.0 detectionRadius) -> enter ALERT
        engine.step(0f, 0f, 1f / 60f)
        assertEquals(EnemyAiBehaviorState.ALERT, engine.state.enemies[0].aiState)
        assertEquals(EnemyAiBehaviorState.ALERT, engine.state.enemies[1].aiState)

        // Advance past alertDurationSec (0.2s) -> enter CHASE
        repeat(18) { engine.step(0f, 0f, 1f / 60f) }
        assertEquals(EnemyAiBehaviorState.CHASE, engine.state.enemies[0].aiState)
        assertEquals(EnemyAiBehaviorState.CHASE, engine.state.enemies[1].aiState)

        val nurseStartX = engine.state.enemies[0].position.x
        val patientStartX = engine.state.enemies[1].position.x

        // Chase for 0.5 seconds
        repeat(30) { engine.step(0f, 0f, 1f / 60f) }

        val nurseDelta = engine.state.enemies[0].position.x - nurseStartX
        val patientDelta = patientStartX - engine.state.enemies[1].position.x

        assertTrue("Nurse should move east toward Suna at ~3.0 u/s (moved=$nurseDelta)", nurseDelta > 1.2f)
        assertTrue("Patient should move west toward Suna at ~4.0 u/s (moved=$patientDelta)", patientDelta > nurseDelta + 0.35f)
    }

    @Test
    fun closedDoorsAndWallsBlockEnemyLineOfSightMovementAndContact() {
        val scene = loadFullProvisionalStage()
        val engine = ExplorationEngine(scene)

        // Place Suna immediately west of closed door_west_corridor (x=8.15..8.85, y=8..10)
        // and place a custom enemy right on the east side of the same closed door!
        val doorTestScene = scene.copy(
            enemies = listOf(
                SceneEnemySpawn(
                    id = "door_guard_patient",
                    combatEnemyId = "patient_restraint",
                    archetype = EnemyArchetype.PATIENT,
                    label = "Paciente",
                    spawnPosition = Vec2(9.45f, 9.0f),
                    patrolWaypoints = listOf(Vec2(9.45f, 9.0f), Vec2(7.0f, 9.0f)),
                    patrolSpeed = 2.0f,
                    chaseSpeed = 3.5f,
                    detectionRadius = 4.5f,
                    loseSightRadius = 6.5f,
                    alertDurationSec = 0.15f
                )
            )
        )
        val doorEngine = ExplorationEngine(doorTestScene)
        assertTrue(doorEngine.restorePosition(7.55f, 9.0f, Direction8.EAST))
        assertFalse(doorEngine.state.isDoorOpen("door_west_corridor"))

        // Step for 1.5s while door is CLOSED -> enemy cannot detect through door, cannot cross door, cannot start combat
        repeat(90) { doorEngine.step(0f, 0f, 1f / 60f) }
        val blockedEnemy = doorEngine.state.enemies.first()
        assertEquals(EnemyAiBehaviorState.PATROL, blockedEnemy.aiState)
        assertTrue(
            "Enemy must stay on east side of closed door (x >= 8.85 + halfW), got ${blockedEnemy.position.x}",
            blockedEnemy.position.x >= 8.85f + blockedEnemy.config.colliderHalfWidth - 0.01f
        )
        assertNull("Closed door must prevent combat contact", doorEngine.state.pendingEncounterEnemy)

        // Now open door_west_corridor -> enemy sees Suna, chases through open doorway, and triggers contact!
        doorEngine.toggleDoor("door_west_corridor")
        assertTrue(doorEngine.state.isDoorOpen("door_west_corridor"))

        repeat(120) { doorEngine.step(0f, 0f, 1f / 60f) }
        assertNotNull(
            "Opening door must allow enemy to detect, cross doorway, and engage Suna",
            doorEngine.state.pendingEncounterEnemy
        )
        assertEquals("door_guard_patient", doorEngine.state.pendingEncounterEnemy?.config?.id)
    }

    @Test
    fun playerCanEvadeChasingEnemyByBreakingLineOfSightAndOutrunningLoseSightRadius() {
        val scene = loadFullProvisionalStage()
        val doorId = "door_west_corridor"
        val door = scene.interactables.first { it.id == doorId }
        val westHall = Vec2(4f, 9f)
        val nurse = scene.enemies.first { it.id == "enemy_west_nurse" }.copy(
            spawnPosition = westHall,
            patrolWaypoints = listOf(westHall)
        )
        val engine = ExplorationEngine(scene.copy(enemies = listOf(nurse)))

        // Begin a real chase on the west side with enough distance for a door escape.
        engine.toggleDoor(doorId)
        assertTrue(engine.restorePosition(7.62f, 9f, Direction8.EAST))
        repeat(26) { engine.step(0f, 0f, 1f / 60f) }
        assertEquals(EnemyAiBehaviorState.CHASE, engine.state.enemies.single().aiState)

        // At cautious pace, close the door only once the player's full collider has cleared it.
        val clearX = door.rect.right + scene.playerColliderHalfWidth + 0.01f
        var ticks = 0
        while (engine.state.playerPosition.x < clearX && ticks++ < 120) {
            engine.step(1f, 0f, 1f / 60f)
            assertNull("Suna must reach the door before contact", engine.state.pendingEncounterEnemy)
        }
        assertTrue("Suna must clear the east edge of the door", engine.state.playerPosition.x >= clearX)
        val closed = engine.toggleDoor(doorId) as? DoorToggleResult.Toggled
        assertNotNull("The escape must close the door successfully", closed)
        assertFalse(engine.state.isDoorOpen(doorId))

        // Move slightly south behind partition_west_bottom and wait -> Nurse loses sight and returns to patrol
        repeat(30) { engine.step(0f, 1f, 1f / 60f) }
        repeat(150) { engine.step(0f, 0f, 1f / 60f) }

        val evadedNurse = engine.state.enemies.first { it.config.id == "enemy_west_nurse" }
        assertNull("Player successfully avoided combat with Nurse", engine.state.pendingEncounterEnemy)
        assertTrue(
            "Enemy should drop pursuit into RETURN or PATROL once evaded, got ${evadedNurse.aiState}",
            evadedNurse.aiState == EnemyAiBehaviorState.RETURN || evadedNurse.aiState == EnemyAiBehaviorState.PATROL
        )
    }

    @Test
    fun contactStartsCombatWithExactCreatureReturnsToPositionAndPersistsPermanentDefeatAcrossSaveLoad() {
        val dir = Files.createTempDirectory("suna_enemy_persist_").toFile()
        try {
            val combatConfig = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)
            val scene = loadFullProvisionalStage()

            val combatEngine = CombatEngine(combatConfig, Random(777)).apply { enterOutOfCombatMode() }
            val explorationEngine = ExplorationEngine(scene)

            // Open west door & walk Suna right into enemy_center_patient at (15.5, 6.4)
            explorationEngine.toggleDoor("door_west_corridor")
            assertTrue(explorationEngine.restorePosition(15.5f, 7.15f, Direction8.NORTH))

            // Step until contact occurs
            repeat(30) { explorationEngine.step(0f, -1f, 1f / 60f) }
            val contact = explorationEngine.state.pendingEncounterEnemy
            assertNotNull("Contact with enemy_center_patient must trigger encounter", contact)
            assertEquals("enemy_center_patient", contact!!.config.id)
            assertEquals("patient_restraint", contact.config.combatEnemyId)

            val preCombatPos = explorationEngine.state.playerPosition
            val preCombatFacing = explorationEngine.state.facing
            val preCombatPistolHand = combatEngine.state.weaponStates.getValue(WeaponId.PISTOL).hand
            val preCombatHp = combatEngine.state.playerHp

            // Sync exploration state and start first-person combat against the exact contacted creature
            ExplorationInteractionHandler.syncWorldObjectsToCombatState(explorationEngine, combatEngine)
            val battleState = combatEngine.startExplorationEncounter(
                combatEnemyId = contact.config.combatEnemyId,
                worldEnemyInstanceId = contact.config.id
            )
            assertEquals(CombatPhase.PLAYER_TURN, battleState.phase)
            assertEquals("patient_restraint", battleState.enemy.config.id)
            assertEquals("enemy_center_patient", battleState.activeWorldEnemyId)
            assertEquals(preCombatHp, battleState.playerHp)
            assertEquals(preCombatPistolHand, battleState.weaponStates.getValue(WeaponId.PISTOL).hand)

            // Fight until victory using real combat actions (preserve all existing combat rules!)
            var guard = 0
            while (combatEngine.state.phase != CombatPhase.ENCOUNTER_VICTORY &&
                combatEngine.state.phase != CombatPhase.GAME_OVER &&
                guard < 80
            ) {
                guard++
                val s = combatEngine.state
                when (s.phase) {
                    CombatPhase.PLAYER_TURN -> {
                        val hand = s.activeWeaponAmmo.hand
                        if (hand.isNotEmpty()) {
                            combatEngine.clearSelection()
                            combatEngine.toggleCardSelection(hand.first().id)
                            combatEngine.executePlayerFire()
                        } else if (s.activeWeaponAmmo.reserve.isNotEmpty()) {
                            combatEngine.executeReload()
                        } else {
                            val other = if (s.equippedWeaponId == WeaponId.PISTOL) WeaponId.SHOTGUN else WeaponId.PISTOL
                            if (!s.weaponStates.getValue(other).isDepleted) {
                                combatEngine.switchWeapon(other)
                            } else {
                                combatEngine.executeEmergencyMelee()
                            }
                        }
                    }
                    CombatPhase.PLAYER_FIRING -> combatEngine.transitionToEnemyHitReaction()
                    CombatPhase.ENEMY_HIT_REACT -> combatEngine.beginEnemyTelegraphOrVictory()
                    CombatPhase.ENEMY_NON_ATTACK_ACTION -> combatEngine.finishEnemyTurn()
                    CombatPhase.ENEMY_TELEGRAPH -> {
                        // Timed parry inside window to ensure survival cleanly
                        val mid = (s.enemy.config.parryWindowStart + s.enemy.config.parryWindowEnd) * 0.5f
                        combatEngine.attemptParry(mid)
                        combatEngine.finishEnemyTurn()
                    }
                    CombatPhase.PARRY_RESOLVED, CombatPhase.ENEMY_ATTACK_IMPACT -> combatEngine.finishEnemyTurn()
                    else -> break
                }
            }

            assertEquals(CombatPhase.ENCOUNTER_VICTORY, combatEngine.state.phase)
            assertTrue("patient_restraint" in combatEngine.state.defeatedEnemyIds)
            assertTrue("enemy_center_patient" in combatEngine.state.explorationProgress.defeatedWorldEnemyIds)
            assertTrue(combatEngine.state.progression.totalXpEarned > 0)

            // Mark defeated in explorationEngine & auto-save just like CombatViewModel
            explorationEngine.markWorldEnemyDefeated("enemy_center_patient")
            ExplorationInteractionHandler.syncWorldObjectsToCombatState(explorationEngine, combatEngine)
            val savePayload = combatEngine.exportSaveData(SaveTrigger.AUTO_POST_COMBAT)!!
            assertTrue(repo.save(savePayload, combatConfig) is SaveWriteResult.Success)

            // Return to exploration -> Suna is at exact pre-combat position and patient is permanently gone
            combatEngine.enterOutOfCombatMode()
            explorationEngine.restoreWorldObjects(
                collectedIds = combatEngine.state.explorationProgress.openedContainerIds,
                doorStates = combatEngine.state.explorationProgress.doorStates,
                defeatedWorldEnemyIds = combatEngine.state.explorationProgress.defeatedWorldEnemyIds
            )
            assertEquals(preCombatPos.x, explorationEngine.state.playerPosition.x, 0.001f)
            assertEquals(preCombatPos.y, explorationEngine.state.playerPosition.y, 0.001f)
            assertEquals(2, explorationEngine.state.activeEnemies.size)
            assertTrue(explorationEngine.state.isWorldEnemyDefeated("enemy_center_patient"))
            assertNull(explorationEngine.state.pendingEncounterEnemy)

            // Reload from disk into brand-new CombatEngine + ExplorationEngine -> defeated enemy stays gone forever!
            val loaded = (repo.load(combatConfig) as SaveLoadResult.Loaded).data
            val freshCombat = CombatEngine(combatConfig, Random(888))
            assertTrue(freshCombat.restoreFromSaveData(loaded).isSuccess)
            val expRec = freshCombat.state.explorationProgress
            assertTrue("enemy_center_patient" in expRec.defeatedWorldEnemyIds)

            val freshExploration = ExplorationEngine(scene)
            assertTrue(
                freshExploration.restorePosition(
                    x = expRec.playerPosX!!,
                    y = expRec.playerPosY!!,
                    facing = Direction8.fromId(expRec.playerFacing)!!,
                    collectedIds = expRec.openedContainerIds,
                    doorStates = expRec.doorStates,
                    defeatedWorldEnemyIds = expRec.defeatedWorldEnemyIds
                )
            )
            assertEquals(preCombatPos.x, freshExploration.state.playerPosition.x, 0.002f)
            assertEquals(preCombatPos.y, freshExploration.state.playerPosition.y, 0.002f)
            assertEquals(preCombatFacing, freshExploration.state.facing)
            assertEquals(2, freshExploration.state.activeEnemies.size)
            assertFalse(freshExploration.state.activeEnemies.any { it.config.id == "enemy_center_patient" })

            // Stepping on top of defeated enemy's former spawn triggers ZERO encounter
            repeat(60) { freshExploration.step(0f, 0f, 1f / 60f) }
            assertNull(freshExploration.state.pendingEncounterEnemy)

            // Refuses to re-trigger already defeated world enemy via CombatEngine
            freshCombat.enterOutOfCombatMode()
            val blockedRetry = freshCombat.startExplorationEncounter("patient_restraint", "enemy_center_patient")
            assertEquals(CombatPhase.OUT_OF_COMBAT, blockedRetry.phase)

            // SaveStateValidator rejects blank defeatedWorldEnemyIds
            val tampered = savePayload.copy(
                exploration = savePayload.exploration.copy(defeatedWorldEnemyIds = setOf("  "))
            )
            assertTrue(SaveStateValidator.validate(tampered, combatConfig).isFailure)
        } finally {
            dir.deleteRecursively()
        }
    }
}
