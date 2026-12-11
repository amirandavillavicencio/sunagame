package com.example.investigation

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.save.LocalSaveRepository
import com.example.combat.save.SaveLoadResult
import com.example.combat.save.SaveStateValidator
import com.example.combat.save.SaveTrigger
import com.example.combat.save.SaveWriteResult
import com.example.exploration.config.ExplorationSceneLoader
import com.example.exploration.engine.ExplorationEngine
import com.example.exploration.engine.ExplorationInteractionHandler
import com.example.exploration.engine.InteractionOutcome
import com.example.exploration.model.Direction8
import com.example.exploration.model.InteractableType
import com.example.investigation.config.InvestigationConfigLoader
import com.example.investigation.engine.InvestigationEngine
import com.example.investigation.engine.PuzzleAttemptResult
import com.example.investigation.model.EvidenceCategory
import com.example.investigation.model.PuzzleMechanicType
import com.example.investigation.model.PuzzleSubmission
import com.example.investigation.model.UnlockCondition
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvestigationSystemTest {

    private fun readAsset(relativePath: String): String {
        val candidates = listOf(
            File("src/main/assets/$relativePath"),
            File("app/src/main/assets/$relativePath")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Asset not found: $relativePath")
        return file.readText()
    }

    private fun createIntegratedEngines(): Triple<CombatEngine, ExplorationEngine, InvestigationEngine> {
        val combatConfig = DefaultCombatConfigs.create()
        val combatEngine = CombatEngine(combatConfig)
        combatEngine.enterOutOfCombatMode()

        val baseScene = ExplorationSceneLoader.parseSceneJson(
            readAsset(ExplorationSceneLoader.DEFAULT_PROVISIONAL_SCENE_PATH)
        ).getOrThrow()
        val interactables = ExplorationSceneLoader.parseInteractablesJson(
            readAsset(ExplorationSceneLoader.DEFAULT_PROVISIONAL_INTERACTABLES_PATH)
        ).getOrThrow()
        val enemies = ExplorationSceneLoader.parseEnemiesJson(
            readAsset(ExplorationSceneLoader.DEFAULT_PROVISIONAL_ENEMIES_PATH)
        ).getOrThrow()
        val (investigationNodes, doorLocks) = ExplorationSceneLoader.parseInvestigationNodesJson(
            readAsset(ExplorationSceneLoader.DEFAULT_PROVISIONAL_INVESTIGATION_NODES_PATH)
        ).getOrThrow()
        val sceneWithAll = ExplorationSceneLoader.mergeInvestigationNodes(
            scene = baseScene.copy(interactables = interactables, enemies = enemies),
            nodes = investigationNodes,
            doorLocks = doorLocks
        )
        val explorationEngine = ExplorationEngine(sceneWithAll)

        val contentBundle = InvestigationConfigLoader.parseContentJson(
            readAsset(InvestigationConfigLoader.DEFAULT_PROVISIONAL_CONTENT_PATH)
        ).getOrThrow()
        val investigationEngine = InvestigationEngine(contentBundle)

        return Triple(combatEngine, explorationEngine, investigationEngine)
    }

    @Test
    fun externalJsonAssetsLoadAllInvestigationContentAndSceneNodesCleanly() {
        val content = InvestigationConfigLoader.parseContentJson(
            readAsset(InvestigationConfigLoader.DEFAULT_PROVISIONAL_CONTENT_PATH)
        ).getOrThrow()
        assertTrue(content.evidences.containsKey("clue_test_01"))
        assertTrue(content.evidences.containsKey("doc_test_01"))
        assertTrue(content.evidences.containsKey("evidence_test_01"))
        assertTrue(content.evidences.containsKey("evidence_puzzle_reward_01"))
        assertTrue(content.keys.containsKey("key_test_01"))
        assertTrue(content.inspections.containsKey("inspect_point_01"))
        assertTrue(content.puzzles.containsKey("puzzle_code_01"))
        assertTrue(content.puzzles.containsKey("puzzle_seq_01"))

        val (nodes, locks) = ExplorationSceneLoader.parseInvestigationNodesJson(
            readAsset(ExplorationSceneLoader.DEFAULT_PROVISIONAL_INVESTIGATION_NODES_PATH)
        ).getOrThrow()
        assertEquals(1, locks.size)
        assertEquals("door_east_wing", locks.first().doorId)
        assertEquals("key_test_01", locks.first().requiredKeyId)
        assertEquals(6, nodes.size)
        assertEquals(nodes.size, nodes.map { it.id }.toSet().size)
        assertTrue(nodes.any { it.type == InteractableType.INSPECT_POINT })
        assertTrue(nodes.any { it.type == InteractableType.EVIDENCE_PICKUP })
        assertTrue(nodes.any { it.type == InteractableType.KEY_PICKUP })
        assertTrue(nodes.any { it.type == InteractableType.PUZZLE_TERMINAL })
    }

    @Test
    fun inspectingObjectUnlocksEvidenceAndAwardsOneTimeXpWithoutDuplication() {
        val (combatEngine, explorationEngine, investigationEngine) = createIntegratedEngines()

        // Move Suna directly beside node_inspect_01 (x=2.1, y=9.4)
        explorationEngine.restorePosition(2.1f, 9.4f, Direction8.SOUTH)
        assertEquals("node_inspect_01", explorationEngine.state.nearbyInteractable?.interactable?.id)

        val firstOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(firstOutcome is InteractionOutcome.InspectionOpened)
        val opened = firstOutcome as InteractionOutcome.InspectionOpened
        assertEquals("inspect_point_01", opened.inspection.id)
        assertEquals("clue_test_01", opened.discoveredEvidence?.id)
        assertEquals(25, opened.xpGained)
        assertEquals(25, combatEngine.state.progression.totalXpEarned)
        assertTrue("clue_test_01" in investigationEngine.state.discoveredEvidenceIds)
        assertTrue("flag_inspected_01" in investigationEngine.state.activeFlags)

        // Inspecting the same object a second time must NEVER duplicate XP or evidence
        val secondOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(secondOutcome is InteractionOutcome.InspectionOpened)
        val reopened = secondOutcome as InteractionOutcome.InspectionOpened
        assertEquals(0, reopened.xpGained)
        assertEquals(null, reopened.discoveredEvidence)
        assertEquals(25, combatEngine.state.progression.totalXpEarned)
    }

    @Test
    fun collectingEvidencesPopulatesNotebookCategoriesAndConsumesWorldPickups() {
        val (combatEngine, explorationEngine, investigationEngine) = createIntegratedEngines()

        // 1. Collect non-important document (grants flag_doc_test_01, 0 XP)
        explorationEngine.restorePosition(2.1f, 14.6f, Direction8.SOUTH)
        val docOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(docOutcome is InteractionOutcome.EvidenceCollected)
        assertEquals(0, (docOutcome as InteractionOutcome.EvidenceCollected).xpGained)
        assertEquals(0, combatEngine.state.progression.totalXpEarned)
        assertTrue("doc_test_01" in investigationEngine.state.discoveredEvidenceIds)
        assertTrue("flag_doc_test_01" in investigationEngine.state.activeFlags)
        assertTrue(explorationEngine.state.isInteractableCollected("node_doc_01"))

        // 2. Collect important evidence (grants +25 XP once)
        explorationEngine.restorePosition(19.2f, 2.0f, Direction8.EAST)
        val evOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(evOutcome is InteractionOutcome.EvidenceCollected)
        assertEquals(25, (evOutcome as InteractionOutcome.EvidenceCollected).xpGained)
        assertEquals(25, combatEngine.state.progression.totalXpEarned)
        assertTrue(explorationEngine.state.isInteractableCollected("node_evidence_01"))

        // Notebook filters cleanly by category
        assertEquals(1, investigationEngine.discoveredEvidences(EvidenceCategory.DOCUMENT).size)
        assertEquals(1, investigationEngine.discoveredEvidences(EvidenceCategory.EVIDENCE).size)
        assertEquals(0, investigationEngine.discoveredEvidences(EvidenceCategory.CLUE).size)
        assertEquals(2, investigationEngine.discoveredEvidences(null).size)
    }

    @Test
    fun lockedDoorBlocksWithoutKeyAndUnlocksPermanentlyWithCollectedKey() {
        val (combatEngine, explorationEngine, investigationEngine) = createIntegratedEngines()

        // Stand in clear walkable corridor west of door_east_wing (x=17.15..17.85, y=3.0..5.0; north alcove wall is y=4.0..5.0)
        assertTrue(explorationEngine.restorePosition(16.4f, 3.45f, Direction8.EAST))
        assertEquals("door_east_wing", explorationEngine.state.nearbyInteractable?.interactable?.id)

        // Attempting to open without key_test_01 fails and door stays closed/solid
        val lockedOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(lockedOutcome is InteractionOutcome.DoorLocked)
        assertFalse(explorationEngine.state.isDoorOpen("door_east_wing"))

        // Walk to node_key_01 (x=10.2, y=2.0) and collect key_test_01
        explorationEngine.restorePosition(10.2f, 2.0f, Direction8.NORTH)
        val keyOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(keyOutcome is InteractionOutcome.KeyCollected)
        assertEquals("key_test_01", (keyOutcome as InteractionOutcome.KeyCollected).key.id)
        assertTrue("key_test_01" in investigationEngine.state.collectedKeyIds)
        assertTrue(explorationEngine.state.isInteractableCollected("node_key_01"))

        // Return to door_east_wing: now unlocks permanently and opens passage
        assertTrue(explorationEngine.restorePosition(16.4f, 3.45f, Direction8.EAST))
        val unlockOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(unlockOutcome is InteractionOutcome.DoorChanged)
        val doorChanged = unlockOutcome as InteractionOutcome.DoorChanged
        assertTrue(doorChanged.wasJustUnlocked)
        assertTrue(doorChanged.isNowOpen)
        assertTrue("door_east_wing" in investigationEngine.state.unlockedDoorIds)

        // Closing and reopening does not report locked or re-unlock
        val closeOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        ) as InteractionOutcome.DoorChanged
        assertFalse(closeOutcome.isNowOpen)
        assertFalse(closeOutcome.wasJustUnlocked)

        val reopenOutcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        ) as InteractionOutcome.DoorChanged
        assertTrue(reopenOutcome.isNowOpen)
        assertFalse(reopenOutcome.wasJustUnlocked)
    }

    @Test
    fun composableUnlockConditionsEvaluateKeysEvidencesFlagsPuzzlesAndCompoundLogic() {
        val (_, _, investigationEngine) = createIntegratedEngines()

        val compoundAll = UnlockCondition.AllOf(
            listOf(
                UnlockCondition.HasKey("key_test_01"),
                UnlockCondition.HasEvidence("clue_test_01"),
                UnlockCondition.HasFlag("flag_custom_event")
            )
        )
        assertFalse(investigationEngine.evaluateCondition(compoundAll).isSatisfied)

        investigationEngine.collectKey("key_test_01")
        investigationEngine.discoverEvidence("clue_test_01")
        assertFalse(investigationEngine.evaluateCondition(compoundAll).isSatisfied)

        investigationEngine.setEventFlag("flag_custom_event")
        assertTrue(investigationEngine.evaluateCondition(compoundAll).isSatisfied)

        val compoundAny = UnlockCondition.AnyOf(
            listOf(
                UnlockCondition.SolvedPuzzle("puzzle_code_01"),
                UnlockCondition.InspectedObject("inspect_point_01")
            )
        )
        assertFalse(investigationEngine.evaluateCondition(compoundAny).isSatisfied)
        investigationEngine.inspectObject("inspect_point_01")
        assertTrue(investigationEngine.evaluateCondition(compoundAny).isSatisfied)
    }

    @Test
    fun configurableJsonPuzzlesSupportCodeLockSequenceAndMultipleChoiceWithOneTimeXp() {
        val (combatEngine, explorationEngine, investigationEngine) = createIntegratedEngines()

        // 1. CODE_LOCK puzzle_code_01
        explorationEngine.restorePosition(15.6f, 2.0f, Direction8.NORTH)
        val codeOpen = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(codeOpen is InteractionOutcome.PuzzleOpened)

        val wrongCode = ExplorationInteractionHandler.submitPuzzleSolution(
            puzzleId = "puzzle_code_01",
            submission = PuzzleSubmission.CodeInput("0000"),
            investigationEngine = investigationEngine,
            explorationEngine = explorationEngine,
            combatEngine = combatEngine
        )
        assertTrue(wrongCode is PuzzleAttemptResult.Incorrect)
        assertEquals(0, combatEngine.state.progression.totalXpEarned)

        val solvedCode = ExplorationInteractionHandler.submitPuzzleSolution(
            puzzleId = "puzzle_code_01",
            submission = PuzzleSubmission.CodeInput("4072"),
            investigationEngine = investigationEngine,
            explorationEngine = explorationEngine,
            combatEngine = combatEngine
        )
        assertTrue(solvedCode is PuzzleAttemptResult.Solved)
        val solvedObj = solvedCode as PuzzleAttemptResult.Solved
        assertEquals(55, solvedObj.xpGain?.xpGained)
        assertEquals("evidence_puzzle_reward_01", solvedObj.grantedEvidence?.id)
        assertTrue("flag_puzzle_code_01_solved" in investigationEngine.state.activeFlags)
        assertEquals(55, combatEngine.state.progression.totalXpEarned)

        // Retrying an already solved puzzle grants zero duplicate XP
        val retryCode = ExplorationInteractionHandler.submitPuzzleSolution(
            puzzleId = "puzzle_code_01",
            submission = PuzzleSubmission.CodeInput("4072"),
            investigationEngine = investigationEngine,
            explorationEngine = explorationEngine,
            combatEngine = combatEngine
        )
        assertTrue(retryCode is PuzzleAttemptResult.AlreadySolved)
        assertEquals(55, combatEngine.state.progression.totalXpEarned)

        // 2. SEQUENCE puzzle_seq_01 is locked until flag_doc_test_01 is acquired
        explorationEngine.restorePosition(23.3f, 5.8f, Direction8.EAST)
        val seqLocked = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(seqLocked is InteractionOutcome.PuzzleLocked)

        // Discover doc_test_01 -> sets flag_doc_test_01 -> unlocks puzzle_seq_01
        investigationEngine.discoverEvidence("doc_test_01")
        val seqOpen = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine, combatEngine, investigationEngine
        )
        assertTrue(seqOpen is InteractionOutcome.PuzzleOpened)

        val wrongSeq = ExplorationInteractionHandler.submitPuzzleSolution(
            puzzleId = "puzzle_seq_01",
            submission = PuzzleSubmission.SequenceInput(listOf("OPT_A", "OPT_B", "OPT_C")),
            investigationEngine = investigationEngine,
            explorationEngine = explorationEngine,
            combatEngine = combatEngine
        )
        assertTrue(wrongSeq is PuzzleAttemptResult.Incorrect)

        val solvedSeq = ExplorationInteractionHandler.submitPuzzleSolution(
            puzzleId = "puzzle_seq_01",
            submission = PuzzleSubmission.SequenceInput(listOf("OPT_A", "OPT_C", "OPT_B")),
            investigationEngine = investigationEngine,
            explorationEngine = explorationEngine,
            combatEngine = combatEngine
        )
        assertTrue(solvedSeq is PuzzleAttemptResult.Solved)
        assertEquals(110, combatEngine.state.progression.totalXpEarned)
        assertTrue("flag_zone_test_unlocked" in investigationEngine.state.activeFlags)

        // 3. MULTIPLE_CHOICE puzzle parsed from custom external JSON
        val choiceJson = """
            {
              "evidences": [],
              "keys": [],
              "inspections": [],
              "puzzles": [
                {
                  "id": "puzzle_choice_json_01",
                  "title": "Selector de prueba",
                  "promptText": "Selecciona la opción válida configurada en JSON.",
                  "mechanic": "MULTIPLE_CHOICE",
                  "options": [
                    { "id": "CH_1", "label": "Opción 1" },
                    { "id": "CH_2", "label": "Opción 2" }
                  ],
                  "solutionOptionId": "CH_2",
                  "rewardFlag": "flag_choice_ok"
                }
              ]
            }
        """.trimIndent()
        val parsedChoiceBundle = InvestigationConfigLoader.parseContentJson(choiceJson).getOrThrow()
        assertEquals(PuzzleMechanicType.MULTIPLE_CHOICE, parsedChoiceBundle.puzzles["puzzle_choice_json_01"]?.mechanic)
        val choiceEngine = InvestigationEngine(parsedChoiceBundle)
        assertTrue(
            choiceEngine.submitPuzzleAnswer("puzzle_choice_json_01", PuzzleSubmission.ChoiceInput("CH_1"))
                is PuzzleAttemptResult.Incorrect
        )
        assertTrue(
            choiceEngine.submitPuzzleAnswer("puzzle_choice_json_01", PuzzleSubmission.ChoiceInput("CH_2"))
                is PuzzleAttemptResult.Solved
        )
        assertTrue("flag_choice_ok" in choiceEngine.state.activeFlags)
    }

    @Test
    fun investigationProgressAndOneTimeXpGuardsPersistAcrossSaveAndReload() {
        val (combatEngine, explorationEngine, investigationEngine) = createIntegratedEngines()
        val tempDir = Files.createTempDirectory("suna_investigation_save_test").toFile()
        val saveRepo = LocalSaveRepository(tempDir)
        try {
            // Perform inspection (+25 XP), collect key, unlock door, and solve code puzzle (+55 XP)
            explorationEngine.restorePosition(2.1f, 9.4f, Direction8.SOUTH)
            ExplorationInteractionHandler.interactWithNearby(explorationEngine, combatEngine, investigationEngine)

            explorationEngine.restorePosition(10.2f, 2.0f, Direction8.NORTH)
            ExplorationInteractionHandler.interactWithNearby(explorationEngine, combatEngine, investigationEngine)

            assertTrue(explorationEngine.restorePosition(16.4f, 3.45f, Direction8.EAST))
            ExplorationInteractionHandler.interactWithNearby(explorationEngine, combatEngine, investigationEngine)

            ExplorationInteractionHandler.submitPuzzleSolution(
                puzzleId = "puzzle_code_01",
                submission = PuzzleSubmission.CodeInput("4072"),
                investigationEngine = investigationEngine,
                explorationEngine = explorationEngine,
                combatEngine = combatEngine
            )

            val expectedXp = combatEngine.state.progression.totalXpEarned
            assertEquals(80, expectedXp) // 25 (clue_test_01) + 55 (puzzle_code_01)

            // Export & save to local disk
            ExplorationInteractionHandler.syncWorldObjectsToCombatState(
                explorationEngine, combatEngine, investigationEngine
            )
            val payload = combatEngine.exportSaveData(SaveTrigger.MANUAL)
            assertNotNull(payload)
            val writeResult = saveRepo.save(payload!!, combatEngine.config)
            assertTrue(writeResult is SaveWriteResult.Success)

            // Reload into completely fresh engine instances
            val (reloadedCombat, reloadedExploration, reloadedInvestigation) = createIntegratedEngines()
            val loadResult = saveRepo.load(reloadedCombat.config)
            assertTrue(loadResult is SaveLoadResult.Loaded)
            val loadedData = (loadResult as SaveLoadResult.Loaded).data

            val restoredState = reloadedCombat.restoreFromSaveData(loadedData).getOrThrow()
            val exp = restoredState.explorationProgress
            reloadedInvestigation.restoreFromRecord(exp)
            reloadedExploration.restorePosition(
                x = exp.playerPosX!!,
                y = exp.playerPosY!!,
                facing = Direction8.fromId(exp.playerFacing) ?: Direction8.SOUTH,
                collectedIds = exp.openedContainerIds,
                doorStates = exp.doorStates,
                defeatedWorldEnemyIds = exp.defeatedWorldEnemyIds
            )

            // Verify every investigation record survived identically
            assertEquals(expectedXp, reloadedCombat.state.progression.totalXpEarned)
            assertTrue("clue_test_01" in reloadedInvestigation.state.discoveredEvidenceIds)
            assertTrue("evidence_puzzle_reward_01" in reloadedInvestigation.state.discoveredEvidenceIds)
            assertTrue("inspect_point_01" in reloadedInvestigation.state.inspectedObjectIds)
            assertTrue("key_test_01" in reloadedInvestigation.state.collectedKeyIds)
            assertTrue("door_east_wing" in reloadedInvestigation.state.unlockedDoorIds)
            assertTrue("puzzle_code_01" in reloadedInvestigation.state.solvedPuzzleIds)
            assertTrue("flag_puzzle_code_01_solved" in reloadedInvestigation.state.activeFlags)
            assertTrue(reloadedExploration.state.isInteractableCollected("node_key_01"))
            assertTrue(reloadedExploration.state.isDoorOpen("door_east_wing"))

            // Re-inspecting and re-submitting puzzle after reload must NOT grant duplicate XP
            reloadedExploration.restorePosition(2.1f, 9.4f, Direction8.SOUTH)
            val postReloadInspect = ExplorationInteractionHandler.interactWithNearby(
                reloadedExploration, reloadedCombat, reloadedInvestigation
            ) as InteractionOutcome.InspectionOpened
            assertEquals(0, postReloadInspect.xpGained)

            val postReloadPuzzle = ExplorationInteractionHandler.submitPuzzleSolution(
                puzzleId = "puzzle_code_01",
                submission = PuzzleSubmission.CodeInput("4072"),
                investigationEngine = reloadedInvestigation,
                explorationEngine = reloadedExploration,
                combatEngine = reloadedCombat
            )
            assertTrue(postReloadPuzzle is PuzzleAttemptResult.AlreadySolved)
            assertEquals(expectedXp, reloadedCombat.state.progression.totalXpEarned)

            // Validator rejects corrupted blank investigation IDs
            val invalidPayload = loadedData.copy(
                exploration = loadedData.exploration.copy(
                    collectedKeyIds = setOf("   ")
                )
            )
            assertNotNull(SaveStateValidator.validate(invalidPayload, reloadedCombat.config))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
