package com.example.exploration

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.save.LocalSaveRepository
import com.example.combat.save.SaveLoadResult
import com.example.combat.save.SaveStateValidator
import com.example.combat.save.SaveTrigger
import com.example.combat.save.SaveWriteResult
import com.example.combat.save.SavedSceneWorldState
import com.example.exploration.config.ExplorationWorldLoader
import com.example.exploration.engine.ExplorationInteractionHandler
import com.example.exploration.engine.ExplorationWorldManager
import com.example.exploration.engine.ExplorationWorldValidator
import com.example.exploration.engine.InteractionOutcome
import com.example.exploration.engine.SceneTransitionResult
import com.example.exploration.model.Direction8
import com.example.exploration.model.ExplorationWorldBundle
import com.example.exploration.model.InteractableType
import com.example.exploration.model.SceneEntryPoint
import com.example.exploration.model.SceneInteractable
import com.example.exploration.model.TransitionCategory
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldRect
import com.example.exploration.model.WorldValidationSeverity
import com.example.investigation.config.InvestigationConfigLoader
import com.example.investigation.engine.InvestigationEngine
import com.example.investigation.model.PuzzleSubmission
import com.example.investigation.model.UnlockCondition
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiSceneWorldTest {

    private fun readAsset(relativePath: String): String {
        val candidates = listOf(
            File("src/main/assets/$relativePath"),
            File("app/src/main/assets/$relativePath")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Asset not found: $relativePath")
        return file.readText()
    }

    private fun loadProvisionalWorld(): ExplorationWorldBundle =
        ExplorationWorldLoader.loadWorldFromReader(
            manifestPath = ExplorationWorldLoader.DEFAULT_WORLD_MANIFEST_PATH,
            readText = ::readAsset
        ).getOrThrow()

    private fun createIntegratedWorld(): Triple<CombatEngine, ExplorationWorldManager, InvestigationEngine> {
        val combatConfig = DefaultCombatConfigs.create()
        val combatEngine = CombatEngine(combatConfig)
        combatEngine.enterOutOfCombatMode()

        val world = loadProvisionalWorld()
        val worldManager = ExplorationWorldManager(world)

        val investigationBundle = InvestigationConfigLoader.parseContentJson(
            readAsset(InvestigationConfigLoader.DEFAULT_PROVISIONAL_CONTENT_PATH)
        ).getOrThrow()
        val investigationEngine = InvestigationEngine(investigationBundle)

        ExplorationInteractionHandler.syncWorldManagerToCombatState(
            worldManager = worldManager,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        return Triple(combatEngine, worldManager, investigationEngine)
    }

    @Test
    fun loadsBothProvisionalScenesFromExternalJsonAndPassesValidation() {
        val world = loadProvisionalWorld()

        assertEquals("provisional_world_v1", world.worldId)
        assertEquals("provisional_test_stage", world.startSceneId)
        assertEquals("entry_stage_start", world.startEntryPointId)
        assertEquals(2, world.scenes.size)

        val stage = world.getScene("provisional_test_stage")
        val annex = world.getScene("provisional_test_annex")
        assertNotNull(stage)
        assertNotNull(annex)

        assertEquals(1, stage!!.floorLevel)
        assertEquals("P1", stage.floorLabel)
        assertEquals(2, annex!!.floorLevel)
        assertEquals("P2", annex.floorLabel)

        assertNotNull(stage.findEntryPoint("entry_stage_start"))
        assertNotNull(stage.findEntryPoint("entry_stage_from_annex_main"))
        assertNotNull(stage.findEntryPoint("entry_stage_from_annex_locked"))
        assertNotNull(annex.findEntryPoint("entry_annex_south"))
        assertNotNull(annex.findEntryPoint("entry_annex_north"))

        val stagePortals = stage.interactables.filter { it.type == InteractableType.SCENE_TRANSITION }
        val annexPortals = annex.interactables.filter { it.type == InteractableType.SCENE_TRANSITION }
        assertEquals(2, stagePortals.size)
        assertEquals(2, annexPortals.size)
        assertTrue(stagePortals.any { it.transitionCategory == TransitionCategory.FLOOR })

        val validation = ExplorationWorldValidator.validate(world)
        assertTrue(
            "Expected provisional world to pass validation, errors: ${validation.errors}",
            validation.isValid
        )
        assertTrue(validation.errors.isEmpty())
    }

    @Test
    fun bidirectionalTransitionMovesBetweenFloorsAtExactEntryPoints() {
        val (combatEngine, worldManager, investigationEngine) = createIntegratedWorld()

        // Start in provisional_test_stage (P1)
        assertEquals("provisional_test_stage", worldManager.currentSceneId)
        assertEquals(4.5f, worldManager.state.playerPosition.x, 0.05f)
        assertEquals(9.0f, worldManager.state.playerPosition.y, 0.05f)

        // Move right in front of exit_stage_to_annex_main (5.0, 15.8)
        worldManager.engine.restorePosition(x = 5.7f, y = 14.9f, facing = Direction8.SOUTH)
        assertEquals("exit_stage_to_annex_main", worldManager.state.nearbyInteractable?.interactable?.id)
        assertEquals("CAMBIAR DE PISO", worldManager.state.nearbyInteractable?.actionLabel)

        val outcomeOut = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine = worldManager.engine,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(outcomeOut is InteractionOutcome.TransitionRequested)
        val reqOut = outcomeOut as InteractionOutcome.TransitionRequested
        assertEquals("provisional_test_annex", reqOut.targetSceneId)
        assertEquals("entry_annex_south", reqOut.targetEntryPointId)

        val transOut = ExplorationInteractionHandler.executeSceneTransition(
            worldManager = worldManager,
            targetSceneId = reqOut.targetSceneId,
            targetEntryPointId = reqOut.targetEntryPointId,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(transOut is SceneTransitionResult.Transitioned)
        assertEquals("provisional_test_annex", worldManager.currentSceneId)
        assertEquals(4.0f, worldManager.state.playerPosition.x, 0.05f)
        assertEquals(9.0f, worldManager.state.playerPosition.y, 0.05f)
        assertEquals(Direction8.NORTH, worldManager.state.facing)
        assertEquals("provisional_test_annex", combatEngine.state.explorationProgress.currentZoneId)

        // Move to exit_annex_to_stage_main (3.3, 9.9) and return to provisional_test_stage
        worldManager.engine.restorePosition(x = 3.9f, y = 9.4f, facing = Direction8.SOUTH)
        assertEquals("exit_annex_to_stage_main", worldManager.state.nearbyInteractable?.interactable?.id)

        val outcomeBack = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine = worldManager.engine,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(outcomeBack is InteractionOutcome.TransitionRequested)
        val reqBack = outcomeBack as InteractionOutcome.TransitionRequested

        val transBack = ExplorationInteractionHandler.executeSceneTransition(
            worldManager = worldManager,
            targetSceneId = reqBack.targetSceneId,
            targetEntryPointId = reqBack.targetEntryPointId,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(transBack is SceneTransitionResult.Transitioned)
        assertEquals("provisional_test_stage", worldManager.currentSceneId)
        assertEquals(5.7f, worldManager.state.playerPosition.x, 0.05f)
        assertEquals(14.9f, worldManager.state.playerPosition.y, 0.05f)
        assertEquals(Direction8.NORTH, worldManager.state.facing)
    }

    @Test
    fun conditionGatedExitRequiresKeyAndSolvedPuzzleBeforeUnlocking() {
        val (combatEngine, worldManager, investigationEngine) = createIntegratedWorld()

        // Position Suna next to exit_stage_to_annex_locked (23.8, 12.3)
        worldManager.engine.restorePosition(x = 23.1f, y = 13.0f, facing = Direction8.EAST)
        assertEquals("exit_stage_to_annex_locked", worldManager.state.nearbyInteractable?.interactable?.id)

        // 1) Neither key nor puzzle solved -> locked
        val lockedInitial = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine = worldManager.engine,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(lockedInitial is InteractionOutcome.TransitionLocked)
        assertEquals("provisional_test_stage", worldManager.currentSceneId)

        // 2) Only key collected -> still locked because puzzle_code_01 is unsolved
        investigationEngine.collectKey("key_test_01")
        val lockedPartial = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine = worldManager.engine,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(lockedPartial is InteractionOutcome.TransitionLocked)

        // 3) Solve puzzle_code_01 (solutionCode = "4072")
        val puzzleRes = ExplorationInteractionHandler.submitPuzzleSolution(
            puzzleId = "puzzle_code_01",
            submission = PuzzleSubmission.CodeInput("4072"),
            investigationEngine = investigationEngine,
            explorationEngine = worldManager.engine,
            combatEngine = combatEngine
        )
        assertTrue(puzzleRes is com.example.investigation.engine.PuzzleAttemptResult.Solved)

        // 4) Interact again -> unlocks and requests transition to entry_annex_north
        val unlocked = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine = worldManager.engine,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(unlocked is InteractionOutcome.TransitionRequested)
        val req = unlocked as InteractionOutcome.TransitionRequested
        assertTrue(req.wasJustUnlocked)
        assertEquals("provisional_test_annex", req.targetSceneId)
        assertEquals("entry_annex_north", req.targetEntryPointId)
        assertTrue("exit_stage_to_annex_locked" in investigationEngine.state.unlockedDoorIds)

        val trans = ExplorationInteractionHandler.executeSceneTransition(
            worldManager = worldManager,
            targetSceneId = req.targetSceneId,
            targetEntryPointId = req.targetEntryPointId,
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(trans is SceneTransitionResult.Transitioned)
        assertEquals("provisional_test_annex", worldManager.currentSceneId)
        assertEquals(12.6f, worldManager.state.playerPosition.x, 0.05f)
        assertEquals(2.3f, worldManager.state.playerPosition.y, 0.05f)
    }

    @Test
    fun conditionGatedExitSupportsEvidenceAndEventFlags() {
        val baseWorld = loadProvisionalWorld()
        val stage = baseWorld.getScene("provisional_test_stage")!!
        val customExit = SceneInteractable(
            id = "exit_flag_and_evidence_test",
            type = InteractableType.SCENE_TRANSITION,
            label = "ACCESO CONDICIONAL",
            rect = WorldRect(4.0f, 10.2f, 1.0f, 0.8f),
            interactionRadius = 1.6f,
            unlockCondition = UnlockCondition.AllOf(
                listOf(
                    UnlockCondition.HasEvidence("clue_test_01"),
                    UnlockCondition.HasFlag("evt_power_restored")
                )
            ),
            lockHint = "Requiere evidencia y evento",
            targetSceneId = "provisional_test_annex",
            targetEntryPointId = "entry_annex_south",
            transitionCategory = TransitionCategory.SECTOR
        )
        val modifiedWorld = baseWorld.copy(
            scenes = baseWorld.scenes + (stage.sceneId to stage.copy(interactables = stage.interactables + customExit))
        )
        val combatEngine = CombatEngine(DefaultCombatConfigs.create()).also { it.enterOutOfCombatMode() }
        val worldManager = ExplorationWorldManager(modifiedWorld)
        val invEngine = InvestigationEngine(
            InvestigationConfigLoader.parseContentJson(
                readAsset(InvestigationConfigLoader.DEFAULT_PROVISIONAL_CONTENT_PATH)
            ).getOrThrow()
        )

        worldManager.engine.restorePosition(x = 4.5f, y = 9.7f, facing = Direction8.SOUTH)
        assertEquals("exit_flag_and_evidence_test", worldManager.state.nearbyInteractable?.interactable?.id)

        val locked1 = ExplorationInteractionHandler.interactWithNearby(worldManager.engine, combatEngine, invEngine)
        assertTrue(locked1 is InteractionOutcome.TransitionLocked)

        invEngine.discoverEvidence("clue_test_01")
        val locked2 = ExplorationInteractionHandler.interactWithNearby(worldManager.engine, combatEngine, invEngine)
        assertTrue(locked2 is InteractionOutcome.TransitionLocked)

        invEngine.setEventFlag("evt_power_restored")
        val unlocked = ExplorationInteractionHandler.interactWithNearby(worldManager.engine, combatEngine, invEngine)
        assertTrue(unlocked is InteractionOutcome.TransitionRequested)
    }

    @Test
    fun preservesIndependentPerSceneStateAcrossRoundTripTransitions() {
        val (combatEngine, worldManager, investigationEngine) = createIntegratedWorld()

        // --- Mutate provisional_test_stage (P1) ---
        // 1) Open door_west_corridor (x=8.15, y=8.0, w=0.7, h=2.0 -> center 8.5, 9.0)
        worldManager.engine.restorePosition(x = 7.4f, y = 9.0f, facing = Direction8.EAST)
        val stageDoor = ExplorationInteractionHandler.interactWithNearby(
            worldManager.engine, combatEngine, investigationEngine
        )
        assertTrue(stageDoor is InteractionOutcome.DoorChanged && stageDoor.isNowOpen)

        // 2) Collect ammo_pistol_west_01 (x=2.0, y=6.4, w=0.85, h=0.7 -> center 2.425, 6.75)
        worldManager.engine.restorePosition(x = 2.4f, y = 7.3f, facing = Direction8.NORTH)
        val stageAmmo = ExplorationInteractionHandler.interactWithNearby(
            worldManager.engine, combatEngine, investigationEngine
        )
        assertTrue(stageAmmo is InteractionOutcome.ResourceCollected)

        // 3) Defeat enemy_west_nurse
        worldManager.engine.markWorldEnemyDefeated("enemy_west_nurse")
        worldManager.snapshotCurrentScene()

        // --- Transition to provisional_test_annex (P2) ---
        val toAnnex = ExplorationInteractionHandler.executeSceneTransition(
            worldManager = worldManager,
            targetSceneId = "provisional_test_annex",
            targetEntryPointId = "entry_annex_south",
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(toAnnex is SceneTransitionResult.Transitioned)

        // Verify annex starts fresh (door closed, pickups present, enemy alive)
        assertFalse(worldManager.state.isDoorOpen("door_annex_central"))
        assertFalse("ammo_pistol_annex_01" in worldManager.state.collectedInteractableIds)
        assertFalse("enemy_annex_nurse_01" in worldManager.state.defeatedWorldEnemyIds)
        assertTrue(worldManager.state.enemies.any { it.config.id == "enemy_annex_nurse_01" && !it.isDefeated })

        // --- Mutate provisional_test_annex (P2) ---
        // 1) Open door_annex_central (8.15, 4.5)
        worldManager.engine.restorePosition(x = 7.2f, y = 5.6f, facing = Direction8.EAST)
        val annexDoor = ExplorationInteractionHandler.interactWithNearby(
            worldManager.engine, combatEngine, investigationEngine
        )
        assertTrue(annexDoor is InteractionOutcome.DoorChanged && annexDoor.isNowOpen)

        // 2) Collect ammo_pistol_annex_01 (2.0, 2.0)
        worldManager.engine.restorePosition(x = 2.6f, y = 2.5f, facing = Direction8.NORTH_WEST)
        val annexAmmo = ExplorationInteractionHandler.interactWithNearby(
            worldManager.engine, combatEngine, investigationEngine
        )
        assertTrue(annexAmmo is InteractionOutcome.ResourceCollected)

        // 3) Defeat enemy_annex_nurse_01
        worldManager.engine.markWorldEnemyDefeated("enemy_annex_nurse_01")
        worldManager.snapshotCurrentScene()

        // --- Return to provisional_test_stage (P1) ---
        val backToStage = ExplorationInteractionHandler.executeSceneTransition(
            worldManager = worldManager,
            targetSceneId = "provisional_test_stage",
            targetEntryPointId = "entry_stage_from_annex_main",
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(backToStage is SceneTransitionResult.Transitioned)

        // Verify P1 retained all mutations independently
        assertTrue(worldManager.state.isDoorOpen("door_west_corridor"))
        assertTrue("ammo_pistol_west_01" in worldManager.state.collectedInteractableIds)
        assertTrue("enemy_west_nurse" in worldManager.state.defeatedWorldEnemyIds)
        assertFalse("med_bandage_west_01" in worldManager.state.collectedInteractableIds)
        assertFalse("enemy_center_surgeon" in worldManager.state.defeatedWorldEnemyIds)

        // --- Transition back to provisional_test_annex (P2) ---
        val backToAnnex = ExplorationInteractionHandler.executeSceneTransition(
            worldManager = worldManager,
            targetSceneId = "provisional_test_annex",
            targetEntryPointId = "entry_annex_south",
            combatEngine = combatEngine,
            investigationEngine = investigationEngine
        )
        assertTrue(backToAnnex is SceneTransitionResult.Transitioned)

        // Verify P2 retained all its mutations independently
        assertTrue(worldManager.state.isDoorOpen("door_annex_central"))
        assertTrue("ammo_pistol_annex_01" in worldManager.state.collectedInteractableIds)
        assertTrue("enemy_annex_nurse_01" in worldManager.state.defeatedWorldEnemyIds)
        assertFalse("med_bandage_annex_01" in worldManager.state.collectedInteractableIds)
    }

    @Test
    fun localSaveAndLoadRestoresActiveScenePositionAndAllPerSceneStates() {
        val (combatEngine, worldManager, investigationEngine) = createIntegratedWorld()
        val tempDir = Files.createTempDirectory("suna_multiscene_save_test").toFile()
        try {
            val repo = LocalSaveRepository(tempDir)

            // Mutate P1
            worldManager.engine.restorePosition(x = 7.4f, y = 9.0f, facing = Direction8.EAST)
            ExplorationInteractionHandler.interactWithNearby(worldManager.engine, combatEngine, investigationEngine)
            worldManager.engine.restorePosition(x = 2.4f, y = 7.3f, facing = Direction8.NORTH)
            ExplorationInteractionHandler.interactWithNearby(worldManager.engine, combatEngine, investigationEngine)
            worldManager.engine.markWorldEnemyDefeated("enemy_west_nurse")

            // Transition to P2 and mutate P2
            ExplorationInteractionHandler.executeSceneTransition(
                worldManager = worldManager,
                targetSceneId = "provisional_test_annex",
                targetEntryPointId = "entry_annex_south",
                combatEngine = combatEngine,
                investigationEngine = investigationEngine
            )
            worldManager.engine.restorePosition(x = 7.2f, y = 5.6f, facing = Direction8.EAST)
            ExplorationInteractionHandler.interactWithNearby(worldManager.engine, combatEngine, investigationEngine)
            worldManager.engine.markWorldEnemyDefeated("enemy_annex_nurse_01")

            // Stand at a custom position inside P2 and save manually
            worldManager.engine.restorePosition(x = 12.2f, y = 7.5f, facing = Direction8.WEST)
            ExplorationInteractionHandler.syncWorldManagerToCombatState(
                worldManager = worldManager,
                combatEngine = combatEngine,
                investigationEngine = investigationEngine
            )

            val payload = combatEngine.exportSaveData(SaveTrigger.MANUAL)
            assertNotNull(payload)
            val writeResult = repo.save(payload!!, combatEngine.config)
            assertTrue("Save failed: $writeResult", writeResult is SaveWriteResult.Success)

            // Load into brand-new engines
            val reloadedConfig = DefaultCombatConfigs.create()
            val loadResult = repo.load(reloadedConfig)
            assertTrue("Load failed: $loadResult", loadResult is SaveLoadResult.Loaded)
            val loadedData = (loadResult as SaveLoadResult.Loaded).data

            val newCombat = CombatEngine(reloadedConfig)
            val restoredState = newCombat.restoreFromSaveData(loadedData).getOrThrow()
            val newInv = InvestigationEngine(
                InvestigationConfigLoader.parseContentJson(
                    readAsset(InvestigationConfigLoader.DEFAULT_PROVISIONAL_CONTENT_PATH)
                ).getOrThrow()
            )
            val newWorldManager = ExplorationWorldManager(loadProvisionalWorld())
            newInv.restoreFromRecord(restoredState.explorationProgress)
            newWorldManager.restoreFromSaveRecord(restoredState.explorationProgress)

            // Verify P2 active scene + exact coordinates + P2 state
            assertEquals("provisional_test_annex", newWorldManager.currentSceneId)
            assertEquals(12.2f, newWorldManager.state.playerPosition.x, 0.05f)
            assertEquals(7.5f, newWorldManager.state.playerPosition.y, 0.05f)
            assertEquals(Direction8.WEST, newWorldManager.state.facing)
            assertTrue(newWorldManager.state.isDoorOpen("door_annex_central"))
            assertTrue("enemy_annex_nurse_01" in newWorldManager.state.defeatedWorldEnemyIds)
            assertTrue("provisional_test_stage" in newWorldManager.visitedScenes)
            assertTrue("provisional_test_annex" in newWorldManager.visitedScenes)

            // Transition back to P1 and verify P1 state survived save/load intact
            val backToStage = ExplorationInteractionHandler.executeSceneTransition(
                worldManager = newWorldManager,
                targetSceneId = "provisional_test_stage",
                targetEntryPointId = "entry_stage_from_annex_main",
                combatEngine = newCombat,
                investigationEngine = newInv
            )
            assertTrue(backToStage is SceneTransitionResult.Transitioned)
            assertTrue(newWorldManager.state.isDoorOpen("door_west_corridor"))
            assertTrue("ammo_pistol_west_01" in newWorldManager.state.collectedInteractableIds)
            assertTrue("enemy_west_nurse" in newWorldManager.state.defeatedWorldEnemyIds)

            // Also verify SaveStateValidator rejects corrupted blank sceneStates keys
            val corrupted = loadedData.copy(
                exploration = loadedData.exploration.copy(
                    sceneStates = mapOf("" to SavedSceneWorldState())
                )
            )
            assertTrue(SaveStateValidator.validate(corrupted, reloadedConfig).isFailure)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun validatorDetectsMissingTargetSceneMissingEntryPointAndBlockedEntryPoint() {
        val validWorld = loadProvisionalWorld()
        val stage = validWorld.getScene("provisional_test_stage")!!

        // 1) Unknown target scene
        val brokenScenePortal = SceneInteractable(
            id = "exit_broken_scene",
            type = InteractableType.SCENE_TRANSITION,
            label = "DESTINO ROTO",
            rect = WorldRect(4.0f, 10.0f, 1.0f, 0.8f),
            targetSceneId = "nonexistent_ward_99",
            targetEntryPointId = "entry_nowhere"
        )
        val worldWithBadScene = validWorld.copy(
            scenes = validWorld.scenes + (stage.sceneId to stage.copy(interactables = stage.interactables + brokenScenePortal))
        )
        val resBadScene = ExplorationWorldValidator.validate(worldWithBadScene)
        assertFalse(resBadScene.isValid)
        assertTrue(resBadScene.errors.any { it.code == "UNKNOWN_TARGET_SCENE" })

        // 2) Existing target scene, unknown entry point
        val brokenEntryPortal = SceneInteractable(
            id = "exit_broken_entry",
            type = InteractableType.SCENE_TRANSITION,
            label = "ENTRADA ROTA",
            rect = WorldRect(4.0f, 10.0f, 1.0f, 0.8f),
            targetSceneId = "provisional_test_annex",
            targetEntryPointId = "entry_does_not_exist"
        )
        val worldWithBadEntry = validWorld.copy(
            scenes = validWorld.scenes + (stage.sceneId to stage.copy(interactables = stage.interactables + brokenEntryPortal))
        )
        val resBadEntry = ExplorationWorldValidator.validate(worldWithBadEntry)
        assertFalse(resBadEntry.isValid)
        assertTrue(resBadEntry.errors.any { it.code == "UNKNOWN_TARGET_ENTRY_POINT" })

        // 3) Entry point placed inside solid perimeter wall (0.2, 0.2)
        val blockedEntry = SceneEntryPoint(
            id = "entry_inside_wall",
            position = Vec2(0.2f, 0.2f),
            facing = Direction8.SOUTH
        )
        val worldWithBlockedEntry = validWorld.copy(
            scenes = validWorld.scenes + (stage.sceneId to stage.copy(entryPoints = stage.entryPoints + blockedEntry))
        )
        val resBlocked = ExplorationWorldValidator.validate(worldWithBlockedEntry)
        assertFalse(resBlocked.isValid)
        assertTrue(resBlocked.errors.any { it.code == "BLOCKED_ENTRY_POINT" })

        // 4) Missing start scene & missing start entry point
        val worldBadStart = validWorld.copy(startSceneId = "ghost_scene")
        val resBadStart = ExplorationWorldValidator.validate(worldBadStart)
        assertFalse(resBadStart.isValid)
        assertTrue(resBadStart.errors.any { it.code == "MISSING_START_SCENE" })

        val worldBadStartEntry = validWorld.copy(startEntryPointId = "ghost_entry")
        val resBadStartEntry = ExplorationWorldValidator.validate(worldBadStartEntry)
        assertFalse(resBadStartEntry.isValid)
        assertTrue(resBadStartEntry.errors.any { it.code == "MISSING_START_ENTRY_POINT" })

        // 5) Self-transition emits a warning (not an error)
        val selfPortal = SceneInteractable(
            id = "exit_self_loop",
            type = InteractableType.SCENE_TRANSITION,
            label = "BUCLE",
            rect = WorldRect(4.0f, 10.0f, 1.0f, 0.8f),
            targetSceneId = "provisional_test_stage",
            targetEntryPointId = "entry_stage_start"
        )
        val worldWithSelfLoop = validWorld.copy(
            scenes = validWorld.scenes + (stage.sceneId to stage.copy(interactables = stage.interactables + selfPortal))
        )
        val resSelf = ExplorationWorldValidator.validate(worldWithSelfLoop)
        assertTrue(resSelf.isValid)
        assertTrue(resSelf.issues.any { it.code == "SELF_SCENE_TRANSITION" && it.severity == WorldValidationSeverity.WARNING })

        // 6) Runtime transition to invalid destination fails gracefully without corrupting active scene
        val manager = ExplorationWorldManager(validWorld)
        val invalidMove = manager.transitionTo("ghost_scene", "ghost_entry")
        assertTrue(invalidMove is SceneTransitionResult.InvalidDestination)
        assertEquals("provisional_test_stage", manager.currentSceneId)
    }

    @Test
    fun manifestAndTransitionsParsersRejectDuplicateIdentifiers() {
        val dupManifest = """
            {
              "worldId": "dup_test",
              "startSceneId": "scene_a",
              "scenes": [
                { "sceneId": "scene_a", "sceneConfigPath": "a.json" },
                { "sceneId": "scene_a", "sceneConfigPath": "b.json" }
              ]
            }
        """.trimIndent()
        assertTrue(ExplorationWorldLoader.parseWorldManifestJson(dupManifest).isFailure)

        val dupTransitions = """
            {
              "entryPoints": [
                { "id": "ep_1", "x": 2.0, "y": 2.0 },
                { "id": "ep_1", "x": 4.0, "y": 4.0 }
              ],
              "exits": []
            }
        """.trimIndent()
        assertTrue(ExplorationWorldLoader.parseSceneTransitionsJson(dupTransitions).isFailure)
    }
}
