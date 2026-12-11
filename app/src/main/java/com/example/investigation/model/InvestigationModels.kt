package com.example.investigation.model

enum class EvidenceCategory(val labelEs: String) {
    CLUE("PISTA"),
    DOCUMENT("DOCUMENTO"),
    EVIDENCE("EVIDENCIA");

    companion object {
        fun fromId(id: String?): EvidenceCategory? =
            if (id == null) null else entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

/**
 * Pure data definition for a clue, document, or piece of evidence loaded from external JSON.
 * Contains zero hardcoded narrative logic.
 */
data class EvidenceDefinition(
    val id: String,
    val category: EvidenceCategory,
    val title: String,
    val summary: String,
    val bodyText: String,
    val isImportant: Boolean = false,
    val customXpReward: Int? = null,
    val grantsFlag: String? = null
)

/**
 * Pure data definition for a key item loaded from external JSON.
 */
data class KeyDefinition(
    val id: String,
    val name: String,
    val description: String,
    val grantsFlag: String? = null
)

/**
 * Pure data definition for an inspectable world element loaded from external JSON.
 */
data class InspectionDefinition(
    val id: String,
    val title: String,
    val description: String,
    val unlocksEvidenceId: String? = null,
    val grantsFlag: String? = null,
    val isMilestone: Boolean = false,
    val customXpReward: Int? = null
)

/**
 * Composable, data-driven unlock condition AST evaluated by InvestigationEngine.
 * Supports unlocking doors, zones, or puzzles via keys, clues/evidences, solved puzzles,
 * inspected points, event flags, or compound AND/OR logic.
 */
sealed class UnlockCondition {
    data class HasKey(val keyId: String) : UnlockCondition()
    data class HasEvidence(val evidenceId: String) : UnlockCondition()
    data class SolvedPuzzle(val puzzleId: String) : UnlockCondition()
    data class HasFlag(val flagId: String) : UnlockCondition()
    data class InspectedObject(val inspectionId: String) : UnlockCondition()
    data class AllOf(val conditions: List<UnlockCondition>) : UnlockCondition()
    data class AnyOf(val conditions: List<UnlockCondition>) : UnlockCondition()
}

data class ConditionCheckResult(
    val isSatisfied: Boolean,
    val missingRequirementIds: List<String> = emptyList()
)

enum class PuzzleMechanicType {
    CODE_LOCK,
    SEQUENCE,
    MULTIPLE_CHOICE;

    companion object {
        fun fromId(id: String?): PuzzleMechanicType? =
            if (id == null) null else entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
    }
}

data class PuzzleOption(
    val id: String,
    val label: String
)

/**
 * Configurable puzzle definition loaded from external JSON.
 */
data class PuzzleDefinition(
    val id: String,
    val title: String,
    val promptText: String,
    val mechanic: PuzzleMechanicType,
    val codeLength: Int = 4,
    val solutionCode: String? = null,
    val options: List<PuzzleOption> = emptyList(),
    val solutionSequence: List<String> = emptyList(),
    val solutionOptionId: String? = null,
    val unlockCondition: UnlockCondition? = null,
    val rewardFlag: String? = null,
    val rewardEvidenceId: String? = null,
    val rewardKeyId: String? = null,
    val unlocksDoorId: String? = null,
    val customXpReward: Int? = null
)

sealed class PuzzleSubmission {
    data class CodeInput(val code: String) : PuzzleSubmission()
    data class SequenceInput(val optionIds: List<String>) : PuzzleSubmission()
    data class ChoiceInput(val optionId: String) : PuzzleSubmission()
}

/**
 * External lock rule attached to a door or zone barrier by ID.
 */
data class DoorLockDefinition(
    val doorId: String,
    val requiredKeyId: String? = null,
    val unlockCondition: UnlockCondition? = null,
    val lockHint: String? = null
)

/**
 * Complete investigation content bundle decoupled from engine logic.
 */
data class InvestigationContentBundle(
    val evidences: Map<String, EvidenceDefinition> = emptyMap(),
    val keys: Map<String, KeyDefinition> = emptyMap(),
    val inspections: Map<String, InspectionDefinition> = emptyMap(),
    val puzzles: Map<String, PuzzleDefinition> = emptyMap()
)

/**
 * Immutable runtime state of all investigation discoveries, keys, flags, unlocked doors,
 * solved puzzles, and one-time XP award guards.
 */
data class InvestigationState(
    val discoveredEvidenceIds: Set<String> = emptySet(),
    val inspectedObjectIds: Set<String> = emptySet(),
    val collectedKeyIds: Set<String> = emptySet(),
    val solvedPuzzleIds: Set<String> = emptySet(),
    val unlockedDoorIds: Set<String> = emptySet(),
    val activeFlags: Set<String> = emptySet(),
    val awardedXpEventIds: Set<String> = emptySet()
)
