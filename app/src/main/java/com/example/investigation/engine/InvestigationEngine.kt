package com.example.investigation.engine

import com.example.combat.model.ExperienceGainResult
import com.example.combat.model.ExperienceSource
import com.example.combat.save.SavedExplorationRecord
import com.example.investigation.model.ConditionCheckResult
import com.example.investigation.model.EvidenceCategory
import com.example.investigation.model.EvidenceDefinition
import com.example.investigation.model.InspectionDefinition
import com.example.investigation.model.InvestigationContentBundle
import com.example.investigation.model.InvestigationState
import com.example.investigation.model.KeyDefinition
import com.example.investigation.model.PuzzleDefinition
import com.example.investigation.model.PuzzleMechanicType
import com.example.investigation.model.PuzzleSubmission
import com.example.investigation.model.UnlockCondition

fun interface InvestigationXpAwarder {
    fun award(source: ExperienceSource, sourceTag: String, customXp: Int?): ExperienceGainResult
}

sealed class EvidenceDiscoveryResult {
    data class Discovered(
        val evidence: EvidenceDefinition,
        val xpGain: ExperienceGainResult?
    ) : EvidenceDiscoveryResult()

    data class AlreadyDiscovered(val evidence: EvidenceDefinition) : EvidenceDiscoveryResult()
    data object NotFound : EvidenceDiscoveryResult()
}

sealed class InspectionActionResult {
    data class Inspected(
        val inspection: InspectionDefinition,
        val wasFirstInspection: Boolean,
        val discoveredEvidence: EvidenceDefinition?,
        val xpGainedTotal: Int
    ) : InspectionActionResult()

    data object NotFound : InspectionActionResult()
}

sealed class KeyCollectionResult {
    data class Collected(val key: KeyDefinition) : KeyCollectionResult()
    data class AlreadyOwned(val key: KeyDefinition) : KeyCollectionResult()
    data object NotFound : KeyCollectionResult()
}

sealed class DoorLockEvaluation {
    data object Unlocked : DoorLockEvaluation()
    data class JustUnlocked(val doorId: String, val consumedKeyName: String?) : DoorLockEvaluation()
    data class Locked(val missingRequirements: List<String>) : DoorLockEvaluation()
}

sealed class PuzzleAttemptResult {
    data class Solved(
        val puzzle: PuzzleDefinition,
        val xpGain: ExperienceGainResult?,
        val grantedEvidence: EvidenceDefinition?,
        val grantedKey: KeyDefinition?,
        val unlockedDoorId: String?
    ) : PuzzleAttemptResult()

    data class Incorrect(val puzzle: PuzzleDefinition) : PuzzleAttemptResult()
    data class AlreadySolved(val puzzle: PuzzleDefinition) : PuzzleAttemptResult()
    data class Locked(val puzzle: PuzzleDefinition, val missingRequirements: List<String>) : PuzzleAttemptResult()
    data object NotFound : PuzzleAttemptResult()
}

/**
 * Pure Kotlin general investigation engine completely decoupled from narrative copy and UI.
 * Handles object inspection, clues/documents/evidences notebook records, keys, locked doors,
 * composable zone unlock conditions, configurable JSON puzzles, one-time XP rewards, and
 * lossless state synchronization with SavedExplorationRecord.
 */
class InvestigationEngine(
    val content: InvestigationContentBundle
) {
    private var currentState: InvestigationState = InvestigationState()

    val state: InvestigationState get() = currentState

    fun reset(): InvestigationState {
        currentState = InvestigationState()
        return currentState
    }

    fun restoreFromRecord(record: SavedExplorationRecord): InvestigationState {
        currentState = InvestigationState(
            discoveredEvidenceIds = record.discoveredClueIds,
            inspectedObjectIds = record.inspectedObjectIds,
            collectedKeyIds = record.collectedKeyIds,
            solvedPuzzleIds = record.solvedPuzzleIds,
            unlockedDoorIds = record.unlockedDoorIds,
            activeFlags = record.narrativeFlags,
            awardedXpEventIds = record.awardedXpEventIds
        )
        return currentState
    }

    fun applyToRecord(record: SavedExplorationRecord): SavedExplorationRecord =
        record.copy(
            discoveredClueIds = record.discoveredClueIds + currentState.discoveredEvidenceIds,
            inspectedObjectIds = record.inspectedObjectIds + currentState.inspectedObjectIds,
            collectedKeyIds = record.collectedKeyIds + currentState.collectedKeyIds,
            solvedPuzzleIds = record.solvedPuzzleIds + currentState.solvedPuzzleIds,
            unlockedDoorIds = record.unlockedDoorIds + currentState.unlockedDoorIds,
            narrativeFlags = record.narrativeFlags + currentState.activeFlags,
            awardedXpEventIds = record.awardedXpEventIds + currentState.awardedXpEventIds
        )

    fun setEventFlag(flagId: String): InvestigationState {
        val clean = flagId.trim()
        if (clean.isEmpty()) return currentState
        currentState = currentState.copy(activeFlags = currentState.activeFlags + clean)
        return currentState
    }

    fun evaluateCondition(condition: UnlockCondition?): ConditionCheckResult {
        if (condition == null) return ConditionCheckResult(isSatisfied = true)
        return when (condition) {
            is UnlockCondition.HasKey -> {
                val ok = condition.keyId in currentState.collectedKeyIds
                ConditionCheckResult(ok, if (ok) emptyList() else listOf(resolveKeyLabel(condition.keyId)))
            }
            is UnlockCondition.HasEvidence -> {
                val ok = condition.evidenceId in currentState.discoveredEvidenceIds
                ConditionCheckResult(ok, if (ok) emptyList() else listOf(resolveEvidenceLabel(condition.evidenceId)))
            }
            is UnlockCondition.SolvedPuzzle -> {
                val ok = condition.puzzleId in currentState.solvedPuzzleIds
                ConditionCheckResult(ok, if (ok) emptyList() else listOf(resolvePuzzleLabel(condition.puzzleId)))
            }
            is UnlockCondition.HasFlag -> {
                val ok = condition.flagId in currentState.activeFlags
                ConditionCheckResult(ok, if (ok) emptyList() else listOf("CONDICIÓN:${condition.flagId}"))
            }
            is UnlockCondition.InspectedObject -> {
                val ok = condition.inspectionId in currentState.inspectedObjectIds
                ConditionCheckResult(ok, if (ok) emptyList() else listOf(resolveInspectionLabel(condition.inspectionId)))
            }
            is UnlockCondition.AllOf -> {
                val results = condition.conditions.map { evaluateCondition(it) }
                val ok = results.all { it.isSatisfied }
                ConditionCheckResult(
                    isSatisfied = ok,
                    missingRequirementIds = if (ok) emptyList() else results.flatMap { it.missingRequirementIds }
                )
            }
            is UnlockCondition.AnyOf -> {
                val results = condition.conditions.map { evaluateCondition(it) }
                val ok = results.any { it.isSatisfied }
                ConditionCheckResult(
                    isSatisfied = ok,
                    missingRequirementIds = if (ok) emptyList() else results.flatMap { it.missingRequirementIds }
                )
            }
        }
    }

    fun discoverEvidence(
        evidenceId: String,
        xpAwarder: InvestigationXpAwarder? = null
    ): EvidenceDiscoveryResult {
        val def = content.evidences[evidenceId] ?: return EvidenceDiscoveryResult.NotFound
        if (evidenceId in currentState.discoveredEvidenceIds) {
            return EvidenceDiscoveryResult.AlreadyDiscovered(def)
        }

        val updatedFlags = if (def.grantsFlag != null) {
            currentState.activeFlags + def.grantsFlag
        } else {
            currentState.activeFlags
        }
        var updatedAwarded = currentState.awardedXpEventIds
        var xpGain: ExperienceGainResult? = null
        val xpEventKey = "$XP_KEY_EVIDENCE_PREFIX$evidenceId"

        if (def.isImportant && xpAwarder != null && xpEventKey !in updatedAwarded) {
            xpGain = xpAwarder.award(ExperienceSource.CLUE_DISCOVERED, evidenceId, def.customXpReward)
            updatedAwarded = updatedAwarded + xpEventKey
        }

        currentState = currentState.copy(
            discoveredEvidenceIds = currentState.discoveredEvidenceIds + evidenceId,
            activeFlags = updatedFlags,
            awardedXpEventIds = updatedAwarded
        )
        return EvidenceDiscoveryResult.Discovered(evidence = def, xpGain = xpGain)
    }

    fun inspectObject(
        inspectionId: String,
        xpAwarder: InvestigationXpAwarder? = null
    ): InspectionActionResult {
        val def = content.inspections[inspectionId] ?: return InspectionActionResult.NotFound
        val wasFirst = inspectionId !in currentState.inspectedObjectIds

        val updatedFlags = if (def.grantsFlag != null) {
            currentState.activeFlags + def.grantsFlag
        } else {
            currentState.activeFlags
        }
        var updatedAwarded = currentState.awardedXpEventIds
        var xpTotal = 0
        val milestoneKey = "$XP_KEY_MILESTONE_PREFIX$inspectionId"

        if (def.isMilestone && xpAwarder != null && milestoneKey !in updatedAwarded) {
            val res = xpAwarder.award(ExperienceSource.INVESTIGATION_MILESTONE, inspectionId, def.customXpReward)
            xpTotal += res.xpGained
            updatedAwarded = updatedAwarded + milestoneKey
        }

        currentState = currentState.copy(
            inspectedObjectIds = currentState.inspectedObjectIds + inspectionId,
            activeFlags = updatedFlags,
            awardedXpEventIds = updatedAwarded
        )

        var discoveredEvidence: EvidenceDefinition? = null
        if (def.unlocksEvidenceId != null) {
            when (val evRes = discoverEvidence(def.unlocksEvidenceId, xpAwarder)) {
                is EvidenceDiscoveryResult.Discovered -> {
                    discoveredEvidence = evRes.evidence
                    xpTotal += evRes.xpGain?.xpGained ?: 0
                }
                else -> Unit
            }
        }

        return InspectionActionResult.Inspected(
            inspection = def,
            wasFirstInspection = wasFirst,
            discoveredEvidence = discoveredEvidence,
            xpGainedTotal = xpTotal
        )
    }

    fun collectKey(keyId: String): KeyCollectionResult {
        val def = content.keys[keyId] ?: return KeyCollectionResult.NotFound
        if (keyId in currentState.collectedKeyIds) {
            return KeyCollectionResult.AlreadyOwned(def)
        }
        val updatedFlags = if (def.grantsFlag != null) {
            currentState.activeFlags + def.grantsFlag
        } else {
            currentState.activeFlags
        }
        currentState = currentState.copy(
            collectedKeyIds = currentState.collectedKeyIds + keyId,
            activeFlags = updatedFlags
        )
        return KeyCollectionResult.Collected(def)
    }

    fun isDoorLocked(
        doorId: String,
        requiredKeyId: String?,
        unlockCondition: UnlockCondition?
    ): Boolean {
        if (requiredKeyId == null && unlockCondition == null) return false
        return doorId !in currentState.unlockedDoorIds
    }

    /**
     * Evaluates whether a locked door or zone barrier can be unlocked right now.
     * Permanently unlocks the door ID once its key or condition is satisfied.
     */
    fun tryUnlockDoor(
        doorId: String,
        requiredKeyId: String?,
        unlockCondition: UnlockCondition?
    ): DoorLockEvaluation {
        if (!isDoorLocked(doorId, requiredKeyId, unlockCondition)) {
            return DoorLockEvaluation.Unlocked
        }
        val effectiveCondition = when {
            requiredKeyId != null && unlockCondition != null ->
                UnlockCondition.AllOf(listOf(UnlockCondition.HasKey(requiredKeyId), unlockCondition))
            requiredKeyId != null -> UnlockCondition.HasKey(requiredKeyId)
            else -> unlockCondition
        }
        val check = evaluateCondition(effectiveCondition)
        if (!check.isSatisfied) {
            return DoorLockEvaluation.Locked(check.missingRequirementIds)
        }
        currentState = currentState.copy(unlockedDoorIds = currentState.unlockedDoorIds + doorId)
        val keyName = requiredKeyId?.let { content.keys[it]?.name ?: it }
        return DoorLockEvaluation.JustUnlocked(doorId = doorId, consumedKeyName = keyName)
    }

    fun canAttemptPuzzle(puzzleId: String): ConditionCheckResult {
        val def = content.puzzles[puzzleId]
            ?: return ConditionCheckResult(false, listOf("ACERTIJO DESCONOCIDO"))
        return evaluateCondition(def.unlockCondition)
    }

    fun submitPuzzleAnswer(
        puzzleId: String,
        submission: PuzzleSubmission,
        xpAwarder: InvestigationXpAwarder? = null
    ): PuzzleAttemptResult {
        val def = content.puzzles[puzzleId] ?: return PuzzleAttemptResult.NotFound
        if (puzzleId in currentState.solvedPuzzleIds) {
            return PuzzleAttemptResult.AlreadySolved(def)
        }

        val prereq = evaluateCondition(def.unlockCondition)
        if (!prereq.isSatisfied) {
            return PuzzleAttemptResult.Locked(def, prereq.missingRequirementIds)
        }

        val isCorrect = when (def.mechanic) {
            PuzzleMechanicType.CODE_LOCK -> {
                submission is PuzzleSubmission.CodeInput &&
                    submission.code.trim().equals(def.solutionCode?.trim(), ignoreCase = true)
            }
            PuzzleMechanicType.SEQUENCE -> {
                submission is PuzzleSubmission.SequenceInput &&
                    submission.optionIds == def.solutionSequence
            }
            PuzzleMechanicType.MULTIPLE_CHOICE -> {
                submission is PuzzleSubmission.ChoiceInput &&
                    submission.optionId == def.solutionOptionId
            }
        }

        if (!isCorrect) {
            return PuzzleAttemptResult.Incorrect(def)
        }

        var updatedFlags = currentState.activeFlags
        if (def.rewardFlag != null) updatedFlags = updatedFlags + def.rewardFlag

        var updatedUnlockedDoors = currentState.unlockedDoorIds
        if (def.unlocksDoorId != null) updatedUnlockedDoors = updatedUnlockedDoors + def.unlocksDoorId

        var updatedAwarded = currentState.awardedXpEventIds
        var xpGain: ExperienceGainResult? = null
        val puzzleXpKey = "$XP_KEY_PUZZLE_PREFIX$puzzleId"
        if (xpAwarder != null && puzzleXpKey !in updatedAwarded) {
            xpGain = xpAwarder.award(ExperienceSource.PUZZLE_SOLVED, puzzleId, def.customXpReward)
            updatedAwarded = updatedAwarded + puzzleXpKey
        }

        currentState = currentState.copy(
            solvedPuzzleIds = currentState.solvedPuzzleIds + puzzleId,
            activeFlags = updatedFlags,
            unlockedDoorIds = updatedUnlockedDoors,
            awardedXpEventIds = updatedAwarded
        )

        val grantedEvidence = def.rewardEvidenceId?.let { evId ->
            when (val res = discoverEvidence(evId, xpAwarder)) {
                is EvidenceDiscoveryResult.Discovered -> res.evidence
                else -> null
            }
        }
        val grantedKey = def.rewardKeyId?.let { keyId ->
            when (val res = collectKey(keyId)) {
                is KeyCollectionResult.Collected -> res.key
                else -> null
            }
        }

        return PuzzleAttemptResult.Solved(
            puzzle = def,
            xpGain = xpGain,
            grantedEvidence = grantedEvidence,
            grantedKey = grantedKey,
            unlockedDoorId = def.unlocksDoorId
        )
    }

    fun discoveredEvidences(categoryFilter: EvidenceCategory? = null): List<EvidenceDefinition> =
        currentState.discoveredEvidenceIds
            .mapNotNull { content.evidences[it] }
            .filter { categoryFilter == null || it.category == categoryFilter }

    fun collectedKeys(): List<KeyDefinition> =
        currentState.collectedKeyIds.mapNotNull { content.keys[it] }

    fun allKnownPuzzlesWithStatus(): List<Pair<PuzzleDefinition, Boolean>> =
        content.puzzles.values.map { it to (it.id in currentState.solvedPuzzleIds) }

    private fun resolveKeyLabel(id: String): String = content.keys[id]?.name ?: id
    private fun resolveEvidenceLabel(id: String): String = content.evidences[id]?.title ?: id
    private fun resolvePuzzleLabel(id: String): String = content.puzzles[id]?.title ?: id
    private fun resolveInspectionLabel(id: String): String = content.inspections[id]?.title ?: id

    companion object {
        const val XP_KEY_EVIDENCE_PREFIX = "evidence:"
        const val XP_KEY_PUZZLE_PREFIX = "puzzle:"
        const val XP_KEY_MILESTONE_PREFIX = "milestone:"
    }
}
