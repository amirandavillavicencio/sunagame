package com.example.combat

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class JokerInventoryTest {

    private val config = DefaultCombatConfigs.create()

    @Test
    fun newRunStartsWithZeroOwnedAndZeroEquippedJokersWhilePreservingAllSixCatalogJokers() {
        val engine = CombatEngine(config, Random(10))

        assertTrue(engine.state.ownedJokers.isEmpty())
        assertTrue(engine.state.activeJokers.isEmpty())
        assertEquals(6, engine.state.allJokers.size)
        assertEquals(3, config.balance.maxEquippedJokers)

        // Verify exact IDs and key values of all 6 preserved Jokers
        val byId = engine.state.allJokers.associateBy { it.id }
        assertEquals(4, byId.getValue("joker_forense").flatBonus)
        assertEquals(1.2f, byId.getValue("joker_hemorragia").multiplier, 0.001f)
        assertEquals(5, byId.getValue("joker_calibre_doble").flatBonus)
        assertEquals(1.2f, byId.getValue("joker_calibre_doble").multiplier, 0.001f)
        assertEquals(8, byId.getValue("joker_escalpelo").flatBonus)
        assertEquals(1.35f, byId.getValue("joker_escalpelo").multiplier, 0.001f)
        assertEquals(1.3f, byId.getValue("joker_ultimo_aliento").multiplier, 0.001f)
        assertEquals(6, byId.getValue("joker_reflejo_acero").flatBonus)
        assertEquals(1.35f, byId.getValue("joker_reflejo_acero").multiplier, 0.001f)
    }

    @Test
    fun specialBoxGrantsRandomUnownedJokersWithoutDuplicatesAndReturnsNullWhenExhausted() {
        val engineA = CombatEngine(config, Random(101))
        val engineB = CombatEngine(config, Random(202))

        val acquiredOrderA = mutableListOf<String>()
        for (expectedRemaining in 5 downTo 0) {
            val result = engineA.openSpecialJokerBox()
            assertNotNull("Expected unowned Joker while $expectedRemaining remain", result.acquiredJoker)
            acquiredOrderA += result.acquiredJoker!!.id
            assertEquals(expectedRemaining, result.remainingUnownedCount)
            assertEquals(acquiredOrderA.size, result.ownedJokers.size)
            assertEquals(acquiredOrderA.size, result.ownedJokers.map { it.id }.toSet().size)
        }

        // All 6 unique Jokers acquired, zero duplicates, still none auto-equipped
        assertEquals(6, acquiredOrderA.toSet().size)
        assertEquals(config.jokers.map { it.id }.toSet(), acquiredOrderA.toSet())
        assertTrue(engineA.state.activeJokers.isEmpty())

        // Opening extra boxes never duplicates or alters inventory
        val extraResult1 = engineA.openSpecialJokerBox()
        val extraResult2 = engineA.openSpecialJokerBox()
        assertNull(extraResult1.acquiredJoker)
        assertNull(extraResult2.acquiredJoker)
        assertEquals(0, extraResult1.remainingUnownedCount)
        assertEquals(6, engineA.state.ownedJokers.size)

        // Randomness across different seeds
        val acquiredOrderB = List(6) { engineB.openSpecialJokerBox().acquiredJoker!!.id }
        assertEquals(6, acquiredOrderB.toSet().size)
        assertNotEquals(acquiredOrderA, acquiredOrderB)
    }

    @Test
    fun ownedAndEquippedJokersPersistPermanentlyAcrossMultipleEncounters() {
        val engine = CombatEngine(config, Random(33))
        engine.enterOutOfCombatMode()

        val box1 = engine.openSpecialJokerBox().acquiredJoker!!
        val box2 = engine.openSpecialJokerBox().acquiredJoker!!
        val box3 = engine.openSpecialJokerBox().acquiredJoker!!
        val box4 = engine.openSpecialJokerBox().acquiredJoker!!

        assertTrue(engine.equipJoker(box1.id))
        assertTrue(engine.equipJoker(box2.id))
        assertTrue(engine.equipJoker(box3.id))

        val expectedOwnedIds = listOf(box1.id, box2.id, box3.id, box4.id)
        val expectedActiveIds = listOf(box1.id, box2.id, box3.id)

        // Start Encounter 2 and Encounter 3 — owned and equipped Jokers must persist unchanged
        val enc2 = engine.startNextEncounter()
        assertEquals(CombatPhase.PLAYER_TURN, enc2.phase)
        assertEquals(expectedOwnedIds, enc2.ownedJokers.map { it.id })
        assertEquals(expectedActiveIds, enc2.activeJokers.map { it.id })

        val enc3 = engine.startNextEncounter()
        assertEquals(expectedOwnedIds, enc3.ownedJokers.map { it.id })
        assertEquals(expectedActiveIds, enc3.activeJokers.map { it.id })

        // Starting a fresh run resets inventory and equipped Jokers to zero
        val freshRun = engine.startNewRun()
        assertTrue(freshRun.ownedJokers.isEmpty())
        assertTrue(freshRun.activeJokers.isEmpty())
    }

    @Test
    fun equipUnequipAndSwapEnforceOwnershipAndStrictThreeJokerCapOutsideCombat() {
        val engine = CombatEngine(config, Random(55))
        engine.enterOutOfCombatMode()
        assertTrue(engine.state.canModifyJokers)
        assertFalse(engine.state.isInCombat)

        // Cannot equip an unowned Joker
        val firstCatalogId = config.jokers.first().id
        assertFalse(engine.equipJoker(firstCatalogId))
        assertTrue(engine.state.activeJokers.isEmpty())

        // Acquire 4 unique Jokers via special boxes
        val j1 = engine.openSpecialJokerBox().acquiredJoker!!
        val j2 = engine.openSpecialJokerBox().acquiredJoker!!
        val j3 = engine.openSpecialJokerBox().acquiredJoker!!
        val j4 = engine.openSpecialJokerBox().acquiredJoker!!

        // Equip up to 3 simultaneously
        assertTrue(engine.equipJoker(j1.id))
        assertFalse("Duplicate equip of same Joker must fail", engine.equipJoker(j1.id))
        assertTrue(engine.equipJoker(j2.id))
        assertTrue(engine.equipJoker(j3.id))
        assertEquals(3, engine.state.activeJokers.size)

        // 4th Joker is strictly blocked by maxEquippedJokers == 3 (must not evict j1)
        assertFalse(engine.equipJoker(j4.id))
        engine.toggleJokerEquipped(j4.id)
        assertEquals(listOf(j1.id, j2.id, j3.id), engine.state.activeJokers.map { it.id })

        // Swap replaces an equipped Joker with an owned unequipped Joker while keeping size == 3
        assertTrue(engine.swapJoker(removeJokerId = j2.id, equipJokerId = j4.id))
        assertEquals(listOf(j1.id, j4.id, j3.id), engine.state.activeJokers.map { it.id })

        // Unequip frees a slot, allowing j2 to be equipped again
        assertTrue(engine.unequipJoker(j1.id))
        assertEquals(listOf(j4.id, j3.id), engine.state.activeJokers.map { it.id })
        assertTrue(engine.equipJoker(j2.id))
        assertEquals(listOf(j4.id, j3.id, j2.id), engine.state.activeJokers.map { it.id })
    }

    @Test
    fun jokersAreStrictlyLockedDuringActiveCombatAndUnlockOnVictory() {
        // Use a fragile 1-HP enemy so we can cleanly walk every combat phase including ENCOUNTER_VICTORY
        val fragileEnemies = config.enemies.map { it.copy(maxHp = 1, attackDamage = 10) }
        val testConfig = config.copy(enemies = fragileEnemies)
        val engine = CombatEngine(testConfig, Random(77))

        // Acquire 4 Jokers and equip 2 while out of combat
        engine.enterOutOfCombatMode()
        val j1 = engine.openSpecialJokerBox().acquiredJoker!!
        val j2 = engine.openSpecialJokerBox().acquiredJoker!!
        val j3 = engine.openSpecialJokerBox().acquiredJoker!!
        val j4 = engine.openSpecialJokerBox().acquiredJoker!!

        assertTrue(engine.equipJoker(j1.id))
        assertTrue(engine.equipJoker(j2.id))
        val lockedLoadout = listOf(j1.id, j2.id)

        // Enter active combat (PLAYER_TURN) -> locked!
        engine.startNextEncounter()
        assertEquals(CombatPhase.PLAYER_TURN, engine.state.phase)
        assertTrue(engine.state.isInCombat)
        assertFalse(engine.state.canModifyJokers)
        assertLockedModificationsRejected(engine, lockedLoadout, j1.id, j3.id)

        // Fire a card -> PLAYER_FIRING -> locked!
        val firstCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(firstCard.id)
        assertNotNull(engine.executePlayerFire())
        assertEquals(CombatPhase.PLAYER_FIRING, engine.state.phase)
        assertLockedModificationsRejected(engine, lockedLoadout, j1.id, j3.id)

        // Transition to ENEMY_HIT_REACT -> locked!
        engine.transitionToEnemyHitReaction()
        assertEquals(CombatPhase.ENEMY_HIT_REACT, engine.state.phase)
        assertLockedModificationsRejected(engine, lockedLoadout, j1.id, j3.id)

        // Enemy dies -> ENCOUNTER_VICTORY (outside combat) -> unlocked!
        engine.beginEnemyTelegraphOrVictory()
        assertEquals(CombatPhase.ENCOUNTER_VICTORY, engine.state.phase)
        assertFalse(engine.state.isInCombat)
        assertTrue(engine.state.canModifyJokers)
        assertTrue(engine.equipJoker(j3.id))
        assertTrue(engine.swapJoker(j1.id, j4.id))
        assertEquals(listOf(j4.id, j2.id, j3.id), engine.state.activeJokers.map { it.id })
    }

    @Test
    fun jokersRemainLockedDuringEnemyTelegraphParryAndImpactPhases() {
        val toughEnemies = config.enemies.map {
            it.copy(
                maxHp = 500,
                attackDamage = 10,
                actionPattern = listOf(com.example.combat.model.EnemyActionType.PREPARE, com.example.combat.model.EnemyActionType.ATTACK)
            )
        }
        val engine = CombatEngine(config.copy(enemies = toughEnemies), Random(88))

        engine.enterOutOfCombatMode()
        val j1 = engine.openSpecialJokerBox().acquiredJoker!!
        val j2 = engine.openSpecialJokerBox().acquiredJoker!!
        assertTrue(engine.equipJoker(j1.id))
        val locked = listOf(j1.id)

        // Start encounter: Turn 1 enemy action is PREPARE -> ENEMY_NON_ATTACK_ACTION -> locked!
        engine.startNextEncounter()
        val firstCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(firstCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, engine.state.phase)
        assertLockedModificationsRejected(engine, locked, j1.id, j2.id)

        // Turn 2 enemy action is ATTACK -> ENEMY_TELEGRAPH -> locked!
        engine.finishEnemyTurn()
        val secondCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(secondCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        assertEquals(CombatPhase.ENEMY_TELEGRAPH, engine.state.phase)
        assertLockedModificationsRejected(engine, locked, j1.id, j2.id)

        // Successful parry -> PARRY_RESOLVED -> locked!
        val midWindow = (engine.state.enemy.config.parryWindowStart + engine.state.enemy.config.parryWindowEnd) / 2f
        engine.attemptParry(midWindow)
        assertEquals(CombatPhase.PARRY_RESOLVED, engine.state.phase)
        assertLockedModificationsRejected(engine, locked, j1.id, j2.id)

        // Advance through PREPARE turn (Turn 3) to next ATTACK turn (Turn 4) -> unparried hit -> ENEMY_ATTACK_IMPACT -> locked!
        engine.finishEnemyTurn()
        val thirdCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(thirdCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        engine.finishEnemyTurn()

        val fourthCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(fourthCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        engine.resolveUnparriedEnemyAttack()

        assertEquals(CombatPhase.ENEMY_ATTACK_IMPACT, engine.state.phase)
        assertLockedModificationsRejected(engine, locked, j1.id, j2.id)
    }

    @Test
    fun acquiredAndEquippedJokersApplyExistingDamageEffectInCombat() {
        val engine = CombatEngine(config, Random(42))
        val initialCard = engine.state.activeWeaponAmmo.hand.first()

        // Without any Jokers at start of run
        engine.toggleCardSelection(initialCard.id)
        val basePreview = engine.state.previewDamage!!
        assertTrue(basePreview.triggeredJokers.isEmpty())

        // Acquire all 6 Jokers out of combat and equip El Forense (J-01) + Hemorragia (J-02)
        engine.enterOutOfCombatMode()
        repeat(6) { engine.openSpecialJokerBox() }
        assertTrue(engine.equipJoker("joker_forense"))
        assertTrue(engine.equipJoker("joker_hemorragia"))

        // Enter next encounter and select the same card (still in hand since none was fired)
        engine.startNextEncounter()
        val cardInHand = engine.state.activeWeaponAmmo.hand.first { it.id == initialCard.id }
        engine.toggleCardSelection(cardInHand.id)
        val boostedPreview = engine.state.previewDamage!!

        // Either J-01 (dark suit: +4) or J-02 (red suit: x1.2) must trigger and increase damage
        assertEquals(1, boostedPreview.triggeredJokers.size)
        assertTrue(boostedPreview.finalDamage > basePreview.finalDamage)
    }

    private fun assertLockedModificationsRejected(
        engine: CombatEngine,
        expectedActiveIds: List<String>,
        equippedId: String,
        unequippedOwnedId: String
    ) {
        assertFalse(engine.equipJoker(unequippedOwnedId))
        assertFalse(engine.unequipJoker(equippedId))
        assertFalse(engine.swapJoker(equippedId, unequippedOwnedId))
        engine.toggleJokerEquipped(equippedId)
        engine.toggleJokerEquipped(unequippedOwnedId)
        assertEquals(expectedActiveIds, engine.state.activeJokers.map { it.id })
    }
}
