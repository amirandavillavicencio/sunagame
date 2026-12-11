package com.example.combat.model

/**
 * The four core categories of Suna's General Inventory.
 * Strictly read-only projections over CombatState (zero duplicated mutable data).
 */
enum class InventoryCategory(
    val displayName: String,
    val shortLabel: String
) {
    WEAPONS("Armas", "ARMAS"),
    AMMO("Munición", "MUNICIÓN"),
    JOKERS("Jokers", "JOKERS"),
    MEDICAL_SUPPLIES("Suministros médicos", "MÉDICOS")
}

data class WeaponInventoryEntry(
    val weapon: WeaponConfig,
    val effectiveBaseDamage: Int,
    val aimBonusDamage: Int,
    val isEquipped: Boolean,
    val canSwitchTo: Boolean,
    val handCount: Int,
    val handCapacity: Int,
    val reserveCount: Int,
    val consumedCount: Int,
    val totalRemaining: Int,
    val isDepleted: Boolean
)

data class AmmoReserveInventoryEntry(
    val weapon: WeaponConfig,
    val isEquipped: Boolean,
    val handCards: List<PlayingCard>,
    val reserveCount: Int,
    val consumedCount: Int,
    val totalRemaining: Int,
    val suitCountsInReserve: Map<Suit, Int>,
    val suitCountsTotalRemaining: Map<Suit, Int>,
    val rankCountsInReserve: Map<Rank, Int>,
    val specialCardsInReserve: Int,
    val specialCardsTotalRemaining: Int
)

data class JokerInventoryEntry(
    val joker: JokerConfig,
    val isEquipped: Boolean,
    val canToggle: Boolean
)

data class MedicalSupplyInventoryEntry(
    val config: HealingItemConfig,
    val quantity: Int,
    val effectiveHealAmount: Int,
    val canUseNow: Boolean,
    val consumesTurnOnUse: Boolean
)

/**
 * Pure read-only snapshot of Suna's General Inventory derived directly from CombatState.
 * Never duplicates or mutates underlying combat resources.
 */
data class GeneralInventorySnapshot(
    val weapons: List<WeaponInventoryEntry>,
    val ammoReserves: List<AmmoReserveInventoryEntry>,
    val jokers: List<JokerInventoryEntry>,
    val medicalSupplies: List<MedicalSupplyInventoryEntry>,
    val equippedWeaponId: WeaponId,
    val totalAmmoRemaining: Int,
    val equippedJokerCount: Int,
    val maxEquippedJokers: Int,
    val ownedJokerCount: Int,
    val totalCatalogJokers: Int,
    val canModifyJokers: Boolean,
    val totalMedicalSupplies: Int,
    val playerHp: Int,
    val playerMaxHp: Int,
    val canUseMedicalInCombat: Boolean,
    val canUseMedicalOutOfCombat: Boolean,
    val canSwitchWeapon: Boolean,
    val specialCardFindChance: Float
)

/**
 * Unified resource acquisition descriptors prepared for future top-down hospital exploration.
 */
sealed class ExplorationResourceGrant {
    data class WeaponGrant(
        val weaponId: WeaponId,
        val bonusAmmoCards: Int = 0
    ) : ExplorationResourceGrant()

    data class AmmoLootGrant(
        val weaponId: WeaponId,
        val cardCount: Int
    ) : ExplorationResourceGrant()

    data class SpecificAmmoGrant(
        val weaponId: WeaponId,
        val cards: List<PlayingCard>
    ) : ExplorationResourceGrant()

    data object SpecialJokerBoxGrant : ExplorationResourceGrant()

    data class HealingSupplyGrant(
        val itemType: HealingItemType,
        val quantity: Int = 1
    ) : ExplorationResourceGrant()

    data class RandomHealingSupplyGrant(
        val quantity: Int = 1
    ) : ExplorationResourceGrant()
}

sealed class ResourceAcquisitionResult {
    data class WeaponAcquired(
        val weaponId: WeaponId,
        val wasNewlyUnlocked: Boolean,
        val addedAmmoCards: List<PlayingCard>
    ) : ResourceAcquisitionResult()

    data class AmmoAcquired(
        val weaponId: WeaponId,
        val addedCards: List<PlayingCard>,
        val newReserveCount: Int
    ) : ResourceAcquisitionResult()

    data class JokerBoxOpened(
        val boxResult: SpecialJokerBoxResult
    ) : ResourceAcquisitionResult()

    data class HealingAcquired(
        val acquisitionResult: HealingAcquisitionResult
    ) : ResourceAcquisitionResult()

    data class Rejected(
        val reason: String
    ) : ResourceAcquisitionResult()
}
