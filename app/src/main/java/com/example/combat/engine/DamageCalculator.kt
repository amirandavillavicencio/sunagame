package com.example.combat.engine

import com.example.combat.model.DamageBreakdown
import com.example.combat.model.EvaluatedCombo
import com.example.combat.model.HandComboType
import com.example.combat.model.JokerConfig
import com.example.combat.model.JokerRuleType
import com.example.combat.model.TriggeredJokerEffect
import com.example.combat.model.WeaponConfig
import kotlin.math.roundToInt

/**
 * Pure Kotlin Balatro-inspired damage calculator.
 * Combinations and Jokers scale the equipped weapon's damage without changing its shot type.
 */
object DamageCalculator {

    fun calculate(
        weapon: WeaponConfig,
        combo: EvaluatedCombo,
        equippedJokers: List<JokerConfig>,
        weaponRemainingCards: Int,
        playerHp: Int,
        playerMaxHp: Int,
        parryCounterReady: Boolean,
        aimBaseDamageBonus: Int = 0,
        intelligenceComboMultiplierBonus: Float = 0f
    ): DamageBreakdown {
        val effectiveWeaponBase = weapon.baseDamage + aimBaseDamageBonus.coerceAtLeast(0)
        val effectiveComboMult = combo.config.multiplier +
            if (combo.type == HandComboType.SINGLE) 0f else intelligenceComboMultiplierBonus.coerceAtLeast(0f)
        val cardBonusSum = combo.cards.sumOf { it.damageBonus }
        var runningFlat = effectiveWeaponBase + cardBonusSum + combo.config.flatBonus
        var runningMult = effectiveComboMult
        val triggered = mutableListOf<TriggeredJokerEffect>()

        for (joker in equippedJokers) {
            val triggers = doesJokerTrigger(
                joker = joker,
                combo = combo,
                weaponRemainingCards = weaponRemainingCards,
                playerHp = playerHp,
                playerMaxHp = playerMaxHp,
                parryCounterReady = parryCounterReady
            )
            if (triggers) {
                runningFlat += joker.flatBonus
                runningMult *= joker.multiplier
                triggered.add(
                    TriggeredJokerEffect(
                        joker = joker,
                        addedFlatDamage = joker.flatBonus,
                        appliedMultiplier = joker.multiplier
                    )
                )
            }
        }

        val finalDamage = (runningFlat * runningMult).roundToInt().coerceAtLeast(1)

        return DamageBreakdown(
            weaponId = weapon.id,
            weaponBaseDamage = effectiveWeaponBase,
            cardBonusSum = cardBonusSum,
            combo = combo,
            comboFlatBonus = combo.config.flatBonus,
            comboMultiplier = effectiveComboMult,
            triggeredJokers = triggered,
            totalFlatBeforeMult = runningFlat,
            totalMultiplier = runningMult,
            finalDamage = finalDamage
        )
    }

    private fun doesJokerTrigger(
        joker: JokerConfig,
        combo: EvaluatedCombo,
        weaponRemainingCards: Int,
        playerHp: Int,
        playerMaxHp: Int,
        parryCounterReady: Boolean
    ): Boolean = when (joker.ruleType) {
        JokerRuleType.SUIT_DARK_BONUS -> combo.cards.any { !it.suit.isRed }
        JokerRuleType.SUIT_RED_MULT -> combo.cards.any { it.suit.isRed }
        JokerRuleType.PAIR_OR_TRIO_BOOST ->
            combo.type == HandComboType.PAIR || combo.type == HandComboType.THREE_OF_A_KIND
        JokerRuleType.STRAIGHT_FLUSH_BOOST -> combo.type.isStraightFlush
        JokerRuleType.LOW_AMMO_OR_HP_MULT -> {
            val ammoThreshold = joker.threshold.takeIf { it > 0 } ?: 20
            weaponRemainingCards <= ammoThreshold || playerHp * 2 <= playerMaxHp
        }
        JokerRuleType.POST_PARRY_COUNTER -> parryCounterReady
    }
}
