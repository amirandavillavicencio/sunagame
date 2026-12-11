package com.example.ui.combat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.RetroSfx
import com.example.audio.RetroSoundEngine
import com.example.combat.config.CombatConfigLoader
import com.example.combat.engine.CombatEngine
import com.example.combat.engine.InventoryProjector
import com.example.combat.model.CombatPhase
import com.example.combat.model.CombatState
import com.example.combat.model.ExperienceGainResult
import com.example.combat.model.ExplorationResourceGrant
import com.example.combat.model.GeneralInventorySnapshot
import com.example.combat.model.HealingAcquisitionResult
import com.example.combat.model.HealingItemType
import com.example.combat.model.InventoryCategory
import com.example.combat.model.ParryOutcome
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.PlayingCard
import com.example.combat.model.ResourceAcquisitionResult
import com.example.combat.model.SpecialJokerBoxResult
import com.example.combat.model.WeaponId
import com.example.combat.model.WeaponSoundProfile
import com.example.combat.save.LocalSaveRepository
import com.example.combat.save.SaveLoadResult
import com.example.combat.save.SaveSummary
import com.example.combat.save.SaveTrigger
import com.example.combat.save.SaveWriteResult
import com.example.exploration.config.ExplorationWorldLoader
import com.example.exploration.engine.ExplorationEngine
import com.example.exploration.engine.ExplorationInteractionHandler
import com.example.exploration.engine.ExplorationWorldManager
import com.example.exploration.engine.InteractionOutcome
import com.example.exploration.engine.SceneTransitionResult
import com.example.exploration.model.ExplorationEnemyRuntime
import com.example.exploration.model.ExplorationState
import com.example.investigation.config.InvestigationConfigLoader
import com.example.investigation.engine.InvestigationEngine
import com.example.investigation.engine.PuzzleAttemptResult
import com.example.investigation.model.EvidenceDefinition
import com.example.investigation.model.InspectionDefinition
import com.example.investigation.model.InvestigationContentBundle
import com.example.investigation.model.InvestigationState
import com.example.investigation.model.PuzzleDefinition
import com.example.investigation.model.PuzzleSubmission
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FloatingDamageCue(
    val id: Long,
    val amount: Int,
    val subtitle: String,
    val isParryBlock: Boolean = false,
    val isPlayerHit: Boolean = false,
    val isHeal: Boolean = false
)

enum class EncounterTransitionMode {
    ENTERING_COMBAT,
    RETURNING_TO_EXPLORATION,
    CHANGING_SCENE
}

data class EncounterTransitionState(
    val mode: EncounterTransitionMode,
    val title: String,
    val subtitle: String
)

data class ActiveInspectionModal(
    val inspection: InspectionDefinition,
    val discoveredEvidence: EvidenceDefinition?,
    val xpGained: Int
)

data class ActivePuzzleModal(
    val puzzle: PuzzleDefinition,
    val isSolved: Boolean,
    val feedbackMessage: String? = null
)

data class CombatUiState(
    val combat: CombatState,
    val parryProgress: Float = 0f,
    val weaponRecoilPulse: Long = 0L,
    val weaponSwapPulse: Long = 0L,
    val parryGuardPulse: Long = 0L,
    val screenShakePulse: Long = 0L,
    val screenShakeIntensity: Float = 0f,
    val damageFlashAlpha: Float = 0f,
    val parryFlashAlpha: Float = 0f,
    val floatingCue: FloatingDamageCue? = null,
    val isMuted: Boolean = false,
    val isInventoryOpen: Boolean = false,
    val selectedInventoryCategory: InventoryCategory = InventoryCategory.WEAPONS,
    val isAttributesOpen: Boolean = false,
    val isNotebookOpen: Boolean = false,
    val investigationState: InvestigationState = InvestigationState(),
    val activeInspectionModal: ActiveInspectionModal? = null,
    val activePuzzleModal: ActivePuzzleModal? = null,
    val highlightedJokerIds: Set<String> = emptySet(),
    val isTitleMenuOpen: Boolean = true,
    val isExploring: Boolean = false,
    val explorationResetEpoch: Long = 1L,
    val explorationInteractionMessage: String? = null,
    val encounterTransition: EncounterTransitionState? = null,
    val saveSummary: SaveSummary? = null,
    val saveStatusMessage: String? = null,
    val saveCorruptedMessage: String? = null
)

class CombatViewModel(application: Application) : AndroidViewModel(application) {

    private val config = CombatConfigLoader.loadFromAssets(application.assets)
    private val engine = CombatEngine(config)
    private val worldBundle = ExplorationWorldLoader.loadWorldFromAssets(application.assets)
    private val worldManager = ExplorationWorldManager(worldBundle)
    private val explorationEngine: ExplorationEngine get() = worldManager.engine
    private val investigationContent = InvestigationConfigLoader.loadFromAssets(application.assets)
    private val investigationEngine = InvestigationEngine(investigationContent)
    private val soundEngine = RetroSoundEngine()
    private val saveRepository = LocalSaveRepository(File(application.filesDir, "saves"))

    val currentExplorationState: ExplorationState get() = worldManager.state
    val investigationContentBundle: InvestigationContentBundle get() = investigationContent

    fun canAttemptPuzzle(puzzleId: String): Boolean =
        investigationEngine.canAttemptPuzzle(puzzleId).isSatisfied

    val weaponConfigs get() = config.weapons
    val healingItemConfigs get() = config.healingItems
    val progressionConfig get() = config.progression
    val baseMaxHp get() = config.balance.playerMaxHp
    val maxEquippedJokers get() = config.balance.maxEquippedJokers

    fun buildInventorySnapshot(state: CombatState): GeneralInventorySnapshot =
        InventoryProjector.createSnapshot(state, config)

    private val _uiState = MutableStateFlow(
        CombatUiState(combat = engine.state)
    )
    val uiState: StateFlow<CombatUiState> = _uiState.asStateFlow()

    private var sequenceJob: Job? = null
    private var cueCounter = 1L

    init {
        refreshSaveSummary()
    }

    fun refreshSaveSummary() {
        when (val result = saveRepository.load(config)) {
            is SaveLoadResult.Loaded -> _uiState.update {
                it.copy(
                    saveSummary = result.summary,
                    saveCorruptedMessage = null
                )
            }
            is SaveLoadResult.RecoveredFromBackup -> _uiState.update {
                it.copy(
                    saveSummary = result.summary,
                    saveCorruptedMessage = null
                )
            }
            SaveLoadResult.NoSaveFound -> _uiState.update {
                it.copy(
                    saveSummary = null,
                    saveCorruptedMessage = null
                )
            }
            is SaveLoadResult.Corrupted -> _uiState.update {
                it.copy(
                    saveSummary = null,
                    saveCorruptedMessage = result.reason
                )
            }
        }
    }

    fun onContinueSavedGame() {
        sequenceJob?.cancel()
        when (val loadResult = saveRepository.load(config)) {
            is SaveLoadResult.Loaded -> applyRestoredSave(loadResult.data, loadResult.summary, recovered = false)
            is SaveLoadResult.RecoveredFromBackup -> applyRestoredSave(loadResult.data, loadResult.summary, recovered = true)
            SaveLoadResult.NoSaveFound -> _uiState.update {
                it.copy(saveSummary = null, saveCorruptedMessage = null)
            }
            is SaveLoadResult.Corrupted -> _uiState.update {
                it.copy(saveSummary = null, saveCorruptedMessage = loadResult.reason)
            }
        }
    }

    private fun applyRestoredSave(
        data: com.example.combat.save.SaveGameData,
        summary: SaveSummary,
        recovered: Boolean
    ) {
        val restored = engine.restoreFromSaveData(data)
        if (restored.isFailure) {
            _uiState.update {
                it.copy(
                    saveSummary = null,
                    saveCorruptedMessage = restored.exceptionOrNull()?.message
                        ?: "No se pudo restaurar la partida guardada"
                )
            }
            return
        }
        val restoredState = restored.getOrThrow()
        val exp = restoredState.explorationProgress
        investigationEngine.restoreFromRecord(exp)
        worldManager.restoreFromSaveRecord(exp)
        // Always resume out-of-combat / post-victory saves directly inside exploration with defeated enemies removed
        val resumeState = if (restoredState.phase == CombatPhase.ENCOUNTER_VICTORY) {
            engine.enterOutOfCombatMode()
        } else {
            restoredState
        }
        val openInExploration = resumeState.phase == CombatPhase.OUT_OF_COMBAT
        soundEngine.play(RetroSfx.WEAPON_SWAP)
        _uiState.update {
            it.copy(
                combat = resumeState,
                parryProgress = 0f,
                floatingCue = null,
                damageFlashAlpha = 0f,
                parryFlashAlpha = 0f,
                isInventoryOpen = false,
                isAttributesOpen = false,
                isNotebookOpen = false,
                investigationState = investigationEngine.state,
                activeInspectionModal = null,
                activePuzzleModal = null,
                isTitleMenuOpen = false,
                isExploring = openInExploration,
                explorationResetEpoch = it.explorationResetEpoch + 1L,
                explorationInteractionMessage = null,
                encounterTransition = null,
                highlightedJokerIds = emptySet(),
                saveSummary = summary,
                saveCorruptedMessage = null,
                saveStatusMessage = if (recovered) {
                    "CARGADO DESDE COPIA DE SEGURIDAD"
                } else {
                    "PARTIDA LOCAL CARGADA"
                }
            )
        }
    }

    fun onStepExplorationFrame(
        inputX: Float,
        inputY: Float,
        dtSeconds: Float,
        aspectRatio: Float
    ): ExplorationState = explorationEngine.step(inputX, inputY, dtSeconds, aspectRatio)

    fun onToggleFlashlight(): ExplorationState {
        soundEngine.play(RetroSfx.CARD_SELECT)
        return explorationEngine.toggleFlashlight()
    }

    fun onInteractNearby(): ExplorationState {
        val outcome = ExplorationInteractionHandler.interactWithNearby(
            explorationEngine = explorationEngine,
            combatEngine = engine,
            investigationEngine = investigationEngine
        )
        when (outcome) {
            InteractionOutcome.None -> Unit
            is InteractionOutcome.DoorChanged -> {
                soundEngine.play(RetroSfx.WEAPON_SWAP)
                _uiState.update {
                    it.copy(
                        combat = engine.state,
                        investigationState = investigationEngine.state,
                        explorationInteractionMessage = outcome.message,
                        saveStatusMessage = "CAMBIOS SIN GUARDAR"
                    )
                }
            }
            is InteractionOutcome.DoorBlocked -> {
                soundEngine.play(RetroSfx.PARRY_FAIL)
                _uiState.update {
                    it.copy(explorationInteractionMessage = outcome.message)
                }
            }
            is InteractionOutcome.DoorLocked -> {
                soundEngine.play(RetroSfx.PARRY_FAIL)
                _uiState.update {
                    it.copy(explorationInteractionMessage = outcome.message)
                }
            }
            is InteractionOutcome.ResourceCollected -> {
                soundEngine.play(RetroSfx.CARD_SELECT)
                _uiState.update {
                    it.copy(
                        combat = engine.state,
                        investigationState = investigationEngine.state,
                        explorationInteractionMessage = outcome.message,
                        saveStatusMessage = "CAMBIOS SIN GUARDAR"
                    )
                }
            }
            is InteractionOutcome.InspectionOpened -> {
                soundEngine.play(RetroSfx.CARD_SELECT)
                _uiState.update {
                    it.copy(
                        combat = engine.state,
                        investigationState = investigationEngine.state,
                        activeInspectionModal = ActiveInspectionModal(
                            inspection = outcome.inspection,
                            discoveredEvidence = outcome.discoveredEvidence,
                            xpGained = outcome.xpGained
                        ),
                        explorationInteractionMessage = outcome.message,
                        saveStatusMessage = "CAMBIOS SIN GUARDAR"
                    )
                }
            }
            is InteractionOutcome.EvidenceCollected -> {
                soundEngine.play(RetroSfx.CARD_SELECT)
                _uiState.update {
                    it.copy(
                        combat = engine.state,
                        investigationState = investigationEngine.state,
                        explorationInteractionMessage = outcome.message,
                        saveStatusMessage = "CAMBIOS SIN GUARDAR"
                    )
                }
            }
            is InteractionOutcome.KeyCollected -> {
                soundEngine.play(RetroSfx.WEAPON_SWAP)
                _uiState.update {
                    it.copy(
                        combat = engine.state,
                        investigationState = investigationEngine.state,
                        explorationInteractionMessage = outcome.message,
                        saveStatusMessage = "CAMBIOS SIN GUARDAR"
                    )
                }
            }
            is InteractionOutcome.PuzzleOpened -> {
                soundEngine.play(RetroSfx.CARD_SELECT)
                _uiState.update {
                    it.copy(
                        activePuzzleModal = ActivePuzzleModal(
                            puzzle = outcome.puzzle,
                            isSolved = outcome.isAlreadySolved
                        )
                    )
                }
            }
            is InteractionOutcome.PuzzleLocked -> {
                soundEngine.play(RetroSfx.PARRY_FAIL)
                _uiState.update {
                    it.copy(explorationInteractionMessage = outcome.message)
                }
            }
            is InteractionOutcome.TransitionRequested -> {
                triggerSceneTransition(outcome)
            }
            is InteractionOutcome.TransitionLocked -> {
                soundEngine.play(RetroSfx.PARRY_FAIL)
                _uiState.update {
                    it.copy(explorationInteractionMessage = outcome.message)
                }
            }
            is InteractionOutcome.Rejected -> {
                _uiState.update {
                    it.copy(explorationInteractionMessage = outcome.message)
                }
            }
        }
        worldManager.snapshotCurrentScene()
        return explorationEngine.state
    }

    private fun triggerSceneTransition(request: InteractionOutcome.TransitionRequested) {
        if (_uiState.value.encounterTransition != null) return
        val destScene = worldBundle.getScene(request.targetSceneId)
        val destSubtitle = if (destScene != null) {
            "${destScene.floorLabel} · ${destScene.displayName}"
        } else {
            request.portal.label.uppercase()
        }
        val title = request.portal.transitionCategory?.actionLabelEs ?: "CAMBIANDO DE ZONA"

        sequenceJob?.cancel()
        soundEngine.play(RetroSfx.WEAPON_SWAP)
        _uiState.update {
            it.copy(
                isInventoryOpen = false,
                isAttributesOpen = false,
                isNotebookOpen = false,
                activeInspectionModal = null,
                activePuzzleModal = null,
                encounterTransition = EncounterTransitionState(
                    mode = EncounterTransitionMode.CHANGING_SCENE,
                    title = title,
                    subtitle = destSubtitle
                )
            )
        }

        sequenceJob = viewModelScope.launch {
            delay(240L)
            when (
                val result = ExplorationInteractionHandler.executeSceneTransition(
                    worldManager = worldManager,
                    targetSceneId = request.targetSceneId,
                    targetEntryPointId = request.targetEntryPointId,
                    combatEngine = engine,
                    investigationEngine = investigationEngine
                )
            ) {
                is SceneTransitionResult.Transitioned -> {
                    val arrivedLabel = "${result.toScene.floorLabel} · ${result.toScene.displayName}"
                    val arrivalMsg = if (request.wasJustUnlocked) {
                        "ACCESO DESBLOQUEADO · $arrivedLabel"
                    } else {
                        arrivedLabel
                    }
                    _uiState.update {
                        it.copy(
                            combat = engine.state,
                            investigationState = investigationEngine.state,
                            explorationResetEpoch = it.explorationResetEpoch + 1L,
                            explorationInteractionMessage = arrivalMsg,
                            saveStatusMessage = "CAMBIOS SIN GUARDAR"
                        )
                    }
                }
                is SceneTransitionResult.InvalidDestination -> {
                    soundEngine.play(RetroSfx.PARRY_FAIL)
                    _uiState.update {
                        it.copy(explorationInteractionMessage = result.reason.uppercase())
                    }
                }
            }
            delay(180L)
            _uiState.update { it.copy(encounterTransition = null) }
        }
    }

    fun onToggleNotebook(open: Boolean) {
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                isNotebookOpen = open,
                isInventoryOpen = if (open) false else it.isInventoryOpen,
                isAttributesOpen = if (open) false else it.isAttributesOpen,
                activeInspectionModal = if (open) null else it.activeInspectionModal,
                activePuzzleModal = if (open) null else it.activePuzzleModal
            )
        }
    }

    fun onDismissInspection() {
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update { it.copy(activeInspectionModal = null) }
    }

    fun onDismissPuzzle() {
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update { it.copy(activePuzzleModal = null) }
    }

    fun onSubmitPuzzleAnswer(puzzleId: String, submission: PuzzleSubmission) {
        val result = ExplorationInteractionHandler.submitPuzzleSolution(
            puzzleId = puzzleId,
            submission = submission,
            investigationEngine = investigationEngine,
            explorationEngine = explorationEngine,
            combatEngine = engine
        )
        when (result) {
            is PuzzleAttemptResult.Solved -> {
                soundEngine.play(RetroSfx.VICTORY)
                val xpTag = result.xpGain?.let { " · +${it.xpGained} XP" }.orEmpty()
                val evTag = result.grantedEvidence?.let { " · +${it.title.uppercase()}" }.orEmpty()
                val keyTag = result.grantedKey?.let { " · +${it.name.uppercase()}" }.orEmpty()
                val msg = "RESUELTO: ${result.puzzle.title.uppercase()}$xpTag$evTag$keyTag"
                _uiState.update {
                    it.copy(
                        combat = engine.state,
                        investigationState = investigationEngine.state,
                        activePuzzleModal = ActivePuzzleModal(
                            puzzle = result.puzzle,
                            isSolved = true,
                            feedbackMessage = msg
                        ),
                        explorationInteractionMessage = msg,
                        saveStatusMessage = "CAMBIOS SIN GUARDAR"
                    )
                }
            }
            is PuzzleAttemptResult.Incorrect -> {
                soundEngine.play(RetroSfx.PARRY_FAIL)
                _uiState.update {
                    it.copy(
                        activePuzzleModal = ActivePuzzleModal(
                            puzzle = result.puzzle,
                            isSolved = false,
                            feedbackMessage = "COMBINACIÓN INCORRECTA · INTENTA NUEVAMENTE"
                        )
                    )
                }
            }
            is PuzzleAttemptResult.AlreadySolved -> {
                _uiState.update {
                    it.copy(
                        activePuzzleModal = ActivePuzzleModal(
                            puzzle = result.puzzle,
                            isSolved = true,
                            feedbackMessage = "ACERTIJO YA RESUELTO"
                        )
                    )
                }
            }
            is PuzzleAttemptResult.Locked -> {
                soundEngine.play(RetroSfx.PARRY_FAIL)
                _uiState.update {
                    it.copy(
                        activePuzzleModal = ActivePuzzleModal(
                            puzzle = result.puzzle,
                            isSolved = false,
                            feedbackMessage = "REQUISITO PENDIENTE: ${result.missingRequirements.joinToString(", ")}"
                        )
                    )
                }
            }
            PuzzleAttemptResult.NotFound -> Unit
        }
    }

    fun onExplorationEnemyContact(enemy: ExplorationEnemyRuntime) {
        val current = _uiState.value
        if (!current.isExploring || current.encounterTransition != null) return
        if (enemy.isDefeated || enemy.config.id in engine.state.explorationProgress.defeatedWorldEnemyIds) {
            explorationEngine.clearPendingEncounter()
            return
        }

        sequenceJob?.cancel()
        syncExplorationPositionToEngine()
        soundEngine.play(RetroSfx.ENEMY_TELEGRAPH)

        val enemyCfg = config.enemies.firstOrNull { it.id == enemy.config.combatEnemyId }
        val subtitle = "${enemyCfg?.wardTag ?: "SECTOR 0"} · ${enemy.config.label.uppercase()}"

        _uiState.update {
            it.copy(
                isInventoryOpen = false,
                isAttributesOpen = false,
                isNotebookOpen = false,
                activeInspectionModal = null,
                activePuzzleModal = null,
                explorationInteractionMessage = null,
                saveStatusMessage = null,
                encounterTransition = EncounterTransitionState(
                    mode = EncounterTransitionMode.ENTERING_COMBAT,
                    title = "CONTACTO HOSTIL",
                    subtitle = subtitle
                )
            )
        }

        sequenceJob = viewModelScope.launch {
            delay(460L)
            val combatReady = engine.startExplorationEncounter(
                combatEnemyId = enemy.config.combatEnemyId,
                worldEnemyInstanceId = enemy.config.id
            )
            soundEngine.play(RetroSfx.WEAPON_SWAP)
            _uiState.update {
                it.copy(
                    combat = combatReady,
                    isExploring = false,
                    parryProgress = 0f,
                    floatingCue = null,
                    damageFlashAlpha = 0f,
                    parryFlashAlpha = 0f,
                    highlightedJokerIds = emptySet()
                )
            }
            delay(220L)
            _uiState.update { it.copy(encounterTransition = null) }
        }
    }

    fun onReturnToExploration() {
        if (engine.state.isInCombat || engine.state.phase == CombatPhase.GAME_OVER) return
        if (_uiState.value.encounterTransition != null) return

        sequenceJob?.cancel()
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                isInventoryOpen = false,
                isAttributesOpen = false,
                encounterTransition = EncounterTransitionState(
                    mode = EncounterTransitionMode.RETURNING_TO_EXPLORATION,
                    title = "REGRESANDO AL SECTOR",
                    subtitle = explorationEngine.state.scene.displayName
                )
            )
        }

        sequenceJob = viewModelScope.launch {
            delay(260L)
            val outState = engine.enterOutOfCombatMode()
            val exp = outState.explorationProgress
            investigationEngine.restoreFromRecord(exp)
            val activeSceneSaved = exp.sceneStates[worldManager.currentSceneId]
            explorationEngine.restoreWorldObjects(
                collectedIds = activeSceneSaved?.collectedInteractableIds ?: exp.openedContainerIds,
                doorStates = activeSceneSaved?.doorStates ?: exp.doorStates,
                defeatedWorldEnemyIds = activeSceneSaved?.defeatedWorldEnemyIds ?: exp.defeatedWorldEnemyIds
            )
            explorationEngine.clearPendingEncounter()
            worldManager.snapshotCurrentScene()
            _uiState.update {
                it.copy(
                    combat = outState,
                    investigationState = investigationEngine.state,
                    isExploring = true,
                    explorationInteractionMessage = null,
                    explorationResetEpoch = it.explorationResetEpoch + 1L
                )
            }
            delay(180L)
            _uiState.update { it.copy(encounterTransition = null) }
        }
    }

    fun onManualSave() {
        if (!engine.state.canSaveManually) return
        syncExplorationPositionToEngine()
        soundEngine.play(RetroSfx.CARD_SELECT)
        performLocalSave(SaveTrigger.MANUAL)
    }

    fun onReturnToTitleMenu() {
        sequenceJob?.cancel()
        syncExplorationPositionToEngine()
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                isTitleMenuOpen = true,
                isInventoryOpen = false,
                isAttributesOpen = false,
                isNotebookOpen = false,
                activeInspectionModal = null,
                activePuzzleModal = null,
                explorationInteractionMessage = null,
                encounterTransition = null,
                parryProgress = 0f,
                floatingCue = null,
                damageFlashAlpha = 0f,
                parryFlashAlpha = 0f
            )
        }
        refreshSaveSummary()
    }

    private fun syncExplorationPositionToEngine() {
        ExplorationInteractionHandler.syncWorldManagerToCombatState(
            worldManager = worldManager,
            combatEngine = engine,
            investigationEngine = investigationEngine
        )
    }

    private fun performLocalSave(trigger: SaveTrigger) {
        syncExplorationPositionToEngine()
        val payload = engine.exportSaveData(trigger) ?: return
        when (val writeResult = saveRepository.save(payload, config)) {
            is SaveWriteResult.Success -> _uiState.update {
                it.copy(
                    combat = engine.state,
                    saveSummary = writeResult.summary,
                    saveCorruptedMessage = null,
                    explorationInteractionMessage = null,
                    saveStatusMessage = when (trigger) {
                        SaveTrigger.AUTO_POST_COMBAT -> "GUARDADO AUTOMÁTICO COMPLETADO"
                        SaveTrigger.MANUAL -> "PARTIDA GUARDADA MANUALMENTE"
                    }
                )
            }
            is SaveWriteResult.Failure -> _uiState.update {
                it.copy(saveStatusMessage = "ERROR AL GUARDAR: ${writeResult.reason}")
            }
        }
    }

    fun onCardClicked(cardId: String) {
        if (_uiState.value.combat.phase != CombatPhase.PLAYER_TURN) return
        val next = engine.toggleCardSelection(cardId)
        soundEngine.play(RetroSfx.CARD_SELECT)
        val previewTriggered = next.previewDamage?.triggeredJokers?.map { it.joker.id }?.toSet().orEmpty()
        _uiState.update {
            it.copy(
                combat = next,
                highlightedJokerIds = previewTriggered
            )
        }
    }

    fun onClearSelection() {
        val next = engine.clearSelection()
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                combat = next,
                highlightedJokerIds = emptySet()
            )
        }
    }

    fun onSwitchWeapon(weaponId: WeaponId) {
        if (_uiState.value.combat.phase != CombatPhase.PLAYER_TURN) return
        if (_uiState.value.combat.equippedWeaponId == weaponId) return
        val next = engine.switchWeapon(weaponId)
        soundEngine.play(RetroSfx.WEAPON_SWAP)
        _uiState.update {
            it.copy(
                combat = next,
                weaponSwapPulse = System.nanoTime(),
                highlightedJokerIds = emptySet()
            )
        }
    }

    fun onFireClicked() {
        val state = _uiState.value.combat
        if (state.phase != CombatPhase.PLAYER_TURN) return

        // Handle depleted weapon fallback melee strike
        if (state.activeWeaponAmmo.isDepleted) {
            val meleeState = engine.executeEmergencyMelee() ?: return
            soundEngine.play(RetroSfx.MELEE_HIT)
            val meleeDmg = config.balance.emergencyMeleeDamage
            launchShotResolutionSequence(
                firedState = meleeState,
                damageAmount = meleeDmg,
                subtitle = "CULATAZO",
                recoilIntensity = 0.7f,
                triggeredJokers = emptySet()
            )
            return
        }

        val result = engine.executePlayerFire() ?: return
        val (firedState, breakdown) = result
        val weaponConfig = config.weapons.getValue(breakdown.weaponId)

        when (weaponConfig.soundProfile) {
            WeaponSoundProfile.PISTOL -> soundEngine.play(RetroSfx.PISTOL_SHOT)
            WeaponSoundProfile.SHOTGUN -> soundEngine.play(RetroSfx.SHOTGUN_BLAST)
        }

        launchShotResolutionSequence(
            firedState = firedState,
            damageAmount = breakdown.finalDamage,
            subtitle = breakdown.combo.config.shortLabel,
            recoilIntensity = weaponConfig.recoilIntensity,
            triggeredJokers = breakdown.triggeredJokers.map { it.joker.id }.toSet()
        )
    }

    fun onReloadClicked() {
        val reloaded = engine.executeReload() ?: return
        soundEngine.play(RetroSfx.WEAPON_SWAP)
        _uiState.update {
            it.copy(
                combat = reloaded,
                weaponSwapPulse = System.nanoTime(),
                highlightedJokerIds = emptySet()
            )
        }
        startEnemyActionLoop(reloaded, initialDelayMs = 260L)
    }

    fun onDiscardClicked() {
        val discarded = engine.executeDiscard() ?: return
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                combat = discarded,
                highlightedJokerIds = emptySet()
            )
        }
        startEnemyActionLoop(discarded, initialDelayMs = 260L)
    }

    fun onUseHealingItem(type: HealingItemType) {
        val (healedState, result) = engine.useHealingItem(type) ?: return
        soundEngine.play(RetroSfx.CARD_SELECT)
        if (result.consumedTurn) {
            _uiState.update {
                it.copy(
                    combat = healedState,
                    isInventoryOpen = false,
                    isAttributesOpen = false,
                    highlightedJokerIds = emptySet(),
                    floatingCue = FloatingDamageCue(
                        id = ++cueCounter,
                        amount = result.hpRestored,
                        subtitle = result.item.shortName,
                        isHeal = true
                    )
                )
            }
            startEnemyActionLoop(healedState, initialDelayMs = 360L)
        } else {
            _uiState.update {
                it.copy(
                    combat = healedState,
                    highlightedJokerIds = emptySet(),
                    saveStatusMessage = "CAMBIOS SIN GUARDAR"
                )
            }
        }
    }

    /**
     * Future top-down hospital exploration hooks for acquiring healing items.
     * Intentionally not connected to any gift/debug button in the combat UI.
     */
    fun acquireHealingItem(type: HealingItemType, quantity: Int = 1): HealingAcquisitionResult? {
        val result = engine.acquireHealingItem(type, quantity) ?: return null
        _uiState.update { it.copy(combat = engine.state) }
        return result
    }

    fun acquireRandomHospitalHealingItem(quantity: Int = 1): HealingAcquisitionResult? {
        val result = engine.acquireRandomHospitalHealingItem(quantity) ?: return null
        _uiState.update { it.copy(combat = engine.state) }
        return result
    }

    fun onParryPressed() {
        val current = _uiState.value
        if (current.combat.phase != CombatPhase.ENEMY_TELEGRAPH) return

        sequenceJob?.cancel()
        val timing = current.parryProgress
        val (resolvedState, resolution) = engine.attemptParry(timing)

        when (resolution.outcome) {
            ParryOutcome.SUCCESS -> {
                soundEngine.play(RetroSfx.PARRY_SUCCESS)
                _uiState.update {
                    it.copy(
                        combat = resolvedState,
                        parryGuardPulse = System.nanoTime(),
                        parryFlashAlpha = 0.72f,
                        screenShakePulse = System.nanoTime(),
                        screenShakeIntensity = 0.65f,
                        floatingCue = FloatingDamageCue(
                            id = ++cueCounter,
                            amount = 0,
                            subtitle = "PARRY · -${resolution.sacrificedCard?.label.orEmpty()}",
                            isParryBlock = true
                        )
                    )
                }
                sequenceJob = viewModelScope.launch {
                    delay(180L)
                    _uiState.update { it.copy(parryFlashAlpha = 0f) }
                    delay((config.balance.parryResolutionMs - 180L).coerceAtLeast(180L))
                    val nextTurn = engine.finishEnemyTurn()
                    _uiState.update {
                        it.copy(
                            combat = nextTurn,
                            parryProgress = 0f,
                            floatingCue = null
                        )
                    }
                }
            }

            ParryOutcome.FAILED_TIMING, ParryOutcome.NO_CARDS -> {
                soundEngine.play(RetroSfx.PARRY_FAIL)
                soundEngine.play(RetroSfx.PLAYER_DAMAGE)
                finishEnemyImpactAnimation(
                    impactedState = resolvedState,
                    damageTaken = resolution.damageTaken,
                    subtitle = if (resolution.sacrificedCard != null) {
                        "FALLO (-${resolution.sacrificedCard.label})"
                    } else {
                        "SIN CARTAS"
                    }
                )
            }

            else -> Unit
        }
    }

    fun onNextEncounter() {
        sequenceJob?.cancel()
        val next = engine.startNextEncounter()
        soundEngine.play(RetroSfx.WEAPON_SWAP)
        _uiState.update {
            it.copy(
                combat = next,
                parryProgress = 0f,
                floatingCue = null,
                damageFlashAlpha = 0f,
                parryFlashAlpha = 0f,
                highlightedJokerIds = emptySet(),
                saveStatusMessage = null
            )
        }
    }

    fun onStartNewRun() {
        sequenceJob?.cancel()
        engine.startNewRun()
        worldManager.resetToWorldStart()
        investigationEngine.reset()
        syncExplorationPositionToEngine()
        val explorationCombatState = engine.enterOutOfCombatMode()
        soundEngine.play(RetroSfx.WEAPON_SWAP)
        _uiState.update {
            it.copy(
                combat = explorationCombatState,
                parryProgress = 0f,
                floatingCue = null,
                damageFlashAlpha = 0f,
                parryFlashAlpha = 0f,
                isInventoryOpen = false,
                selectedInventoryCategory = InventoryCategory.WEAPONS,
                isAttributesOpen = false,
                isNotebookOpen = false,
                investigationState = investigationEngine.state,
                activeInspectionModal = null,
                activePuzzleModal = null,
                isTitleMenuOpen = false,
                isExploring = true,
                explorationResetEpoch = it.explorationResetEpoch + 1L,
                explorationInteractionMessage = null,
                encounterTransition = null,
                highlightedJokerIds = emptySet(),
                saveStatusMessage = null
            )
        }
    }

    fun onToggleJoker(jokerId: String) {
        if (!engine.state.canModifyJokers) return
        val beforeIds = engine.state.activeJokers.map { it.id }
        val next = engine.toggleJokerEquipped(jokerId)
        if (next.activeJokers.map { it.id } == beforeIds) return
        soundEngine.play(RetroSfx.CARD_SELECT)
        val previewTriggered = next.previewDamage?.triggeredJokers?.map { it.joker.id }?.toSet().orEmpty()
        _uiState.update {
            it.copy(
                combat = next,
                highlightedJokerIds = previewTriggered,
                saveStatusMessage = "CAMBIOS SIN GUARDAR"
            )
        }
    }

    fun onSwapJoker(removeJokerId: String, equipJokerId: String) {
        if (!engine.swapJoker(removeJokerId, equipJokerId)) return
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                combat = engine.state,
                saveStatusMessage = "CAMBIOS SIN GUARDAR"
            )
        }
    }

    /**
     * Future top-down hospital exploration hook to award one random unowned Joker from a special box.
     * Intentionally not connected to any gift/debug button in the combat UI.
     */
    fun openSpecialJokerBox(): SpecialJokerBoxResult {
        val result = engine.openSpecialJokerBox()
        _uiState.update { it.copy(combat = engine.state) }
        return result
    }

    fun onToggleInventory(open: Boolean, initialCategory: InventoryCategory? = null) {
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                isInventoryOpen = open,
                selectedInventoryCategory = initialCategory ?: it.selectedInventoryCategory,
                isAttributesOpen = if (open) false else it.isAttributesOpen,
                isNotebookOpen = if (open) false else it.isNotebookOpen
            )
        }
    }

    fun onSelectInventoryCategory(category: InventoryCategory) {
        if (_uiState.value.selectedInventoryCategory == category) return
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update { it.copy(selectedInventoryCategory = category) }
    }

    fun onToggleAttributes(open: Boolean) {
        soundEngine.play(RetroSfx.CARD_SELECT)
        _uiState.update {
            it.copy(
                isAttributesOpen = open,
                isInventoryOpen = if (open) false else it.isInventoryOpen,
                isNotebookOpen = if (open) false else it.isNotebookOpen
            )
        }
    }

    fun onAllocateAttribute(attribute: PlayerAttribute) {
        if (!engine.allocateAttributePoint(attribute)) return
        soundEngine.play(RetroSfx.CARD_SELECT)
        val next = engine.state
        val previewTriggered = next.previewDamage?.triggeredJokers?.map { it.joker.id }?.toSet().orEmpty()
        _uiState.update {
            it.copy(
                combat = next,
                highlightedJokerIds = previewTriggered,
                saveStatusMessage = if (next.canSaveManually) "CAMBIOS SIN GUARDAR" else it.saveStatusMessage
            )
        }
    }

    /**
     * Future investigation & hospital exploration hooks for XP and resource acquisition.
     * Intentionally not connected to any gift/debug button in the combat UI.
     */
    fun awardClueDiscoveryXp(clueId: String, customXp: Int? = null): ExperienceGainResult {
        val result = engine.awardClueDiscoveryXp(clueId, customXp)
        _uiState.update { it.copy(combat = engine.state) }
        return result
    }

    fun awardPuzzleSolvedXp(puzzleId: String, customXp: Int? = null): ExperienceGainResult {
        val result = engine.awardPuzzleSolvedXp(puzzleId, customXp)
        _uiState.update { it.copy(combat = engine.state) }
        return result
    }

    fun awardInvestigationProgressXp(milestoneId: String, customXp: Int? = null): ExperienceGainResult {
        val result = engine.awardInvestigationProgressXp(milestoneId, customXp)
        _uiState.update { it.copy(combat = engine.state) }
        return result
    }

    fun acquireAmmoLoot(weaponId: WeaponId, count: Int): List<PlayingCard> {
        val cards = engine.acquireAmmoLoot(weaponId, count)
        _uiState.update { it.copy(combat = engine.state) }
        return cards
    }

    fun acquireExplorationResource(grant: ExplorationResourceGrant): ResourceAcquisitionResult {
        val result = engine.acquireExplorationResource(grant)
        _uiState.update { it.copy(combat = engine.state) }
        return result
    }

    fun onToggleMute() {
        val nextMuted = !_uiState.value.isMuted
        soundEngine.isMuted = nextMuted
        _uiState.update { it.copy(isMuted = nextMuted) }
    }

    private fun launchShotResolutionSequence(
        firedState: CombatState,
        damageAmount: Int,
        subtitle: String,
        recoilIntensity: Float,
        triggeredJokers: Set<String>
    ) {
        sequenceJob?.cancel()
        _uiState.update {
            it.copy(
                combat = firedState,
                weaponRecoilPulse = System.nanoTime(),
                screenShakePulse = System.nanoTime(),
                screenShakeIntensity = recoilIntensity,
                highlightedJokerIds = triggeredJokers
            )
        }

        sequenceJob = viewModelScope.launch {
            delay(170L)
            val hitState = engine.transitionToEnemyHitReaction()
            soundEngine.play(RetroSfx.ENEMY_HIT)
            _uiState.update {
                it.copy(
                    combat = hitState,
                    floatingCue = FloatingDamageCue(
                        id = ++cueCounter,
                        amount = damageAmount,
                        subtitle = subtitle
                    )
                )
            }

            delay(config.balance.enemyHitReactionMs)
            val afterHit = engine.beginEnemyTelegraphOrVictory()

            if (afterHit.phase == CombatPhase.ENCOUNTER_VICTORY) {
                afterHit.activeWorldEnemyId?.let { defeatedId ->
                    explorationEngine.markWorldEnemyDefeated(defeatedId)
                }
                worldManager.snapshotCurrentScene()
                soundEngine.play(RetroSfx.VICTORY)
                _uiState.update {
                    it.copy(
                        combat = afterHit,
                        highlightedJokerIds = emptySet(),
                        floatingCue = null
                    )
                }
                performLocalSave(SaveTrigger.AUTO_POST_COMBAT)
                return@launch
            }

            // Enter scheduled enemy action (ATTACK telegraph w/ Parry, or non-attack APPROACH/PREPARE)
            runScheduledEnemyPhase(afterHit)
        }
    }

    private fun startEnemyActionLoop(enemyPhaseState: CombatState, initialDelayMs: Long) {
        sequenceJob?.cancel()
        sequenceJob = viewModelScope.launch {
            if (initialDelayMs > 0L) {
                delay(initialDelayMs)
            }
            runScheduledEnemyPhase(enemyPhaseState)
        }
    }

    private suspend fun runScheduledEnemyPhase(enemyPhaseState: CombatState) {
        if (enemyPhaseState.phase == CombatPhase.ENEMY_NON_ATTACK_ACTION) {
            _uiState.update {
                it.copy(
                    combat = enemyPhaseState,
                    parryProgress = 0f,
                    highlightedJokerIds = emptySet(),
                    floatingCue = null
                )
            }
            delay(540L)
            val nextTurn = engine.finishEnemyTurn()
            _uiState.update {
                it.copy(
                    combat = nextTurn,
                    parryProgress = 0f,
                    floatingCue = null
                )
            }
            return
        }
        runEnemyTelegraph(enemyPhaseState)
    }

    private suspend fun runEnemyTelegraph(telegraphState: CombatState) {
        soundEngine.play(RetroSfx.ENEMY_TELEGRAPH)
        _uiState.update {
            it.copy(
                combat = telegraphState,
                parryProgress = 0f,
                highlightedJokerIds = emptySet(),
                floatingCue = null
            )
        }

        val telegraphMs = telegraphState.enemy.config.telegraphDurationMs.coerceAtLeast(600L)
        val startTime = System.currentTimeMillis()
        while (true) {
            val elapsed = System.currentTimeMillis() - startTime
            val progress = (elapsed.toFloat() / telegraphMs.toFloat()).coerceIn(0f, 1f)
            _uiState.update { it.copy(parryProgress = progress) }
            if (progress >= 1f) break
            delay(16L)
        }

        if (_uiState.value.combat.phase == CombatPhase.ENEMY_TELEGRAPH) {
            val (impactedState, resolution) = engine.resolveUnparriedEnemyAttack()
            soundEngine.play(RetroSfx.PLAYER_DAMAGE)
            finishEnemyImpactAnimation(
                impactedState = impactedState,
                damageTaken = resolution.damageTaken,
                subtitle = impactedState.enemy.config.attackLabel
            )
        }
    }

    private fun finishEnemyImpactAnimation(
        impactedState: CombatState,
        damageTaken: Int,
        subtitle: String
    ) {
        _uiState.update {
            it.copy(
                combat = impactedState,
                damageFlashAlpha = 0.68f,
                screenShakePulse = System.nanoTime(),
                screenShakeIntensity = 1.45f,
                floatingCue = FloatingDamageCue(
                    id = ++cueCounter,
                    amount = damageTaken,
                    subtitle = subtitle,
                    isPlayerHit = true
                )
            )
        }

        sequenceJob = viewModelScope.launch {
            delay(200L)
            _uiState.update { it.copy(damageFlashAlpha = 0f) }
            delay((config.balance.enemyAttackImpactMs - 200L).coerceAtLeast(180L))
            val finished = engine.finishEnemyTurn()
            if (finished.phase == CombatPhase.GAME_OVER) {
                soundEngine.play(RetroSfx.DEFEAT)
            }
            _uiState.update {
                it.copy(
                    combat = finished,
                    parryProgress = 0f,
                    floatingCue = null
                )
            }
        }
    }

    override fun onCleared() {
        sequenceJob?.cancel()
        soundEngine.release()
        super.onCleared()
    }
}
