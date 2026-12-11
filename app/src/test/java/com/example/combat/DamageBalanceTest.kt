package com.example.combat

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.ComboEvaluator
import com.example.combat.engine.DamageCalculator
import com.example.combat.model.JokerConfig
import com.example.combat.model.PlayingCard
import com.example.combat.model.Rank
import com.example.combat.model.Suit
import com.example.combat.model.WeaponId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exhaustive balance verification tests covering every weapon (Pistol & Shotgun),
 * every Carioca combination, every Joker individually, and combined Joker loadouts
 * against the common enemy HP benchmark (Enfermera Sin Pulso = 140 HP).
 */
class DamageBalanceTest {

    private val config = DefaultCombatConfigs.create()
    private val pistol = config.weapons.getValue(WeaponId.PISTOL)
    private val shotgun = config.weapons.getValue(WeaponId.SHOTGUN)
    private val commonEnemyHp = config.enemies.first().maxHp // 140 HP

    private val initialJokers = config.jokers.filter { it.defaultEquipped }
    private val jokersByCode = config.jokers.associateBy { it.code }

    private fun card(rank: Rank, suit: Suit): PlayingCard =
        PlayingCard(
            id = "TEST_${rank.id}_${suit.name}",
            rank = rank,
            suit = suit,
            damageBonus = config.rankBonuses.getValue(rank)
        )

    private fun dmg(
        weaponId: WeaponId,
        cards: List<PlayingCard>,
        jokers: List<JokerConfig> = emptyList(),
        remainingCards: Int = 14,
        playerHp: Int = 100,
        parryCounterReady: Boolean = false
    ): Int {
        val weapon = config.weapons.getValue(weaponId)
        val evaluated = requireNotNull(ComboEvaluator.evaluate(cards, config.combinations))
        return DamageCalculator.calculate(
            weapon = weapon,
            combo = evaluated,
            equippedJokers = jokers,
            weaponRemainingCards = remainingCards,
            playerHp = playerHp,
            playerMaxHp = 100,
            parryCounterReady = parryCounterReady
        ).finalDamage
    }

    @Test
    fun baseDamageWithoutJokersFollowsIntendedProgressionAndShotgunAdvantage() {
        val singleMid = listOf(card(Rank.SEVEN, Suit.SPADES))
        val singleAce = listOf(card(Rank.ACE, Suit.HEARTS))
        val pairMid = listOf(card(Rank.SEVEN, Suit.SPADES), card(Rank.SEVEN, Suit.HEARTS))
        val pairAce = listOf(card(Rank.ACE, Suit.SPADES), card(Rank.ACE, Suit.HEARTS))
        val trioMid = listOf(card(Rank.SEVEN, Suit.SPADES), card(Rank.SEVEN, Suit.HEARTS), card(Rank.SEVEN, Suit.CLUBS))
        val trioAce = listOf(card(Rank.ACE, Suit.SPADES), card(Rank.ACE, Suit.HEARTS), card(Rank.ACE, Suit.CLUBS))
        val sf3 = listOf(card(Rank.SEVEN, Suit.HEARTS), card(Rank.EIGHT, Suit.HEARTS), card(Rank.NINE, Suit.HEARTS))
        val sf4 = listOf(card(Rank.JACK, Suit.HEARTS), card(Rank.QUEEN, Suit.HEARTS), card(Rank.KING, Suit.HEARTS), card(Rank.ACE, Suit.HEARTS))
        val sf5 = listOf(card(Rank.TEN, Suit.SPADES), card(Rank.JACK, Suit.SPADES), card(Rank.QUEEN, Suit.SPADES), card(Rank.KING, Suit.SPADES), card(Rank.ACE, Suit.SPADES))

        // Exact expected values without Jokers
        assertEquals(11, dmg(WeaponId.PISTOL, singleMid))
        assertEquals(18, dmg(WeaponId.SHOTGUN, singleMid))
        assertEquals(14, dmg(WeaponId.PISTOL, singleAce))
        assertEquals(21, dmg(WeaponId.SHOTGUN, singleAce))

        assertEquals(23, dmg(WeaponId.PISTOL, pairMid))
        assertEquals(32, dmg(WeaponId.SHOTGUN, pairMid))
        assertEquals(31, dmg(WeaponId.PISTOL, pairAce))
        assertEquals(41, dmg(WeaponId.SHOTGUN, pairAce))

        assertEquals(46, dmg(WeaponId.PISTOL, trioMid))
        assertEquals(59, dmg(WeaponId.SHOTGUN, trioMid))
        assertEquals(63, dmg(WeaponId.PISTOL, trioAce))
        assertEquals(76, dmg(WeaponId.SHOTGUN, trioAce))

        assertEquals(73, dmg(WeaponId.PISTOL, sf3))
        assertEquals(89, dmg(WeaponId.SHOTGUN, sf3))

        assertEquals(141, dmg(WeaponId.PISTOL, sf4))
        assertEquals(162, dmg(WeaponId.SHOTGUN, sf4))

        assertEquals(228, dmg(WeaponId.PISTOL, sf5))

        // Strict ordering: Single < Pair < Trio < SF3 < SF4 < SF5, and Shotgun > Pistol for every shared combo
        listOf(singleMid, singleAce, pairMid, pairAce, trioMid, trioAce, sf3, sf4).forEach { hand ->
            assertTrue(
                "Shotgun must outdamage Pistol for hand ${hand.map { it.label }}",
                dmg(WeaponId.SHOTGUN, hand) > dmg(WeaponId.PISTOL, hand)
            )
        }
        assertTrue(dmg(WeaponId.PISTOL, singleAce) < dmg(WeaponId.PISTOL, pairMid))
        assertTrue(dmg(WeaponId.PISTOL, pairAce) < dmg(WeaponId.PISTOL, trioMid))
        assertTrue(dmg(WeaponId.PISTOL, trioAce) < dmg(WeaponId.PISTOL, sf3))
        assertTrue(dmg(WeaponId.PISTOL, sf3) < dmg(WeaponId.PISTOL, sf4))
        assertTrue(dmg(WeaponId.PISTOL, sf4) < dmg(WeaponId.PISTOL, sf5))
    }

    @Test
    fun eachIndividualJokerAddsMeaningfulControlledAdvantage() {
        val singleDark = listOf(card(Rank.SEVEN, Suit.SPADES))
        val singleRed = listOf(card(Rank.SEVEN, Suit.HEARTS))
        val pairMixed = listOf(card(Rank.SEVEN, Suit.SPADES), card(Rank.SEVEN, Suit.HEARTS))
        val sf3Red = listOf(card(Rank.SEVEN, Suit.HEARTS), card(Rank.EIGHT, Suit.HEARTS), card(Rank.NINE, Suit.HEARTS))

        // J-01 El Forense (+4 dark)
        assertEquals(15, dmg(WeaponId.PISTOL, singleDark, listOf(jokersByCode.getValue("J-01"))))
        assertEquals(22, dmg(WeaponId.SHOTGUN, singleDark, listOf(jokersByCode.getValue("J-01"))))

        // J-02 Hemorragia (×1.2 red)
        assertEquals(13, dmg(WeaponId.PISTOL, singleRed, listOf(jokersByCode.getValue("J-02"))))
        assertEquals(22, dmg(WeaponId.SHOTGUN, singleRed, listOf(jokersByCode.getValue("J-02"))))

        // J-03 Calibre Doble (+5 and ×1.2 on Pair/Trio)
        assertEquals(36, dmg(WeaponId.PISTOL, pairMixed, listOf(jokersByCode.getValue("J-03"))))
        assertEquals(47, dmg(WeaponId.SHOTGUN, pairMixed, listOf(jokersByCode.getValue("J-03"))))

        // J-04 Pulso Escalpelo (+8 and ×1.35 on Straight Flush)
        assertEquals(124, dmg(WeaponId.PISTOL, sf3Red, listOf(jokersByCode.getValue("J-04"))))
        assertEquals(146, dmg(WeaponId.SHOTGUN, sf3Red, listOf(jokersByCode.getValue("J-04"))))

        // J-05 Último Aliento (×1.3 when remaining <= 8 or HP <= 50% — must NOT trigger at 14 cards & 100 HP)
        assertEquals(23, dmg(WeaponId.PISTOL, pairMixed, listOf(jokersByCode.getValue("J-05")), remainingCards = 14, playerHp = 100))
        assertEquals(30, dmg(WeaponId.PISTOL, pairMixed, listOf(jokersByCode.getValue("J-05")), remainingCards = 8, playerHp = 100))
        assertEquals(42, dmg(WeaponId.SHOTGUN, pairMixed, listOf(jokersByCode.getValue("J-05")), remainingCards = 14, playerHp = 50))

        // J-06 Reflejo de Acero (+6 and ×1.35 after Parry)
        assertEquals(23, dmg(WeaponId.PISTOL, pairMixed, listOf(jokersByCode.getValue("J-06")), parryCounterReady = false))
        assertEquals(42, dmg(WeaponId.PISTOL, pairMixed, listOf(jokersByCode.getValue("J-06")), parryCounterReady = true))
        assertEquals(55, dmg(WeaponId.SHOTGUN, pairMixed, listOf(jokersByCode.getValue("J-06")), parryCounterReady = true))
    }

    @Test
    fun combinedInitialJokersKeepPairsEffectiveWithoutOneShottingCommonEnemy() {
        val singleDark = listOf(card(Rank.SEVEN, Suit.SPADES))
        val singleAceRed = listOf(card(Rank.ACE, Suit.HEARTS))
        val pairMid = listOf(card(Rank.SEVEN, Suit.SPADES), card(Rank.SEVEN, Suit.HEARTS))
        val pairAce = listOf(card(Rank.ACE, Suit.SPADES), card(Rank.ACE, Suit.HEARTS))
        val trioMid = listOf(card(Rank.SEVEN, Suit.SPADES), card(Rank.SEVEN, Suit.HEARTS), card(Rank.SEVEN, Suit.CLUBS))
        val trioAce = listOf(card(Rank.ACE, Suit.SPADES), card(Rank.ACE, Suit.HEARTS), card(Rank.ACE, Suit.CLUBS))
        val sf3Red = listOf(card(Rank.SEVEN, Suit.HEARTS), card(Rank.EIGHT, Suit.HEARTS), card(Rank.NINE, Suit.HEARTS))

        // Single with initial Jokers stays reduced
        assertEquals(15, dmg(WeaponId.PISTOL, singleDark, initialJokers))
        assertEquals(22, dmg(WeaponId.SHOTGUN, singleDark, initialJokers))
        assertEquals(17, dmg(WeaponId.PISTOL, singleAceRed, initialJokers))
        assertEquals(25, dmg(WeaponId.SHOTGUN, singleAceRed, initialJokers))

        // Pair with all 3 initial Jokers: effective, NEVER one-shots a 140 HP common enemy even with double Aces + Shotgun!
        val pistolPairMid = dmg(WeaponId.PISTOL, pairMid, initialJokers)
        val shotgunPairMid = dmg(WeaponId.SHOTGUN, pairMid, initialJokers)
        val pistolPairMax = dmg(WeaponId.PISTOL, pairAce, initialJokers)
        val shotgunPairMax = dmg(WeaponId.SHOTGUN, pairAce, initialJokers)

        assertEquals(51, pistolPairMid)
        assertEquals(64, shotgunPairMid)
        assertEquals(62, pistolPairMax)
        assertEquals(76, shotgunPairMax)
        assertTrue("Max Shotgun Pair + initial Jokers must NOT one-shot common enemy (140 HP)", shotgunPairMax < commonEnemyHp)
        assertTrue("Mid Pistol Pair + initial Jokers must be a meaningful hit (>= 30% HP)", pistolPairMid >= 42)

        // Trio with initial Jokers rewards difficulty strongly
        assertEquals(91, dmg(WeaponId.PISTOL, trioMid, initialJokers))
        assertEquals(109, dmg(WeaponId.SHOTGUN, trioMid, initialJokers))
        assertEquals(115, dmg(WeaponId.PISTOL, trioAce, initialJokers))
        assertEquals(133, dmg(WeaponId.SHOTGUN, trioAce, initialJokers))

        // Straight Flush x3 with initial Jokers vs specialized synergy (J-02 + J-04 + J-06 post-parry)
        assertEquals(87, dmg(WeaponId.PISTOL, sf3Red, initialJokers))
        assertEquals(107, dmg(WeaponId.SHOTGUN, sf3Red, initialJokers))

        val straightBuild = listOf(
            jokersByCode.getValue("J-02"),
            jokersByCode.getValue("J-04"),
            jokersByCode.getValue("J-06")
        )
        assertEquals(231, dmg(WeaponId.PISTOL, sf3Red, straightBuild, parryCounterReady = true))
        assertEquals(267, dmg(WeaponId.SHOTGUN, sf3Red, straightBuild, parryCounterReady = true))

        // Verify Shotgun base > Pistol base
        assertTrue(shotgun.baseDamage > pistol.baseDamage)
    }
}
