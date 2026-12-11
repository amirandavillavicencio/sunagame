package com.example.combat.engine

import com.example.combat.model.ExperienceConfig
import com.example.combat.model.ExperienceGainResult
import com.example.combat.model.ExperienceSource
import com.example.combat.model.HandComboType
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.PlayerProgressionState
import com.example.combat.model.ProgressionConfig
import kotlin.math.roundToInt

/**
 * Pure Kotlin progression & attribute math for Suna Detective.
 * Zero Android dependencies; every parameter is driven by JSON configuration.
 */
object ProgressionCalculator {

    fun initialState(
        experienceConfig: ExperienceConfig,
        progressionConfig: ProgressionConfig
    ): PlayerProgressionState {
        val startLevel = progressionConfig.startingLevel.coerceAtLeast(1)
        return PlayerProgressionState(
            level = startLevel,
            currentXp = 0,
            xpToNextLevel = experienceConfig.xpRequiredForLevel(startLevel),
            totalXpEarned = 0,
            unspentAttributePoints = 0,
            attributes = PlayerAttribute.entries.associateWith { 0 }
        )
    }

    /**
     * Grants experience from any supported source, handles single or multi-level ups,
     * preserves leftover XP and all unspent attribute points.
     */
    fun grantExperience(
        current: PlayerProgressionState,
        source: ExperienceSource,
        sourceTag: String,
        amount: Int,
        experienceConfig: ExperienceConfig,
        progressionConfig: ProgressionConfig
    ): Pair<PlayerProgressionState, ExperienceGainResult> {
        val safeGain = amount.coerceAtLeast(0)
        val previousLevel = current.level
        var level = current.level
        var xpPool = current.currentXp + safeGain
        var required = experienceConfig.xpRequiredForLevel(level)
        var levelsGained = 0

        while (xpPool >= required) {
            xpPool -= required
            level += 1
            levelsGained += 1
            required = experienceConfig.xpRequiredForLevel(level)
        }

        val pointsAwarded = levelsGained * progressionConfig.attributePointsPerLevel.coerceAtLeast(0)
        val updated = current.copy(
            level = level,
            currentXp = xpPool,
            xpToNextLevel = required,
            totalXpEarned = current.totalXpEarned + safeGain,
            unspentAttributePoints = current.unspentAttributePoints + pointsAwarded
        )
        val result = ExperienceGainResult(
            source = source,
            sourceTag = sourceTag,
            xpGained = safeGain,
            previousLevel = previousLevel,
            newLevel = level,
            levelsGained = levelsGained,
            attributePointsAwarded = pointsAwarded
        )
        return updated to result
    }

    /** Vitalidad: increases maximum health without auto-healing current health. */
    fun effectiveMaxHp(
        baseMaxHp: Int,
        progression: PlayerProgressionState,
        config: ProgressionConfig
    ): Int = (baseMaxHp + progression.vitality * config.vitalityMaxHpPerPoint).coerceAtLeast(1)

    /** Puntería: increases weapon base damage. */
    fun aimWeaponDamageBonus(
        progression: PlayerProgressionState,
        config: ProgressionConfig
    ): Int = (progression.aim * config.aimWeaponBaseDamagePerPoint).coerceAtLeast(0)

    /** Defensa: reduces incoming enemy attack damage (min floor applies only to damaging hits). */
    fun effectiveIncomingDamage(
        rawDamage: Int,
        progression: PlayerProgressionState,
        config: ProgressionConfig
    ): Int {
        if (rawDamage <= 0) return 0
        val reduction = progression.defense * config.defenseDamageReductionPerPoint
        val minDamage = config.defenseMinDamageTaken.coerceAtLeast(1)
        return (rawDamage - reduction).coerceAtLeast(minDamage)
    }

    /** Suerte: increases probability of finding special high-value cards. */
    fun specialCardFindChance(
        progression: PlayerProgressionState,
        config: ProgressionConfig
    ): Float {
        val raw = config.luckBaseSpecialCardChance +
            progression.luck * config.luckSpecialCardChancePerPoint
        return raw.coerceIn(0f, config.luckMaxSpecialCardChance.coerceIn(0f, 1f))
    }

    /** Inteligencia: increases damage multiplier of Carioca combinations (never SINGLE). */
    fun intelligenceComboMultiplierBonus(
        comboType: HandComboType,
        progression: PlayerProgressionState,
        config: ProgressionConfig
    ): Float {
        if (comboType == HandComboType.SINGLE) return 0f
        return (progression.intelligence * config.intelligenceComboMultiplierPerPoint).coerceAtLeast(0f)
    }

    /** Medicina: increases healing item effectiveness (still clamped to max HP by CombatEngine). */
    fun effectiveHealAmount(
        baseHealAmount: Int,
        progression: PlayerProgressionState,
        config: ProgressionConfig
    ): Int {
        if (baseHealAmount <= 0) return 0
        if (progression.medicine <= 0) return baseHealAmount
        val scaled = (baseHealAmount * (1f + progression.medicine * config.medicineHealBonusPercentPerPoint)).roundToInt()
        return maxOf(baseHealAmount + progression.medicine, scaled)
    }
}
