package com.example.combat.engine

import com.example.combat.model.AmmoReserveInventoryEntry
import com.example.combat.model.CombatConfigBundle
import com.example.combat.model.CombatPhase
import com.example.combat.model.CombatState
import com.example.combat.model.GeneralInventorySnapshot
import com.example.combat.model.HealingItemType
import com.example.combat.model.JokerInventoryEntry
import com.example.combat.model.MedicalSupplyInventoryEntry
import com.example.combat.model.Rank
import com.example.combat.model.Suit
import com.example.combat.model.WeaponId
import com.example.combat.model.WeaponInventoryEntry

/**
 * Pure stateless projector that builds Suna's General Inventory view directly
 * from the single source of truth (CombatState + CombatConfigBundle).
 * Guarantees zero state duplication and zero unintended item generation.
 */
object InventoryProjector {

    fun createSnapshot(
        state: CombatState,
        config: CombatConfigBundle
    ): GeneralInventorySnapshot {
        val canSwitchWeapon = state.phase == CombatPhase.PLAYER_TURN
        val aimBonus = ProgressionCalculator.aimWeaponDamageBonus(state.progression, config.progression)
        val specialRanks = config.progression.specialCardRanks.toSet()
        val orderedWeaponIds = WeaponId.entries.filter { it in state.weaponStates && it in config.weapons }

        val weaponEntries = orderedWeaponIds.map { weaponId ->
            val weaponCfg = config.weapons.getValue(weaponId)
            val ammo = state.weaponStates.getValue(weaponId)
            val isEquipped = state.equippedWeaponId == weaponId
            WeaponInventoryEntry(
                weapon = weaponCfg,
                effectiveBaseDamage = weaponCfg.baseDamage + aimBonus,
                aimBonusDamage = aimBonus,
                isEquipped = isEquipped,
                canSwitchTo = canSwitchWeapon && !isEquipped,
                handCount = ammo.hand.size,
                handCapacity = weaponCfg.handSize,
                reserveCount = ammo.reserve.size,
                consumedCount = ammo.consumedCards.size,
                totalRemaining = ammo.totalRemaining,
                isDepleted = ammo.isDepleted
            )
        }

        val ammoEntries = orderedWeaponIds.map { weaponId ->
            val weaponCfg = config.weapons.getValue(weaponId)
            val ammo = state.weaponStates.getValue(weaponId)
            val allRemaining = ammo.hand + ammo.reserve
            val suitCountsReserve = Suit.entries.associateWith { suit ->
                ammo.reserve.count { it.suit == suit }
            }
            val suitCountsTotal = Suit.entries.associateWith { suit ->
                allRemaining.count { it.suit == suit }
            }
            val rankCountsReserve = Rank.entries
                .associateWith { rank -> ammo.reserve.count { it.rank == rank } }
                .filterValues { it > 0 }

            AmmoReserveInventoryEntry(
                weapon = weaponCfg,
                isEquipped = state.equippedWeaponId == weaponId,
                handCards = ammo.hand,
                reserveCount = ammo.reserve.size,
                consumedCount = ammo.consumedCards.size,
                totalRemaining = ammo.totalRemaining,
                suitCountsInReserve = suitCountsReserve,
                suitCountsTotalRemaining = suitCountsTotal,
                rankCountsInReserve = rankCountsReserve,
                specialCardsInReserve = ammo.reserve.count { it.rank in specialRanks },
                specialCardsTotalRemaining = allRemaining.count { it.rank in specialRanks }
            )
        }

        val equippedIds = state.activeJokers.map { it.id }.toSet()
        val atEquipLimit = state.activeJokers.size >= config.balance.maxEquippedJokers
        val jokerEntries = state.ownedJokers.map { joker ->
            val isEquipped = joker.id in equippedIds
            JokerInventoryEntry(
                joker = joker,
                isEquipped = isEquipped,
                canToggle = state.canModifyJokers && (isEquipped || !atEquipLimit)
            )
        }

        val canUseMedical = state.canUseHealingInCombat || state.canUseHealingOutOfCombat
        val needsHealing = state.playerHp in 1 until state.playerMaxHp
        val medicalEntries = HealingItemType.entries.mapNotNull { type ->
            val itemCfg = config.healingItems[type] ?: return@mapNotNull null
            val qty = state.healingItemCount(type)
            val effectiveHeal = ProgressionCalculator.effectiveHealAmount(
                baseHealAmount = itemCfg.healAmount,
                progression = state.progression,
                config = config.progression
            )
            MedicalSupplyInventoryEntry(
                config = itemCfg,
                quantity = qty,
                effectiveHealAmount = effectiveHeal,
                canUseNow = qty > 0 && needsHealing && canUseMedical,
                consumesTurnOnUse = state.canUseHealingInCombat
            )
        }

        return GeneralInventorySnapshot(
            weapons = weaponEntries,
            ammoReserves = ammoEntries,
            jokers = jokerEntries,
            medicalSupplies = medicalEntries,
            equippedWeaponId = state.equippedWeaponId,
            totalAmmoRemaining = ammoEntries.sumOf { it.totalRemaining },
            equippedJokerCount = state.activeJokers.size,
            maxEquippedJokers = config.balance.maxEquippedJokers,
            ownedJokerCount = state.ownedJokers.size,
            totalCatalogJokers = state.allJokers.size,
            canModifyJokers = state.canModifyJokers,
            totalMedicalSupplies = state.totalHealingItems,
            playerHp = state.playerHp,
            playerMaxHp = state.playerMaxHp,
            canUseMedicalInCombat = state.canUseHealingInCombat,
            canUseMedicalOutOfCombat = state.canUseHealingOutOfCombat,
            canSwitchWeapon = canSwitchWeapon,
            specialCardFindChance = ProgressionCalculator.specialCardFindChance(
                progression = state.progression,
                config = config.progression
            )
        )
    }
}
