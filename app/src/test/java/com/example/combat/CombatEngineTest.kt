package com.example.combat

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.engine.ComboEvaluator
import com.example.combat.engine.DamageCalculator
import com.example.combat.model.CombatPhase
import com.example.combat.model.HandComboType
import com.example.combat.model.ParryOutcome
import com.example.combat.model.PlayingCard
import com.example.combat.model.Rank
import com.example.combat.model.Suit
import com.example.combat.model.WeaponAmmoState
import com.example.combat.model.WeaponId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CombatEngineTest {

    private val config = DefaultCombatConfigs.create()

    private fun card(rank: Rank, suit: Suit, weapon: WeaponId = WeaponId.PISTOL): PlayingCard =
        PlayingCard(
            id = "${weapon.name}_${rank.id}_${suit.name}",
            rank = rank,
            suit = suit,
            damageBonus = config.rankBonuses.getValue(rank)
        )

    /**
     * Strict invariant check ensuring:
     * - Zero duplicate card IDs across hand, reserve, and consumedCards
     * - Zero involuntary ammo generation or loss (hand + reserve + consumed == expectedInitialTotal)
     * - Hand never exceeds the weapon's configured handSize (6 Pistol, 4 Shotgun)
     */
    private fun assertAmmoIntegrity(
        ammo: WeaponAmmoState,
        expectedInitialTotal: Int,
        maxHandSize: Int,
        expectedRemaining: Int? = null
    ) {
        assertTrue("Hand exceeds max size $maxHandSize", ammo.hand.size <= maxHandSize)
        assertEquals(ammo.hand.size + ammo.reserve.size, ammo.totalRemaining)
        if (expectedRemaining != null) {
            assertEquals(expectedRemaining, ammo.totalRemaining)
        }
        assertEquals(expectedInitialTotal, ammo.hand.size + ammo.reserve.size + ammo.consumedCards.size)

        val handIds = ammo.hand.map { it.id }
        val reserveIds = ammo.reserve.map { it.id }
        val consumedIds = ammo.consumedCards.map { it.id }

        assertEquals(handIds.size, handIds.toSet().size)
        assertEquals(reserveIds.size, reserveIds.toSet().size)
        assertEquals(consumedIds.size, consumedIds.toSet().size)

        val allIds = handIds + reserveIds + consumedIds
        assertEquals(
            "Duplicate card ID detected across hand/reserve/consumed",
            expectedInitialTotal,
            allIds.toSet().size
        )
    }

    @Test
    fun initialHandsRespectWeaponCapsAndUseRandomPartialReservesWithNoDirectReserveSelection() {
        val engineA = CombatEngine(config, Random(101))
        val engineB = CombatEngine(config, Random(202))

        val pistolCfg = config.weapons.getValue(WeaponId.PISTOL)
        val shotgunCfg = config.weapons.getValue(WeaponId.SHOTGUN)

        assertEquals(6, pistolCfg.handSize)
        assertEquals(4, shotgunCfg.handSize)
        assertTrue(pistolCfg.initialAmmoCount < 52)
        assertTrue(shotgunCfg.initialAmmoCount < 52)

        val pistolA = engineA.state.weaponStates.getValue(WeaponId.PISTOL)
        val shotgunA = engineA.state.weaponStates.getValue(WeaponId.SHOTGUN)
        assertEquals(6, pistolA.hand.size)
        assertEquals(pistolCfg.initialAmmoCount - 6, pistolA.reserve.size)
        assertEquals(4, shotgunA.hand.size)
        assertEquals(shotgunCfg.initialAmmoCount - 4, shotgunA.reserve.size)

        assertAmmoIntegrity(pistolA, pistolCfg.initialAmmoCount, 6)
        assertAmmoIntegrity(shotgunA, shotgunCfg.initialAmmoCount, 4)

        // Random looted ammo varies across runs (not a fixed deterministic deck)
        val pistolB = engineB.state.weaponStates.getValue(WeaponId.PISTOL)
        assertNotEquals(pistolA.hand.map { it.label }, pistolB.hand.map { it.label })

        // Attempting to select a card directly from reserve must be ignored
        val reserveCard = pistolA.reserve.first()
        val afterReserveTap = engineA.toggleCardSelection(reserveCard.id)
        assertTrue(afterReserveTap.selectedCardIds.isEmpty())
    }

    @Test
    fun firingConsumesCardsPermanentlyWithoutAutoReloadAndEndsTurn() {
        val engine = CombatEngine(config, Random(42))
        val pistolCfg = config.weapons.getValue(WeaponId.PISTOL)
        val initialPistol = engine.state.weaponStates.getValue(WeaponId.PISTOL)
        val firedCard = initialPistol.hand.first()

        engine.toggleCardSelection(firedCard.id)
        val shotResult = engine.executePlayerFire()
        assertNotNull(shotResult)

        // Turn ended immediately — player cannot fire, reload, discard, or switch weapon again
        assertEquals(CombatPhase.PLAYER_FIRING, engine.state.phase)
        assertNull(engine.executePlayerFire())
        assertNull(engine.executeReload())
        assertNull(engine.executeDiscard())
        assertEquals(WeaponId.PISTOL, engine.switchWeapon(WeaponId.SHOTGUN).equippedWeaponId)

        // Fired card permanently consumed; hand is now 5/6 (no auto-reload!), reserve untouched
        val afterPistol = engine.state.weaponStates.getValue(WeaponId.PISTOL)
        assertEquals(5, afterPistol.hand.size)
        assertEquals(initialPistol.reserve.size, afterPistol.reserve.size)
        assertEquals(listOf(firedCard.id), afterPistol.consumedCards.map { it.id })
        assertAmmoIntegrity(afterPistol, pistolCfg.initialAmmoCount, 6, pistolCfg.initialAmmoCount - 1)
    }

    @Test
    fun reloadFillsEmptySlotsConsumesTurnAndIsBlockedWhenFullOrReserveEmpty() {
        val engine = CombatEngine(config, Random(15))
        val pistolCfg = config.weapons.getValue(WeaponId.PISTOL)

        // Full hand: reload must be blocked and must NOT advance turn
        assertFalse(engine.canReload())
        assertNull(engine.executeReload())
        assertEquals(CombatPhase.PLAYER_TURN, engine.state.phase)

        // Fire 1 card so Pistol hand drops to 5/6
        val firstCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(firstCard.id)
        assertNotNull(engine.executePlayerFire())
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        engine.resolveUnparriedEnemyAttack()
        engine.finishEnemyTurn()

        assertEquals(5, engine.state.activeWeaponAmmo.hand.size)
        val reserveBeforeReload = engine.state.activeWeaponAmmo.reserve.size
        assertTrue(engine.canReload())

        // Execute reload: fills 1 empty slot from reserve and consumes turn (enters ENEMY_TELEGRAPH)
        val reloaded = engine.executeReload()
        assertNotNull(reloaded)
        assertEquals(CombatPhase.ENEMY_TELEGRAPH, reloaded!!.phase)
        assertEquals(6, reloaded.activeWeaponAmmo.hand.size)
        assertEquals(reserveBeforeReload - 1, reloaded.activeWeaponAmmo.reserve.size)
        assertAmmoIntegrity(reloaded.activeWeaponAmmo, pistolCfg.initialAmmoCount, 6, pistolCfg.initialAmmoCount - 1)

        // Cannot bypass turn cost after reloading
        assertNull(engine.executePlayerFire())
        assertNull(engine.executeReload())
        assertNull(engine.executeDiscard())
    }

    @Test
    fun reloadBlockedWhenReserveIsEmpty() {
        val tinyWeapons = config.weapons.toMutableMap().apply {
            val pistol = getValue(WeaponId.PISTOL)
            put(WeaponId.PISTOL, pistol.copy(initialAmmoCount = 6)) // 6 in hand, 0 in reserve
        }
        val tinyConfig = config.copy(weapons = tinyWeapons)
        val engine = CombatEngine(tinyConfig, Random(3))

        // Fire 1 card so hand is 5/6, reserve is 0
        val card = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(card.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        engine.resolveUnparriedEnemyAttack()
        engine.finishEnemyTurn()

        assertEquals(5, engine.state.activeWeaponAmmo.hand.size)
        assertEquals(0, engine.state.activeWeaponAmmo.reserve.size)
        assertFalse(engine.canReload())
        assertNull(engine.executeReload())
    }

    @Test
    fun discardReturnsCardsWithoutImmediateReappearanceConsumesTurnAndBlocksWhenReserveInsufficient() {
        val engine = CombatEngine(config, Random(77))
        val pistolCfg = config.weapons.getValue(WeaponId.PISTOL)

        // Nothing selected -> discard blocked
        assertFalse(engine.canDiscard())
        assertNull(engine.executeDiscard())

        // Select 3 cards from Pistol hand and discard them
        val initialAmmo = engine.state.activeWeaponAmmo
        val toDiscard = initialAmmo.hand.take(3)
        val discardIds = toDiscard.map { it.id }.toSet()
        toDiscard.forEach { engine.toggleCardSelection(it.id) }
        assertTrue(engine.canDiscard())

        val afterDiscard = engine.executeDiscard()
        assertNotNull(afterDiscard)
        // Consumes a turn immediately (Turn 1 scheduled enemy action is PREPARE -> ENEMY_NON_ATTACK_ACTION)
        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, afterDiscard!!.phase)
        assertNull(engine.executePlayerFire())
        assertNull(engine.executeDiscard())

        val updatedAmmo = afterDiscard.activeWeaponAmmo
        assertEquals(6, updatedAmmo.hand.size)
        assertEquals(initialAmmo.reserve.size, updatedAmmo.reserve.size)

        // None of the discarded cards may appear in the new hand immediately
        val newHandIds = updatedAmmo.hand.map { it.id }.toSet()
        assertTrue(
            "Discarded cards must not immediately reappear in hand",
            discardIds.intersect(newHandIds).isEmpty()
        )
        // All discarded cards must now be in the reserve
        val newReserveIds = updatedAmmo.reserve.map { it.id }.toSet()
        assertTrue(newReserveIds.containsAll(discardIds))
        assertAmmoIntegrity(updatedAmmo, pistolCfg.initialAmmoCount, 6, pistolCfg.initialAmmoCount)

        // Test blocking when reserve has fewer cards than selected
        val scarceWeapons = config.weapons.toMutableMap().apply {
            val shotgun = getValue(WeaponId.SHOTGUN)
            put(WeaponId.SHOTGUN, shotgun.copy(initialAmmoCount = 5)) // 4 in hand, 1 in reserve
        }
        val scarceEngine = CombatEngine(config.copy(weapons = scarceWeapons), Random(8))
        scarceEngine.switchWeapon(WeaponId.SHOTGUN)
        val shotgunHand = scarceEngine.state.activeWeaponAmmo.hand
        scarceEngine.toggleCardSelection(shotgunHand[0].id)
        assertTrue(scarceEngine.canDiscard()) // 1 selected <= 1 in reserve

        scarceEngine.toggleCardSelection(shotgunHand[1].id)
        assertFalse(scarceEngine.canDiscard()) // 2 selected > 1 in reserve -> forbidden!
        assertNull(scarceEngine.executeDiscard())
        assertEquals(CombatPhase.PLAYER_TURN, scarceEngine.state.phase)
    }

    @Test
    fun weaponSwitchDoesNotConsumeTurnAndDoesNotRenewHand() {
        val engine = CombatEngine(config, Random(42))
        val pistolHandBefore = engine.state.weaponStates.getValue(WeaponId.PISTOL).hand
        val shotgunHandBefore = engine.state.weaponStates.getValue(WeaponId.SHOTGUN).hand

        // Fire 1 card from Pistol so its hand is 5/6
        engine.toggleCardSelection(pistolHandBefore.first().id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        engine.resolveUnparriedEnemyAttack()
        engine.finishEnemyTurn()

        val turnBeforeSwitch = engine.state.turnNumber
        val pistolHandAfterShot = engine.state.weaponStates.getValue(WeaponId.PISTOL).hand
        assertEquals(5, pistolHandAfterShot.size)

        // Switch to Shotgun (0 turns, hand preserved)
        val onShotgun = engine.switchWeapon(WeaponId.SHOTGUN)
        assertEquals(WeaponId.SHOTGUN, onShotgun.equippedWeaponId)
        assertEquals(CombatPhase.PLAYER_TURN, onShotgun.phase)
        assertEquals(turnBeforeSwitch, onShotgun.turnNumber)
        assertEquals(shotgunHandBefore, onShotgun.activeWeaponAmmo.hand)

        // Switch back to Pistol (0 turns, hand still 5/6 — never renewed!)
        val backToPistol = engine.switchWeapon(WeaponId.PISTOL)
        assertEquals(WeaponId.PISTOL, backToPistol.equippedWeaponId)
        assertEquals(turnBeforeSwitch, backToPistol.turnNumber)
        assertEquals(pistolHandAfterShot, backToPistol.activeWeaponAmmo.hand)
    }

    @Test
    fun parrySacrificesRandomHandCardOnlyRegardlessOfOutcomeAndBlocksWhenHandEmpty() {
        val alwaysAttackEnemies = config.enemies.map {
            it.copy(actionPattern = listOf(com.example.combat.model.EnemyActionType.ATTACK))
        }
        val attackConfig = config.copy(enemies = alwaysAttackEnemies)
        val engine = CombatEngine(attackConfig, Random(7))
        val pistolCfg = attackConfig.weapons.getValue(WeaponId.PISTOL)

        // Fire 1 card -> Pistol hand is 5, reserve is 18
        val firstCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(firstCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        val telegraphState = engine.beginEnemyTelegraphOrVictory()

        val handIdsBefore = telegraphState.activeWeaponAmmo.hand.map { it.id }.toSet()
        val reserveBefore = telegraphState.activeWeaponAmmo.reserve
        val hpBeforeParry = telegraphState.playerHp
        val midSweetSpot = (telegraphState.enemy.config.parryWindowStart + telegraphState.enemy.config.parryWindowEnd) / 2f

        val (afterSuccess, successRes) = engine.attemptParry(midSweetSpot)
        assertEquals(ParryOutcome.SUCCESS, successRes.outcome)
        assertNotNull(successRes.sacrificedCard)
        assertTrue("Parry must sacrifice a card from HAND", successRes.sacrificedCard!!.id in handIdsBefore)
        assertEquals(0, successRes.damageTaken)
        assertEquals(hpBeforeParry, afterSuccess.playerHp)
        assertEquals(4, afterSuccess.activeWeaponAmmo.hand.size) // No auto-reload!
        assertEquals(reserveBefore, afterSuccess.activeWeaponAmmo.reserve) // Reserve untouched!
        assertAmmoIntegrity(afterSuccess.activeWeaponAmmo, pistolCfg.initialAmmoCount, 6, pistolCfg.initialAmmoCount - 2)

        // Next turn: failed parry timing STILL sacrifices 1 random card from HAND and takes full damage
        engine.finishEnemyTurn()
        val nextCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(nextCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        val secondTelegraph = engine.beginEnemyTelegraphOrVictory()
        val secondHandIds = secondTelegraph.activeWeaponAmmo.hand.map { it.id }.toSet()
        val secondReserve = secondTelegraph.activeWeaponAmmo.reserve

        val (afterFail, failRes) = engine.attemptParry(0.05f)
        assertEquals(ParryOutcome.FAILED_TIMING, failRes.outcome)
        assertNotNull(failRes.sacrificedCard)
        assertTrue(failRes.sacrificedCard!!.id in secondHandIds)
        assertEquals(secondTelegraph.enemy.config.attackDamage, failRes.damageTaken)
        assertEquals(secondHandIds.size - 1, afterFail.activeWeaponAmmo.hand.size)
        assertEquals(secondReserve, afterFail.activeWeaponAmmo.reserve)
        assertAmmoIntegrity(afterFail.activeWeaponAmmo, pistolCfg.initialAmmoCount, 6, pistolCfg.initialAmmoCount - 4)

        // Empty hand with non-empty reserve: Parry must fail with NO_CARDS and NOT consume reserve
        val oneShotHandWeapons = attackConfig.weapons.toMutableMap().apply {
            put(WeaponId.SHOTGUN, getValue(WeaponId.SHOTGUN).copy(handSize = 1, initialAmmoCount = 5))
        }
        val emptyHandEngine = CombatEngine(attackConfig.copy(weapons = oneShotHandWeapons), Random(12))
        emptyHandEngine.switchWeapon(WeaponId.SHOTGUN)
        val onlyHandCard = emptyHandEngine.state.activeWeaponAmmo.hand.single()
        emptyHandEngine.toggleCardSelection(onlyHandCard.id)
        emptyHandEngine.executePlayerFire()
        emptyHandEngine.transitionToEnemyHitReaction()
        val emptyHandTelegraph = emptyHandEngine.beginEnemyTelegraphOrVictory()
        assertEquals(0, emptyHandTelegraph.activeWeaponAmmo.hand.size)
        assertEquals(4, emptyHandTelegraph.activeWeaponAmmo.reserve.size)

        val (afterNoCardsParry, noCardsRes) = emptyHandEngine.attemptParry(0.7f)
        assertEquals(ParryOutcome.NO_CARDS, noCardsRes.outcome)
        assertNull(noCardsRes.sacrificedCard)
        assertEquals(4, afterNoCardsParry.activeWeaponAmmo.reserve.size)
    }

    @Test
    fun unconsumedHandAndReservePersistExactlyAcrossEncounters() {
        val engine = CombatEngine(config, Random(99))
        val pistolCfg = config.weapons.getValue(WeaponId.PISTOL)
        val shotgunCfg = config.weapons.getValue(WeaponId.SHOTGUN)

        // Fire 1 card with Pistol (hand becomes 5, reserve stays 18)
        val pistolCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(pistolCard.id)
        engine.executePlayerFire()
        val pistolSnapshot = engine.state.weaponStates.getValue(WeaponId.PISTOL)
        val shotgunSnapshot = engine.state.weaponStates.getValue(WeaponId.SHOTGUN)

        val nextEncounter = engine.startNextEncounter()
        assertEquals(2, nextEncounter.encounterNumber)
        assertEquals(pistolSnapshot, nextEncounter.weaponStates.getValue(WeaponId.PISTOL))
        assertEquals(shotgunSnapshot, nextEncounter.weaponStates.getValue(WeaponId.SHOTGUN))
        assertAmmoIntegrity(nextEncounter.weaponStates.getValue(WeaponId.PISTOL), pistolCfg.initialAmmoCount, 6, pistolCfg.initialAmmoCount - 1)
        assertAmmoIntegrity(nextEncounter.weaponStates.getValue(WeaponId.SHOTGUN), shotgunCfg.initialAmmoCount, 4, shotgunCfg.initialAmmoCount)
    }

    @Test
    fun comboEvaluatorRecognizesValidCombosAndRejectsInvalidOnes() {
        val combos = config.combinations

        assertEquals(
            HandComboType.SINGLE,
            ComboEvaluator.evaluate(listOf(card(Rank.SEVEN, Suit.SPADES)), combos)?.type
        )
        assertEquals(
            HandComboType.PAIR,
            ComboEvaluator.evaluate(
                listOf(card(Rank.EIGHT, Suit.SPADES), card(Rank.EIGHT, Suit.HEARTS)),
                combos
            )?.type
        )
        assertEquals(
            HandComboType.THREE_OF_A_KIND,
            ComboEvaluator.evaluate(
                listOf(
                    card(Rank.KING, Suit.SPADES),
                    card(Rank.KING, Suit.HEARTS),
                    card(Rank.KING, Suit.CLUBS)
                ),
                combos
            )?.type
        )
        assertEquals(
            HandComboType.STRAIGHT_FLUSH_3,
            ComboEvaluator.evaluate(
                listOf(
                    card(Rank.ACE, Suit.DIAMONDS),
                    card(Rank.TWO, Suit.DIAMONDS),
                    card(Rank.THREE, Suit.DIAMONDS)
                ),
                combos
            )?.type
        )
        assertEquals(
            HandComboType.STRAIGHT_FLUSH_4,
            ComboEvaluator.evaluate(
                listOf(
                    card(Rank.JACK, Suit.HEARTS),
                    card(Rank.QUEEN, Suit.HEARTS),
                    card(Rank.KING, Suit.HEARTS),
                    card(Rank.ACE, Suit.HEARTS)
                ),
                combos
            )?.type
        )
        assertNull(
            ComboEvaluator.evaluate(
                listOf(
                    card(Rank.FOUR, Suit.SPADES),
                    card(Rank.FIVE, Suit.HEARTS),
                    card(Rank.SIX, Suit.SPADES)
                ),
                combos
            )
        )
        assertNull(
            ComboEvaluator.evaluate(
                listOf(card(Rank.FOUR, Suit.SPADES), card(Rank.NINE, Suit.SPADES)),
                combos
            )
        )
    }

    @Test
    fun jokersAmplifyDamageWithFlatAndMultiplicativeBonuses() {
        val pairCombo = ComboEvaluator.evaluate(
            listOf(card(Rank.TEN, Suit.SPADES), card(Rank.TEN, Suit.HEARTS)),
            config.combinations
        )!!
        val shotgun = config.weapons.getValue(WeaponId.SHOTGUN)
        val noJokers = DamageCalculator.calculate(
            weapon = shotgun,
            combo = pairCombo,
            equippedJokers = emptyList(),
            weaponRemainingCards = 14,
            playerHp = 100,
            playerMaxHp = 100,
            parryCounterReady = false
        )
        val withDefaultJokers = DamageCalculator.calculate(
            weapon = shotgun,
            combo = pairCombo,
            equippedJokers = config.jokers.filter { it.defaultEquipped },
            weaponRemainingCards = 14,
            playerHp = 100,
            playerMaxHp = 100,
            parryCounterReady = false
        )

        assertEquals(3, withDefaultJokers.triggeredJokers.size)
        assertTrue(withDefaultJokers.finalDamage > noJokers.finalDamage)
    }
}
