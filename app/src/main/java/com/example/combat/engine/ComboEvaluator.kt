package com.example.combat.engine

import com.example.combat.model.ComboConfig
import com.example.combat.model.EvaluatedCombo
import com.example.combat.model.HandComboType
import com.example.combat.model.PlayingCard
import com.example.combat.model.Rank

/**
 * Pure Kotlin card combination validator for Suna Detective.
 * Allowed combinations:
 * - Single card (1)
 * - Pair (2 cards of identical rank)
 * - Three of a Kind (3 cards of identical rank)
 * - Same-suit Straight (3, 4, or 5 consecutive cards of identical suit; supports Ace-low and Ace-high)
 */
object ComboEvaluator {

    fun evaluate(
        selectedCards: List<PlayingCard>,
        combinations: Map<HandComboType, ComboConfig>
    ): EvaluatedCombo? {
        if (selectedCards.isEmpty() || selectedCards.size > 5) return null

        val comboType = when (selectedCards.size) {
            1 -> HandComboType.SINGLE
            2 -> if (allSameRank(selectedCards)) HandComboType.PAIR else null
            3 -> when {
                allSameRank(selectedCards) -> HandComboType.THREE_OF_A_KIND
                isSameSuitStraight(selectedCards) -> HandComboType.STRAIGHT_FLUSH_3
                else -> null
            }
            4 -> if (isSameSuitStraight(selectedCards)) HandComboType.STRAIGHT_FLUSH_4 else null
            5 -> if (isSameSuitStraight(selectedCards)) HandComboType.STRAIGHT_FLUSH_5 else null
            else -> null
        } ?: return null

        val config = combinations[comboType] ?: return null
        return EvaluatedCombo(
            type = comboType,
            config = config,
            cards = selectedCards
        )
    }

    private fun allSameRank(cards: List<PlayingCard>): Boolean {
        val firstRank = cards.first().rank
        return cards.all { it.rank == firstRank }
    }

    private fun isSameSuitStraight(cards: List<PlayingCard>): Boolean {
        if (cards.size < 3) return false
        val suit = cards.first().suit
        if (!cards.all { it.suit == suit }) return false

        // Standard Ace-low orders (A=1 .. K=13)
        val aceLowOrders = cards.map { it.rank.order }.sorted()
        if (isStrictlyConsecutive(aceLowOrders)) return true

        // Ace-high orders (2..K=13, A=14)
        if (cards.any { it.rank == Rank.ACE }) {
            val aceHighOrders = cards.map { if (it.rank == Rank.ACE) 14 else it.rank.order }.sorted()
            if (isStrictlyConsecutive(aceHighOrders)) return true
        }
        return false
    }

    private fun isStrictlyConsecutive(sortedValues: List<Int>): Boolean {
        for (i in 1 until sortedValues.size) {
            if (sortedValues[i] != sortedValues[i - 1] + 1) return false
        }
        return true
    }
}
