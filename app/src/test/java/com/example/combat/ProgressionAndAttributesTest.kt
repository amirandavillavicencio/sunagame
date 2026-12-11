package com.example.combat

import com.example.combat.config.CombatConfigLoader
import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.engine.ComboEvaluator
import com.example.combat.engine.DamageCalculator
import com.example.combat.engine.ProgressionCalculator
import com.example.combat.model.CombatPhase
import com.example.combat.model.EnemyActionType
import com.example.combat.model.ExperienceSource
import com.example.combat.model.HandComboType
import com.example.combat.model.HealingItemType
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.PlayingCard
import com.example.combat.model.Rank
import com.example.combat.model.Suit
import com.example.combat.model.WeaponId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class ProgressionAndAttributesTest {

    private fun card(rank: Rank, suit: Suit, suffix: String = "1"): PlayingCard =
        PlayingCard(
            id = "test_${rank.id}_${suit.name}_$suffix",
            rank = rank,
            suit = suit,
            damageBonus = rank.defaultDamageBonus
        )

    private fun resolveAssetFile(relativePath: String): File {
        val direct = File("app/src/main/assets/$relativePath")
        if (direct.exists()) return direct
        val moduleRelative = File("src/main/assets/$relativePath")
        if (moduleRelative.exists()) return moduleRelative
        error("Could not find asset file $relativePath")
    }

    @Test
    fun independentExperienceAndProgressionJsonMatchDefaultsAndHaveSixAttributes() {
        assertEquals(6, PlayerAttribute.entries.size)
        assertEquals(
            setOf(
                PlayerAttribute.VITALITY,
                PlayerAttribute.AIM,
                PlayerAttribute.DEFENSE,
                PlayerAttribute.LUCK,
                PlayerAttribute.INTELLIGENCE,
                PlayerAttribute.MEDICINE
            ),
            PlayerAttribute.entries.toSet()
        )

        val expJson = resolveAssetFile("config/experience.json").readText()
        val progJson = resolveAssetFile("config/progression.json").readText()
        val defaults = DefaultCombatConfigs.create()

        // Verify independent experience.json defines curve, enemy XP, and future investigation sources
        assertTrue(expJson.contains("\"xpToNextLevel\""))
        assertTrue(expJson.contains("\"nurse_hollow\": 60"))
        assertTrue(expJson.contains("\"patient_restraint\": 90"))
        assertTrue(expJson.contains("\"surgeon_faceless\": 130"))
        assertTrue(expJson.contains("\"CLUE_DISCOVERED\": 25"))
        assertTrue(expJson.contains("\"PUZZLE_SOLVED\": 55"))
        assertTrue(expJson.contains("\"INVESTIGATION_MILESTONE\": 80"))

        // Verify independent progression.json defines all six attribute scaling rules
        assertTrue(progJson.contains("\"startingLevel\": 1"))
        assertTrue(progJson.contains("\"attributePointsPerLevel\": 1"))
        assertTrue(progJson.contains("\"vitalityMaxHpPerPoint\": 10"))
        assertTrue(progJson.contains("\"aimWeaponBaseDamagePerPoint\": 2"))
        assertTrue(progJson.contains("\"defenseDamageReductionPerPoint\": 2"))
        assertTrue(progJson.contains("\"luckSpecialCardChancePerPoint\": 0.06"))
        assertTrue(progJson.contains("\"intelligenceComboMultiplierPerPoint\": 0.12"))
        assertTrue(progJson.contains("\"medicineHealBonusPercentPerPoint\": 0.15"))

        // Verify DefaultCombatConfigs matches the exact JSON provisional configuration
        assertEquals(1, defaults.progression.startingLevel)
        assertEquals(1, defaults.progression.attributePointsPerLevel)
        assertEquals(60, defaults.experience.enemyXpFor("nurse_hollow"))
        assertEquals(90, defaults.experience.enemyXpFor("patient_restraint"))
        assertEquals(130, defaults.experience.enemyXpFor("surgeon_faceless"))
        assertEquals(25, defaults.experience.investigationXpFor(ExperienceSource.CLUE_DISCOVERED))
        assertEquals(55, defaults.experience.investigationXpFor(ExperienceSource.PUZZLE_SOLVED))
        assertEquals(80, defaults.experience.investigationXpFor(ExperienceSource.INVESTIGATION_MILESTONE))
    }

    @Test
    fun startsAtLevelOneAwardsEnemyAndInvestigationXpPreservesPointsAndNeverAutoRecoversHpOrAmmo() {
        val baseConfig = DefaultCombatConfigs.create()
        val quickEnemies = baseConfig.enemies.mapIndexed { idx, enemy ->
            enemy.copy(
                maxHp = 10,
                attackDamage = 18,
                actionPattern = listOf(EnemyActionType.ATTACK)
            )
        }
        val config = baseConfig.copy(enemies = quickEnemies)
        val engine = CombatEngine(config, Random(42))

        // Level 1 initial state
        assertEquals(1, engine.state.progression.level)
        assertEquals(0, engine.state.progression.currentXp)
        assertEquals(0, engine.state.progression.unspentAttributePoints)
        PlayerAttribute.entries.forEach { attr ->
            assertEquals(0, engine.state.progression.attributeLevel(attr))
        }
        assertFalse(engine.allocateAttributePoint(PlayerAttribute.VITALITY))

        // Take damage before leveling up so we verify level-up NEVER auto-heals
        engine.executeReload() // not possible when full -> let's discard 1 card to trigger enemy attack
        val discardId = engine.state.activeWeaponAmmo.hand.first().id
        engine.toggleCardSelection(discardId)
        engine.executeDiscard()
        engine.resolveUnparriedEnemyAttack()
        engine.finishEnemyTurn()
        assertEquals(82, engine.state.playerHp)

        // Defeat enemy 1 (60 XP, still level 1 with 60/100 XP)
        val shot1Id = engine.state.activeWeaponAmmo.hand.first().id
        engine.toggleCardSelection(shot1Id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()

        assertEquals(CombatPhase.ENCOUNTER_VICTORY, engine.state.phase)
        assertEquals(1, engine.state.progression.level)
        assertEquals(60, engine.state.progression.currentXp)
        assertEquals(0, engine.state.progression.unspentAttributePoints)
        assertEquals(60, engine.state.lastExperienceGain?.xpGained)

        // Advance to encounter 2 and defeat enemy 2 (+90 XP -> 150 total -> Level 2, 50/140 XP, +1 point)
        engine.startNextEncounter()
        val pistolRemainingBeforeKill = engine.state.weaponStates.getValue(WeaponId.PISTOL).totalRemaining
        val shotgunRemainingBeforeKill = engine.state.weaponStates.getValue(WeaponId.SHOTGUN).totalRemaining
        val hpBeforeLevelUp = engine.state.playerHp

        val shot2Id = engine.state.activeWeaponAmmo.hand.first().id
        engine.toggleCardSelection(shot2Id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        engine.beginEnemyTelegraphOrVictory()

        assertEquals(2, engine.state.progression.level)
        assertEquals(50, engine.state.progression.currentXp)
        assertEquals(140, engine.state.progression.xpToNextLevel)
        assertEquals(1, engine.state.progression.unspentAttributePoints)
        // Leveling up MUST NOT auto-heal HP or replenish ammo
        assertEquals(hpBeforeLevelUp, engine.state.playerHp)
        assertEquals(pistolRemainingBeforeKill - 1, engine.state.weaponStates.getValue(WeaponId.PISTOL).totalRemaining)
        assertEquals(shotgunRemainingBeforeKill, engine.state.weaponStates.getValue(WeaponId.SHOTGUN).totalRemaining)

        // Unspent point persists across next encounter AND investigation XP hooks accumulate cleanly
        engine.startNextEncounter()
        assertEquals(1, engine.state.progression.unspentAttributePoints)

        val clueRes = engine.awardClueDiscoveryXp("bloody_chart")
        val puzzleRes = engine.awardPuzzleSolvedXp("morgue_keypad")
        val milestoneRes = engine.awardInvestigationProgressXp("basement_key_found")

        assertEquals(ExperienceSource.CLUE_DISCOVERED, clueRes.source)
        assertEquals(ExperienceSource.PUZZLE_SOLVED, puzzleRes.source)
        assertEquals(ExperienceSource.INVESTIGATION_MILESTONE, milestoneRes.source)
        // 50 + 25 + 55 + 80 = 210 >= 140 -> Level 3 with 70/190 XP and 2 unspent points preserved!
        assertEquals(3, engine.state.progression.level)
        assertEquals(70, engine.state.progression.currentXp)
        assertEquals(190, engine.state.progression.xpToNextLevel)
        assertEquals(2, engine.state.progression.unspentAttributePoints)
        assertEquals(hpBeforeLevelUp, engine.state.playerHp)
    }

    @Test
    fun vitalityIncreasesMaxHpWithoutAutoHealingAndPersistsAcrossEncounters() {
        val baseConfig = DefaultCombatConfigs.create()
        val config = baseConfig.copy(
            enemies = baseConfig.enemies.map { it.copy(attackDamage = 20, actionPattern = listOf(EnemyActionType.ATTACK)) }
        )
        val engine = CombatEngine(config, Random(10))

        // Take 20 damage (HP = 80 / 100)
        val discardCard = engine.state.activeWeaponAmmo.hand.first().id
        engine.toggleCardSelection(discardCard)
        engine.executeDiscard()
        engine.resolveUnparriedEnemyAttack()
        engine.finishEnemyTurn()
        assertEquals(80, engine.state.playerHp)
        assertEquals(100, engine.state.playerMaxHp)

        // Level up twice and assign 2 points to Vitality (+20 max HP -> 120)
        engine.awardExperience(ExperienceSource.INVESTIGATION_MILESTONE, "test_xp", 260)
        assertEquals(2, engine.state.progression.unspentAttributePoints)

        assertTrue(engine.allocateAttributePoint(PlayerAttribute.VITALITY))
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.VITALITY))

        assertEquals(2, engine.state.progression.vitality)
        assertEquals(0, engine.state.progression.unspentAttributePoints)
        assertEquals(120, engine.state.playerMaxHp)
        // Current HP MUST remain 80 (no automatic heal when raising max HP)
        assertEquals(80, engine.state.playerHp)

        // Healing with Medkit (+60) now clamps to the new 120 max HP (80 + 60 -> 120)
        engine.enterOutOfCombatMode()
        val (_, healResult) = engine.useHealingItem(HealingItemType.MEDKIT)!!
        assertEquals(120, healResult.hpAfter)
        assertEquals(40, healResult.hpRestored)

        // New max HP persists into the next encounter
        engine.startNextEncounter()
        assertEquals(120, engine.state.playerMaxHp)
        assertEquals(120, engine.state.playerHp)
    }

    @Test
    fun aimIncreasesBaseDamageOfBothPistolAndShotgun() {
        val config = DefaultCombatConfigs.create()
        val engine = CombatEngine(config, Random(77))

        val basePistol = engine.effectiveWeaponBaseDamage(WeaponId.PISTOL)
        val baseShotgun = engine.effectiveWeaponBaseDamage(WeaponId.SHOTGUN)
        assertEquals(8, basePistol)
        assertEquals(15, baseShotgun)

        // Select a single card on Pistol before assigning Aim
        val pistolCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(pistolCard.id)
        val dmgBeforeAim = engine.state.previewDamage!!.finalDamage

        // Gain 2 attribute points and invest both in Aim (+4 weapon base damage)
        engine.awardExperience(ExperienceSource.INVESTIGATION_MILESTONE, "aim_drill", 260)
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.AIM))
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.AIM))

        assertEquals(12, engine.effectiveWeaponBaseDamage(WeaponId.PISTOL))
        assertEquals(19, engine.effectiveWeaponBaseDamage(WeaponId.SHOTGUN))
        // Selected card preview updates immediately (+4 damage on single)
        assertEquals(dmgBeforeAim + 4, engine.state.previewDamage!!.finalDamage)
        assertEquals(12, engine.state.previewDamage!!.weaponBaseDamage)

        // Switch to Shotgun and verify Shotgun single also gains +4 base damage
        engine.switchWeapon(WeaponId.SHOTGUN)
        val shotgunCard = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(shotgunCard.id)
        assertEquals(19 + shotgunCard.damageBonus, engine.state.previewDamage!!.finalDamage)
    }

    @Test
    fun defenseReducesIncomingEnemyDamageWithMinimumFloorAndZeroNonAttackDamage() {
        val baseConfig = DefaultCombatConfigs.create()
        val config = baseConfig.copy(
            enemies = baseConfig.enemies.map {
                it.copy(attackDamage = 18, actionPattern = listOf(EnemyActionType.ATTACK))
            }
        )
        val engine = CombatEngine(config, Random(99))

        assertEquals(18, engine.effectiveIncomingEnemyDamage(18))

        // Invest 3 points in Defense (-6 damage -> 18 becomes 12)
        engine.awardExperience(ExperienceSource.INVESTIGATION_MILESTONE, "armor_training", 450)
        repeat(3) { assertTrue(engine.allocateAttributePoint(PlayerAttribute.DEFENSE)) }
        assertEquals(3, engine.state.progression.defense)
        assertEquals(12, engine.effectiveIncomingEnemyDamage(18))

        // Trigger unparried enemy attack -> should take exactly 12 damage instead of 18
        val cardToDiscard = engine.state.activeWeaponAmmo.hand.first().id
        engine.toggleCardSelection(cardToDiscard)
        engine.executeDiscard()
        val (impacted, resolution) = engine.resolveUnparriedEnemyAttack()
        assertEquals(12, resolution.damageTaken)
        assertEquals(88, impacted.playerHp)

        // Extreme Defense respects minimum damage floor (1) for damaging attacks and 0 for 0-damage actions
        val highDefProg = engine.state.progression.copy(
            attributes = engine.state.progression.attributes + (PlayerAttribute.DEFENSE to 25)
        )
        assertEquals(1, ProgressionCalculator.effectiveIncomingDamage(18, highDefProg, config.progression))
        assertEquals(0, ProgressionCalculator.effectiveIncomingDamage(0, highDefProg, config.progression))
    }

    @Test
    fun luckIncreasesSpecialCardFindProbabilityAndLootYield() {
        val config = DefaultCombatConfigs.create()
        val engineLowLuck = CombatEngine(config, Random(2026))
        val engineHighLuck = CombatEngine(config, Random(2026))

        val lowChance = engineLowLuck.effectiveSpecialCardChance()
        assertEquals(0.08f, lowChance, 0.0001f)

        // Invest 6 points into Luck: 0.08 + 6 * 0.06 = 0.44 (44%)
        engineHighLuck.awardExperience(ExperienceSource.INVESTIGATION_MILESTONE, "lucky_clues", 1500)
        repeat(6) { assertTrue(engineHighLuck.allocateAttributePoint(PlayerAttribute.LUCK)) }
        val highChance = engineHighLuck.effectiveSpecialCardChance()
        assertEquals(0.44f, highChance, 0.0001f)
        assertTrue(highChance > lowChance)

        // Verify upper cap (0.65)
        val maxLuckProg = engineHighLuck.state.progression.copy(
            attributes = engineHighLuck.state.progression.attributes + (PlayerAttribute.LUCK to 30)
        )
        assertEquals(0.65f, ProgressionCalculator.specialCardFindChance(maxLuckProg, config.progression), 0.0001f)

        // Roll 500 looted cards with identical RNG seed and verify high Luck finds far more special cards
        val reserveBefore = engineHighLuck.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size
        val lowLoot = engineLowLuck.acquireAmmoLoot(WeaponId.PISTOL, 500)
        val highLoot = engineHighLuck.acquireAmmoLoot(WeaponId.PISTOL, 500)

        assertEquals(500, lowLoot.size)
        assertEquals(reserveBefore + 500, engineHighLuck.state.weaponStates.getValue(WeaponId.PISTOL).reserve.size)
        assertEquals(500, highLoot.map { it.id }.toSet().size)

        val lowSpecialCount = lowLoot.count { engineLowLuck.isSpecialCard(it) }
        val highSpecialCount = highLoot.count { engineHighLuck.isSpecialCard(it) }
        assertTrue(
            "Expected high Luck ($highSpecialCount/500) to find significantly more special cards than 0 Luck ($lowSpecialCount/500)",
            highSpecialCount > lowSpecialCount + 100
        )
    }

    @Test
    fun intelligenceBoostsCariocaCombinationsWithoutAlteringSingleCardDamage() {
        val config = DefaultCombatConfigs.create()
        val pistol = config.weapons.getValue(WeaponId.PISTOL)

        val singleEval = ComboEvaluator.evaluate(listOf(card(Rank.EIGHT, Suit.SPADES)), config.combinations)!!
        val pairEval = ComboEvaluator.evaluate(
            listOf(card(Rank.EIGHT, Suit.SPADES, "a"), card(Rank.EIGHT, Suit.HEARTS, "b")),
            config.combinations
        )!!
        val trioEval = ComboEvaluator.evaluate(
            listOf(
                card(Rank.SEVEN, Suit.SPADES, "a"),
                card(Rank.SEVEN, Suit.HEARTS, "b"),
                card(Rank.SEVEN, Suit.CLUBS, "c")
            ),
            config.combinations
        )!!
        val sf3Eval = ComboEvaluator.evaluate(
            listOf(
                card(Rank.FIVE, Suit.HEARTS, "a"),
                card(Rank.SIX, Suit.HEARTS, "b"),
                card(Rank.SEVEN, Suit.HEARTS, "c")
            ),
            config.combinations
        )!!

        val progZero = ProgressionCalculator.initialState(config.experience, config.progression)
        val progInt3 = progZero.copy(attributes = progZero.attributes + (PlayerAttribute.INTELLIGENCE to 3))

        fun dmg(eval: com.example.combat.model.EvaluatedCombo, prog: com.example.combat.model.PlayerProgressionState): Int {
            val bonus = ProgressionCalculator.intelligenceComboMultiplierBonus(eval.type, prog, config.progression)
            return DamageCalculator.calculate(
                weapon = pistol,
                combo = eval,
                equippedJokers = emptyList(),
                weaponRemainingCards = 20,
                playerHp = 100,
                playerMaxHp = 100,
                parryCounterReady = false,
                aimBaseDamageBonus = 0,
                intelligenceComboMultiplierBonus = bonus
            ).finalDamage
        }

        // SINGLE must remain strictly unaffected by Intelligence
        assertEquals(HandComboType.SINGLE, singleEval.type)
        assertEquals(dmg(singleEval, progZero), dmg(singleEval, progInt3))

        // PAIR, TRIO, and STRAIGHT FLUSH must all increase with Intelligence
        val pair0 = dmg(pairEval, progZero)
        val pair3 = dmg(pairEval, progInt3)
        assertTrue("Pair should scale with Intelligence ($pair0 -> $pair3)", pair3 > pair0)

        val trio0 = dmg(trioEval, progZero)
        val trio3 = dmg(trioEval, progInt3)
        assertTrue("Trio should scale with Intelligence ($trio0 -> $trio3)", trio3 > trio0)

        val sf0 = dmg(sf3Eval, progZero)
        val sf3 = dmg(sf3Eval, progInt3)
        assertTrue("Straight Flush should scale with Intelligence ($sf0 -> $sf3)", sf3 > sf0)
    }

    @Test
    fun medicineIncreasesHealingEffectivenessAndRespectsMaxHpCap() {
        val baseConfig = DefaultCombatConfigs.create()
        val config = baseConfig.copy(
            enemies = baseConfig.enemies.map { it.copy(attackDamage = 35, actionPattern = listOf(EnemyActionType.ATTACK)) }
        )
        val engine = CombatEngine(config, Random(31))

        // At Medicine 0: exact base values (15, 30, 60)
        assertEquals(15, engine.effectiveHealingAmount(HealingItemType.BANDAGE))
        assertEquals(30, engine.effectiveHealingAmount(HealingItemType.PAINKILLERS))
        assertEquals(60, engine.effectiveHealingAmount(HealingItemType.MEDKIT))

        // Take 70 damage (two attacks) -> HP = 30 / 100
        repeat(2) {
            val cId = engine.state.activeWeaponAmmo.hand.first().id
            engine.toggleCardSelection(cId)
            engine.executeDiscard()
            engine.resolveUnparriedEnemyAttack()
            engine.finishEnemyTurn()
        }
        assertEquals(30, engine.state.playerHp)

        // Allocate 2 points to Medicine (+30%: Bandage 20, Painkillers 39, Medkit 78)
        engine.awardExperience(ExperienceSource.INVESTIGATION_MILESTONE, "medical_study", 260)
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.MEDICINE))
        assertTrue(engine.allocateAttributePoint(PlayerAttribute.MEDICINE))

        assertEquals(20, engine.effectiveHealingAmount(HealingItemType.BANDAGE))
        assertEquals(39, engine.effectiveHealingAmount(HealingItemType.PAINKILLERS))
        assertEquals(78, engine.effectiveHealingAmount(HealingItemType.MEDKIT))

        // Use Bandage out of combat: 30 -> 50 (+20 instead of +15)
        engine.enterOutOfCombatMode()
        val (_, bandageRes) = engine.useHealingItem(HealingItemType.BANDAGE)!!
        assertEquals(20, bandageRes.hpRestored)
        assertEquals(50, bandageRes.hpAfter)
        assertEquals(0, engine.state.healingItemCount(HealingItemType.BANDAGE))

        // Use Medkit (78 effective heal): 50 + 78 -> clamped strictly to 100 max HP (+50 restored)
        val (_, medkitRes) = engine.useHealingItem(HealingItemType.MEDKIT)!!
        assertEquals(50, medkitRes.hpRestored)
        assertEquals(100, medkitRes.hpAfter)
        assertNotNull(medkitRes)
    }
}
