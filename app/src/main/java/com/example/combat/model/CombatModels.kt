package com.example.combat.model

import com.example.combat.save.SavedExplorationRecord

enum class Suit(
    val symbol: String,
    val displayName: String,
    val isRed: Boolean
) {
    SPADES("♠", "Picas", false),
    HEARTS("♥", "Corazones", true),
    CLUBS("♣", "Tréboles", false),
    DIAMONDS("♦", "Diamantes", true)
}

enum class Rank(
    val id: String,
    val symbol: String,
    val order: Int,
    val defaultDamageBonus: Int
) {
    ACE("ACE", "A", 1, 6),
    TWO("TWO", "2", 2, 1),
    THREE("THREE", "3", 3, 1),
    FOUR("FOUR", "4", 4, 2),
    FIVE("FIVE", "5", 5, 2),
    SIX("SIX", "6", 6, 3),
    SEVEN("SEVEN", "7", 7, 3),
    EIGHT("EIGHT", "8", 8, 4),
    NINE("NINE", "9", 9, 4),
    TEN("TEN", "10", 10, 5),
    JACK("JACK", "J", 11, 5),
    QUEEN("QUEEN", "Q", 12, 5),
    KING("KING", "K", 13, 5);

    companion object {
        fun fromId(id: String): Rank? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

data class PlayingCard(
    val id: String,
    val rank: Rank,
    val suit: Suit,
    val damageBonus: Int
) {
    val label: String get() = "${rank.symbol}${suit.symbol}"
}

enum class WeaponId {
    PISTOL,
    SHOTGUN;

    companion object {
        fun fromId(id: String): WeaponId? = entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

enum class WeaponSoundProfile {
    PISTOL,
    SHOTGUN;

    companion object {
        fun fromId(id: String): WeaponSoundProfile =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: PISTOL
    }
}

data class WeaponConfig(
    val id: WeaponId,
    val name: String,
    val shortName: String,
    val baseDamage: Int,
    val handSize: Int,
    val initialAmmoCount: Int,
    val recoilIntensity: Float,
    val soundProfile: WeaponSoundProfile,
    val caliberTag: String,
    val description: String
)

data class WeaponAmmoState(
    val weaponId: WeaponId,
    val hand: List<PlayingCard>,
    val reserve: List<PlayingCard>,
    val consumedCards: List<PlayingCard>
) {
    val totalRemaining: Int get() = hand.size + reserve.size
    val isDepleted: Boolean get() = totalRemaining == 0
    val hasHandCards: Boolean get() = hand.isNotEmpty()
}

enum class HandComboType {
    SINGLE,
    PAIR,
    THREE_OF_A_KIND,
    STRAIGHT_FLUSH_3,
    STRAIGHT_FLUSH_4,
    STRAIGHT_FLUSH_5;

    val isStraightFlush: Boolean
        get() = this == STRAIGHT_FLUSH_3 || this == STRAIGHT_FLUSH_4 || this == STRAIGHT_FLUSH_5

    companion object {
        fun fromId(id: String): HandComboType? =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

data class ComboConfig(
    val type: HandComboType,
    val displayName: String,
    val shortLabel: String,
    val flatBonus: Int,
    val multiplier: Float
)

data class EvaluatedCombo(
    val type: HandComboType,
    val config: ComboConfig,
    val cards: List<PlayingCard>
)

enum class JokerRuleType {
    SUIT_DARK_BONUS,
    SUIT_RED_MULT,
    PAIR_OR_TRIO_BOOST,
    STRAIGHT_FLUSH_BOOST,
    LOW_AMMO_OR_HP_MULT,
    POST_PARRY_COUNTER;

    companion object {
        fun fromId(id: String): JokerRuleType? =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

data class JokerConfig(
    val id: String,
    val name: String,
    val code: String,
    val ruleType: JokerRuleType,
    val flatBonus: Int,
    val multiplier: Float,
    val threshold: Int,
    val defaultEquipped: Boolean,
    val description: String
)

data class TriggeredJokerEffect(
    val joker: JokerConfig,
    val addedFlatDamage: Int,
    val appliedMultiplier: Float
)

data class DamageBreakdown(
    val weaponId: WeaponId,
    val weaponBaseDamage: Int,
    val cardBonusSum: Int,
    val combo: EvaluatedCombo,
    val comboFlatBonus: Int,
    val comboMultiplier: Float,
    val triggeredJokers: List<TriggeredJokerEffect>,
    val totalFlatBeforeMult: Int,
    val totalMultiplier: Float,
    val finalDamage: Int
)

enum class EnemyArchetype {
    NURSE,
    PATIENT,
    SURGEON;

    companion object {
        fun fromId(id: String): EnemyArchetype =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: NURSE
    }
}

enum class CorridorScene {
    WARD,
    MORGUE;

    companion object {
        fun fromId(id: String): CorridorScene =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: WARD
    }
}

enum class EnemyActionType(
    val intentLabel: String,
    val causesDamage: Boolean
) {
    APPROACH("SE ACERCA", false),
    PREPARE("PREPARA ATAQUE", false),
    ATTACK("ATACA", true);

    companion object {
        fun fromId(id: String): EnemyActionType? =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

data class EnemyConfig(
    val id: String,
    val name: String,
    val archetype: EnemyArchetype,
    val maxHp: Int,
    val attackDamage: Int,
    val telegraphDurationMs: Long,
    val parryWindowStart: Float,
    val parryWindowEnd: Float,
    val corridorScene: CorridorScene,
    val attackLabel: String,
    val wardTag: String,
    val actionPattern: List<EnemyActionType> = listOf(EnemyActionType.PREPARE, EnemyActionType.ATTACK)
)

enum class EnemyVisualState {
    IDLE,
    APPROACHING,
    PREPARING,
    TELEGRAPH,
    ATTACKING,
    HIT_REACT,
    PARRIED,
    DEFEATED
}

data class EnemyCombatState(
    val config: EnemyConfig,
    val currentHp: Int,
    val visualState: EnemyVisualState,
    val actionPatternIndex: Int = 0
) {
    val isAlive: Boolean get() = currentHp > 0
    val hpFraction: Float get() = (currentHp.toFloat() / config.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)

    val nextAction: EnemyActionType
        get() {
            val pattern = config.actionPattern
            if (pattern.isEmpty()) return EnemyActionType.ATTACK
            return pattern[actionPatternIndex.mod(pattern.size)]
        }

    val isNextActionAttack: Boolean
        get() = nextAction == EnemyActionType.ATTACK
}

data class CombatBalanceConfig(
    val playerMaxHp: Int,
    val encounterRecoveryHp: Int,
    val maxEquippedJokers: Int,
    val parryCardCost: Int,
    val emergencyMeleeDamage: Int,
    val shotAnimationMs: Long,
    val enemyHitReactionMs: Long,
    val enemyAttackImpactMs: Long,
    val parryResolutionMs: Long
)

enum class HealingItemType {
    BANDAGE,
    PAINKILLERS,
    MEDKIT;

    companion object {
        fun fromId(id: String): HealingItemType? =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

data class HealingItemConfig(
    val type: HealingItemType,
    val name: String,
    val shortName: String,
    val healAmount: Int,
    val initialCount: Int,
    val description: String
)

data class HealingUseResult(
    val item: HealingItemConfig,
    val hpBefore: Int,
    val hpAfter: Int,
    val hpRestored: Int,
    val consumedTurn: Boolean,
    val remainingCount: Int
)

data class HealingAcquisitionResult(
    val item: HealingItemConfig,
    val quantityAdded: Int,
    val newTotalCount: Int
)

enum class PlayerAttribute(
    val displayName: String,
    val shortCode: String,
    val description: String
) {
    VITALITY("Vitalidad", "VIT", "Aumenta la vida máxima"),
    AIM("Puntería", "PUN", "Aumenta el daño base de las armas"),
    DEFENSE("Defensa", "DEF", "Reduce el daño recibido"),
    LUCK("Suerte", "SUE", "Aumenta la probabilidad de hallar cartas especiales"),
    INTELLIGENCE("Inteligencia", "INT", "Aumenta el daño de combinaciones de Carioca"),
    MEDICINE("Medicina", "MED", "Aumenta la efectividad de los objetos curativos");

    companion object {
        fun fromId(id: String): PlayerAttribute? =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

enum class ExperienceSource {
    ENEMY_DEFEATED,
    CLUE_DISCOVERED,
    PUZZLE_SOLVED,
    INVESTIGATION_MILESTONE;

    companion object {
        fun fromId(id: String): ExperienceSource? =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

data class ExperienceConfig(
    val xpToNextLevel: List<Int>,
    val overflowLevelStepXp: Int,
    val defaultEnemyXp: Int,
    val enemyXpRewards: Map<String, Int>,
    val investigationXpRewards: Map<ExperienceSource, Int>
) {
    fun xpRequiredForLevel(level: Int): Int {
        val safeLevel = level.coerceAtLeast(1)
        if (xpToNextLevel.isEmpty()) return 100
        val index = safeLevel - 1
        return if (index < xpToNextLevel.size) {
            xpToNextLevel[index].coerceAtLeast(1)
        } else {
            val extraLevels = index - (xpToNextLevel.size - 1)
            (xpToNextLevel.last() + extraLevels * overflowLevelStepXp.coerceAtLeast(1)).coerceAtLeast(1)
        }
    }

    fun enemyXpFor(enemyId: String): Int =
        (enemyXpRewards[enemyId] ?: defaultEnemyXp).coerceAtLeast(0)

    fun investigationXpFor(source: ExperienceSource): Int =
        (investigationXpRewards[source] ?: 0).coerceAtLeast(0)
}

data class ProgressionConfig(
    val startingLevel: Int = 1,
    val attributePointsPerLevel: Int = 1,
    val vitalityMaxHpPerPoint: Int = 10,
    val aimWeaponBaseDamagePerPoint: Int = 2,
    val defenseDamageReductionPerPoint: Int = 2,
    val defenseMinDamageTaken: Int = 1,
    val luckBaseSpecialCardChance: Float = 0.08f,
    val luckSpecialCardChancePerPoint: Float = 0.06f,
    val luckMaxSpecialCardChance: Float = 0.65f,
    val specialCardRanks: List<Rank> = listOf(Rank.ACE, Rank.KING, Rank.QUEEN, Rank.JACK),
    val intelligenceComboMultiplierPerPoint: Float = 0.12f,
    val medicineHealBonusPercentPerPoint: Float = 0.15f
)

data class PlayerProgressionState(
    val level: Int = 1,
    val currentXp: Int = 0,
    val xpToNextLevel: Int = 100,
    val totalXpEarned: Int = 0,
    val unspentAttributePoints: Int = 0,
    val attributes: Map<PlayerAttribute, Int> = PlayerAttribute.entries.associateWith { 0 }
) {
    val vitality: Int get() = attributeLevel(PlayerAttribute.VITALITY)
    val aim: Int get() = attributeLevel(PlayerAttribute.AIM)
    val defense: Int get() = attributeLevel(PlayerAttribute.DEFENSE)
    val luck: Int get() = attributeLevel(PlayerAttribute.LUCK)
    val intelligence: Int get() = attributeLevel(PlayerAttribute.INTELLIGENCE)
    val medicine: Int get() = attributeLevel(PlayerAttribute.MEDICINE)

    val xpProgressFraction: Float
        get() = (currentXp.toFloat() / xpToNextLevel.coerceAtLeast(1)).coerceIn(0f, 1f)

    fun attributeLevel(attribute: PlayerAttribute): Int =
        (attributes[attribute] ?: 0).coerceAtLeast(0)
}

data class ExperienceGainResult(
    val source: ExperienceSource,
    val sourceTag: String,
    val xpGained: Int,
    val previousLevel: Int,
    val newLevel: Int,
    val levelsGained: Int,
    val attributePointsAwarded: Int
)

data class CombatConfigBundle(
    val weapons: Map<WeaponId, WeaponConfig>,
    val rankBonuses: Map<Rank, Int>,
    val combinations: Map<HandComboType, ComboConfig>,
    val jokers: List<JokerConfig>,
    val enemies: List<EnemyConfig>,
    val balance: CombatBalanceConfig,
    val healingItems: Map<HealingItemType, HealingItemConfig>,
    val experience: ExperienceConfig = ExperienceConfig(
        xpToNextLevel = listOf(100, 140, 190, 250, 320, 400, 500, 620, 760, 920),
        overflowLevelStepXp = 180,
        defaultEnemyXp = 50,
        enemyXpRewards = mapOf(
            "nurse_hollow" to 60,
            "patient_restraint" to 90,
            "surgeon_faceless" to 130
        ),
        investigationXpRewards = mapOf(
            ExperienceSource.CLUE_DISCOVERED to 25,
            ExperienceSource.PUZZLE_SOLVED to 55,
            ExperienceSource.INVESTIGATION_MILESTONE to 80
        )
    ),
    val progression: ProgressionConfig = ProgressionConfig()
)

enum class CombatPhase {
    OUT_OF_COMBAT,
    PLAYER_TURN,
    PLAYER_FIRING,
    ENEMY_HIT_REACT,
    ENEMY_NON_ATTACK_ACTION,
    ENEMY_TELEGRAPH,
    PARRY_RESOLVED,
    ENEMY_ATTACK_IMPACT,
    ENCOUNTER_VICTORY,
    GAME_OVER
}

data class SpecialJokerBoxResult(
    val acquiredJoker: JokerConfig?,
    val ownedJokers: List<JokerConfig>,
    val remainingUnownedCount: Int
)

enum class ParryOutcome {
    NONE,
    SUCCESS,
    FAILED_TIMING,
    NO_ATTEMPT,
    NO_CARDS
}

data class ParryResolution(
    val outcome: ParryOutcome,
    val sacrificedCard: PlayingCard?,
    val damageBlocked: Int,
    val damageTaken: Int
)

data class CombatStats(
    val encountersCleared: Int = 0,
    val shotsFired: Int = 0,
    val totalDamageDealt: Int = 0,
    val parriesAttempted: Int = 0,
    val parriesLanded: Int = 0,
    val cardsConsumedTotal: Int = 0
)

data class CombatState(
    val phase: CombatPhase,
    val encounterNumber: Int,
    val turnNumber: Int,
    val playerHp: Int,
    val playerMaxHp: Int,
    val equippedWeaponId: WeaponId,
    val weaponStates: Map<WeaponId, WeaponAmmoState>,
    val selectedCardIds: List<String>,
    val ownedJokers: List<JokerConfig>,
    val activeJokers: List<JokerConfig>,
    val allJokers: List<JokerConfig>,
    val healingInventory: Map<HealingItemType, Int>,
    val enemy: EnemyCombatState,
    val previewDamage: DamageBreakdown?,
    val lastDamageBreakdown: DamageBreakdown?,
    val lastParryResolution: ParryResolution?,
    val parryCounterReady: Boolean,
    val statusBanner: String,
    val stats: CombatStats,
    val progression: PlayerProgressionState = PlayerProgressionState(),
    val lastExperienceGain: ExperienceGainResult? = null,
    val defeatedEnemyIds: List<String> = emptyList(),
    val completedEncounterNumbers: Set<Int> = emptySet(),
    val explorationProgress: SavedExplorationRecord = SavedExplorationRecord(),
    val activeWorldEnemyId: String? = null
) {
    val activeWeaponAmmo: WeaponAmmoState
        get() = weaponStates.getValue(equippedWeaponId)

    val playerHpFraction: Float
        get() = (playerHp.toFloat() / playerMaxHp.coerceAtLeast(1)).coerceIn(0f, 1f)

    val isInCombat: Boolean
        get() = phase != CombatPhase.OUT_OF_COMBAT &&
            phase != CombatPhase.ENCOUNTER_VICTORY &&
            phase != CombatPhase.GAME_OVER

    val canModifyJokers: Boolean
        get() = phase == CombatPhase.OUT_OF_COMBAT || phase == CombatPhase.ENCOUNTER_VICTORY

    val canSaveManually: Boolean
        get() = playerHp > 0 &&
            (phase == CombatPhase.OUT_OF_COMBAT || phase == CombatPhase.ENCOUNTER_VICTORY)

    val canUseHealingInCombat: Boolean
        get() = phase == CombatPhase.PLAYER_TURN

    val canUseHealingOutOfCombat: Boolean
        get() = phase == CombatPhase.OUT_OF_COMBAT || phase == CombatPhase.ENCOUNTER_VICTORY

    val canAllocateAttributes: Boolean
        get() = progression.unspentAttributePoints > 0 &&
            (phase == CombatPhase.PLAYER_TURN ||
                phase == CombatPhase.ENCOUNTER_VICTORY ||
                phase == CombatPhase.OUT_OF_COMBAT)

    val totalHealingItems: Int
        get() = healingInventory.values.sum()

    fun healingItemCount(type: HealingItemType): Int = healingInventory[type] ?: 0
}
