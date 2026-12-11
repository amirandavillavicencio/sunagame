package com.example.exploration

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.model.HealingItemType
import com.example.combat.model.ResourceAcquisitionResult
import com.example.combat.model.WeaponId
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
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.InteractableType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

class ExplorationInteractionTest {

    private fun resolveAssetFile(relativePath: String): File = listOf(
        File("app/src/main/assets/$relativePath"),
        File("src/main/assets/$relativePath")
    ).first { it.exists() }

    private fun loadProvisionalSceneWithInteractables(): ExplorationSceneConfig {
        val sceneRaw = resolveAssetFile(ExplorationSceneLoader.DEFAULT_PROVISIONAL_SCENE_PATH)
            .readText(Charsets.UTF_8)
        val interactablesRaw = resolveAssetFile(ExplorationSceneLoader.DEFAULT_PROVISIONAL_INTERACTABLES_PATH)
            .readText(Charsets.UTF_8)

        val scene = ExplorationSceneLoader.parseSceneJson(sceneRaw).getOrThrow()
        val interactables = ExplorationSceneLoader.parseInteractablesJson(interactablesRaw).getOrThrow()
        return scene.copy(interactables = interactables)
    }

    @Test
    fun externalInteractablesJsonLoadsAllRequiredTypesWithUniqueIdsAndRejectsInvalidData() {
        val scene = loadProvisionalSceneWithInteractables()
        val interactables = scene.interactables

        assertEquals(10, interactables.size)
        assertEquals(interactables.size, interactables.map { it.id }.toSet().size)

        val types = interactables.map { it.type }.toSet()
        assertTrue(InteractableType.DOOR in types)
        assertTrue(InteractableType.AMMO_BOX in types)
        assertTrue(InteractableType.JOKER_BOX in types)
        assertTrue(InteractableType.MEDICAL_SUPPLY in types)
        assertTrue(InteractableType.WEAPON_PICKUP in types)

        // Both weapon ammo boxes are configured externally
        val ammoWeapons = interactables
            .filter { it.type == InteractableType.AMMO_BOX }
            .mapNotNull { it.weaponId }
            .toSet()
        assertEquals(setOf(WeaponId.PISTOL, WeaponId.SHOTGUN), ammoWeapons)

        // Duplicate IDs must be rejected
        val duplicateJson = """
            {
              "sceneId": "provisional_test_stage",
              "interactables": [
                {"id": "dup_id", "type": "JOKER_BOX", "label": "Caja 1", "x": 3.0, "y": 3.0, "width": 0.8, "height": 0.8},
                {"id": "dup_id", "type": "JOKER_BOX", "label": "Caja 2", "x": 5.0, "y": 3.0, "width": 0.8, "height": 0.8}
              ]
            }
        """.trimIndent()
        assertTrue(ExplorationSceneLoader.parseInteractablesJson(duplicateJson).isFailure)

        // Missing required weaponId on AMMO_BOX must be rejected
        val badAmmoJson = """
            {
              "sceneId": "provisional_test_stage",
              "interactables": [
                {"id": "bad_ammo", "type": "AMMO_BOX", "label": "Sin arma", "x": 3.0, "y": 3.0, "width": 0.8, "height": 0.8, "ammoCount": 3}
              ]
            }
        """.trimIndent()
        assertTrue(ExplorationSceneLoader.parseInteractablesJson(badAmmoJson).isFailure)
    }

    @Test
    fun contextualProximityDetectsNearbyInteractableAndClearsWhenOutOfRange() {
        val scene = loadProvisionalSceneWithInteractables()
        val exploration = ExplorationEngine(scene)

        // At default spawn (4.0, 9.0), no interactable is within radius
        assertNull(exploration.state.nearbyInteractable)

        // Place Suna near pistol ammo box (x=2.0..2.85, y=6.4..7.1)
        assertTrue(exploration.restorePosition(3.3f, 6.75f, Direction8.WEST))
        val nearbyAmmo = exploration.state.nearbyInteractable
        assertNotNull(nearbyAmmo)
        assertEquals("ammo_pistol_west_01", nearbyAmmo!!.interactable.id)
        assertEquals("RECOGER MUNICIÓN", nearbyAmmo.actionLabel)

        // Move back to spawn -> contextual button disappears
        assertTrue(exploration.restorePosition(4.0f, 9.0f, Direction8.SOUTH))
        assertNull(exploration.state.nearbyInteractable)
    }

    @Test
    fun doorsOpenAndCloseDynamicallyUpdatingCollisionAndRefusingCloseWhileOccupied() {
        val scene = loadProvisionalSceneWithInteractables()
        val config = DefaultCombatConfigs.create()
        val combat = CombatEngine(config, Random(42)).apply { enterOutOfCombatMode() }
        val exploration = ExplorationEngine(scene)

        // Start at (7.1, 9.0) facing EAST toward closed door_west_corridor (x=8.15..8.85, y=8.0..10.0)
        assertTrue(exploration.restorePosition(7.1f, 9.0f, Direction8.EAST))
        assertFalse(exploration.state.isDoorOpen("door_west_corridor"))

        // Attempting to walk EAST must be blocked by the closed door
        repeat(60) { exploration.step(1f, 0f, 1f / 60f) }
        val expectedBlockX = 8.15f - scene.playerColliderHalfWidth
        assertTrue(
            "Closed door must block passage at x <= $expectedBlockX, got ${exploration.state.playerPosition.x}",
            exploration.state.playerPosition.x <= expectedBlockX + 0.01f
        )
        assertTrue(exploration.state.lastCollision.hitX)
        assertEquals("door_west_corridor", exploration.state.nearbyInteractable?.interactable?.id)
        assertEquals("ABRIR PUERTA", exploration.state.nearbyInteractable?.actionLabel)

        // Interact -> opens the door
        val openOutcome = ExplorationInteractionHandler.interactWithNearby(exploration, combat)
        assertTrue(openOutcome is InteractionOutcome.DoorChanged)
        assertTrue((openOutcome as InteractionOutcome.DoorChanged).isNowOpen)
        assertTrue(exploration.state.isDoorOpen("door_west_corridor"))
        assertEquals("CERRAR PUERTA", exploration.state.nearbyInteractable?.actionLabel)
        assertEquals(true, combat.state.explorationProgress.doorStates["door_west_corridor"])

        // Walk EAST into the doorway frame (x ~ 8.5) -> closing while overlapping must be blocked safely
        assertTrue(exploration.restorePosition(8.5f, 9.0f, Direction8.EAST))
        val blockedOutcome = ExplorationInteractionHandler.interactWithNearby(exploration, combat)
        assertTrue(blockedOutcome is InteractionOutcome.DoorBlocked)
        assertTrue("Door must stay open when Suna is standing in doorway", exploration.state.isDoorOpen("door_west_corridor"))

        // Continue walking EAST cleanly through the open doorway into central corridor
        repeat(50) { exploration.step(1f, 0f, 1f / 60f) }
        assertTrue(
            "Suna must cross open doorway into central corridor, got x=${exploration.state.playerPosition.x}",
            exploration.state.playerPosition.x > 9.5f
        )

        // Stand just east of doorway and close the door
        assertTrue(exploration.restorePosition(9.45f, 9.0f, Direction8.WEST))
        val closeOutcome = ExplorationInteractionHandler.interactWithNearby(exploration, combat)
        assertTrue(closeOutcome is InteractionOutcome.DoorChanged)
        assertFalse((closeOutcome as InteractionOutcome.DoorChanged).isNowOpen)
        assertFalse(exploration.state.isDoorOpen("door_west_corridor"))
        assertEquals(false, combat.state.explorationProgress.doorStates["door_west_corridor"])

        // Attempting to walk WEST back through closed door is blocked again
        repeat(60) { exploration.step(-1f, 0f, 1f / 60f) }
        val expectedEastBlockX = 8.85f + scene.playerColliderHalfWidth
        assertTrue(
            "Re-closed door must block passage from east at x >= $expectedEastBlockX, got ${exploration.state.playerPosition.x}",
            exploration.state.playerPosition.x >= expectedEastBlockX - 0.01f
        )
    }

    @Test
    fun ammoBoxesAddExactCardsToEachWeaponsIndependentReserveWithoutDuplicatingOrReappearing() {
        val scene = loadProvisionalSceneWithInteractables()
        val config = DefaultCombatConfigs.create()
        val combat = CombatEngine(config, Random(101)).apply { enterOutOfCombatMode() }
        val exploration = ExplorationEngine(scene)

        val initialPistolReserve = combat.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size
        val initialPistolHand = combat.state.weaponStates.getValue(WeaponId.PISTOL).hand
        val initialShotgunReserve = combat.state.weaponStates.getValue(WeaponId.SHOTGUN).reserve.size
        val initialShotgunHand = combat.state.weaponStates.getValue(WeaponId.SHOTGUN).hand

        // 1. Collect Pistol ammo box (+4)
        assertTrue(exploration.restorePosition(3.2f, 6.75f, Direction8.WEST))
        val pistolOutcome = ExplorationInteractionHandler.interactWithNearby(exploration, combat)
        assertTrue(pistolOutcome is InteractionOutcome.ResourceCollected)
        assertEquals(initialPistolReserve + 4, combat.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size)
        assertEquals(initialPistolHand, combat.state.weaponStates.getValue(WeaponId.PISTOL).hand)
        assertEquals(initialShotgunReserve, combat.state.weaponStates.getValue(WeaponId.SHOTGUN).reserve.size)
        assertTrue(exploration.state.isInteractableCollected("ammo_pistol_west_01"))
        assertNull("Collected ammo box must no longer trigger contextual button", exploration.state.nearbyInteractable)
        assertEquals(InteractionOutcome.None, ExplorationInteractionHandler.interactWithNearby(exploration, combat))

        // 2. Collect Shotgun ammo box (+3)
        assertTrue(exploration.restorePosition(10.45f, 10.7f, Direction8.SOUTH))
        val shotgunOutcome = ExplorationInteractionHandler.interactWithNearby(exploration, combat)
        assertTrue(shotgunOutcome is InteractionOutcome.ResourceCollected)
        assertEquals(initialShotgunReserve + 3, combat.state.weaponStates.getValue(WeaponId.SHOTGUN).reserve.size)
        assertEquals(initialShotgunHand, combat.state.weaponStates.getValue(WeaponId.SHOTGUN).hand)
        assertEquals(initialPistolReserve + 4, combat.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size)
        assertTrue(exploration.state.isInteractableCollected("ammo_shotgun_center_01"))
        assertTrue("ammo_pistol_west_01" in combat.state.explorationProgress.openedContainerIds)
        assertTrue("ammo_shotgun_center_01" in combat.state.explorationProgress.openedContainerIds)
    }

    @Test
    fun specialJokerBoxesGrantUniqueNonDuplicateJokersAndConsumePermanently() {
        val scene = loadProvisionalSceneWithInteractables()
        val config = DefaultCombatConfigs.create()
        val combat = CombatEngine(config, Random(303)).apply { enterOutOfCombatMode() }
        val exploration = ExplorationEngine(scene)

        assertTrue(combat.state.ownedJokers.isEmpty())

        // Open first joker box
        assertTrue(exploration.restorePosition(14.65f, 3.2f, Direction8.NORTH))
        val firstOutcome = ExplorationInteractionHandler.interactWithNearby(exploration, combat)
        assertTrue(firstOutcome is InteractionOutcome.ResourceCollected)
        assertEquals(1, combat.state.ownedJokers.size)
        assertTrue(exploration.state.isInteractableCollected("joker_box_alcove_01"))
        assertNull(exploration.state.nearbyInteractable)

        // Open second joker box -> must yield a second distinct Joker
        assertTrue(exploration.restorePosition(22.2f, 9.0f, Direction8.EAST))
        val secondOutcome = ExplorationInteractionHandler.interactWithNearby(exploration, combat)
        assertTrue(secondOutcome is InteractionOutcome.ResourceCollected)
        assertEquals(2, combat.state.ownedJokers.size)
        assertEquals(2, combat.state.ownedJokers.toSet().size)
        assertTrue(exploration.state.isInteractableCollected("joker_box_east_02"))
    }

    @Test
    fun medicalSuppliesConnectToExistingHealingInventoryWithoutDuplicating() {
        val scene = loadProvisionalSceneWithInteractables()
        val config = DefaultCombatConfigs.create()
        val combat = CombatEngine(config, Random(404)).apply { enterOutOfCombatMode() }
        val exploration = ExplorationEngine(scene)

        val baseBandage = combat.state.healingInventory[HealingItemType.BANDAGE] ?: 0
        val basePainkillers = combat.state.healingInventory[HealingItemType.PAINKILLERS] ?: 0
        val baseMedkit = combat.state.healingInventory[HealingItemType.MEDKIT] ?: 0

        // Collect Bandage
        assertTrue(exploration.restorePosition(6.55f, 11.1f, Direction8.SOUTH))
        assertTrue(ExplorationInteractionHandler.interactWithNearby(exploration, combat) is InteractionOutcome.ResourceCollected)
        assertEquals(baseBandage + 1, combat.state.healingInventory[HealingItemType.BANDAGE])
        assertNull(exploration.state.nearbyInteractable)

        // Collect Painkillers
        assertTrue(exploration.restorePosition(15.15f, 14.4f, Direction8.SOUTH))
        assertTrue(ExplorationInteractionHandler.interactWithNearby(exploration, combat) is InteractionOutcome.ResourceCollected)
        assertEquals(basePainkillers + 1, combat.state.healingInventory[HealingItemType.PAINKILLERS])

        // Collect Medkit
        assertTrue(exploration.restorePosition(22.0f, 15.1f, Direction8.EAST))
        assertTrue(ExplorationInteractionHandler.interactWithNearby(exploration, combat) is InteractionOutcome.ResourceCollected)
        assertEquals(baseMedkit + 1, combat.state.healingInventory[HealingItemType.MEDKIT])

        // Total inventory unchanged for uncollected types & IDs recorded
        assertEquals(
            setOf("med_bandage_west_01", "med_painkillers_center_01", "med_medkit_east_01"),
            exploration.state.collectedInteractableIds
        )
    }

    @Test
    fun weaponPickupUnlocksUnownedWeaponAndNeverDuplicatesAlreadyOwnedWeapon() {
        val scene = loadProvisionalSceneWithInteractables()
        val config = DefaultCombatConfigs.create()

        // Case A: Suna starts with ONLY PISTOL (restored save with 1 weapon) -> picks up SHOTGUN case
        val seedEngine = CombatEngine(config, Random(505)).apply { enterOutOfCombatMode() }
        val pistolOnlySave = seedEngine.exportSaveData(SaveTrigger.MANUAL)!!.let { payload ->
            payload.copy(
                equippedWeaponId = WeaponId.PISTOL,
                weapons = payload.weapons.filter { it.weaponId == WeaponId.PISTOL }
            )
        }
        val pistolOnlyCombat = CombatEngine(config, Random(506))
        assertTrue(pistolOnlyCombat.restoreFromSaveData(pistolOnlySave).isSuccess)
        assertEquals(setOf(WeaponId.PISTOL), pistolOnlyCombat.state.weaponStates.keys)

        val explorationA = ExplorationEngine(scene)
        assertTrue(explorationA.restorePosition(20.15f, 8.75f, Direction8.NORTH))
        val unlockOutcome = ExplorationInteractionHandler.interactWithNearby(explorationA, pistolOnlyCombat)
        assertTrue(unlockOutcome is InteractionOutcome.ResourceCollected)
        val unlockAcq = (unlockOutcome as InteractionOutcome.ResourceCollected).acquisition as ResourceAcquisitionResult.WeaponAcquired
        assertTrue(unlockAcq.wasNewlyUnlocked)
        assertEquals(setOf(WeaponId.PISTOL, WeaponId.SHOTGUN), pistolOnlyCombat.state.weaponStates.keys)
        assertEquals(3, unlockAcq.addedAmmoCards.size)
        assertTrue(explorationA.state.isInteractableCollected("weapon_shotgun_case_01"))
        assertNull(explorationA.state.nearbyInteractable)

        // Case B: Suna already owns PISTOL and SHOTGUN -> picking up SHOTGUN case does NOT duplicate weapon
        val ownedCombat = CombatEngine(config, Random(606)).apply { enterOutOfCombatMode() }
        val shotgunReserveBefore = ownedCombat.state.weaponStates.getValue(WeaponId.SHOTGUN).reserve.size
        val weaponCountBefore = ownedCombat.state.weaponStates.size

        val explorationB = ExplorationEngine(scene)
        assertTrue(explorationB.restorePosition(20.15f, 8.75f, Direction8.NORTH))
        val dupOutcome = ExplorationInteractionHandler.interactWithNearby(explorationB, ownedCombat)
        assertTrue(dupOutcome is InteractionOutcome.ResourceCollected)
        val dupAcq = (dupOutcome as InteractionOutcome.ResourceCollected).acquisition as ResourceAcquisitionResult.WeaponAcquired
        assertFalse(dupAcq.wasNewlyUnlocked)
        assertEquals(weaponCountBefore, ownedCombat.state.weaponStates.size)
        assertEquals(shotgunReserveBefore + 3, ownedCombat.state.weaponStates.getValue(WeaponId.SHOTGUN).reserve.size)
        assertTrue(explorationB.state.isInteractableCollected("weapon_shotgun_case_01"))
    }

    @Test
    fun collectedResourcesAndDoorStatesPersistAcrossSaveLoadAndCombatReturnWithoutReappearing() {
        val dir = Files.createTempDirectory("suna_interactables_persist_").toFile()
        try {
            val scene = loadProvisionalSceneWithInteractables()
            val config = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)

            val combat = CombatEngine(config, Random(909)).apply { enterOutOfCombatMode() }
            val exploration = ExplorationEngine(scene)

            // 1. Open door_west_corridor
            assertTrue(exploration.restorePosition(7.3f, 9.0f, Direction8.EAST))
            assertTrue(ExplorationInteractionHandler.interactWithNearby(exploration, combat) is InteractionOutcome.DoorChanged)

            // 2. Collect pistol ammo, bandage, and joker box
            assertTrue(exploration.restorePosition(3.2f, 6.75f, Direction8.WEST))
            assertTrue(ExplorationInteractionHandler.interactWithNearby(exploration, combat) is InteractionOutcome.ResourceCollected)

            assertTrue(exploration.restorePosition(6.55f, 11.1f, Direction8.SOUTH))
            assertTrue(ExplorationInteractionHandler.interactWithNearby(exploration, combat) is InteractionOutcome.ResourceCollected)

            assertTrue(exploration.restorePosition(14.65f, 3.2f, Direction8.NORTH))
            assertTrue(ExplorationInteractionHandler.interactWithNearby(exploration, combat) is InteractionOutcome.ResourceCollected)

            val expectedCollected = setOf("ammo_pistol_west_01", "med_bandage_west_01", "joker_box_alcove_01")
            val expectedPistolReserve = combat.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size
            val expectedBandages = combat.state.healingInventory[HealingItemType.BANDAGE]
            val expectedJokers = combat.state.ownedJokers

            // Save manually
            val saveData = combat.exportSaveData(SaveTrigger.MANUAL)!!
            assertTrue(repo.save(saveData, config) is SaveWriteResult.Success)

            // Reload into brand-new CombatEngine + ExplorationEngine
            val loaded = (repo.load(config) as SaveLoadResult.Loaded).data
            val restoredCombat = CombatEngine(config, Random(111))
            assertTrue(restoredCombat.restoreFromSaveData(loaded).isSuccess)
            val expRec = restoredCombat.state.explorationProgress

            val restoredExploration = ExplorationEngine(scene)
            restoredExploration.restoreWorldObjects(expRec.openedContainerIds, expRec.doorStates)
            assertTrue(
                restoredExploration.restorePosition(
                    x = expRec.playerPosX!!,
                    y = expRec.playerPosY!!,
                    facing = Direction8.fromId(expRec.playerFacing)!!
                )
            )

            // Verify collected objects did NOT reappear and door stays open
            assertEquals(expectedCollected, restoredExploration.state.collectedInteractableIds)
            assertTrue(restoredExploration.state.isDoorOpen("door_west_corridor"))
            assertFalse(restoredExploration.state.isDoorOpen("door_east_wing"))
            assertEquals(expectedPistolReserve, restoredCombat.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size)
            assertEquals(expectedBandages, restoredCombat.state.healingInventory[HealingItemType.BANDAGE])
            assertEquals(expectedJokers, restoredCombat.state.ownedJokers)

            // Stand next to previously collected pistol ammo box -> must NOT be available or duplicable
            assertTrue(restoredExploration.restorePosition(3.2f, 6.75f, Direction8.WEST))
            assertNull(restoredExploration.state.nearbyInteractable)
            assertEquals(InteractionOutcome.None, ExplorationInteractionHandler.interactWithNearby(restoredExploration, restoredCombat))

            // 3. Simulate entering a combat encounter and returning to exploration
            restoredCombat.enterCombatEncounterFromExploration()
            assertEquals(CombatPhase.PLAYER_TURN, restoredCombat.state.phase)
            // Return from combat to exploration
            restoredCombat.enterOutOfCombatMode()
            val afterCombatRec = restoredCombat.state.explorationProgress
            restoredExploration.restoreWorldObjects(afterCombatRec.openedContainerIds, afterCombatRec.doorStates)

            // Collected items MUST still be gone and door MUST still be open
            assertEquals(expectedCollected, restoredExploration.state.collectedInteractableIds)
            assertTrue(restoredExploration.state.isDoorOpen("door_west_corridor"))
            assertTrue(restoredExploration.restorePosition(6.55f, 11.1f, Direction8.SOUTH))
            assertNull("Bandage must not reappear after returning from combat", restoredExploration.state.nearbyInteractable)

            // Validator rejects blank IDs in doorStates or openedContainerIds
            val badDoorSave = saveData.copy(
                exploration = saveData.exploration.copy(doorStates = mapOf("   " to true))
            )
            assertTrue(SaveStateValidator.validate(badDoorSave, config).isFailure)
        } finally {
            dir.deleteRecursively()
        }
    }
}
