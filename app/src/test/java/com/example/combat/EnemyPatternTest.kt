package com.example.combat

import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.model.EnemyActionType
import com.example.combat.model.EnemyVisualState
import com.example.combat.model.HealingItemType
import com.example.combat.model.ParryOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class EnemyPatternTest {

    private val config = DefaultCombatConfigs.create()

    @Test
    fun provisionalConfigUsesAlternatingPrepareAttackPatternPerEnemyAndMatchesJson() {
        config.enemies.forEach { enemy ->
            assertEquals(
                listOf(EnemyActionType.PREPARE, EnemyActionType.ATTACK),
                enemy.actionPattern
            )
        }

        val candidates = listOf(
            File("src/main/assets/config/enemies.json"),
            File("app/src/main/assets/config/enemies.json")
        )
        val jsonFile = candidates.firstOrNull { it.exists() }
        assertNotNull("Expected enemies.json to exist", jsonFile)
        val jsonText = jsonFile!!.readText()
        assertTrue(jsonText.contains("\"actionPattern\": [\"PREPARE\", \"ATTACK\"]"))
    }

    @Test
    fun intentIsVisibleBeforePlayerDecidesAndNonAttackActionsDealZeroDamageWithNoParry() {
        val customEnemies = config.enemies.map {
            it.copy(
                maxHp = 500,
                attackDamage = 25,
                actionPattern = listOf(
                    EnemyActionType.APPROACH,
                    EnemyActionType.PREPARE,
                    EnemyActionType.ATTACK
                )
            )
        }
        val engine = CombatEngine(config.copy(enemies = customEnemies), Random(101))

        // Turn 1: Intent is visible BEFORE player acts -> APPROACH (0 damage, no parry)
        assertEquals(EnemyActionType.APPROACH, engine.state.enemy.nextAction)
        assertFalse(engine.state.enemy.isNextActionAttack)
        val c1 = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(c1.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        val approachState = engine.beginEnemyTelegraphOrVictory()

        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, approachState.phase)
        assertEquals(EnemyVisualState.APPROACHING, approachState.enemy.visualState)
        assertFalse(engine.isParryAvailable())
        val handBeforeParryTry = approachState.activeWeaponAmmo.hand.size
        val (_, approachParryRes) = engine.attemptParry(0.7f)
        assertEquals(ParryOutcome.NONE, approachParryRes.outcome)
        assertNull(approachParryRes.sacrificedCard)
        assertEquals(handBeforeParryTry, engine.state.activeWeaponAmmo.hand.size)
        assertEquals(100, engine.state.playerHp)

        // Turn 2: Intent advances to PREPARE (0 damage, no parry) — safe window to Reload!
        engine.finishEnemyTurn()
        assertEquals(EnemyActionType.PREPARE, engine.state.enemy.nextAction)
        assertFalse(engine.state.enemy.isNextActionAttack)
        val afterReload = engine.executeReload()!!
        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, afterReload.phase)
        assertEquals(EnemyVisualState.PREPARING, afterReload.enemy.visualState)
        assertFalse(engine.isParryAvailable())
        val (_, prepareParryRes) = engine.attemptParry(0.7f)
        assertEquals(ParryOutcome.NONE, prepareParryRes.outcome)
        assertEquals(100, engine.state.playerHp)

        // Turn 3: Intent advances to ATTACK -> Parry IS available and damage is dealt if unparried!
        engine.finishEnemyTurn()
        assertEquals(EnemyActionType.ATTACK, engine.state.enemy.nextAction)
        assertTrue(engine.state.enemy.isNextActionAttack)
        val c3 = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(c3.id)
        engine.executePlayerFire()
        engine.transitionToEnemyHitReaction()
        val attackState = engine.beginEnemyTelegraphOrVictory()

        assertEquals(CombatPhase.ENEMY_TELEGRAPH, attackState.phase)
        assertTrue(engine.isParryAvailable())
        val (afterHit, hitRes) = engine.resolveUnparriedEnemyAttack()
        assertEquals(25, hitRes.damageTaken)
        assertEquals(75, afterHit.playerHp)

        // Turn 4: Pattern wraps back around cleanly to APPROACH!
        engine.finishEnemyTurn()
        assertEquals(EnemyActionType.APPROACH, engine.state.enemy.nextAction)
    }

    @Test
    fun discardAndCombatHealAreSafeOnPrepareTurnsAndTriggerTelegraphOnAttackTurns() {
        val toughEnemies = config.enemies.map {
            it.copy(
                maxHp = 500,
                attackDamage = 20,
                actionPattern = listOf(EnemyActionType.PREPARE, EnemyActionType.ATTACK)
            )
        }
        val engine = CombatEngine(config.copy(enemies = toughEnemies), Random(202))

        // Turn 1 (PREPARE): Discard consumes turn safely with 0 damage & no parry
        assertEquals(EnemyActionType.PREPARE, engine.state.enemy.nextAction)
        val card1 = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(card1.id)
        val afterDiscard = engine.executeDiscard()!!
        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, afterDiscard.phase)
        assertEquals(100, afterDiscard.playerHp)

        // Turn 2 (ATTACK): Discard triggers ENEMY_TELEGRAPH and enemy deals 20 damage if unparried
        engine.finishEnemyTurn()
        assertEquals(EnemyActionType.ATTACK, engine.state.enemy.nextAction)
        val card2 = engine.state.activeWeaponAmmo.hand.first()
        engine.toggleCardSelection(card2.id)
        val afterDiscardOnAttack = engine.executeDiscard()!!
        assertEquals(CombatPhase.ENEMY_TELEGRAPH, afterDiscardOnAttack.phase)
        engine.resolveUnparriedEnemyAttack()
        assertEquals(80, engine.state.playerHp)

        // Turn 3 (PREPARE): Healing with Vendaje (+15 HP) consumes turn safely -> full +15 net HP!
        engine.finishEnemyTurn()
        assertEquals(EnemyActionType.PREPARE, engine.state.enemy.nextAction)
        val (healedState, healRes) = engine.useHealingItem(HealingItemType.BANDAGE)!!
        assertTrue(healRes.consumedTurn)
        assertEquals(95, healedState.playerHp)
        assertEquals(CombatPhase.ENEMY_NON_ATTACK_ACTION, healedState.phase)
        engine.finishEnemyTurn()
        assertEquals(95, engine.state.playerHp)
        assertEquals(EnemyActionType.ATTACK, engine.state.enemy.nextAction)
    }
}
