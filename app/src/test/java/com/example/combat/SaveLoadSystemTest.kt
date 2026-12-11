package com.example.combat

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.model.EnemyActionType
import com.example.combat.model.ExperienceSource
import com.example.combat.model.HealingItemType
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.WeaponId
import com.example.combat.save.LocalSaveRepository
import com.example.combat.save.SAVE_SCHEMA_VERSION
import com.example.combat.save.SaveJsonCodec
import com.example.combat.save.SaveLoadResult
import com.example.combat.save.SaveStateValidator
import com.example.combat.save.SaveTrigger
import com.example.combat.save.SaveWriteResult
import com.example.combat.save.SavedExplorationRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

class SaveLoadSystemTest {

    private fun withTempSaveDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("suna_save_test_").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * Drives a real encounter to victory while taking real enemy damage and spending real ammo.
     */
    private fun defeatCurrentEnemyInRealCombat(engine: CombatEngine, absorbAtLeastOneHit: Boolean = true) {
        var safety = 0
        var hitAbsorbed = !absorbAtLeastOneHit
        while (engine.state.phase != CombatPhase.ENCOUNTER_VICTORY &&
            engine.state.phase != CombatPhase.GAME_OVER &&
            safety < 40
        ) {
            safety++
            if (engine.state.phase == CombatPhase.PLAYER_TURN) {
                val ammo = engine.state.activeWeaponAmmo
                if (ammo.hand.isEmpty()) {
                    if (engine.canReload()) {
                        engine.executeReload()
                        resolveEnemyAction(engine, letHitLand = !hitAbsorbed).also { if (it) hitAbsorbed = true }
                        continue
                    } else {
                        val other = if (engine.state.equippedWeaponId == WeaponId.PISTOL) WeaponId.SHOTGUN else WeaponId.PISTOL
                        engine.switchWeapon(other)
                        continue
                    }
                }
                val card = engine.state.activeWeaponAmmo.hand.first()
                engine.toggleCardSelection(card.id)
                engine.executePlayerFire()
                engine.transitionToEnemyHitReaction()
                val afterHit = engine.beginEnemyTelegraphOrVictory()
                if (afterHit.phase == CombatPhase.ENCOUNTER_VICTORY) break
                resolveEnemyAction(engine, letHitLand = !hitAbsorbed).also { if (it) hitAbsorbed = true }
            }
        }
        assertEquals(CombatPhase.ENCOUNTER_VICTORY, engine.state.phase)
    }

    private fun resolveEnemyAction(engine: CombatEngine, letHitLand: Boolean): Boolean {
        var tookHit = false
        when (engine.state.phase) {
            CombatPhase.ENEMY_NON_ATTACK_ACTION -> engine.finishEnemyTurn()
            CombatPhase.ENEMY_TELEGRAPH -> {
                if (letHitLand || engine.state.activeWeaponAmmo.hand.isEmpty()) {
                    engine.resolveUnparriedEnemyAttack()
                    tookHit = true
                } else {
                    val mid = (engine.state.enemy.config.parryWindowStart + engine.state.enemy.config.parryWindowEnd) / 2f
                    engine.attemptParry(mid)
                }
                engine.finishEnemyTurn()
            }
            else -> Unit
        }
        return tookHit
    }

    @Test
    fun fullStateRoundTripPreservesExactHpProgressionWeaponsHandsReservesJokersSuppliesEncountersAndExploration() {
        withTempSaveDir { dir ->
            val config = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)
            val engine = CombatEngine(config, Random(42))

            // Switch to shotgun for a shot, then switch back and finish encounter 1 with real damage taken
            engine.switchWeapon(WeaponId.SHOTGUN)
            val shotgunFirst = engine.state.activeWeaponAmmo.hand.first()
            engine.toggleCardSelection(shotgunFirst.id)
            engine.executePlayerFire()
            engine.transitionToEnemyHitReaction()
            engine.beginEnemyTelegraphOrVictory()
            resolveEnemyAction(engine, letHitLand = true)

            engine.switchWeapon(WeaponId.PISTOL)
            defeatCurrentEnemyInRealCombat(engine, absorbAtLeastOneHit = true)

            // Acquire 2 Jokers, equip 1, gain extra XP to level up twice, spend 1 Vitality & 1 Aim, keep 1 unspent
            val box1 = engine.openSpecialJokerBox()
            val box2 = engine.openSpecialJokerBox()
            assertNotNull(box1.acquiredJoker)
            assertNotNull(box2.acquiredJoker)
            assertTrue(engine.equipJoker(box1.acquiredJoker!!.id))

            engine.awardExperience(ExperienceSource.PUZZLE_SOLVED, "panel_morgue", 220)
            assertTrue(engine.state.progression.level >= 2)
            assertTrue(engine.state.progression.unspentAttributePoints >= 2)
            assertTrue(engine.allocateAttributePoint(PlayerAttribute.VITALITY))
            assertTrue(engine.allocateAttributePoint(PlayerAttribute.AIM))
            val unspentBefore = engine.state.progression.unspentAttributePoints

            // Use 1 Bandage outside combat (still below max HP)
            if (engine.canUseHealingItem(HealingItemType.BANDAGE)) {
                assertNotNull(engine.useHealingItem(HealingItemType.BANDAGE))
            }

            // Record future exploration fields to verify schema extensibility
            engine.updateExplorationProgress {
                SavedExplorationRecord(
                    currentZoneId = "hospital_wing_b",
                    visitedRoomIds = setOf("reception", "ward_102"),
                    discoveredClueIds = setOf("bloody_chart"),
                    solvedPuzzleIds = setOf("panel_morgue"),
                    openedContainerIds = setOf("locker_04"),
                    narrativeFlags = setOf("heard_radio_static")
                )
            }

            val expected = engine.state
            assertTrue(expected.playerHp < expected.playerMaxHp)

            // Export and persist
            val exported = engine.exportSaveData(SaveTrigger.MANUAL, savedAtEpochMs = 1_700_000_000_000L)
            assertNotNull(exported)
            val writeResult = repo.save(exported!!, config)
            assertTrue(writeResult is SaveWriteResult.Success)

            // Load into a completely fresh engine instance
            val loadResult = repo.load(config)
            assertTrue(loadResult is SaveLoadResult.Loaded)
            val loadedData = (loadResult as SaveLoadResult.Loaded).data

            val freshEngine = CombatEngine(config, Random(9999))
            val restoredResult = freshEngine.restoreFromSaveData(loadedData)
            assertTrue(restoredResult.isSuccess)
            val restored = freshEngine.state

            // Exact HP & Max HP
            assertEquals(expected.playerHp, restored.playerHp)
            assertEquals(expected.playerMaxHp, restored.playerMaxHp)

            // Exact level, XP, 6 attributes, and unspent points
            assertEquals(expected.progression.level, restored.progression.level)
            assertEquals(expected.progression.currentXp, restored.progression.currentXp)
            assertEquals(expected.progression.xpToNextLevel, restored.progression.xpToNextLevel)
            assertEquals(expected.progression.totalXpEarned, restored.progression.totalXpEarned)
            assertEquals(unspentBefore, restored.progression.unspentAttributePoints)
            assertEquals(expected.progression.attributes, restored.progression.attributes)

            // Exact weapons, equipped weapon, hands, reserves, and consumed cards
            assertEquals(expected.equippedWeaponId, restored.equippedWeaponId)
            assertEquals(expected.weaponStates.keys, restored.weaponStates.keys)
            WeaponId.entries.forEach { wId ->
                val expAmmo = expected.weaponStates.getValue(wId)
                val resAmmo = restored.weaponStates.getValue(wId)
                assertEquals("Exact hand order/cards for $wId", expAmmo.hand, resAmmo.hand)
                assertEquals("Exact reserve order/cards for $wId", expAmmo.reserve, resAmmo.reserve)
                assertEquals("Exact consumed cards for $wId", expAmmo.consumedCards, resAmmo.consumedCards)
            }

            // Exact Jokers & medical supplies
            assertEquals(expected.ownedJokers.map { it.id }, restored.ownedJokers.map { it.id })
            assertEquals(expected.activeJokers.map { it.id }, restored.activeJokers.map { it.id })
            assertEquals(expected.healingInventory, restored.healingInventory)

            // Exact defeated enemies, completed encounters, stats & forward-compatible exploration block
            assertEquals(expected.encounterNumber, restored.encounterNumber)
            assertEquals(expected.defeatedEnemyIds, restored.defeatedEnemyIds)
            assertEquals(expected.completedEncounterNumbers, restored.completedEncounterNumbers)
            assertEquals(expected.stats, restored.stats)
            assertEquals(expected.explorationProgress, restored.explorationProgress)
            assertEquals(SAVE_SCHEMA_VERSION, loadedData.schemaVersion)
        }
    }

    @Test
    fun savingIsBlockedDuringActiveCombatAndGameOverAndAllowedOnlyOutsideCombat() {
        val config = DefaultCombatConfigs.create()
        val engine = CombatEngine(config, Random(123))

        // Mid-combat PLAYER_TURN -> blocked
        assertEquals(CombatPhase.PLAYER_TURN, engine.state.phase)
        assertFalse(engine.state.canSaveManually)
        assertNull(engine.exportSaveData(SaveTrigger.MANUAL))

        // PLAYER_FIRING -> blocked
        val card = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(card.id)
        engine.executePlayerFire()
        assertEquals(CombatPhase.PLAYER_FIRING, engine.state.phase)
        assertFalse(engine.state.canSaveManually)
        assertNull(engine.exportSaveData(SaveTrigger.MANUAL))

        // ENEMY_HIT_REACT -> blocked
        engine.transitionToEnemyHitReaction()
        assertEquals(CombatPhase.ENEMY_HIT_REACT, engine.state.phase)
        assertFalse(engine.state.canSaveManually)
        assertNull(engine.exportSaveData(SaveTrigger.MANUAL))

        // ENEMY_NON_ATTACK_ACTION -> blocked
        engine.beginEnemyTelegraphOrVictory()
        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, engine.state.phase)
        assertFalse(engine.state.canSaveManually)
        assertNull(engine.exportSaveData(SaveTrigger.MANUAL))

        // Advance to ATTACK telegraph -> blocked
        engine.finishEnemyTurn()
        assertEquals(EnemyActionType.ATTACK, engine.state.enemy.nextAction)
        val secondCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(secondCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        assertEquals(CombatPhase.ENEMY_TELEGRAPH, engine.state.phase)
        assertFalse(engine.state.canSaveManually)
        assertNull(engine.exportSaveData(SaveTrigger.MANUAL))

        // Finish enemy attack -> return to PLAYER_TURN -> transition to OUT_OF_COMBAT -> allowed!
        engine.resolveUnparriedEnemyAttack()
        assertEquals(CombatPhase.ENEMY_ATTACK_IMPACT, engine.state.phase)
        assertFalse(engine.state.canSaveManually)
        assertNull(engine.exportSaveData(SaveTrigger.MANUAL))

        engine.finishEnemyTurn()
        engine.enterOutOfCombatMode()
        assertEquals(CombatPhase.OUT_OF_COMBAT, engine.state.phase)
        assertTrue(engine.state.canSaveManually)
        assertNotNull(engine.exportSaveData(SaveTrigger.MANUAL))

        // Verify GAME_OVER blocks saving
        val fragileConfig = config.copy(
            balance = config.balance.copy(playerMaxHp = 10)
        )
        val deadEngine = CombatEngine(fragileConfig, Random(77))
        // Turn 1: PREPARE
        deadEngine.toggleCardSelection(deadEngine.state.activeWeaponAmmo.hand.first().id)
        deadEngine.executePlayerFire()
        deadEngine.transitionToEnemyHitReaction()
        deadEngine.beginEnemyTelegraphOrVictory()
        deadEngine.finishEnemyTurn()
        // Turn 2: ATTACK -> kills player
        deadEngine.toggleCardSelection(deadEngine.state.activeWeaponAmmo.hand.first().id)
        deadEngine.executePlayerFire()
        deadEngine.transitionToEnemyHitReaction()
        deadEngine.beginEnemyTelegraphOrVictory()
        deadEngine.resolveUnparriedEnemyAttack()
        deadEngine.finishEnemyTurn()
        assertEquals(CombatPhase.GAME_OVER, deadEngine.state.phase)
        assertFalse(deadEngine.state.canSaveManually)
        assertNull(deadEngine.exportSaveData(SaveTrigger.MANUAL))
    }

    @Test
    fun saveAndLoadCannotHealDuplicateItemsRegenerateAmmoRenewHandsOrRepeatRewards() {
        withTempSaveDir { dir ->
            val config = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)
            val engine = CombatEngine(config, Random(88))

            defeatCurrentEnemyInRealCombat(engine, absorbAtLeastOneHit = true)
            val hpBeforeSave = engine.state.playerHp
            assertTrue("Player must be damaged before save", hpBeforeSave < engine.state.playerMaxHp)

            val pistolBefore = engine.state.weaponStates.getValue(WeaponId.PISTOL)
            val shotgunBefore = engine.state.weaponStates.getValue(WeaponId.SHOTGUN)
            val xpBefore = engine.state.progression.totalXpEarned
            val clearedBefore = engine.state.stats.encountersCleared
            val defeatedBefore = engine.state.defeatedEnemyIds
            val healingBefore = engine.state.healingInventory

            val saveData = engine.exportSaveData(SaveTrigger.AUTO_POST_COMBAT)!!
            assertTrue(repo.save(saveData, config) is SaveWriteResult.Success)

            // Repeated save/load cycles must NEVER alter HP, hands, ammo, supplies, or rewards
            repeat(3) {
                val loaded = (repo.load(config) as SaveLoadResult.Loaded).data
                val reloadedEngine = CombatEngine(config, Random(it + 500))
                assertTrue(reloadedEngine.restoreFromSaveData(loaded).isSuccess)

                assertEquals("No HP recovery on load", hpBeforeSave, reloadedEngine.state.playerHp)
                assertEquals("No hand renewal for pistol", pistolBefore.hand, reloadedEngine.state.weaponStates.getValue(WeaponId.PISTOL).hand)
                assertEquals("No reserve regen for pistol", pistolBefore.reserve, reloadedEngine.state.weaponStates.getValue(WeaponId.PISTOL).reserve)
                assertEquals("No hand renewal for shotgun", shotgunBefore.hand, reloadedEngine.state.weaponStates.getValue(WeaponId.SHOTGUN).hand)
                assertEquals("No reserve regen for shotgun", shotgunBefore.reserve, reloadedEngine.state.weaponStates.getValue(WeaponId.SHOTGUN).reserve)
                assertEquals("No item duplication", healingBefore, reloadedEngine.state.healingInventory)

                // Attempting to re-trigger victory on the already-defeated encounter must NEVER repeat rewards
                reloadedEngine.beginEnemyTelegraphOrVictory()
                assertEquals("XP must not repeat", xpBefore, reloadedEngine.state.progression.totalXpEarned)
                assertEquals("Encounters cleared must not repeat", clearedBefore, reloadedEngine.state.stats.encountersCleared)
                assertEquals("Defeated enemy list must not duplicate", defeatedBefore, reloadedEngine.state.defeatedEnemyIds)

                // Advancing to next encounter moves to encounter #2 without healing or renewing hands
                reloadedEngine.startNextEncounter()
                assertEquals(2, reloadedEngine.state.encounterNumber)
                assertEquals(hpBeforeSave, reloadedEngine.state.playerHp)
                assertEquals(pistolBefore.hand, reloadedEngine.state.weaponStates.getValue(WeaponId.PISTOL).hand)
            }
        }
    }

    @Test
    fun autoSavePostCombatAndManualSaveOutOfCombatCreateVerifiedBackupAndPersistUpdates() {
        withTempSaveDir { dir ->
            val config = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)
            val engine = CombatEngine(config, Random(314))

            defeatCurrentEnemyInRealCombat(engine, absorbAtLeastOneHit = true)

            // 1. Auto-save right after combat ends
            val autoData = engine.exportSaveData(SaveTrigger.AUTO_POST_COMBAT, savedAtEpochMs = 1000L)!!
            val autoRes = repo.save(autoData, config)
            assertTrue(autoRes is SaveWriteResult.Success)
            assertEquals(SaveTrigger.AUTO_POST_COMBAT, (autoRes as SaveWriteResult.Success).summary.trigger)

            // 2. Out-of-combat prep: heal with bandage + acquire & equip a Joker, then manual save
            val hpBeforeHeal = engine.state.playerHp
            assertNotNull(engine.useHealingItem(HealingItemType.BANDAGE))
            val hpAfterHeal = engine.state.playerHp
            assertTrue(hpAfterHeal > hpBeforeHeal)
            val joker = engine.openSpecialJokerBox().acquiredJoker!!
            assertTrue(engine.equipJoker(joker.id))

            val manualData = engine.exportSaveData(SaveTrigger.MANUAL, savedAtEpochMs = 2000L)!!
            val manualRes = repo.save(manualData, config)
            assertTrue(manualRes is SaveWriteResult.Success)
            assertEquals(SaveTrigger.MANUAL, (manualRes as SaveWriteResult.Success).summary.trigger)

            // Primary reflects updated manual state, backup exists with prior auto-save
            assertTrue(repo.primarySaveFile().exists())
            assertTrue(repo.backupSaveFile().exists())

            val loaded = repo.load(config) as SaveLoadResult.Loaded
            assertEquals(SaveTrigger.MANUAL, loaded.data.trigger)
            assertEquals(hpAfterHeal, loaded.data.playerHp)
            assertEquals(listOf(joker.id), loaded.data.equippedJokerIds)
            assertEquals(0, loaded.data.healingInventory[HealingItemType.BANDAGE])
        }
    }

    @Test
    fun corruptedTruncatedOrTamperedPrimaryRecoversAutomaticallyFromBackup() {
        withTempSaveDir { dir ->
            val config = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)
            val engine = CombatEngine(config, Random(707))

            defeatCurrentEnemyInRealCombat(engine, absorbAtLeastOneHit = true)
            val save1 = engine.exportSaveData(SaveTrigger.AUTO_POST_COMBAT, savedAtEpochMs = 1000L)!!
            assertTrue(repo.save(save1, config) is SaveWriteResult.Success)

            // Make a second valid save so save1 is safely rotated into .bak
            val joker = engine.openSpecialJokerBox().acquiredJoker!!
            assertTrue(engine.equipJoker(joker.id))
            val save2 = engine.exportSaveData(SaveTrigger.MANUAL, savedAtEpochMs = 2000L)!!
            assertTrue(repo.save(save2, config) is SaveWriteResult.Success)

            // Scenario A: Crash mid-write truncates primary file
            val originalPrimary = repo.primarySaveFile().readText(Charsets.UTF_8)
            repo.primarySaveFile().writeText(originalPrimary.take(originalPrimary.length / 3), Charsets.UTF_8)

            val recoveredTruncated = repo.load(config)
            assertTrue(recoveredTruncated is SaveLoadResult.RecoveredFromBackup)
            val recA = recoveredTruncated as SaveLoadResult.RecoveredFromBackup
            assertTrue(recA.summary.recoveredFromBackup)
            assertEquals(save1.playerHp, recA.data.playerHp)
            assertEquals(emptyList<String>(), recA.data.equippedJokerIds)

            // Scenario B: Tampered HP inside primary JSON breaks SHA-256 verification -> falls back to .bak
            val tampered = repo.primarySaveFile().readText(Charsets.UTF_8)
                .replace("\"playerHp\":${save1.playerHp}", "\"playerHp\":${save1.playerMaxHp}")
            repo.primarySaveFile().writeText(tampered, Charsets.UTF_8)

            val recoveredTampered = repo.load(config)
            assertTrue(recoveredTampered is SaveLoadResult.RecoveredFromBackup)
            assertEquals(save1.playerHp, (recoveredTampered as SaveLoadResult.RecoveredFromBackup).data.playerHp)

            // Scenario C: Random garbage bytes in primary -> falls back to .bak
            repo.primarySaveFile().writeText("<<<CORRUPTED_BINARY_CRASH>>>", Charsets.UTF_8)
            val recoveredGarbage = repo.load(config)
            assertTrue(recoveredGarbage is SaveLoadResult.RecoveredFromBackup)
            assertEquals(save1.playerHp, (recoveredGarbage as SaveLoadResult.RecoveredFromBackup).data.playerHp)
        }
    }

    @Test
    fun missingOrDoubleCorruptedSavesAreHandledGracefullyWithoutCrashing() {
        withTempSaveDir { dir ->
            val config = DefaultCombatConfigs.create()
            val repo = LocalSaveRepository(dir)

            // Empty directory -> NoSaveFound
            assertTrue(repo.load(config) is SaveLoadResult.NoSaveFound)

            // Both primary and backup corrupted -> Corrupted (no crash)
            dir.mkdirs()
            repo.primarySaveFile().writeText("{bad json", Charsets.UTF_8)
            repo.backupSaveFile().writeText("also corrupted", Charsets.UTF_8)

            val result = repo.load(config)
            assertTrue(result is SaveLoadResult.Corrupted)
            assertTrue((result as SaveLoadResult.Corrupted).reason.isNotBlank())
        }
    }

    @Test
    fun semanticValidatorRejectsForgedMidCombatDuplicateOrUnsupportedVersionPayloads() {
        val config = DefaultCombatConfigs.create()
        val engine = CombatEngine(config, Random(99))
        defeatCurrentEnemyInRealCombat(engine, absorbAtLeastOneHit = true)
        val valid = engine.exportSaveData(SaveTrigger.AUTO_POST_COMBAT)!!

        // 1. Mid-combat phase rejected
        val midCombat = valid.copy(phase = CombatPhase.PLAYER_TURN)
        assertTrue(SaveStateValidator.validate(midCombat, config).isFailure)
        assertTrue(engine.restoreFromSaveData(midCombat).isFailure)

        // 2. Forged HP above max HP rejected
        val forgedHp = valid.copy(playerHp = valid.playerMaxHp + 50)
        assertTrue(SaveStateValidator.validate(forgedHp, config).isFailure)

        // 3. Duplicate card across hand & reserve rejected
        val pistolRec = valid.weapons.first { it.weaponId == WeaponId.PISTOL }
        val dupCard = pistolRec.hand.firstOrNull() ?: pistolRec.reserve.first()
        val dupWeapons = valid.weapons.map {
            if (it.weaponId == WeaponId.PISTOL) it.copy(reserve = it.reserve + dupCard) else it
        }
        assertTrue(SaveStateValidator.validate(valid.copy(weapons = dupWeapons), config).isFailure)

        // 4. Equipping an unowned Joker rejected
        val unownedJoker = valid.copy(
            ownedJokerIds = emptyList(),
            equippedJokerIds = listOf(config.jokers.first().id)
        )
        assertTrue(SaveStateValidator.validate(unownedJoker, config).isFailure)

        // 5. Exceeding max 3 equipped Jokers rejected
        val fourJokers = config.jokers.take(4).map { it.id }
        val excessJokers = valid.copy(ownedJokerIds = fourJokers, equippedJokerIds = fourJokers)
        assertTrue(SaveStateValidator.validate(excessJokers, config).isFailure)

        // 6. Unsupported future schema version rejected at codec level
        val futureEncoded = SaveJsonCodec.encodeEnvelope(valid.copy(schemaVersion = 99))
        assertTrue(SaveJsonCodec.decodeEnvelope(futureEncoded).isFailure)
    }
}
