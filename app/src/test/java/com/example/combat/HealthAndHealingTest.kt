package com.example.combat

import com.example.combat.config.CombatConfigLoader
import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.model.HealingItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class HealthAndHealingTest {

    private val config = DefaultCombatConfigs.create()

    private fun takeEnemyHit(engine: CombatEngine, hits: Int = 1) {
        var hitsTaken = 0
        var guard = 0
        while (hitsTaken < hits && guard++ < 20) {
            if (engine.state.activeWeaponAmmo.hand.isEmpty()) {
                assertNotNull(engine.executeReload())
            } else {
                val card = engine.state.activeWeaponAmmo.hand.first()
                engine.toggleCardSelection(card.id)
                assertNotNull(engine.executePlayerFire())
                engine.transitionToEnemyHitReaction()
                engine.beginEnemyTelegraphOrVictory()
            }
            if (engine.state.phase == CombatPhase.ENEMY_TELEGRAPH) {
                engine.resolveUnparriedEnemyAttack()
                hitsTaken++
            }
            engine.finishEnemyTurn()
        }
        assertEquals("Expected to take $hits enemy attacks", hits, hitsTaken)
    }

    @Test
    fun healingItemsJsonAndDefaultsDefineVendaje15Analgesicos30Botiquin60() {
        // Verify default fallback config
        assertEquals(0, config.balance.encounterRecoveryHp)
        assertEquals(3, config.healingItems.size)
        assertEquals(15, config.healingItems.getValue(HealingItemType.BANDAGE).healAmount)
        assertEquals(30, config.healingItems.getValue(HealingItemType.PAINKILLERS).healAmount)
        assertEquals(60, config.healingItems.getValue(HealingItemType.MEDKIT).healAmount)

        // Verify actual standalone JSON asset file values match
        val candidates = listOf(
            File("src/main/assets/config/healing_items.json"),
            File("app/src/main/assets/config/healing_items.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
        assertNotNull("Expected healing_items.json to exist in assets/config", jsonFile)

        val jsonText = jsonFile!!.readText()
        assertTrue(jsonText.contains("\"BANDAGE\""))
        assertTrue(jsonText.contains("\"healAmount\": 15"))
        assertTrue(jsonText.contains("\"PAINKILLERS\""))
        assertTrue(jsonText.contains("\"healAmount\": 30"))
        assertTrue(jsonText.contains("\"MEDKIT\""))
        assertTrue(jsonText.contains("\"healAmount\": 60"))
    }

    @Test
    fun noAutomaticHealthRecoveryBetweenEncountersAndRemainingHpPersists() {
        val toughEnemies = config.enemies.map { it.copy(maxHp = 500, attackDamage = 25) }
        val engine = CombatEngine(config.copy(enemies = toughEnemies), Random(11))

        assertEquals(100, engine.state.playerHp)
        takeEnemyHit(engine, hits = 2) // 100 -> 75 -> 50 HP
        assertEquals(50, engine.state.playerHp)

        // Advancing to encounter 2 and 3 must NOT auto-recover any HP
        val enc2 = engine.startNextEncounter()
        assertEquals(50, enc2.playerHp)
        assertEquals(2, enc2.encounterNumber)

        val enc3 = engine.startNextEncounter()
        assertEquals(50, enc3.playerHp)
        assertEquals(3, enc3.encounterNumber)
    }

    @Test
    fun usingHealingItemInCombatHealsConsumesItemPermanentlyAndConsumesTurn() {
        val toughEnemies = config.enemies.map { it.copy(maxHp = 500, attackDamage = 25) }
        val engine = CombatEngine(config.copy(enemies = toughEnemies), Random(22))

        // Drop Suna to 50 HP
        takeEnemyHit(engine, hits = 2)
        assertEquals(50, engine.state.playerHp)
        assertEquals(CombatPhase.PLAYER_TURN, engine.state.phase)
        val initialBandages = engine.state.healingItemCount(HealingItemType.BANDAGE)
        assertTrue(initialBandages >= 1)

        // Use Vendaje (+15 HP) during combat
        val pair = engine.useHealingItem(HealingItemType.BANDAGE)
        assertNotNull(pair)
        val (afterHeal, result) = pair!!

        assertEquals(50, result.hpBefore)
        assertEquals(65, result.hpAfter)
        assertEquals(15, result.hpRestored)
        assertTrue("Healing in combat must consume the player's turn", result.consumedTurn)
        assertEquals(initialBandages - 1, result.remainingCount)
        assertEquals(65, afterHeal.playerHp)
        assertEquals(initialBandages - 1, afterHeal.healingItemCount(HealingItemType.BANDAGE))

        // Turn ended immediately (next scheduled enemy action is PREPARE -> ENEMY_NON_ATTACK_ACTION)
        // Cannot attack, reload, discard, or heal again until enemy turn finishes
        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, afterHeal.phase)
        assertNull(engine.executePlayerFire())
        assertNull(engine.executeReload())
        assertNull(engine.executeDiscard())
        assertNull(engine.useHealingItem(HealingItemType.PAINKILLERS))

        // Permanent consumption persists into next encounter
        val nextEncounter = engine.startNextEncounter()
        assertEquals(initialBandages - 1, nextEncounter.healingItemCount(HealingItemType.BANDAGE))
        assertEquals(65, nextEncounter.playerHp)
    }

    @Test
    fun usingHealingItemsOutOfCombatIsFreeAllowsSequentialUsesAndPreservesConsumption() {
        val toughEnemies = config.enemies.map { it.copy(maxHp = 500, attackDamage = 35) }
        val engine = CombatEngine(config.copy(enemies = toughEnemies), Random(33))

        // Take 2 hits: 100 -> 65 -> 30 HP
        takeEnemyHit(engine, hits = 2)
        assertEquals(30, engine.state.playerHp)

        // Enter out-of-combat mode (simulating hospital exploration or post-victory)
        engine.enterOutOfCombatMode()
        assertEquals(CombatPhase.OUT_OF_COMBAT, engine.state.phase)

        // Use Vendaje (+15 -> 45 HP) freely
        val r1 = engine.useHealingItem(HealingItemType.BANDAGE)!!
        assertFalse(r1.second.consumedTurn)
        assertEquals(45, r1.first.playerHp)
        assertEquals(CombatPhase.OUT_OF_COMBAT, r1.first.phase)
        assertEquals(0, r1.first.healingItemCount(HealingItemType.BANDAGE))

        // Immediately use Analgésicos (+30 -> 75 HP) freely on the very next call
        val r2 = engine.useHealingItem(HealingItemType.PAINKILLERS)!!
        assertFalse(r2.second.consumedTurn)
        assertEquals(75, r2.first.playerHp)
        assertEquals(CombatPhase.OUT_OF_COMBAT, r2.first.phase)
        assertEquals(0, r2.first.healingItemCount(HealingItemType.PAINKILLERS))

        // Consumed items cannot be reused and remain gone in the next encounter
        assertNull(engine.useHealingItem(HealingItemType.BANDAGE))
        assertNull(engine.useHealingItem(HealingItemType.PAINKILLERS))

        val nextEnc = engine.startNextEncounter()
        assertEquals(75, nextEnc.playerHp)
        assertEquals(0, nextEnc.healingItemCount(HealingItemType.BANDAGE))
        assertEquals(0, nextEnc.healingItemCount(HealingItemType.PAINKILLERS))
        assertEquals(1, nextEnc.healingItemCount(HealingItemType.MEDKIT))
    }

    @Test
    fun healingNeverExceedsMaxHpAndCannotBeUsedAtFullHealth() {
        val lightEnemies = config.enemies.map { it.copy(maxHp = 500, attackDamage = 10) }
        val engine = CombatEngine(config.copy(enemies = lightEnemies), Random(44))

        // At full health (100/100), healing is blocked and nothing is consumed
        assertFalse(engine.canUseHealingItem(HealingItemType.BANDAGE))
        assertNull(engine.useHealingItem(HealingItemType.BANDAGE))
        assertEquals(1, engine.state.healingItemCount(HealingItemType.BANDAGE))

        // Take 10 damage -> 90/100 HP, then use Botiquín (60 HP) out of combat -> must cap at 100
        takeEnemyHit(engine, hits = 1)
        assertEquals(90, engine.state.playerHp)
        engine.enterOutOfCombatMode()

        val (afterMedkit, result) = engine.useHealingItem(HealingItemType.MEDKIT)!!
        assertEquals(90, result.hpBefore)
        assertEquals(100, result.hpAfter)
        assertEquals(10, result.hpRestored)
        assertEquals(100, afterMedkit.playerHp)
        assertEquals(0, afterMedkit.healingItemCount(HealingItemType.MEDKIT))

        // Now at max HP again -> further healing blocked
        assertFalse(engine.canUseHealingItem(HealingItemType.PAINKILLERS))
        assertNull(engine.useHealingItem(HealingItemType.PAINKILLERS))
    }

    @Test
    fun healingCanBeUsedFreelyOnEncounterVictoryAndIsBlockedDuringEnemyPhasesAndGameOver() {
        val alwaysAttack = config.enemies.map {
            it.copy(
                maxHp = 500,
                attackDamage = 40,
                actionPattern = listOf(com.example.combat.model.EnemyActionType.ATTACK)
            )
        }
        val toughEngine = CombatEngine(config.copy(enemies = alwaysAttack), Random(56))
        takeEnemyHit(toughEngine, hits = 1) // 60 HP, back to PLAYER_TURN

        // Fire a card -> PLAYER_FIRING -> healing blocked
        val c1 = toughEngine.state.activeWeaponAmmo.hand.first()
        toughEngine.toggleCardSelection(c1.id)
        toughEngine.executePlayerFire()
        assertEquals(CombatPhase.PLAYER_FIRING, toughEngine.state.phase)
        assertNull(toughEngine.useHealingItem(HealingItemType.BANDAGE))

        // ENEMY_HIT_REACT -> blocked
        toughEngine.transitionToEnemyHitReaction()
        assertEquals(CombatPhase.ENEMY_HIT_REACT, toughEngine.state.phase)
        assertNull(toughEngine.useHealingItem(HealingItemType.BANDAGE))

        // ENEMY_TELEGRAPH -> blocked
        toughEngine.beginEnemyTelegraphOrVictory()
        assertEquals(CombatPhase.ENEMY_TELEGRAPH, toughEngine.state.phase)
        assertNull(toughEngine.useHealingItem(HealingItemType.BANDAGE))

        // ENEMY_ATTACK_IMPACT -> blocked (60 - 40 = 20 HP)
        toughEngine.resolveUnparriedEnemyAttack()
        assertEquals(CombatPhase.ENEMY_ATTACK_IMPACT, toughEngine.state.phase)
        assertNull(toughEngine.useHealingItem(HealingItemType.BANDAGE))

        // Another unparried lethal hit -> GAME_OVER -> healing blocked
        toughEngine.finishEnemyTurn()
        val c2 = toughEngine.state.activeWeaponAmmo.hand.first()
        toughEngine.toggleCardSelection(c2.id)
        toughEngine.executePlayerFire()
        toughEngine.transitionToEnemyHitReaction()
        toughEngine.beginEnemyTelegraphOrVictory()
        toughEngine.resolveUnparriedEnemyAttack()
        toughEngine.finishEnemyTurn()
        assertEquals(CombatPhase.GAME_OVER, toughEngine.state.phase)
        assertEquals(0, toughEngine.state.playerHp)
        assertNull(toughEngine.useHealingItem(HealingItemType.MEDKIT))

        // Verify ENCOUNTER_VICTORY allows free healing after taking a hit
        val victoryConfig = config.copy(
            enemies = config.enemies.map {
                it.copy(
                    maxHp = 22,
                    attackDamage = 20,
                    actionPattern = listOf(com.example.combat.model.EnemyActionType.ATTACK)
                )
            }
        )
        val victoryEngine = CombatEngine(victoryConfig, Random(57))
        val firstCard = victoryEngine.state.activeWeaponAmmo.hand.first()
        victoryEngine.toggleCardSelection(firstCard.id)
        victoryEngine.executeDiscard()
        victoryEngine.resolveUnparriedEnemyAttack()
        victoryEngine.finishEnemyTurn()
        assertEquals(80, victoryEngine.state.playerHp)

        victoryEngine.switchWeapon(com.example.combat.model.WeaponId.SHOTGUN)
        val shotgunCard = victoryEngine.state.activeWeaponAmmo.hand.first()
        victoryEngine.toggleCardSelection(shotgunCard.id)
        victoryEngine.executePlayerFire()
        victoryEngine.transitionToEnemyHitReaction()
        victoryEngine.beginEnemyTelegraphOrVictory()
        if (victoryEngine.state.phase != CombatPhase.ENCOUNTER_VICTORY) {
            victoryEngine.resolveUnparriedEnemyAttack()
            victoryEngine.finishEnemyTurn()
            val secondCard = victoryEngine.state.activeWeaponAmmo.hand.first()
            victoryEngine.toggleCardSelection(secondCard.id)
            victoryEngine.executePlayerFire()
            victoryEngine.transitionToEnemyHitReaction()
            victoryEngine.beginEnemyTelegraphOrVictory()
        }
        assertEquals(CombatPhase.ENCOUNTER_VICTORY, victoryEngine.state.phase)
        val hpBeforeVictoryHeal = victoryEngine.state.playerHp
        assertTrue(hpBeforeVictoryHeal < 100)

        val victoryHeal = victoryEngine.useHealingItem(HealingItemType.BANDAGE)!!
        assertFalse(victoryHeal.second.consumedTurn)
        assertEquals(CombatPhase.ENCOUNTER_VICTORY, victoryHeal.first.phase)
        assertEquals((hpBeforeVictoryHeal + 15).coerceAtMost(100), victoryHeal.first.playerHp)
    }

    @Test
    fun healingAcquisitionPreparesHospitalExplorationAndPersistsAcrossEncounters() {
        val engine = CombatEngine(config, Random(66))
        val beforeBandages = engine.state.healingItemCount(HealingItemType.BANDAGE)
        val beforeTotal = engine.state.totalHealingItems

        // Invalid quantity rejected
        assertNull(engine.acquireHealingItem(HealingItemType.BANDAGE, 0))
        assertNull(engine.acquireHealingItem(HealingItemType.BANDAGE, -2))

        // Direct acquisition (e.g., scripted hospital cabinet)
        val acquired = engine.acquireHealingItem(HealingItemType.BANDAGE, 2)!!
        assertEquals(HealingItemType.BANDAGE, acquired.item.type)
        assertEquals(2, acquired.quantityAdded)
        assertEquals(beforeBandages + 2, acquired.newTotalCount)
        assertEquals(beforeBandages + 2, engine.state.healingItemCount(HealingItemType.BANDAGE))

        // Random hospital loot acquisition
        val randomLoot = engine.acquireRandomHospitalHealingItem(1)!!
        assertEquals(1, randomLoot.quantityAdded)
        assertEquals(beforeTotal + 3, engine.state.totalHealingItems)

        // Acquired supplies persist across encounters
        val nextEnc = engine.startNextEncounter()
        assertEquals(beforeTotal + 3, nextEnc.totalHealingItems)
        assertEquals(beforeBandages + 2, nextEnc.healingItemCount(HealingItemType.BANDAGE))
    }
}
