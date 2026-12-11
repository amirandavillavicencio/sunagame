package com.example.combat.engine

import com.example.combat.model.CombatConfigBundle
import com.example.combat.model.CombatPhase
import com.example.combat.model.CombatState
import com.example.combat.model.CombatStats
import com.example.combat.model.DamageBreakdown
import com.example.combat.model.EnemyActionType
import com.example.combat.model.EnemyCombatState
import com.example.combat.model.EnemyVisualState
import com.example.combat.model.ExperienceGainResult
import com.example.combat.model.ExperienceSource
import com.example.combat.model.ExplorationResourceGrant
import com.example.combat.model.GeneralInventorySnapshot
import com.example.combat.model.HealingAcquisitionResult
import com.example.combat.model.HealingItemType
import com.example.combat.model.HealingUseResult
import com.example.combat.model.ParryOutcome
import com.example.combat.model.ParryResolution
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.PlayerProgressionState
import com.example.combat.model.PlayingCard
import com.example.combat.model.Rank
import com.example.combat.model.ResourceAcquisitionResult
import com.example.combat.model.SpecialJokerBoxResult
import com.example.combat.model.Suit
import com.example.combat.model.WeaponAmmoState
import com.example.combat.model.WeaponId
import com.example.combat.save.SAVE_SCHEMA_VERSION
import com.example.combat.save.SaveGameData
import com.example.combat.save.SaveStateValidator
import com.example.combat.save.SaveTrigger
import com.example.combat.save.SavedCardRecord
import com.example.combat.save.SavedExplorationRecord
import com.example.combat.save.SavedProgressionRecord
import com.example.combat.save.SavedWeaponAmmoRecord
import kotlin.random.Random

/**
 * Pure Kotlin decoupled combat state machine for Suna Detective.
 * Zero Android UI dependencies.
 */
class CombatEngine(
    val config: CombatConfigBundle,
    private val random: Random = Random.Default
) {
    private var lootCardSequence: Int = 0
    private var currentState: CombatState = buildInitialRunState()

    val state: CombatState get() = currentState

    fun startNewRun(): CombatState {
        lootCardSequence = 0
        currentState = buildInitialRunState()
        return currentState
    }

    /**
     * Advances to the next encounter while preserving exact remaining player HP
     * (no automatic post-encounter recovery), level/XP/attributes/unspent points,
     * healing item inventory, Jokers, and all unconsumed ammo without regenerating cards.
     */
    fun startNextEncounter(): CombatState {
        val nextEncounterNumber = currentState.encounterNumber + 1
        val enemyConfig = config.enemies[(nextEncounterNumber - 1) % config.enemies.size]

        val effectiveMaxHp = ProgressionCalculator.effectiveMaxHp(
            baseMaxHp = config.balance.playerMaxHp,
            progression = currentState.progression,
            config = config.progression
        )
        val preservedHp = currentState.playerHp.coerceIn(0, effectiveMaxHp)

        val next = currentState.copy(
            phase = CombatPhase.PLAYER_TURN,
            encounterNumber = nextEncounterNumber,
            turnNumber = 1,
            playerHp = preservedHp,
            playerMaxHp = effectiveMaxHp,
            selectedCardIds = emptyList(),
            enemy = EnemyCombatState(
                config = enemyConfig,
                currentHp = enemyConfig.maxHp,
                visualState = EnemyVisualState.IDLE
            ),
            previewDamage = null,
            lastDamageBreakdown = null,
            lastParryResolution = null,
            lastExperienceGain = null,
            parryCounterReady = false,
            statusBanner = "${enemyConfig.wardTag} — ${enemyConfig.name.uppercase()} BLOQUEA EL PASO",
            activeWorldEnemyId = null
        )
        currentState = next
        return currentState
    }

    fun toggleCardSelection(cardId: String): CombatState {
        if (currentState.phase != CombatPhase.PLAYER_TURN) return currentState
        val handIds = currentState.activeWeaponAmmo.hand.map { it.id }.toSet()
        if (cardId !in handIds) return currentState

        val updatedSelection = if (cardId in currentState.selectedCardIds) {
            currentState.selectedCardIds - cardId
        } else {
            currentState.selectedCardIds + cardId
        }

        currentState = recalculatePreview(currentState.copy(selectedCardIds = updatedSelection))
        return currentState
    }

    fun clearSelection(): CombatState {
        if (currentState.phase != CombatPhase.PLAYER_TURN) return currentState
        currentState = currentState.copy(selectedCardIds = emptyList(), previewDamage = null)
        return currentState
    }

    /**
     * Switching weapons does NOT consume a turn and does NOT renew or alter either weapon's hand.
     */
    fun switchWeapon(targetWeapon: WeaponId): CombatState {
        if (currentState.phase != CombatPhase.PLAYER_TURN) return currentState
        if (currentState.equippedWeaponId == targetWeapon) return currentState
        val weaponConfig = config.weapons.getValue(targetWeapon)
        val next = currentState.copy(
            equippedWeaponId = targetWeapon,
            selectedCardIds = emptyList(),
            previewDamage = null,
            statusBanner = "ARMA EQUIPADA: ${weaponConfig.name.uppercase()} (${weaponConfig.caliberTag})"
        )
        currentState = next
        return currentState
    }

    /**
     * Transitions state to OUT_OF_COMBAT (prepared for future top-down hospital exploration).
     * While outside combat, acquired Jokers may be equipped, unequipped, or swapped freely.
     */
    fun enterOutOfCombatMode(): CombatState {
        if (currentState.phase == CombatPhase.GAME_OVER) return currentState
        currentState = currentState.copy(
            phase = CombatPhase.OUT_OF_COMBAT,
            selectedCardIds = emptyList(),
            previewDamage = null,
            parryCounterReady = false,
            activeWorldEnemyId = null
        )
        return currentState
    }

    /**
     * Transitions cleanly from OUT_OF_COMBAT exploration into an active encounter without
     * healing HP, regenerating ammo, or renewing card hands.
     */
    fun enterCombatEncounterFromExploration(): CombatState {
        if (currentState.phase == CombatPhase.GAME_OVER) return currentState
        if (currentState.encounterNumber in currentState.completedEncounterNumbers || !currentState.enemy.isAlive) {
            return startNextEncounter()
        }
        val enemyCfg = currentState.enemy.config
        currentState = currentState.copy(
            phase = CombatPhase.PLAYER_TURN,
            selectedCardIds = emptyList(),
            previewDamage = null,
            parryCounterReady = false,
            statusBanner = "${enemyCfg.wardTag} — ${enemyCfg.name.uppercase()} DETECTADO"
        )
        return currentState
    }

    /**
     * Starts a real first-person combat encounter triggered by physical contact with a specific
     * roaming creature during top-down exploration. Preserves exact remaining HP, attributes,
     * Jokers, healing items, and all unconsumed weapon hands/reserves.
     * Refuses to re-trigger an already-defeated world enemy instance.
     */
    fun startExplorationEncounter(
        combatEnemyId: String,
        worldEnemyInstanceId: String
    ): CombatState {
        if (currentState.phase == CombatPhase.GAME_OVER) return currentState
        if (worldEnemyInstanceId in currentState.explorationProgress.defeatedWorldEnemyIds) {
            return currentState
        }

        val enemyConfig = config.enemies.firstOrNull { it.id == combatEnemyId }
            ?: config.enemies.first()

        val nextEncounterNumber = if (
            currentState.encounterNumber in currentState.completedEncounterNumbers || !currentState.enemy.isAlive
        ) {
            (currentState.completedEncounterNumbers.maxOrNull() ?: currentState.encounterNumber) + 1
        } else {
            currentState.encounterNumber
        }

        val effectiveMaxHp = ProgressionCalculator.effectiveMaxHp(
            baseMaxHp = config.balance.playerMaxHp,
            progression = currentState.progression,
            config = config.progression
        )
        val preservedHp = currentState.playerHp.coerceIn(0, effectiveMaxHp)

        currentState = currentState.copy(
            phase = CombatPhase.PLAYER_TURN,
            encounterNumber = nextEncounterNumber,
            turnNumber = 1,
            playerHp = preservedHp,
            playerMaxHp = effectiveMaxHp,
            selectedCardIds = emptyList(),
            enemy = EnemyCombatState(
                config = enemyConfig,
                currentHp = enemyConfig.maxHp,
                visualState = EnemyVisualState.IDLE
            ),
            previewDamage = null,
            lastDamageBreakdown = null,
            lastParryResolution = null,
            lastExperienceGain = null,
            parryCounterReady = false,
            statusBanner = "${enemyConfig.wardTag} — ${enemyConfig.name.uppercase()} AL ATAQUE",
            activeWorldEnemyId = worldEnemyInstanceId
        )
        return currentState
    }

    /**
     * Opens a special hospital Joker box (ready for future top-down exploration integration).
     * Grants one random unowned Joker permanently to inventory and never produces duplicates.
     * Returns acquiredJoker == null when all existing Jokers are already owned.
     */
    fun openSpecialJokerBox(): SpecialJokerBoxResult {
        val ownedIds = currentState.ownedJokers.map { it.id }.toSet()
        val unownedPool = currentState.allJokers.filterNot { it.id in ownedIds }
        if (unownedPool.isEmpty()) {
            return SpecialJokerBoxResult(
                acquiredJoker = null,
                ownedJokers = currentState.ownedJokers,
                remainingUnownedCount = 0
            )
        }
        val acquired = unownedPool[random.nextInt(unownedPool.size)]
        val updatedOwned = currentState.ownedJokers + acquired
        currentState = currentState.copy(ownedJokers = updatedOwned)
        return SpecialJokerBoxResult(
            acquiredJoker = acquired,
            ownedJokers = updatedOwned,
            remainingUnownedCount = unownedPool.size - 1
        )
    }

    /**
     * Equips an acquired Joker from permanent inventory.
     * Allowed ONLY outside combat, up to maxEquippedJokers (3) simultaneously.
     */
    fun equipJoker(jokerId: String): Boolean {
        if (!currentState.canModifyJokers) return false
        if (currentState.activeJokers.size >= config.balance.maxEquippedJokers) return false
        if (currentState.activeJokers.any { it.id == jokerId }) return false
        val target = currentState.ownedJokers.firstOrNull { it.id == jokerId } ?: return false

        currentState = recalculatePreview(
            currentState.copy(activeJokers = currentState.activeJokers + target)
        )
        return true
    }

    /**
     * Unequips an equipped Joker back to inventory.
     * Allowed ONLY outside combat.
     */
    fun unequipJoker(jokerId: String): Boolean {
        if (!currentState.canModifyJokers) return false
        if (currentState.activeJokers.none { it.id == jokerId }) return false

        currentState = recalculatePreview(
            currentState.copy(activeJokers = currentState.activeJokers.filterNot { it.id == jokerId })
        )
        return true
    }

    /**
     * Swaps an equipped Joker for another owned, unequipped Joker.
     * Allowed ONLY outside combat.
     */
    fun swapJoker(removeJokerId: String, equipJokerId: String): Boolean {
        if (!currentState.canModifyJokers) return false
        val removeIndex = currentState.activeJokers.indexOfFirst { it.id == removeJokerId }
        if (removeIndex < 0) return false
        if (currentState.activeJokers.any { it.id == equipJokerId }) return false
        val target = currentState.ownedJokers.firstOrNull { it.id == equipJokerId } ?: return false

        val updatedActive = currentState.activeJokers.toMutableList().apply {
            set(removeIndex, target)
        }
        currentState = recalculatePreview(currentState.copy(activeJokers = updatedActive))
        return true
    }

    /**
     * Toggles an owned Joker between equipped and unequipped ONLY outside combat.
     * Strictly respects the maxEquippedJokers (3) cap without silently removing other Jokers.
     */
    fun toggleJokerEquipped(jokerId: String): CombatState {
        if (!currentState.canModifyJokers) return currentState
        if (currentState.activeJokers.any { it.id == jokerId }) {
            unequipJoker(jokerId)
        } else {
            equipJoker(jokerId)
        }
        return currentState
    }

    /**
     * Checks whether a healing item can currently be used:
     * - Player owns at least 1 unit of the item
     * - Player is alive and below max HP (prevents wasting scarce items at full health)
     * - Either it is the player's combat turn (consumes 1 turn) or outside combat (free)
     */
    fun canUseHealingItem(type: HealingItemType): Boolean {
        if (config.healingItems[type] == null) return false
        if (currentState.healingItemCount(type) <= 0) return false
        if (currentState.playerHp <= 0 || currentState.playerHp >= currentState.playerMaxHp) return false
        return currentState.canUseHealingInCombat || currentState.canUseHealingOutOfCombat
    }

    /**
     * Uses one healing item, consuming it permanently and clamping HP to playerMaxHp.
     * - During combat (PLAYER_TURN): consumes the player's turn (transitions to ENEMY_TELEGRAPH).
     * - Outside combat (OUT_OF_COMBAT / ENCOUNTER_VICTORY): free use without consuming any turn.
     */
    fun useHealingItem(type: HealingItemType): Pair<CombatState, HealingUseResult>? {
        if (!canUseHealingItem(type)) return null
        val itemCfg = config.healingItems[type] ?: return null

        val currentCount = currentState.healingItemCount(type)
        val remainingCount = (currentCount - 1).coerceAtLeast(0)
        val updatedInventory = currentState.healingInventory.toMutableMap().apply {
            put(type, remainingCount)
        }

        val hpBefore = currentState.playerHp
        val effectiveHeal = effectiveHealingAmount(type)
        val hpAfter = (hpBefore + effectiveHeal).coerceAtMost(currentState.playerMaxHp)
        val hpRestored = (hpAfter - hpBefore).coerceAtLeast(0)
        val usedInCombat = currentState.canUseHealingInCombat

        val next = if (usedInCombat) {
            applyScheduledEnemyAction(
                baseState = currentState.copy(
                    playerHp = hpAfter,
                    healingInventory = updatedInventory,
                    selectedCardIds = emptyList(),
                    previewDamage = null,
                    lastParryResolution = null
                ),
                playerActionPrefix = "${itemCfg.shortName} (+$hpRestored HP)"
            )
        } else {
            currentState.copy(
                playerHp = hpAfter,
                healingInventory = updatedInventory,
                statusBanner = "${itemCfg.shortName} APLICADO (+$hpRestored HP · $hpAfter/${currentState.playerMaxHp})"
            )
        }

        val result = HealingUseResult(
            item = itemCfg,
            hpBefore = hpBefore,
            hpAfter = hpAfter,
            hpRestored = hpRestored,
            consumedTurn = usedInCombat,
            remainingCount = remainingCount
        )
        currentState = next
        return next to result
    }

    /**
     * Adds healing supplies to Suna's inventory (prepared for future top-down hospital exploration).
     */
    fun acquireHealingItem(type: HealingItemType, quantity: Int = 1): HealingAcquisitionResult? {
        if (quantity <= 0) return null
        val itemCfg = config.healingItems[type] ?: return null
        val newTotal = currentState.healingItemCount(type) + quantity
        val updatedInventory = currentState.healingInventory.toMutableMap().apply {
            put(type, newTotal)
        }
        currentState = currentState.copy(healingInventory = updatedInventory)
        return HealingAcquisitionResult(
            item = itemCfg,
            quantityAdded = quantity,
            newTotalCount = newTotal
        )
    }

    /**
     * Grants a random healing supply from hospital exploration loot containers.
     */
    fun acquireRandomHospitalHealingItem(quantity: Int = 1): HealingAcquisitionResult? {
        val availableTypes = config.healingItems.keys.toList()
        if (availableTypes.isEmpty()) return null
        val chosen = availableTypes[random.nextInt(availableTypes.size)]
        return acquireHealingItem(chosen, quantity)
    }

    // -------------------------------------------------------------------------
    // Experience, Leveling & Six-Attribute Progression
    // -------------------------------------------------------------------------

    /**
     * Grants experience from any source (enemy defeat or future investigation events).
     * Leveling up awards attribute points and NEVER auto-recovers HP or ammo.
     */
    fun awardExperience(
        source: ExperienceSource,
        sourceTag: String,
        amount: Int
    ): ExperienceGainResult {
        val (updatedProgression, result) = ProgressionCalculator.grantExperience(
            current = currentState.progression,
            source = source,
            sourceTag = sourceTag,
            amount = amount,
            experienceConfig = config.experience,
            progressionConfig = config.progression
        )
        currentState = currentState.copy(
            progression = updatedProgression,
            lastExperienceGain = result
        )
        return result
    }

    /** Prepared hook for future investigation: discovering a clue in the hospital. */
    fun awardClueDiscoveryXp(clueId: String, customXp: Int? = null): ExperienceGainResult {
        val amount = customXp ?: config.experience.investigationXpFor(ExperienceSource.CLUE_DISCOVERED)
        return awardExperience(ExperienceSource.CLUE_DISCOVERED, clueId, amount)
    }

    /** Prepared hook for future investigation: solving a puzzle. */
    fun awardPuzzleSolvedXp(puzzleId: String, customXp: Int? = null): ExperienceGainResult {
        val amount = customXp ?: config.experience.investigationXpFor(ExperienceSource.PUZZLE_SOLVED)
        return awardExperience(ExperienceSource.PUZZLE_SOLVED, puzzleId, amount)
    }

    /** Prepared hook for future investigation: reaching an investigation milestone. */
    fun awardInvestigationProgressXp(milestoneId: String, customXp: Int? = null): ExperienceGainResult {
        val amount = customXp ?: config.experience.investigationXpFor(ExperienceSource.INVESTIGATION_MILESTONE)
        return awardExperience(ExperienceSource.INVESTIGATION_MILESTONE, milestoneId, amount)
    }

    /**
     * Assigns 1 unspent attribute point freely to one of Suna's six attributes.
     * Unspent points are preserved; increasing Vitality raises max HP without auto-healing.
     */
    fun allocateAttributePoint(attribute: PlayerAttribute): Boolean {
        if (!currentState.canAllocateAttributes) return false
        val currentProg = currentState.progression
        val updatedAttributes = currentProg.attributes.toMutableMap().apply {
            put(attribute, currentProg.attributeLevel(attribute) + 1)
        }
        val updatedProg = currentProg.copy(
            unspentAttributePoints = (currentProg.unspentAttributePoints - 1).coerceAtLeast(0),
            attributes = updatedAttributes
        )
        val updatedMaxHp = ProgressionCalculator.effectiveMaxHp(
            baseMaxHp = config.balance.playerMaxHp,
            progression = updatedProg,
            config = config.progression
        )
        val next = currentState.copy(
            playerMaxHp = updatedMaxHp,
            progression = updatedProg,
            statusBanner = "${attribute.displayName.uppercase()} +1 (NV ${updatedProg.attributeLevel(attribute)})"
        )
        currentState = recalculatePreview(next)
        return true
    }

    fun effectiveWeaponBaseDamage(weaponId: WeaponId): Int {
        val base = config.weapons.getValue(weaponId).baseDamage
        return base + ProgressionCalculator.aimWeaponDamageBonus(currentState.progression, config.progression)
    }

    fun effectiveIncomingEnemyDamage(rawDamage: Int): Int =
        ProgressionCalculator.effectiveIncomingDamage(rawDamage, currentState.progression, config.progression)

    fun effectiveHealingAmount(type: HealingItemType): Int {
        val base = config.healingItems[type]?.healAmount ?: return 0
        return ProgressionCalculator.effectiveHealAmount(base, currentState.progression, config.progression)
    }

    fun effectiveSpecialCardChance(): Float =
        ProgressionCalculator.specialCardFindChance(currentState.progression, config.progression)

    fun isSpecialCard(card: PlayingCard): Boolean =
        card.rank in config.progression.specialCardRanks

    /**
     * Generates looted playing-card ammo for a weapon using Suna's Luck attribute
     * to determine the probability of rolling special high-value cards, and adds
     * the found cards to that weapon's reserve (prepared for hospital exploration loot).
     */
    fun acquireAmmoLoot(weaponId: WeaponId, count: Int): List<PlayingCard> {
        if (count <= 0) return emptyList()
        val specialRanks = config.progression.specialCardRanks.ifEmpty {
            listOf(Rank.ACE, Rank.KING, Rank.QUEEN, Rank.JACK)
        }
        val regularRanks = Rank.entries.filterNot { it in specialRanks }.ifEmpty { Rank.entries }
        val suits = Suit.entries
        val specialChance = effectiveSpecialCardChance()

        val lootedCards = List(count) {
            val rollSpecial = random.nextFloat() < specialChance
            val pool = if (rollSpecial) specialRanks else regularRanks
            val rank = pool[random.nextInt(pool.size)]
            val suit = suits[random.nextInt(suits.size)]
            val bonus = config.rankBonuses[rank] ?: rank.defaultDamageBonus
            val seq = ++lootCardSequence
            PlayingCard(
                id = "${weaponId.name}_LOOT_${seq}_${rank.id}_${suit.name}",
                rank = rank,
                suit = suit,
                damageBonus = bonus
            )
        }

        val ammo = currentState.weaponStates.getValue(weaponId)
        val updatedAmmo = ammo.copy(reserve = ammo.reserve + lootedCards)
        val updatedWeapons = currentState.weaponStates.toMutableMap().apply {
            put(weaponId, updatedAmmo)
        }
        currentState = currentState.copy(weaponStates = updatedWeapons)
        return lootedCards
    }

    // -------------------------------------------------------------------------
    // Centralized General Inventory Projection & Exploration Resource Acquisition
    // -------------------------------------------------------------------------

    /**
     * Returns a live read-only projection of Suna's General Inventory derived directly
     * from CombatState (zero duplicated state, zero automatic item generation).
     */
    fun getInventorySnapshot(): GeneralInventorySnapshot =
        InventoryProjector.createSnapshot(currentState, config)

    /**
     * Unlocks a weapon for Suna (future exploration hook) without duplicating an already
     * owned weapon or altering its existing hand. Optionally adds Luck-rolled ammo cards
     * directly to that weapon's reserve.
     */
    fun acquireWeapon(weaponId: WeaponId, bonusAmmoCards: Int = 0): ResourceAcquisitionResult {
        if (weaponId !in config.weapons) {
            return ResourceAcquisitionResult.Rejected("Arma desconocida: $weaponId")
        }
        val alreadyOwned = weaponId in currentState.weaponStates
        if (!alreadyOwned) {
            val updatedWeapons = currentState.weaponStates.toMutableMap().apply {
                put(
                    weaponId,
                    WeaponAmmoState(
                        weaponId = weaponId,
                        hand = emptyList(),
                        reserve = emptyList(),
                        consumedCards = emptyList()
                    )
                )
            }
            currentState = currentState.copy(weaponStates = updatedWeapons)
        }
        val addedCards = if (bonusAmmoCards > 0) {
            acquireAmmoLoot(weaponId, bonusAmmoCards)
        } else {
            emptyList()
        }
        return ResourceAcquisitionResult.WeaponAcquired(
            weaponId = weaponId,
            wasNewlyUnlocked = !alreadyOwned,
            addedAmmoCards = addedCards
        )
    }

    /**
     * Adds specific playing-card ammo pickups (e.g., scripted hospital findings) directly
     * to a weapon's independent reserve while guaranteeing unique card IDs.
     */
    fun acquireSpecificAmmo(weaponId: WeaponId, cards: List<PlayingCard>): ResourceAcquisitionResult {
        val ammo = currentState.weaponStates[weaponId]
            ?: return ResourceAcquisitionResult.Rejected("Arma no disponible en el inventario: $weaponId")
        if (cards.isEmpty()) {
            return ResourceAcquisitionResult.Rejected("No hay cartas para añadir")
        }
        val existingIds = (ammo.hand + ammo.reserve + ammo.consumedCards).map { it.id }.toMutableSet()
        val sanitized = cards.map { card ->
            val uniqueId = if (card.id !in existingIds) {
                card.id
            } else {
                "${weaponId.name}_PICKUP_${++lootCardSequence}_${card.rank.id}_${card.suit.name}"
            }
            existingIds.add(uniqueId)
            val bonus = config.rankBonuses[card.rank] ?: card.damageBonus
            card.copy(id = uniqueId, damageBonus = bonus)
        }
        val updatedAmmo = ammo.copy(reserve = ammo.reserve + sanitized)
        val updatedWeapons = currentState.weaponStates.toMutableMap().apply {
            put(weaponId, updatedAmmo)
        }
        currentState = currentState.copy(weaponStates = updatedWeapons)
        return ResourceAcquisitionResult.AmmoAcquired(
            weaponId = weaponId,
            addedCards = sanitized,
            newReserveCount = updatedAmmo.reserve.size
        )
    }

    /**
     * Unified exploration resource intake entry point prepared for future top-down
     * hospital exploration. Routes every grant directly to the single source of truth.
     */
    fun acquireExplorationResource(grant: ExplorationResourceGrant): ResourceAcquisitionResult = when (grant) {
        is ExplorationResourceGrant.WeaponGrant ->
            acquireWeapon(grant.weaponId, grant.bonusAmmoCards)

        is ExplorationResourceGrant.AmmoLootGrant -> {
            if (grant.weaponId !in currentState.weaponStates) {
                ResourceAcquisitionResult.Rejected("Arma no disponible en el inventario: ${grant.weaponId}")
            } else if (grant.cardCount <= 0) {
                ResourceAcquisitionResult.Rejected("Cantidad de munición inválida")
            } else {
                val added = acquireAmmoLoot(grant.weaponId, grant.cardCount)
                val newReserve = currentState.weaponStates.getValue(grant.weaponId).reserve.size
                ResourceAcquisitionResult.AmmoAcquired(grant.weaponId, added, newReserve)
            }
        }

        is ExplorationResourceGrant.SpecificAmmoGrant ->
            acquireSpecificAmmo(grant.weaponId, grant.cards)

        ExplorationResourceGrant.SpecialJokerBoxGrant ->
            ResourceAcquisitionResult.JokerBoxOpened(openSpecialJokerBox())

        is ExplorationResourceGrant.HealingSupplyGrant -> {
            val res = acquireHealingItem(grant.itemType, grant.quantity)
            if (res != null) {
                ResourceAcquisitionResult.HealingAcquired(res)
            } else {
                ResourceAcquisitionResult.Rejected("Cantidad de suministro médico inválida")
            }
        }

        is ExplorationResourceGrant.RandomHealingSupplyGrant -> {
            val res = acquireRandomHospitalHealingItem(grant.quantity)
            if (res != null) {
                ResourceAcquisitionResult.HealingAcquired(res)
            } else {
                ResourceAcquisitionResult.Rejected("No se pudo generar suministro médico")
            }
        }
    }

    fun canFireCurrentSelection(): Boolean =
        currentState.phase == CombatPhase.PLAYER_TURN && currentState.previewDamage != null

    /**
     * Reload is only permitted when the equipped weapon has empty slots in hand
     * AND there is at least one card remaining in its reserve.
     */
    fun canReload(): Boolean {
        if (currentState.phase != CombatPhase.PLAYER_TURN) return false
        val ammo = currentState.activeWeaponAmmo
        val maxHand = config.weapons.getValue(currentState.equippedWeaponId).handSize
        return ammo.hand.size < maxHand && ammo.reserve.isNotEmpty()
    }

    /**
     * Discard is only permitted when at least 1 card in hand is selected AND the reserve
     * contains enough distinct cards to replace every discarded card without returning any of them.
     */
    fun canDiscard(): Boolean {
        if (currentState.phase != CombatPhase.PLAYER_TURN) return false
        val ammo = currentState.activeWeaponAmmo
        val selectedCount = currentState.selectedCardIds.count { id -> ammo.hand.any { it.id == id } }
        return selectedCount > 0 && ammo.reserve.size >= selectedCount
    }

    /**
     * Fires the equipped weapon with the validated card combination from hand.
     * Permanently consumes the fired cards without auto-reloading, and ends the player's turn.
     */
    fun executePlayerFire(): Pair<CombatState, DamageBreakdown>? {
        if (currentState.phase != CombatPhase.PLAYER_TURN) return null
        val breakdown = currentState.previewDamage ?: return null

        val equippedId = currentState.equippedWeaponId
        val ammo = currentState.activeWeaponAmmo
        val firedIds = currentState.selectedCardIds.toSet()
        val firedCards = ammo.hand.filter { it.id in firedIds }
        if (firedCards.isEmpty()) return null

        val remainingHand = ammo.hand.filterNot { it.id in firedIds }
        val updatedAmmo = ammo.copy(
            hand = remainingHand,
            consumedCards = ammo.consumedCards + firedCards
        )

        val updatedWeapons = currentState.weaponStates.toMutableMap().apply {
            put(equippedId, updatedAmmo)
        }

        val newEnemyHp = (currentState.enemy.currentHp - breakdown.finalDamage).coerceAtLeast(0)
        val weaponName = config.weapons.getValue(equippedId).shortName
        val banner = "$weaponName · ${breakdown.combo.config.shortLabel} → ${breakdown.finalDamage} DAÑO"

        val next = currentState.copy(
            phase = CombatPhase.PLAYER_FIRING,
            weaponStates = updatedWeapons,
            selectedCardIds = emptyList(),
            enemy = currentState.enemy.copy(currentHp = newEnemyHp),
            previewDamage = null,
            lastDamageBreakdown = breakdown,
            lastParryResolution = null,
            parryCounterReady = false,
            statusBanner = banner,
            stats = currentState.stats.copy(
                shotsFired = currentState.stats.shotsFired + 1,
                totalDamageDealt = currentState.stats.totalDamageDealt + breakdown.finalDamage,
                cardsConsumedTotal = currentState.stats.cardsConsumedTotal + firedCards.size
            )
        )
        currentState = next
        return next to breakdown
    }

    /**
     * Completes empty hand slots with random cards from the equipped weapon's reserve.
     * Consumes the player's turn (transitions directly to the enemy's telegraph/attack).
     */
    fun executeReload(): CombatState? {
        if (!canReload()) return null

        val equippedId = currentState.equippedWeaponId
        val ammo = currentState.activeWeaponAmmo
        val weaponCfg = config.weapons.getValue(equippedId)
        val missingSlots = (weaponCfg.handSize - ammo.hand.size).coerceAtLeast(0)
        val drawCount = minOf(missingSlots, ammo.reserve.size)
        if (drawCount <= 0) return null

        val shuffledReserve = ammo.reserve.shuffled(random)
        val drawnCards = shuffledReserve.take(drawCount)
        val remainingReserve = shuffledReserve.drop(drawCount)

        val updatedAmmo = ammo.copy(
            hand = ammo.hand + drawnCards,
            reserve = remainingReserve
        )
        val updatedWeapons = currentState.weaponStates.toMutableMap().apply {
            put(equippedId, updatedAmmo)
        }

        val next = applyScheduledEnemyAction(
            baseState = currentState.copy(
                weaponStates = updatedWeapons,
                selectedCardIds = emptyList(),
                previewDamage = null,
                lastParryResolution = null
            ),
            playerActionPrefix = "RECARGA (+$drawCount)"
        )
        currentState = next
        return next
    }

    /**
     * Returns selected cards to the reserve and draws the exact same number of random
     * replacement cards from the pre-existing reserve (guaranteeing discarded cards
     * cannot be immediately drawn back in the same operation).
     * Consumes the player's turn and triggers the enemy's scheduled behavior action.
     */
    fun executeDiscard(): CombatState? {
        if (!canDiscard()) return null

        val equippedId = currentState.equippedWeaponId
        val ammo = currentState.activeWeaponAmmo
        val discardIds = currentState.selectedCardIds.toSet()
        val discardedCards = ammo.hand.filter { it.id in discardIds }
        if (discardedCards.isEmpty() || ammo.reserve.size < discardedCards.size) return null

        // Draw replacements ONLY from existing reserve BEFORE returning discardedCards
        val shuffledExistingReserve = ammo.reserve.shuffled(random)
        val replacements = shuffledExistingReserve.take(discardedCards.size)
        val remainingExistingReserve = shuffledExistingReserve.drop(discardedCards.size)

        val newHand = ammo.hand.filterNot { it.id in discardIds } + replacements
        val newReserve = (remainingExistingReserve + discardedCards).shuffled(random)

        val updatedAmmo = ammo.copy(
            hand = newHand,
            reserve = newReserve
        )
        val updatedWeapons = currentState.weaponStates.toMutableMap().apply {
            put(equippedId, updatedAmmo)
        }

        val next = applyScheduledEnemyAction(
            baseState = currentState.copy(
                weaponStates = updatedWeapons,
                selectedCardIds = emptyList(),
                previewDamage = null,
                lastParryResolution = null
            ),
            playerActionPrefix = "DESCARTE (${discardedCards.size})"
        )
        currentState = next
        return next
    }

    /**
     * Emergency melee strike only when the equipped weapon is completely out of cards
     * in both hand and reserve.
     */
    fun executeEmergencyMelee(): CombatState? {
        if (currentState.phase != CombatPhase.PLAYER_TURN) return null
        if (!currentState.activeWeaponAmmo.isDepleted) return null

        val dmg = config.balance.emergencyMeleeDamage
        val newEnemyHp = (currentState.enemy.currentHp - dmg).coerceAtLeast(0)
        val next = currentState.copy(
            phase = CombatPhase.PLAYER_FIRING,
            selectedCardIds = emptyList(),
            enemy = currentState.enemy.copy(currentHp = newEnemyHp),
            previewDamage = null,
            lastDamageBreakdown = null,
            lastParryResolution = null,
            parryCounterReady = false,
            statusBanner = "SIN MUNICIÓN · CULATAZO DESESPERADO → $dmg DAÑO",
            stats = currentState.stats.copy(
                totalDamageDealt = currentState.stats.totalDamageDealt + dmg
            )
        )
        currentState = next
        return next
    }

    fun transitionToEnemyHitReaction(): CombatState {
        if (currentState.phase != CombatPhase.PLAYER_FIRING) return currentState
        val visual = if (currentState.enemy.isAlive) EnemyVisualState.HIT_REACT else EnemyVisualState.DEFEATED
        currentState = currentState.copy(
            phase = CombatPhase.ENEMY_HIT_REACT,
            enemy = currentState.enemy.copy(visualState = visual)
        )
        return currentState
    }

    fun isParryAvailable(): Boolean = currentState.phase == CombatPhase.ENEMY_TELEGRAPH

    fun beginEnemyTelegraphOrVictory(): CombatState {
        if (!currentState.enemy.isAlive) {
            val enemyCfg = currentState.enemy.config
            // Guard: never repeat XP or defeat progress for an already-completed encounter
            if (currentState.encounterNumber in currentState.completedEncounterNumbers) {
                currentState = currentState.copy(
                    phase = CombatPhase.ENCOUNTER_VICTORY,
                    enemy = currentState.enemy.copy(visualState = EnemyVisualState.DEFEATED)
                )
                return currentState
            }
            val enemyXp = config.experience.enemyXpFor(enemyCfg.id)
            val (updatedProgression, xpResult) = ProgressionCalculator.grantExperience(
                current = currentState.progression,
                source = ExperienceSource.ENEMY_DEFEATED,
                sourceTag = enemyCfg.id,
                amount = enemyXp,
                experienceConfig = config.experience,
                progressionConfig = config.progression
            )
            val levelTag = if (xpResult.levelsGained > 0) {
                " · ¡NIVEL ${xpResult.newLevel}! (+${xpResult.attributePointsAwarded} PTO)"
            } else {
                ""
            }
            val worldEnemyId = currentState.activeWorldEnemyId
            val updatedExploration = if (worldEnemyId != null) {
                currentState.explorationProgress.copy(
                    defeatedWorldEnemyIds = currentState.explorationProgress.defeatedWorldEnemyIds + worldEnemyId
                )
            } else {
                currentState.explorationProgress
            }
            currentState = currentState.copy(
                phase = CombatPhase.ENCOUNTER_VICTORY,
                enemy = currentState.enemy.copy(visualState = EnemyVisualState.DEFEATED),
                progression = updatedProgression,
                lastExperienceGain = xpResult,
                defeatedEnemyIds = currentState.defeatedEnemyIds + enemyCfg.id,
                completedEncounterNumbers = currentState.completedEncounterNumbers + currentState.encounterNumber,
                explorationProgress = updatedExploration,
                statusBanner = "${enemyCfg.name.uppercase()} NEUTRALIZADO · +${xpResult.xpGained} XP$levelTag",
                stats = currentState.stats.copy(
                    encountersCleared = currentState.stats.encountersCleared + 1
                )
            )
            return currentState
        }

        currentState = applyScheduledEnemyAction(
            baseState = currentState.copy(lastParryResolution = null),
            playerActionPrefix = null
        )
        return currentState
    }

    // -------------------------------------------------------------------------
    // Local Persistence: Exact State Export & Validated Restoration
    // -------------------------------------------------------------------------

    /**
     * Future exploration hook for updating room/clue/puzzle/container/narrative milestones
     * so they are seamlessly persisted in the versioned local save file.
     */
    fun updateExplorationProgress(
        transform: (SavedExplorationRecord) -> SavedExplorationRecord
    ): CombatState {
        currentState = currentState.copy(
            explorationProgress = transform(currentState.explorationProgress)
        )
        return currentState
    }

    /**
     * Exports the exact current game state for local persistence.
     * Strictly permitted ONLY outside active combat (ENCOUNTER_VICTORY or OUT_OF_COMBAT)
     * while Suna is alive, preventing mid-combat exploits.
     */
    fun exportSaveData(
        trigger: SaveTrigger,
        savedAtEpochMs: Long = System.currentTimeMillis()
    ): SaveGameData? {
        val state = currentState
        if (!state.canSaveManually) return null

        val weaponRecords = state.weaponStates.values.map { ammo ->
            SavedWeaponAmmoRecord(
                weaponId = ammo.weaponId,
                hand = ammo.hand.map { SavedCardRecord(it.id, it.rank, it.suit, it.damageBonus) },
                reserve = ammo.reserve.map { SavedCardRecord(it.id, it.rank, it.suit, it.damageBonus) },
                consumedCards = ammo.consumedCards.map { SavedCardRecord(it.id, it.rank, it.suit, it.damageBonus) }
            )
        }
        val prog = state.progression
        val savedProgression = SavedProgressionRecord(
            level = prog.level,
            currentXp = prog.currentXp,
            xpToNextLevel = prog.xpToNextLevel,
            totalXpEarned = prog.totalXpEarned,
            unspentAttributePoints = prog.unspentAttributePoints,
            attributes = PlayerAttribute.entries.associateWith { prog.attributeLevel(it) }
        )

        return SaveGameData(
            schemaVersion = SAVE_SCHEMA_VERSION,
            savedAtEpochMs = savedAtEpochMs,
            trigger = trigger,
            phase = state.phase,
            encounterNumber = state.encounterNumber,
            lastEnemyId = state.enemy.config.id,
            lastEnemyName = state.enemy.config.name,
            playerHp = state.playerHp,
            playerMaxHp = state.playerMaxHp,
            equippedWeaponId = state.equippedWeaponId,
            weapons = weaponRecords,
            ownedJokerIds = state.ownedJokers.map { it.id },
            equippedJokerIds = state.activeJokers.map { it.id },
            healingInventory = HealingItemType.entries.associateWith { state.healingItemCount(it) },
            progression = savedProgression,
            defeatedEnemyIds = state.defeatedEnemyIds,
            completedEncounterNumbers = state.completedEncounterNumbers,
            stats = state.stats,
            lootCardSequence = lootCardSequence,
            exploration = state.explorationProgress
        )
    }

    /**
     * Restores exact game state from a validated SaveGameData payload without healing HP,
     * renewing hands, regenerating ammo, duplicating items/jokers, or repeating encounter rewards.
     */
    fun restoreFromSaveData(data: SaveGameData): Result<CombatState> = runCatching {
        SaveStateValidator.validate(data, config).getOrThrow()

        val jokersById = config.jokers.associateBy { it.id }
        val restoredOwnedJokers = data.ownedJokerIds.map { jokersById.getValue(it) }
        val restoredActiveJokers = data.equippedJokerIds.map { jokersById.getValue(it) }

        val restoredWeapons = linkedMapOf<WeaponId, WeaponAmmoState>()
        data.weapons.forEach { rec ->
            restoredWeapons[rec.weaponId] = WeaponAmmoState(
                weaponId = rec.weaponId,
                hand = rec.hand.map { PlayingCard(it.id, it.rank, it.suit, it.damageBonus) },
                reserve = rec.reserve.map { PlayingCard(it.id, it.rank, it.suit, it.damageBonus) },
                consumedCards = rec.consumedCards.map { PlayingCard(it.id, it.rank, it.suit, it.damageBonus) }
            )
        }

        val restoredHealing = HealingItemType.entries.associateWith { type ->
            (data.healingInventory[type] ?: 0).coerceAtLeast(0)
        }

        val restoredProgression = PlayerProgressionState(
            level = data.progression.level,
            currentXp = data.progression.currentXp,
            xpToNextLevel = data.progression.xpToNextLevel,
            totalXpEarned = data.progression.totalXpEarned,
            unspentAttributePoints = data.progression.unspentAttributePoints,
            attributes = PlayerAttribute.entries.associateWith { attr ->
                (data.progression.attributes[attr] ?: 0).coerceAtLeast(0)
            }
        )

        val fallbackEnemy = config.enemies[(data.encounterNumber - 1) % config.enemies.size]
        val enemyCfg = config.enemies.firstOrNull { it.id == data.lastEnemyId } ?: fallbackEnemy
        val isEncounterAlreadyCleared = data.phase == CombatPhase.ENCOUNTER_VICTORY ||
            data.encounterNumber in data.completedEncounterNumbers
        val restoredEnemy = EnemyCombatState(
            config = enemyCfg,
            currentHp = if (isEncounterAlreadyCleared) 0 else enemyCfg.maxHp,
            visualState = if (isEncounterAlreadyCleared) EnemyVisualState.DEFEATED else EnemyVisualState.IDLE,
            actionPatternIndex = 0
        )

        lootCardSequence = data.lootCardSequence
        val restoredState = CombatState(
            phase = data.phase,
            encounterNumber = data.encounterNumber,
            turnNumber = 1,
            playerHp = data.playerHp,
            playerMaxHp = data.playerMaxHp,
            equippedWeaponId = data.equippedWeaponId,
            weaponStates = restoredWeapons,
            selectedCardIds = emptyList(),
            ownedJokers = restoredOwnedJokers,
            activeJokers = restoredActiveJokers,
            allJokers = config.jokers,
            healingInventory = restoredHealing,
            enemy = restoredEnemy,
            previewDamage = null,
            lastDamageBreakdown = null,
            lastParryResolution = null,
            parryCounterReady = false,
            statusBanner = "PARTIDA CARGADA · NV ${restoredProgression.level} · SALUD ${data.playerHp}/${data.playerMaxHp}",
            stats = data.stats,
            progression = restoredProgression,
            lastExperienceGain = null,
            defeatedEnemyIds = data.defeatedEnemyIds,
            completedEncounterNumbers = data.completedEncounterNumbers,
            explorationProgress = data.exploration
        )
        currentState = restoredState
        restoredState
    }

    /**
     * Attempts a timed parry ONLY during an enemy ATTACK telegraph.
     * Unavailable during APPROACH or PREPARE actions (returns NONE without consuming any card).
     * Sacrifices 1 random card strictly from the equipped weapon's HAND regardless of outcome.
     */
    fun attemptParry(normalizedTiming: Float): Pair<CombatState, ParryResolution> {
        if (currentState.phase != CombatPhase.ENEMY_TELEGRAPH) {
            return currentState to ParryResolution(ParryOutcome.NONE, null, 0, 0)
        }

        val equippedId = currentState.equippedWeaponId
        val ammo = currentState.activeWeaponAmmo
        val enemyCfg = currentState.enemy.config

        val effectiveAttackDamage = effectiveIncomingEnemyDamage(enemyCfg.attackDamage)

        if (ammo.hand.isEmpty()) {
            val damageTaken = effectiveAttackDamage
            val resolution = ParryResolution(
                outcome = ParryOutcome.NO_CARDS,
                sacrificedCard = null,
                damageBlocked = 0,
                damageTaken = damageTaken
            )
            val newHp = (currentState.playerHp - damageTaken).coerceAtLeast(0)
            val next = currentState.copy(
                phase = CombatPhase.ENEMY_ATTACK_IMPACT,
                playerHp = newHp,
                enemy = currentState.enemy.copy(visualState = EnemyVisualState.ATTACKING),
                lastParryResolution = resolution,
                statusBanner = "SIN CARTAS EN MANO PARA PARRY · RECIBES $damageTaken DAÑO"
            )
            currentState = next
            return next to resolution
        }

        // Consume 1 random card strictly from equipped weapon's HAND regardless of parry result
        val (updatedAmmo, sacrificedCard) = consumeRandomHandCard(ammo)
        val updatedWeapons = currentState.weaponStates.toMutableMap().apply {
            put(equippedId, updatedAmmo)
        }

        val isInsideWindow = normalizedTiming in enemyCfg.parryWindowStart..enemyCfg.parryWindowEnd

        return if (isInsideWindow) {
            val resolution = ParryResolution(
                outcome = ParryOutcome.SUCCESS,
                sacrificedCard = sacrificedCard,
                damageBlocked = effectiveAttackDamage,
                damageTaken = 0
            )
            val next = currentState.copy(
                phase = CombatPhase.PARRY_RESOLVED,
                weaponStates = updatedWeapons,
                enemy = currentState.enemy.copy(visualState = EnemyVisualState.PARRIED),
                lastParryResolution = resolution,
                parryCounterReady = true,
                statusBanner = "¡PARRY PERFECTO! DAÑO BLOQUEADO (SACRIFICADA: ${sacrificedCard.label})",
                stats = currentState.stats.copy(
                    parriesAttempted = currentState.stats.parriesAttempted + 1,
                    parriesLanded = currentState.stats.parriesLanded + 1,
                    cardsConsumedTotal = currentState.stats.cardsConsumedTotal + 1
                )
            )
            currentState = next
            next to resolution
        } else {
            val damageTaken = effectiveAttackDamage
            val resolution = ParryResolution(
                outcome = ParryOutcome.FAILED_TIMING,
                sacrificedCard = sacrificedCard,
                damageBlocked = 0,
                damageTaken = damageTaken
            )
            val newHp = (currentState.playerHp - damageTaken).coerceAtLeast(0)
            val timingHint = if (normalizedTiming < enemyCfg.parryWindowStart) "DEMASIADO PRONTO" else "DEMASIADO TARDE"
            val next = currentState.copy(
                phase = CombatPhase.ENEMY_ATTACK_IMPACT,
                playerHp = newHp,
                weaponStates = updatedWeapons,
                enemy = currentState.enemy.copy(visualState = EnemyVisualState.ATTACKING),
                lastParryResolution = resolution,
                parryCounterReady = false,
                statusBanner = "PARRY FALLIDO ($timingHint · -${sacrificedCard.label}) · -$damageTaken HP",
                stats = currentState.stats.copy(
                    parriesAttempted = currentState.stats.parriesAttempted + 1,
                    cardsConsumedTotal = currentState.stats.cardsConsumedTotal + 1
                )
            )
            currentState = next
            next to resolution
        }
    }

    /**
     * Enemy completes attack when player does not attempt a parry before telegraph finishes.
     */
    fun resolveUnparriedEnemyAttack(): Pair<CombatState, ParryResolution> {
        if (currentState.phase != CombatPhase.ENEMY_TELEGRAPH) {
            return currentState to ParryResolution(ParryOutcome.NONE, null, 0, 0)
        }
        val damageTaken = effectiveIncomingEnemyDamage(currentState.enemy.config.attackDamage)
        val resolution = ParryResolution(
            outcome = ParryOutcome.NO_ATTEMPT,
            sacrificedCard = null,
            damageBlocked = 0,
            damageTaken = damageTaken
        )
        val newHp = (currentState.playerHp - damageTaken).coerceAtLeast(0)
        val next = currentState.copy(
            phase = CombatPhase.ENEMY_ATTACK_IMPACT,
            playerHp = newHp,
            enemy = currentState.enemy.copy(visualState = EnemyVisualState.ATTACKING),
            lastParryResolution = resolution,
            parryCounterReady = false,
            statusBanner = "${currentState.enemy.config.attackLabel} IMPACTA · -$damageTaken HP"
        )
        currentState = next
        return next to resolution
    }

    fun finishEnemyTurn(): CombatState {
        if (currentState.playerHp <= 0) {
            currentState = currentState.copy(
                phase = CombatPhase.GAME_OVER,
                enemy = currentState.enemy.copy(visualState = EnemyVisualState.IDLE),
                statusBanner = "SEÑAL VITAL PERDIDA EN EL HOSPITAL"
            )
            return currentState
        }

        val patternSize = currentState.enemy.config.actionPattern.size.coerceAtLeast(1)
        val nextPatternIndex = (currentState.enemy.actionPatternIndex + 1) % patternSize
        val updatedEnemy = currentState.enemy.copy(
            visualState = EnemyVisualState.IDLE,
            actionPatternIndex = nextPatternIndex
        )
        val upcomingIntent = updatedEnemy.nextAction

        val next = currentState.copy(
            phase = CombatPhase.PLAYER_TURN,
            turnNumber = currentState.turnNumber + 1,
            enemy = updatedEnemy,
            statusBanner = when {
                currentState.parryCounterReady -> "TU TURNO · CONTRAATAQUE DE PARRY LISTO"
                upcomingIntent == EnemyActionType.ATTACK ->
                    "TU TURNO · PRÓXIMA ACCIÓN ENEMIGA: ATACA (${effectiveIncomingEnemyDamage(updatedEnemy.config.attackDamage)} DAÑO)"
                else ->
                    "TU TURNO · ENEMIGO: ${upcomingIntent.intentLabel} (SIN DAÑO)"
            }
        )
        currentState = recalculatePreview(next)
        return currentState
    }

    private fun applyScheduledEnemyAction(
        baseState: CombatState,
        playerActionPrefix: String?
    ): CombatState {
        val enemyCfg = baseState.enemy.config
        val action = baseState.enemy.nextAction
        return when (action) {
            EnemyActionType.ATTACK -> baseState.copy(
                phase = CombatPhase.ENEMY_TELEGRAPH,
                enemy = baseState.enemy.copy(visualState = EnemyVisualState.TELEGRAPH),
                statusBanner = if (playerActionPrefix != null) {
                    "$playerActionPrefix · ¡ALERTA! ${enemyCfg.attackLabel}"
                } else {
                    "¡ALERTA! ${enemyCfg.attackLabel} — PREPARA PARRY"
                }
            )
            EnemyActionType.APPROACH -> baseState.copy(
                phase = CombatPhase.ENEMY_NON_ATTACK_ACTION,
                enemy = baseState.enemy.copy(visualState = EnemyVisualState.APPROACHING),
                statusBanner = if (playerActionPrefix != null) {
                    "$playerActionPrefix · ${enemyCfg.name.uppercase()} SE ACERCA (0 DAÑO)"
                } else {
                    "${enemyCfg.name.uppercase()} SE ACERCA ENTRE LA PENUMBRA (0 DAÑO)"
                }
            )
            EnemyActionType.PREPARE -> baseState.copy(
                phase = CombatPhase.ENEMY_NON_ATTACK_ACTION,
                enemy = baseState.enemy.copy(visualState = EnemyVisualState.PREPARING),
                statusBanner = if (playerActionPrefix != null) {
                    "$playerActionPrefix · ${enemyCfg.name.uppercase()} PREPARA ATAQUE (0 DAÑO)"
                } else {
                    "${enemyCfg.name.uppercase()} PREPARA ${enemyCfg.attackLabel} (0 DAÑO)"
                }
            )
        }
    }

    private fun buildInitialRunState(): CombatState {
        val weaponStates = WeaponId.entries.associateWith { weaponId ->
            val weaponCfg = config.weapons.getValue(weaponId)
            val lootedPool = createRandomLootedAmmo(weaponId, weaponCfg.initialAmmoCount)
            val initialHand = lootedPool.take(weaponCfg.handSize)
            val initialReserve = lootedPool.drop(weaponCfg.handSize)
            WeaponAmmoState(
                weaponId = weaponId,
                hand = initialHand,
                reserve = initialReserve,
                consumedCards = emptyList()
            )
        }

        val firstEnemy = config.enemies.first()
        val initialHealingInventory = HealingItemType.entries.associateWith { type ->
            (config.healingItems[type]?.initialCount ?: 0).coerceAtLeast(0)
        }
        val initialProgression = ProgressionCalculator.initialState(
            experienceConfig = config.experience,
            progressionConfig = config.progression
        )
        val initialMaxHp = ProgressionCalculator.effectiveMaxHp(
            baseMaxHp = config.balance.playerMaxHp,
            progression = initialProgression,
            config = config.progression
        )

        return CombatState(
            phase = CombatPhase.PLAYER_TURN,
            encounterNumber = 1,
            turnNumber = 1,
            playerHp = initialMaxHp,
            playerMaxHp = initialMaxHp,
            equippedWeaponId = WeaponId.PISTOL,
            weaponStates = weaponStates,
            selectedCardIds = emptyList(),
            ownedJokers = emptyList(),
            activeJokers = emptyList(),
            allJokers = config.jokers,
            healingInventory = initialHealingInventory,
            enemy = EnemyCombatState(
                config = firstEnemy,
                currentHp = firstEnemy.maxHp,
                visualState = EnemyVisualState.IDLE
            ),
            previewDamage = null,
            lastDamageBreakdown = null,
            lastParryResolution = null,
            parryCounterReady = false,
            statusBanner = "${firstEnemy.wardTag} — ${firstEnemy.name.uppercase()} DETECTADO",
            stats = CombatStats(),
            progression = initialProgression,
            lastExperienceGain = null
        )
    }

    /**
     * Generates a random stash of looted playing-card ammo (never a guaranteed full 52-card deck).
     * Each generated card has a unique instance ID so duplicates are impossible to confuse.
     */
    private fun createRandomLootedAmmo(weaponId: WeaponId, count: Int): List<PlayingCard> {
        val suits = Suit.entries
        val ranks = Rank.entries
        return List(count.coerceAtLeast(0)) { index ->
            val suit = suits[random.nextInt(suits.size)]
            val rank = ranks[random.nextInt(ranks.size)]
            val bonus = config.rankBonuses[rank] ?: rank.defaultDamageBonus
            PlayingCard(
                id = "${weaponId.name}_${index}_${rank.id}_${suit.name}",
                rank = rank,
                suit = suit,
                damageBonus = bonus
            )
        }
    }

    private fun consumeRandomHandCard(ammo: WeaponAmmoState): Pair<WeaponAmmoState, PlayingCard> {
        val chosen = ammo.hand[random.nextInt(ammo.hand.size)]
        val updated = ammo.copy(
            hand = ammo.hand.filterNot { it.id == chosen.id },
            consumedCards = ammo.consumedCards + chosen
        )
        return updated to chosen
    }

    private fun recalculatePreview(state: CombatState): CombatState {
        if (state.selectedCardIds.isEmpty()) {
            return state.copy(previewDamage = null)
        }
        val handById = state.activeWeaponAmmo.hand.associateBy { it.id }
        val selectedCards = state.selectedCardIds.mapNotNull { handById[it] }
        val evaluated = ComboEvaluator.evaluate(selectedCards, config.combinations)
            ?: return state.copy(previewDamage = null)

        val weaponCfg = config.weapons.getValue(state.equippedWeaponId)
        val aimBonus = ProgressionCalculator.aimWeaponDamageBonus(state.progression, config.progression)
        val intComboBonus = ProgressionCalculator.intelligenceComboMultiplierBonus(
            comboType = evaluated.type,
            progression = state.progression,
            config = config.progression
        )
        val breakdown = DamageCalculator.calculate(
            weapon = weaponCfg,
            combo = evaluated,
            equippedJokers = state.activeJokers,
            weaponRemainingCards = state.activeWeaponAmmo.totalRemaining,
            playerHp = state.playerHp,
            playerMaxHp = state.playerMaxHp,
            parryCounterReady = state.parryCounterReady,
            aimBaseDamageBonus = aimBonus,
            intelligenceComboMultiplierBonus = intComboBonus
        )
        return state.copy(previewDamage = breakdown)
    }
}
