package com.example.combat

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.model.EnemyActionType
import com.example.combat.model.ExperienceSource
import com.example.combat.model.ExplorationResourceGrant
import com.example.combat.model.HealingItemType
import com.example.combat.model.InventoryCategory
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.PlayingCard
import com.example.combat.model.Rank
import com.example.combat.model.ResourceAcquisitionResult
import com.example.combat.model.Suit
import com.example.combat.model.WeaponId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GeneralInventoryTest {

    @Test
    fun inventoryHasFourCategoriesAndReflectsRealStateWithoutDuplicatingOrGeneratingItems() {
        assertEquals(
            listOf(
                InventoryCategory.WEAPONS,
                InventoryCategory.AMMO,
                InventoryCategory.JOKERS,
                InventoryCategory.MEDICAL_SUPPLIES
            ),
            InventoryCategory.entries
        )

        val engine = CombatEngine(DefaultCombatConfigs.create(), Random(515))
        val firstSnap = engine.getInventorySnapshot()
        val secondSnap = engine.getInventorySnapshot()

        // Repeated queries never mutate or auto-generate items
        assertEquals(firstSnap, secondSnap)
        assertEquals(2, firstSnap.weapons.size)
        assertEquals(2, firstSnap.ammoReserves.size)
        assertEquals(40, firstSnap.totalAmmoRemaining) // 24 Pistol + 16 Shotgun
        assertEquals(0, firstSnap.ownedJokerCount)
        assertEquals(0, firstSnap.equippedJokerCount)
        assertEquals(3, firstSnap.totalMedicalSupplies) // 1 Bandage, 1 Painkillers, 1 Medkit

        // Firing a card immediately reflects in both weapons and ammo projections without drift
        val pistolCard = engine.state.weaponStates.getValue(WeaponId.PISTOL).hand.first()
        engine.toggleCardSelection(pistolCard.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()
        engine.finishEnemyTurn()

        val afterShot = engine.getInventorySnapshot()
        val pistolWeapon = afterShot.weapons.first { it.weapon.id == WeaponId.PISTOL }
        val pistolAmmo = afterShot.ammoReserves.first { it.weapon.id == WeaponId.PISTOL }
        val shotgunAmmo = afterShot.ammoReserves.first { it.weapon.id == WeaponId.SHOTGUN }

        assertEquals(5, pistolWeapon.handCount)
        assertEquals(18, pistolWeapon.reserveCount)
        assertEquals(1, pistolWeapon.consumedCount)
        assertEquals(23, pistolWeapon.totalRemaining)
        assertEquals(23, pistolAmmo.totalRemaining)
        assertEquals(16, shotgunAmmo.totalRemaining)
        assertEquals(39, afterShot.totalAmmoRemaining)

        // Suit and rank counts match exact reserve + hand composition
        val statePistol = engine.state.weaponStates.getValue(WeaponId.PISTOL)
        assertEquals(
            statePistol.reserve.size,
            pistolAmmo.suitCountsInReserve.values.sum()
        )
        assertEquals(
            statePistol.reserve.size,
            pistolAmmo.rankCountsInReserve.values.sum()
        )
        assertEquals(
            statePistol.totalRemaining,
            pistolAmmo.suitCountsTotalRemaining.values.sum()
        )
    }

    @Test
    fun weaponsCategoryReflectsAimBonusAndRespectsCombatSwitchingRules() {
        val baseConfig = DefaultCombatConfigs.create()
        val config = baseConfig.copy(
            enemies = baseConfig.enemies.map { it.copy(actionPattern = listOf(EnemyActionType.ATTACK)) }
        )
        val engine = CombatEngine(config, Random(88))

        // Invest 2 points in Aim (+4 base damage)
        engine.awardExperience(ExperienceSource.INVESTIGATION_MILESTONE, "range_practice", 260)
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.AIM))
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.AIM))

        val snap = engine.getInventorySnapshot()
        val pistol = snap.weapons.first { it.weapon.id == WeaponId.PISTOL }
        val shotgun = snap.weapons.first { it.weapon.id == WeaponId.SHOTGUN }
        assertTrue(pistol.isEquipped)
        assertFalse(pistol.canSwitchTo)
        assertTrue(shotgun.canSwitchTo)
        assertEquals(12, pistol.effectiveBaseDamage)
        assertEquals(19, shotgun.effectiveBaseDamage)

        // Switch weapon during PLAYER_TURN: 0 turn cost, preserves both hands
        val turnBefore = engine.state.turnNumber
        val pistolHandBefore = engine.state.weaponStates.getValue(WeaponId.PISTOL).hand
        val shotgunHandBefore = engine.state.weaponStates.getValue(WeaponId.SHOTGUN).hand
        engine.switchWeapon(WeaponId.SHOTGUN)

        assertEquals(turnBefore, engine.state.turnNumber)
        assertEquals(WeaponId.SHOTGUN, engine.getInventorySnapshot().equippedWeaponId)
        assertEquals(pistolHandBefore, engine.state.weaponStates.getValue(WeaponId.PISTOL).hand)
        assertEquals(shotgunHandBefore, engine.state.weaponStates.getValue(WeaponId.SHOTGUN).hand)

        // During ENEMY_TELEGRAPH, switching weapons is strictly blocked
        val cardToDiscard = engine.state.activeWeaponAmmo.hand.first().id
        engine.toggleCardSelection(cardToDiscard)
        engine.executeDiscard()
        assertEquals(CombatPhase.ENEMY_TELEGRAPH, engine.state.phase)
        assertFalse(engine.getInventorySnapshot().canSwitchWeapon)
        assertTrue(engine.getInventorySnapshot().weapons.none { it.canSwitchTo })
    }

    @Test
    fun jokersAndMedicalCategoriesRespectCombatRestrictionsAndProgressionScaling() {
        val baseConfig = DefaultCombatConfigs.create()
        val config = baseConfig.copy(
            enemies = baseConfig.enemies.map { it.copy(attackDamage = 30, actionPattern = listOf(EnemyActionType.ATTACK)) }
        )
        val engine = CombatEngine(config, Random(303))

        // Acquire 4 Jokers via exploration grant (no duplicates)
        repeat(4) {
            val res = engine.acquireExplorationResource(ExplorationResourceGrant.SpecialJokerBoxGrant)
            assertTrue(res is ResourceAcquisitionResult.JokerBoxOpened)
        }
        assertEquals(4, engine.getInventorySnapshot().ownedJokerCount)

        // During active combat (PLAYER_TURN), Jokers are strictly locked
        val inCombatSnap = engine.getInventorySnapshot()
        assertFalse(inCombatSnap.canModifyJokers)
        assertTrue(inCombatSnap.jokers.none { it.canToggle })

        // Take 30 damage -> HP = 70 / 100
        val discardId = engine.state.activeWeaponAmmo.hand.first().id
        engine.toggleCardSelection(discardId)
        engine.executeDiscard()
        engine.resolveUnparriedEnemyAttack()
        engine.finishEnemyTurn()
        assertEquals(70, engine.state.playerHp)

        // Boost Medicine (+15% -> Bandage heals 17 instead of 15)
        engine.awardExperience(ExperienceSource.CLUE_DISCOVERED, "med_manual", 120)
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.MEDICINE))

        val medCombatSnap = engine.getInventorySnapshot()
        val bandageEntry = medCombatSnap.medicalSupplies.first { it.config.type == HealingItemType.BANDAGE }
        assertEquals(1, bandageEntry.quantity)
        assertEquals(17, bandageEntry.effectiveHealAmount)
        assertTrue(bandageEntry.canUseNow)
        assertTrue(bandageEntry.consumesTurnOnUse)

        // Using Bandage in combat heals +17, permanently consumes it, and consumes turn (triggers enemy telegraph)
        val (_, healRes) = engine.useHealingItem(HealingItemType.BANDAGE)!!
        assertEquals(17, healRes.hpRestored)
        assertTrue(healRes.consumedTurn)
        assertEquals(CombatPhase.ENEMY_TELEGRAPH, engine.state.phase)
        // During ENEMY_TELEGRAPH, medical items cannot be used
        assertTrue(engine.getInventorySnapshot().medicalSupplies.none { it.canUseNow })

        // Outside combat: Jokers unlock (up to 3 equipped) and medical items are free (0 turns)
        engine.resolveUnparriedEnemyAttack()
        engine.finishEnemyTurn()
        engine.enterOutOfCombatMode()

        val outSnap = engine.getInventorySnapshot()
        assertTrue(outSnap.canModifyJokers)
        assertTrue(outSnap.canUseMedicalOutOfCombat)
        val painkillersEntry = outSnap.medicalSupplies.first { it.config.type == HealingItemType.PAINKILLERS }
        assertTrue(painkillersEntry.canUseNow)
        assertFalse(painkillersEntry.consumesTurnOnUse)

        // Equip 3 Jokers; the 4th cannot toggle due to strict 3-slot cap
        val ownedIds = outSnap.jokers.map { it.joker.id }
        assertTrue(engine.equipJoker(ownedIds[0]))
        assertTrue(engine.equipJoker(ownedIds[1]))
        assertTrue(engine.equipJoker(ownedIds[2]))
        val cappedSnap = engine.getInventorySnapshot()
        assertEquals(3, cappedSnap.equippedJokerCount)
        assertFalse(cappedSnap.jokers.first { it.joker.id == ownedIds[3] }.canToggle)
        assertTrue(cappedSnap.jokers.first { it.joker.id == ownedIds[0] }.canToggle)
    }

    @Test
    fun explorationResourceAcquisitionGrantsAllFourTypesSafelyWithoutDuplication() {
        val engine = CombatEngine(DefaultCombatConfigs.create(), Random(707))

        // 1. WeaponGrant on an already-owned weapon does NOT duplicate weapon and appends bonus ammo to reserve
        val pistolReserveBefore = engine.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size
        val weaponRes = engine.acquireExplorationResource(
            ExplorationResourceGrant.WeaponGrant(WeaponId.PISTOL, bonusAmmoCards = 3)
        ) as ResourceAcquisitionResult.WeaponAcquired
        assertFalse(weaponRes.wasNewlyUnlocked)
        assertEquals(3, weaponRes.addedAmmoCards.size)
        assertEquals(2, engine.getInventorySnapshot().weapons.size)
        assertEquals(pistolReserveBefore + 3, engine.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size)

        // 2. AmmoLootGrant adds cards strictly to target weapon's independent reserve
        val shotgunReserveBefore = engine.state.weaponStates.getValue(WeaponId.SHOTGUN).reserve.size
        val ammoRes = engine.acquireExplorationResource(
            ExplorationResourceGrant.AmmoLootGrant(WeaponId.SHOTGUN, cardCount = 4)
        ) as ResourceAcquisitionResult.AmmoAcquired
        assertEquals(4, ammoRes.addedCards.size)
        assertEquals(shotgunReserveBefore + 4, ammoRes.newReserveCount)

        // 3. SpecificAmmoGrant sanitizes duplicate IDs so no duplicate card IDs can ever exist
        val existingCard = engine.state.weaponStates.getValue(WeaponId.PISTOL).hand.first()
        val pickupCard = PlayingCard(
            id = existingCard.id, // intentional collision
            rank = Rank.ACE,
            suit = Suit.SPADES,
            damageBonus = 6
        )
        val specificRes = engine.acquireExplorationResource(
            ExplorationResourceGrant.SpecificAmmoGrant(WeaponId.PISTOL, listOf(pickupCard))
        ) as ResourceAcquisitionResult.AmmoAcquired
        assertEquals(1, specificRes.addedCards.size)
        assertTrue(specificRes.addedCards.first().id != existingCard.id)
        val allPistolIds = (
            engine.state.weaponStates.getValue(WeaponId.PISTOL).hand +
                engine.state.weaponStates.getValue(WeaponId.PISTOL).reserve
            ).map { it.id }
        assertEquals(allPistolIds.size, allPistolIds.toSet().size)

        // 4. HealingSupplyGrant & RandomHealingSupplyGrant update medical inventory directly
        val healRes = engine.acquireExplorationResource(
            ExplorationResourceGrant.HealingSupplyGrant(HealingItemType.MEDKIT, quantity = 2)
        ) as ResourceAcquisitionResult.HealingAcquired
        assertEquals(3, healRes.acquisitionResult.newTotalCount)

        val randHealRes = engine.acquireExplorationResource(
            ExplorationResourceGrant.RandomHealingSupplyGrant(quantity = 1)
        )
        assertTrue(randHealRes is ResourceAcquisitionResult.HealingAcquired)
        assertEquals(6, engine.getInventorySnapshot().totalMedicalSupplies)

        // 5. Invalid quantities are cleanly rejected without modifying state
        val rejectedAmmo = engine.acquireExplorationResource(
            ExplorationResourceGrant.AmmoLootGrant(WeaponId.PISTOL, cardCount = 0)
        )
        assertTrue(rejectedAmmo is ResourceAcquisitionResult.Rejected)
        val rejectedHeal = engine.acquireExplorationResource(
            ExplorationResourceGrant.HealingSupplyGrant(HealingItemType.BANDAGE, quantity = 0)
        )
        assertTrue(rejectedHeal is ResourceAcquisitionResult.Rejected)
    }
}
