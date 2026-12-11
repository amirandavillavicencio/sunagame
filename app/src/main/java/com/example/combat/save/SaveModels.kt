package com.example.combat.save

import com.example.combat.model.CombatPhase
import com.example.combat.model.CombatStats
import com.example.combat.model.HealingItemType
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.Rank
import com.example.combat.model.Suit
import com.example.combat.model.WeaponId

const val SAVE_SCHEMA_VERSION = 1
const val SAVE_ENVELOPE_FORMAT = "SUNA_DETECTIVE_SAVE"

enum class SaveTrigger {
    AUTO_POST_COMBAT,
    MANUAL;

    companion object {
        fun fromId(id: String): SaveTrigger =
            entries.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: MANUAL
    }
}

data class SavedCardRecord(
    val id: String,
    val rank: Rank,
    val suit: Suit,
    val damageBonus: Int
)

data class SavedWeaponAmmoRecord(
    val weaponId: WeaponId,
    val hand: List<SavedCardRecord>,
    val reserve: List<SavedCardRecord>,
    val consumedCards: List<SavedCardRecord>
)

data class SavedProgressionRecord(
    val level: Int,
    val currentXp: Int,
    val xpToNextLevel: Int,
    val totalXpEarned: Int,
    val unspentAttributePoints: Int,
    val attributes: Map<PlayerAttribute, Int>
)

/**
 * Forward-compatible exploration progress block stored from schema v1 onward
 * so rooms, clues, puzzles, containers, and narrative milestones attach cleanly
 * without breaking older save files.
 */
data class SavedSceneWorldState(
    val collectedInteractableIds: Set<String> = emptySet(),
    val doorStates: Map<String, Boolean> = emptyMap(),
    val defeatedWorldEnemyIds: Set<String> = emptySet()
)

data class SavedExplorationRecord(
    val currentZoneId: String? = null,
    val playerPosX: Float? = null,
    val playerPosY: Float? = null,
    val playerFacing: String? = null,
    val visitedRoomIds: Set<String> = emptySet(),
    val discoveredClueIds: Set<String> = emptySet(),
    val inspectedObjectIds: Set<String> = emptySet(),
    val collectedKeyIds: Set<String> = emptySet(),
    val solvedPuzzleIds: Set<String> = emptySet(),
    val unlockedDoorIds: Set<String> = emptySet(),
    val openedContainerIds: Set<String> = emptySet(),
    val doorStates: Map<String, Boolean> = emptyMap(),
    val defeatedWorldEnemyIds: Set<String> = emptySet(),
    val awardedXpEventIds: Set<String> = emptySet(),
    val narrativeFlags: Set<String> = emptySet(),
    val sceneStates: Map<String, SavedSceneWorldState> = emptyMap()
)

data class SaveSummary(
    val schemaVersion: Int,
    val savedAtEpochMs: Long,
    val trigger: SaveTrigger,
    val level: Int,
    val playerHp: Int,
    val playerMaxHp: Int,
    val encountersCleared: Int,
    val encounterNumber: Int,
    val lastEnemyName: String,
    val totalAmmoRemaining: Int,
    val totalMedicalSupplies: Int,
    val recoveredFromBackup: Boolean = false,
    val explorationZoneId: String? = null,
    val playerPosX: Float? = null,
    val playerPosY: Float? = null
)

/**
 * Complete versioned local save payload capturing exact game state with zero loss.
 */
data class SaveGameData(
    val schemaVersion: Int = SAVE_SCHEMA_VERSION,
    val savedAtEpochMs: Long,
    val trigger: SaveTrigger,
    val phase: CombatPhase,
    val encounterNumber: Int,
    val lastEnemyId: String,
    val lastEnemyName: String,
    val playerHp: Int,
    val playerMaxHp: Int,
    val equippedWeaponId: WeaponId,
    val weapons: List<SavedWeaponAmmoRecord>,
    val ownedJokerIds: List<String>,
    val equippedJokerIds: List<String>,
    val healingInventory: Map<HealingItemType, Int>,
    val progression: SavedProgressionRecord,
    val defeatedEnemyIds: List<String>,
    val completedEncounterNumbers: Set<Int>,
    val stats: CombatStats,
    val lootCardSequence: Int = 0,
    val exploration: SavedExplorationRecord = SavedExplorationRecord()
) {
    fun toSummary(recoveredFromBackup: Boolean = false): SaveSummary = SaveSummary(
        schemaVersion = schemaVersion,
        savedAtEpochMs = savedAtEpochMs,
        trigger = trigger,
        level = progression.level,
        playerHp = playerHp,
        playerMaxHp = playerMaxHp,
        encountersCleared = stats.encountersCleared,
        encounterNumber = encounterNumber,
        lastEnemyName = lastEnemyName,
        totalAmmoRemaining = weapons.sumOf { it.hand.size + it.reserve.size },
        totalMedicalSupplies = healingInventory.values.sum(),
        recoveredFromBackup = recoveredFromBackup,
        explorationZoneId = exploration.currentZoneId,
        playerPosX = exploration.playerPosX,
        playerPosY = exploration.playerPosY
    )
}

sealed class SaveWriteResult {
    data class Success(val summary: SaveSummary) : SaveWriteResult()
    data class Failure(val reason: String) : SaveWriteResult()
}

sealed class SaveLoadResult {
    data object NoSaveFound : SaveLoadResult()
    data class Loaded(val data: SaveGameData, val summary: SaveSummary) : SaveLoadResult()
    data class RecoveredFromBackup(val data: SaveGameData, val summary: SaveSummary) : SaveLoadResult()
    data class Corrupted(val reason: String) : SaveLoadResult()
}
