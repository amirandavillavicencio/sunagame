package com.example.exploration.engine

import com.example.combat.engine.CombatEngine
import com.example.combat.model.ExperienceSource
import com.example.combat.model.ExplorationResourceGrant
import com.example.combat.model.ResourceAcquisitionResult
import com.example.exploration.model.InteractableType
import com.example.exploration.model.SceneInteractable
import com.example.investigation.engine.DoorLockEvaluation
import com.example.investigation.engine.EvidenceDiscoveryResult
import com.example.investigation.engine.InspectionActionResult
import com.example.investigation.engine.InvestigationEngine
import com.example.investigation.engine.InvestigationXpAwarder
import com.example.investigation.engine.KeyCollectionResult
import com.example.investigation.engine.PuzzleAttemptResult
import com.example.investigation.model.EvidenceDefinition
import com.example.investigation.model.InspectionDefinition
import com.example.investigation.model.KeyDefinition
import com.example.investigation.model.PuzzleDefinition
import com.example.investigation.model.PuzzleSubmission

sealed class InteractionOutcome {
    data object None : InteractionOutcome()

    data class DoorChanged(
        val door: SceneInteractable,
        val isNowOpen: Boolean,
        val wasJustUnlocked: Boolean = false,
        val message: String
    ) : InteractionOutcome()

    data class DoorBlocked(
        val door: SceneInteractable,
        val message: String
    ) : InteractionOutcome()

    data class DoorLocked(
        val door: SceneInteractable,
        val missingRequirements: List<String>,
        val message: String
    ) : InteractionOutcome()

    data class ResourceCollected(
        val interactable: SceneInteractable,
        val acquisition: ResourceAcquisitionResult,
        val message: String
    ) : InteractionOutcome()

    data class InspectionOpened(
        val interactable: SceneInteractable,
        val inspection: InspectionDefinition,
        val discoveredEvidence: EvidenceDefinition?,
        val xpGained: Int,
        val message: String
    ) : InteractionOutcome()

    data class EvidenceCollected(
        val interactable: SceneInteractable,
        val evidence: EvidenceDefinition,
        val xpGained: Int,
        val message: String
    ) : InteractionOutcome()

    data class KeyCollected(
        val interactable: SceneInteractable,
        val key: KeyDefinition,
        val message: String
    ) : InteractionOutcome()

    data class PuzzleOpened(
        val interactable: SceneInteractable,
        val puzzle: PuzzleDefinition,
        val isAlreadySolved: Boolean
    ) : InteractionOutcome()

    data class PuzzleLocked(
        val interactable: SceneInteractable,
        val puzzle: PuzzleDefinition,
        val missingRequirements: List<String>,
        val message: String
    ) : InteractionOutcome()

    data class TransitionRequested(
        val portal: SceneInteractable,
        val targetSceneId: String,
        val targetEntryPointId: String,
        val wasJustUnlocked: Boolean = false,
        val message: String
    ) : InteractionOutcome()

    data class TransitionLocked(
        val portal: SceneInteractable,
        val missingRequirements: List<String>,
        val message: String
    ) : InteractionOutcome()

    data class Rejected(
        val interactable: SceneInteractable,
        val message: String
    ) : InteractionOutcome()
}

/**
 * Pure Kotlin coordinator bridging top-down exploration interactables with the single-source-of-truth
 * CombatEngine inventory, InvestigationEngine state, and persistent SavedExplorationRecord.
 */
object ExplorationInteractionHandler {

    fun interactWithNearby(
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine? = null
    ): InteractionOutcome {
        val nearby = explorationEngine.state.nearbyInteractable ?: return InteractionOutcome.None
        val target = nearby.interactable

        return when (target.type) {
            InteractableType.DOOR -> handleDoor(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.AMMO_BOX -> handleAmmoBox(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.JOKER_BOX -> handleJokerBox(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.MEDICAL_SUPPLY -> handleMedicalSupply(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.WEAPON_PICKUP -> handleWeaponPickup(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.INSPECT_POINT -> handleInspectPoint(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.EVIDENCE_PICKUP -> handleEvidencePickup(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.KEY_PICKUP -> handleKeyPickup(target, explorationEngine, combatEngine, investigationEngine)
            InteractableType.PUZZLE_TERMINAL -> handlePuzzleTerminal(target, investigationEngine)
            InteractableType.SCENE_TRANSITION -> handleSceneTransition(target, explorationEngine, combatEngine, investigationEngine)
        }
    }

    fun executeSceneTransition(
        worldManager: ExplorationWorldManager,
        targetSceneId: String,
        targetEntryPointId: String,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine? = null
    ): SceneTransitionResult {
        val result = worldManager.transitionTo(
            targetSceneId = targetSceneId,
            targetEntryPointId = targetEntryPointId
        )
        if (result is SceneTransitionResult.Transitioned) {
            syncWorldManagerToCombatState(worldManager, combatEngine, investigationEngine)
        }
        return result
    }

    fun submitPuzzleSolution(
        puzzleId: String,
        submission: PuzzleSubmission,
        investigationEngine: InvestigationEngine,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine
    ): PuzzleAttemptResult {
        val result = investigationEngine.submitPuzzleAnswer(
            puzzleId = puzzleId,
            submission = submission,
            xpAwarder = combatXpAwarder(combatEngine)
        )
        if (result is PuzzleAttemptResult.Solved) {
            syncWorldObjectsToCombatState(explorationEngine, combatEngine, investigationEngine)
        }
        return result
    }

    private fun handleDoor(
        door: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        var wasJustUnlocked = false
        var unlockedKeyLabel: String? = null

        val currentlyOpen = explorationEngine.state.isDoorOpen(door.id)
        if (!currentlyOpen && (door.requiredKeyId != null || door.unlockCondition != null)) {
            val inv = investigationEngine
                ?: return InteractionOutcome.DoorLocked(
                    door = door,
                    missingRequirements = listOfNotNull(door.requiredKeyId),
                    message = door.lockHint ?: "PUERTA BLOQUEADA"
                )
            when (val lockEval = inv.tryUnlockDoor(door.id, door.requiredKeyId, door.unlockCondition)) {
                DoorLockEvaluation.Unlocked -> Unit
                is DoorLockEvaluation.JustUnlocked -> {
                    wasJustUnlocked = true
                    unlockedKeyLabel = lockEval.consumedKeyName
                }
                is DoorLockEvaluation.Locked -> {
                    val hint = door.lockHint
                        ?: "BLOQUEADA · REQUIERE: ${lockEval.missingRequirements.joinToString(", ")}"
                    return InteractionOutcome.DoorLocked(
                        door = door,
                        missingRequirements = lockEval.missingRequirements,
                        message = hint.uppercase()
                    )
                }
            }
        }

        return when (val result = explorationEngine.toggleDoor(door.id)) {
            is DoorToggleResult.Toggled -> {
                syncWorldObjectsToCombatState(explorationEngine, combatEngine, investigationEngine)
                val status = if (result.isNowOpen) "ABIERTA" else "CERRADA"
                val prefix = if (wasJustUnlocked) {
                    val keyTag = unlockedKeyLabel?.let { " (${it.uppercase()})" }.orEmpty()
                    "DESBLOQUEADA$keyTag · "
                } else {
                    ""
                }
                InteractionOutcome.DoorChanged(
                    door = door,
                    isNowOpen = result.isNowOpen,
                    wasJustUnlocked = wasJustUnlocked,
                    message = "$prefix${door.label.uppercase()} · $status"
                )
            }
            is DoorToggleResult.BlockedByPlayer -> InteractionOutcome.DoorBlocked(
                door = door,
                message = "APÁRTATE DEL MARCO PARA CERRAR LA PUERTA"
            )
            is DoorToggleResult.BlockedByEnemy -> InteractionOutcome.DoorBlocked(
                door = door,
                message = "UNA CRIATURA OBSTRUYE LA PUERTA"
            )
            DoorToggleResult.NotFound -> InteractionOutcome.None
        }
    }

    private fun handleInspectPoint(
        target: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        val inv = investigationEngine ?: return InteractionOutcome.Rejected(target, "SISTEMA DE INVESTIGACIÓN NO DISPONIBLE")
        val inspectionId = target.inspectionId ?: return InteractionOutcome.Rejected(target, "PUNTO DE INSPECCIÓN SIN ID")

        return when (val res = inv.inspectObject(inspectionId, combatXpAwarder(combatEngine))) {
            is InspectionActionResult.Inspected -> {
                syncWorldObjectsToCombatState(explorationEngine, combatEngine, inv)
                val evTag = res.discoveredEvidence?.let { " · +${it.category.labelEs}: ${it.title.uppercase()}" }.orEmpty()
                val xpTag = if (res.xpGainedTotal > 0) " · +${res.xpGainedTotal} XP" else ""
                InteractionOutcome.InspectionOpened(
                    interactable = target,
                    inspection = res.inspection,
                    discoveredEvidence = res.discoveredEvidence,
                    xpGained = res.xpGainedTotal,
                    message = "INSPECCIÓN: ${res.inspection.title.uppercase()}$evTag$xpTag"
                )
            }
            InspectionActionResult.NotFound -> InteractionOutcome.Rejected(target, "INSPECCIÓN NO CONFIGURADA")
        }
    }

    private fun handleEvidencePickup(
        target: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        if (isAlreadyCollected(target.id, explorationEngine, combatEngine)) {
            return InteractionOutcome.Rejected(target, "EVIDENCIA YA RECOGIDA")
        }
        val inv = investigationEngine ?: return InteractionOutcome.Rejected(target, "SISTEMA DE INVESTIGACIÓN NO DISPONIBLE")
        val evidenceId = target.evidenceId ?: return InteractionOutcome.Rejected(target, "EVIDENCIA SIN ID")

        return when (val res = inv.discoverEvidence(evidenceId, combatXpAwarder(combatEngine))) {
            is EvidenceDiscoveryResult.Discovered -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, inv)
                val xp = res.xpGain?.xpGained ?: 0
                val xpTag = if (xp > 0) " · +$xp XP" else ""
                InteractionOutcome.EvidenceCollected(
                    interactable = target,
                    evidence = res.evidence,
                    xpGained = xp,
                    message = "${res.evidence.category.labelEs} REGISTRADA: ${res.evidence.title.uppercase()}$xpTag"
                )
            }
            is EvidenceDiscoveryResult.AlreadyDiscovered -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, inv)
                InteractionOutcome.Rejected(target, "EVIDENCIA YA REGISTRADA EN EL CUADERNO")
            }
            EvidenceDiscoveryResult.NotFound -> InteractionOutcome.Rejected(target, "EVIDENCIA NO CONFIGURADA")
        }
    }

    private fun handleKeyPickup(
        target: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        if (isAlreadyCollected(target.id, explorationEngine, combatEngine)) {
            return InteractionOutcome.Rejected(target, "LLAVE YA RECOGIDA")
        }
        val inv = investigationEngine ?: return InteractionOutcome.Rejected(target, "SISTEMA DE INVESTIGACIÓN NO DISPONIBLE")
        val keyId = target.keyId ?: return InteractionOutcome.Rejected(target, "LLAVE SIN ID")

        return when (val res = inv.collectKey(keyId)) {
            is KeyCollectionResult.Collected -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, inv)
                InteractionOutcome.KeyCollected(
                    interactable = target,
                    key = res.key,
                    message = "LLAVE OBTENIDA: ${res.key.name.uppercase()}"
                )
            }
            is KeyCollectionResult.AlreadyOwned -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, inv)
                InteractionOutcome.Rejected(target, "LLAVE YA EN POSESIÓN")
            }
            KeyCollectionResult.NotFound -> InteractionOutcome.Rejected(target, "LLAVE NO CONFIGURADA")
        }
    }

    private fun handlePuzzleTerminal(
        target: SceneInteractable,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        val inv = investigationEngine ?: return InteractionOutcome.Rejected(target, "SISTEMA DE INVESTIGACIÓN NO DISPONIBLE")
        val puzzleId = target.puzzleId ?: return InteractionOutcome.Rejected(target, "ACERTIJO SIN ID")
        val puzzle = inv.content.puzzles[puzzleId] ?: return InteractionOutcome.Rejected(target, "ACERTIJO NO CONFIGURADO")

        if (puzzleId in inv.state.solvedPuzzleIds) {
            return InteractionOutcome.PuzzleOpened(interactable = target, puzzle = puzzle, isAlreadySolved = true)
        }
        val check = inv.canAttemptPuzzle(puzzleId)
        if (!check.isSatisfied) {
            return InteractionOutcome.PuzzleLocked(
                interactable = target,
                puzzle = puzzle,
                missingRequirements = check.missingRequirementIds,
                message = "REQUISITO PENDIENTE: ${check.missingRequirementIds.joinToString(", ")}"
            )
        }
        return InteractionOutcome.PuzzleOpened(interactable = target, puzzle = puzzle, isAlreadySolved = false)
    }

    private fun handleSceneTransition(
        portal: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        val targetSceneId = portal.targetSceneId?.takeIf { it.isNotBlank() }
            ?: return InteractionOutcome.Rejected(portal, "DESTINO DE ESCENARIO NO CONFIGURADO")
        val targetEntryId = portal.targetEntryPointId?.takeIf { it.isNotBlank() }
            ?: return InteractionOutcome.Rejected(portal, "PUNTO DE ENTRADA DESTINO NO CONFIGURADO")

        var wasJustUnlocked = false
        if (portal.requiredKeyId != null || portal.unlockCondition != null) {
            val inv = investigationEngine
                ?: return InteractionOutcome.TransitionLocked(
                    portal = portal,
                    missingRequirements = listOfNotNull(portal.requiredKeyId),
                    message = (portal.lockHint ?: "ACCESO BLOQUEADO").uppercase()
                )
            when (val lockEval = inv.tryUnlockDoor(portal.id, portal.requiredKeyId, portal.unlockCondition)) {
                DoorLockEvaluation.Unlocked -> Unit
                is DoorLockEvaluation.JustUnlocked -> {
                    wasJustUnlocked = true
                    syncWorldObjectsToCombatState(explorationEngine, combatEngine, inv)
                }
                is DoorLockEvaluation.Locked -> {
                    val hint = portal.lockHint
                        ?: "ACCESO BLOQUEADO · REQUIERE: ${lockEval.missingRequirements.joinToString(", ")}"
                    return InteractionOutcome.TransitionLocked(
                        portal = portal,
                        missingRequirements = lockEval.missingRequirements,
                        message = hint.uppercase()
                    )
                }
            }
        }

        val prefix = if (wasJustUnlocked) "ACCESO DESBLOQUEADO · " else ""
        return InteractionOutcome.TransitionRequested(
            portal = portal,
            targetSceneId = targetSceneId,
            targetEntryPointId = targetEntryId,
            wasJustUnlocked = wasJustUnlocked,
            message = "$prefix${portal.label.uppercase()}"
        )
    }

    private fun handleAmmoBox(
        target: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        if (isAlreadyCollected(target.id, explorationEngine, combatEngine)) {
            return InteractionOutcome.Rejected(target, "OBJETO YA RECOGIDO")
        }
        val weaponId = target.weaponId
            ?: return InteractionOutcome.Rejected(target, "CAJA DE MUNICIÓN SIN ARMA DEFINIDA")
        val count = target.ammoCount
        val result = combatEngine.acquireExplorationResource(
            ExplorationResourceGrant.AmmoLootGrant(weaponId = weaponId, cardCount = count)
        )
        return when (result) {
            is ResourceAcquisitionResult.AmmoAcquired -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, investigationEngine)
                val weaponShort = combatEngine.config.weapons[weaponId]?.shortName ?: weaponId.name
                InteractionOutcome.ResourceCollected(
                    interactable = target,
                    acquisition = result,
                    message = "+${result.addedCards.size} NAIPES $weaponShort (RESERVA: ${result.newReserveCount})"
                )
            }
            is ResourceAcquisitionResult.Rejected -> InteractionOutcome.Rejected(target, result.reason)
            else -> InteractionOutcome.Rejected(target, "NO SE PUDO RECOGER LA MUNICIÓN")
        }
    }

    private fun handleJokerBox(
        target: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        if (isAlreadyCollected(target.id, explorationEngine, combatEngine)) {
            return InteractionOutcome.Rejected(target, "CAJA JOKER YA ABIERTA")
        }
        val result = combatEngine.acquireExplorationResource(ExplorationResourceGrant.SpecialJokerBoxGrant)
        return when (result) {
            is ResourceAcquisitionResult.JokerBoxOpened -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, investigationEngine)
                val acquired = result.boxResult.acquiredJoker
                val msg = if (acquired != null) {
                    "JOKER ADQUIRIDO: ${acquired.name.uppercase()} (${acquired.code})"
                } else {
                    "CAJA VACÍA · TODOS LOS JOKERS ADQUIRIDOS"
                }
                InteractionOutcome.ResourceCollected(
                    interactable = target,
                    acquisition = result,
                    message = msg
                )
            }
            is ResourceAcquisitionResult.Rejected -> InteractionOutcome.Rejected(target, result.reason)
            else -> InteractionOutcome.Rejected(target, "NO SE PUDO ABRIR LA CAJA JOKER")
        }
    }

    private fun handleMedicalSupply(
        target: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        if (isAlreadyCollected(target.id, explorationEngine, combatEngine)) {
            return InteractionOutcome.Rejected(target, "SUMINISTRO YA RECOGIDO")
        }
        val healingType = target.healingItemType
            ?: return InteractionOutcome.Rejected(target, "SUMINISTRO MÉDICO INVÁLIDO")
        val result = combatEngine.acquireExplorationResource(
            ExplorationResourceGrant.HealingSupplyGrant(
                itemType = healingType,
                quantity = target.quantity.coerceAtLeast(1)
            )
        )
        return when (result) {
            is ResourceAcquisitionResult.HealingAcquired -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, investigationEngine)
                val acq = result.acquisitionResult
                InteractionOutcome.ResourceCollected(
                    interactable = target,
                    acquisition = result,
                    message = "+${acq.quantityAdded} ${acq.item.name.uppercase()} (TOTAL: ${acq.newTotalCount})"
                )
            }
            is ResourceAcquisitionResult.Rejected -> InteractionOutcome.Rejected(target, result.reason)
            else -> InteractionOutcome.Rejected(target, "NO SE PUDO RECOGER EL SUMINISTRO")
        }
    }

    private fun handleWeaponPickup(
        target: SceneInteractable,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ): InteractionOutcome {
        if (isAlreadyCollected(target.id, explorationEngine, combatEngine)) {
            return InteractionOutcome.Rejected(target, "ARMA YA RECOGIDA")
        }
        val weaponId = target.weaponId
            ?: return InteractionOutcome.Rejected(target, "ARMA NO DEFINIDA")
        val result = combatEngine.acquireExplorationResource(
            ExplorationResourceGrant.WeaponGrant(
                weaponId = weaponId,
                bonusAmmoCards = target.ammoCount.coerceAtLeast(0)
            )
        )
        return when (result) {
            is ResourceAcquisitionResult.WeaponAcquired -> {
                consumeCollectibleAndSync(target.id, explorationEngine, combatEngine, investigationEngine)
                val weaponName = combatEngine.config.weapons[weaponId]?.name?.uppercase() ?: weaponId.name
                val ammoSuffix = if (result.addedAmmoCards.isNotEmpty()) {
                    " (+${result.addedAmmoCards.size} NAIPES)"
                } else {
                    ""
                }
                val msg = if (result.wasNewlyUnlocked) {
                    "ARMA ADQUIRIDA: $weaponName$ammoSuffix"
                } else {
                    "$weaponName YA POSEÍDA$ammoSuffix"
                }
                InteractionOutcome.ResourceCollected(
                    interactable = target,
                    acquisition = result,
                    message = msg
                )
            }
            is ResourceAcquisitionResult.Rejected -> InteractionOutcome.Rejected(target, result.reason)
            else -> InteractionOutcome.Rejected(target, "NO SE PUDO RECOGER EL ARMA")
        }
    }

    private fun combatXpAwarder(combatEngine: CombatEngine): InvestigationXpAwarder =
        InvestigationXpAwarder { source, sourceTag, customXp ->
            when (source) {
                ExperienceSource.CLUE_DISCOVERED -> combatEngine.awardClueDiscoveryXp(sourceTag, customXp)
                ExperienceSource.PUZZLE_SOLVED -> combatEngine.awardPuzzleSolvedXp(sourceTag, customXp)
                ExperienceSource.INVESTIGATION_MILESTONE -> combatEngine.awardInvestigationProgressXp(sourceTag, customXp)
                ExperienceSource.ENEMY_DEFEATED -> combatEngine.awardExperience(source, sourceTag, customXp ?: 0)
            }
        }

    private fun isAlreadyCollected(
        id: String,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine
    ): Boolean = id in explorationEngine.state.collectedInteractableIds ||
        id in combatEngine.state.explorationProgress.openedContainerIds

    private fun consumeCollectibleAndSync(
        id: String,
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine?
    ) {
        explorationEngine.markInteractableCollected(id)
        syncWorldObjectsToCombatState(explorationEngine, combatEngine, investigationEngine)
    }

    fun syncWorldObjectsToCombatState(
        explorationEngine: ExplorationEngine,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine? = null
    ) {
        val expState = explorationEngine.state
        val sceneId = expState.scene.sceneId
        combatEngine.updateExplorationProgress { prev ->
            val updatedSceneStates = prev.sceneStates.toMutableMap().apply {
                put(
                    sceneId,
                    com.example.combat.save.SavedSceneWorldState(
                        collectedInteractableIds = expState.collectedInteractableIds,
                        doorStates = expState.doorOpenStates,
                        defeatedWorldEnemyIds = expState.defeatedWorldEnemyIds
                    )
                )
            }
            val baseUpdated = prev.copy(
                currentZoneId = sceneId,
                playerPosX = expState.playerPosition.x,
                playerPosY = expState.playerPosition.y,
                playerFacing = expState.facing.name,
                visitedRoomIds = prev.visitedRoomIds + sceneId,
                openedContainerIds = expState.collectedInteractableIds,
                doorStates = expState.doorOpenStates,
                defeatedWorldEnemyIds = expState.defeatedWorldEnemyIds,
                sceneStates = updatedSceneStates
            )
            investigationEngine?.applyToRecord(baseUpdated) ?: baseUpdated
        }
    }

    fun syncWorldManagerToCombatState(
        worldManager: ExplorationWorldManager,
        combatEngine: CombatEngine,
        investigationEngine: InvestigationEngine? = null
    ) {
        combatEngine.updateExplorationProgress { prev ->
            val worldUpdated = worldManager.applyToSaveRecord(prev)
            investigationEngine?.applyToRecord(worldUpdated) ?: worldUpdated
        }
    }
}
